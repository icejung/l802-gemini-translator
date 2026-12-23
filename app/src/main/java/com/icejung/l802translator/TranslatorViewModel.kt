package com.icejung.l802translator

import android.app.Application
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class UiPhase { IDLE, LISTENING, TRANSLATING, SPEAKING }

enum class ImagePhase { IDLE, LOADING, ANALYZING, RESULT }

data class ImageUiState(
    val hasImage: Boolean = false,
    val preview: ImageBitmap? = null,
    val question: String = "",
    val phase: ImagePhase = ImagePhase.IDLE,
    val resultText: String = "",
    val statusMessage: String = "사진을 촬영하거나 갤러리에서 선택하세요",
    val speaking: Boolean = false,
    val autoRead: Boolean = true,
    val errorMessage: String? = null,
)

data class ConversationEntry(
    val id: Long,
    val sourceText: String,
    val translatedText: String,
    val source: Lang,
    val target: Lang,
    val timestampMillis: Long,
)

data class TranslatorUiState(
    val source: Lang = Lang.KOREAN,
    val target: Lang = Lang.ENGLISH,
    val phase: UiPhase = UiPhase.IDLE,
    val sessionActive: Boolean = false,
    val partialText: String = "",
    val entries: List<ConversationEntry> = emptyList(),
    val statusMessage: String = "대기 중 — 아래 듣기 버튼을 눌러 시작하세요",
    val continuousMode: Boolean = true,
    val apiKeySet: Boolean = false,
    val model: String = AppSettings.DEFAULT_MODEL,
    val bluetoothAudioConnected: Boolean = false,
    val connectedDeviceNames: List<String> = emptyList(),
    val errorMessage: String? = null,
)

/**
 * Drives the whole pipeline:
 * microphone (Bluetooth SCO headset) -> SpeechRecognizer -> Gemini API -> screen + TTS (headset speaker).
 */
class TranslatorViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application
    private val settings = AppSettings(app)
    private val router = BluetoothAudioRouter(app)
    private val gemini = GeminiClient()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _uiState = MutableStateFlow(
        TranslatorUiState(
            apiKeySet = settings.apiKey.isNotBlank(),
            model = settings.model,
        )
    )
    val uiState: StateFlow<TranslatorUiState> = _uiState.asStateFlow()

    private val _imageState = MutableStateFlow(ImageUiState(autoRead = settings.imageAutoRead))
    val imageState: StateFlow<ImageUiState> = _imageState.asStateFlow()

    private var pendingImageBytes: ByteArray? = null
    private var imageSpeakToken = 0
    private var imageAnalyzeJob: Job? = null
    private var imageLoadJob: Job? = null

    private var recognizer: SpeechRecognizer? = null
    private var sessionActive = false
    private var nextEntryId = 1L
    private var speakToken = 0
    private var retryCount = 0
    private var restartJob: Job? = null

    private var tts: TextToSpeech? = null
    @Volatile
    private var ttsReady = false

    init {
        initTts()
    }

    // ---------------------------------------------------------------------
    // TextToSpeech
    // ---------------------------------------------------------------------

    private fun initTts() {
        try {
            var engine: TextToSpeech? = null
            engine = TextToSpeech(app) { status ->
                val created = engine
                if (status == TextToSpeech.SUCCESS && created != null) {
                    configureTts(created)
                    ttsReady = true
                }
            }
            tts = engine
        } catch (_: Exception) {
            tts = null
        }
    }

    private fun configureTts(engine: TextToSpeech) {
        try {
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}

                override fun onDone(utteranceId: String?) {
                    finishSpeakingIfCurrent(utteranceId)
                }

                override fun onError(utteranceId: String?) {
                    finishSpeakingIfCurrent(utteranceId)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    finishSpeakingIfCurrent(utteranceId)
                }

                override fun onStop(utteranceId: String?, interrupted: Boolean) {}
            })
        } catch (_: Exception) {
        }
    }

    private fun finishSpeakingIfCurrent(utteranceId: String?) {
        val id = utteranceId ?: return
        if (id.startsWith(IMAGE_UTTERANCE_PREFIX)) {
            val token = id.removePrefix(IMAGE_UTTERANCE_PREFIX).toIntOrNull() ?: return
            mainHandler.post { onImageSpeakFinished(token) }
        } else {
            val token = id.toIntOrNull() ?: return
            mainHandler.post { onSpeakFinished(token) }
        }
    }

    private fun speak(text: String, target: Lang) {
        val token = ++speakToken
        viewModelScope.launch {
            var waited = 0
            while (!ttsReady && waited < 2500) {
                delay(150)
                waited += 150
            }
            if (token != speakToken || !sessionActive) return@launch
            val engine = tts
            if (!ttsReady || engine == null) {
                _uiState.update { it.copy(statusMessage = "TTS를 사용할 수 없어 화면 표시만 합니다") }
                delay(600)
                onSpeakFinished(token)
                return@launch
            }
            val langResult = try {
                engine.setLanguage(target.ttsLocale)
            } catch (_: Exception) {
                TextToSpeech.LANG_NOT_SUPPORTED
            }
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                _uiState.update { it.copy(statusMessage = "TTS 음성 데이터가 없어 화면 표시만 합니다 (${target.displayName})") }
                delay(1200)
                onSpeakFinished(token)
                return@launch
            }
            try {
                engine.setSpeechRate(1.0f)
            } catch (_: Exception) {
            }
            val spokenText = sanitizeForSpeech(text).ifBlank { text }
            val result = try {
                engine.speak(spokenText, TextToSpeech.QUEUE_FLUSH, null, token.toString())
            } catch (_: Exception) {
                TextToSpeech.ERROR
            }
            if (result == TextToSpeech.ERROR) {
                _uiState.update { it.copy(statusMessage = "번역은 완료됐지만 음성 출력에 실패했습니다") }
                delay(800)
                onSpeakFinished(token)
            }
        }
    }

    private fun onSpeakFinished(token: Int) {
        if (token != speakToken) return
        if (_uiState.value.phase != UiPhase.SPEAKING) return
        if (!sessionActive) return
        if (_uiState.value.continuousMode) {
            _uiState.update {
                it.copy(phase = UiPhase.LISTENING, statusMessage = "듣는 중… 말씀하세요", partialText = "")
            }
            startListeningInternal()
        } else {
            endSession(keepError = null, status = "번역 완료 — 듣기 버튼을 누르면 다시 시작합니다")
        }
    }

    private fun onImageSpeakFinished(token: Int) {
        if (token != imageSpeakToken) return
        _imageState.update {
            it.copy(speaking = false, statusMessage = "읽기 완료 — ‘다시 듣기’로 다시 들을 수 있습니다")
        }
        if (!sessionActive) router.stopSco()
    }

    // ---------------------------------------------------------------------
    // Speech recognition
    // ---------------------------------------------------------------------

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _uiState.update { it.copy(statusMessage = "듣는 중… 말씀하세요") }
        }

        override fun onBeginningOfSpeech() {
        }

        override fun onRmsChanged(rmsdB: Float) {
        }

        override fun onBufferReceived(buffer: ByteArray?) {
        }

        override fun onEndOfSpeech() {
            _uiState.update { it.copy(statusMessage = "음성 처리 중…") }
        }

        override fun onError(error: Int) {
            handleRecognitionError(error)
        }

        override fun onResults(results: Bundle?) {
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            _uiState.update { it.copy(partialText = "") }
            if (text.isEmpty()) {
                if (sessionActive) {
                    maybeRestartListening()
                } else {
                    endSession(keepError = null, status = "대기 중 — 아래 듣기 버튼을 눌러 시작하세요")
                }
            } else {
                retryCount = 0
                handleUtterance(text)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) {
                _uiState.update { it.copy(partialText = text) }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {
        }
    }

    private fun buildRecognizerIntent(source: Lang): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, source.speechTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, source.speechTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1000L)
        }

    private fun handleRecognitionError(error: Int) {
        if (!sessionActive) return
        if (_uiState.value.phase != UiPhase.LISTENING) return

        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                if (_uiState.value.continuousMode) {
                    _uiState.update { it.copy(partialText = "", statusMessage = "다시 듣는 중…") }
                    maybeRestartListening()
                } else {
                    endSession(keepError = null, status = "음성이 감지되지 않았습니다 — 듣기 버튼을 눌러 다시 시도하세요")
                }
            }

            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                destroyRecognizer()
                maybeRestartListening(delayMs = 500)
            }

            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                endSession(
                    keepError = "마이크(RECORD_AUDIO) 권한이 필요합니다.",
                    status = "대기 중",
                )
            }

            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> {
                endSession(
                    keepError = "음성 인식 서비스 오류입니다($error). 네트워크와 Google 음성 인식 설정을 확인하세요.",
                    status = "대기 중",
                )
            }

            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                endSession(
                    keepError = "이 기기의 음성 인식이 ${_uiState.value.source.displayName}을(를) 지원하지 않습니다. 원문 언어를 바꿔 보세요. ($error)",
                    status = "대기 중",
                )
            }

            SpeechRecognizer.ERROR_CLIENT -> {
                // cancel()/stopListening() 직후에도 발생할 수 있으므로 세션이 살아 있을 때만 재시도한다.
                if (sessionActive) maybeRestartListening(delayMs = 500)
            }

            else -> {
                if (_uiState.value.continuousMode) maybeRestartListening() else {
                    endSession(keepError = "음성 인식 오류 ($error)", status = "대기 중")
                }
            }
        }
    }

    private fun maybeRestartListening(delayMs: Long = 350) {
        retryCount += 1
        if (retryCount > 4) {
            endSession(
                keepError = "음성 인식이 반복적으로 실패했습니다. 마이크를 누르고 다시 시도하세요.",
                status = "대기 중",
            )
            return
        }
        restartJob?.cancel()
        restartJob = viewModelScope.launch {
            delay(delayMs)
            if (sessionActive && _uiState.value.phase == UiPhase.LISTENING) {
                startListeningInternal()
            }
        }
    }

    private fun startListeningInternal() {
        if (!sessionActive) return
        _uiState.update { it.copy(phase = UiPhase.LISTENING, statusMessage = "듣는 중… 말씀하세요", partialText = "") }
        try {
            val rec = recognizer ?: SpeechRecognizer.createSpeechRecognizer(app).also {
                it.setRecognitionListener(recognitionListener)
                recognizer = it
            }
            rec.startListening(buildRecognizerIntent(_uiState.value.source))
        } catch (e: Exception) {
            if (_uiState.value.continuousMode) {
                maybeRestartListening(delayMs = 800)
            } else {
                endSession(
                    keepError = "음성 인식 시작 실패: ${e.message ?: e.javaClass.simpleName}",
                    status = "대기 중",
                )
            }
        }
    }

    // ---------------------------------------------------------------------
    // Translation
    // ---------------------------------------------------------------------

    private fun handleUtterance(text: String) {
        val state = _uiState.value
        val source = state.source
        val target = state.target
        val model = settings.model
        _uiState.update {
            it.copy(
                phase = UiPhase.TRANSLATING,
                partialText = "",
                statusMessage = "Gemini($model) 번역 중…",
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            try {
                val translated = gemini.translate(
                    apiKey = settings.apiKey,
                    model = model,
                    source = source,
                    target = target,
                    text = text,
                )
                val entry = ConversationEntry(
                    id = nextEntryId++,
                    sourceText = text,
                    translatedText = translated,
                    source = source,
                    target = target,
                    timestampMillis = System.currentTimeMillis(),
                )
                val active = sessionActive
                _uiState.update {
                    it.copy(
                        entries = listOf(entry) + it.entries,
                        phase = if (active) UiPhase.SPEAKING else UiPhase.IDLE,
                        statusMessage = if (active) "안경으로 번역 읽는 중…" else "중지됨",
                    )
                }
                if (active) speak(translated, target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = e.message ?: e.javaClass.simpleName
                val active = sessionActive
                if (active && _uiState.value.continuousMode && settings.apiKey.isNotBlank()) {
                    _uiState.update {
                        it.copy(
                            errorMessage = message,
                            phase = UiPhase.LISTENING,
                            statusMessage = "오류 — 다시 듣는 중…",
                        )
                    }
                    delay(1200)
                    if (sessionActive && _uiState.value.phase == UiPhase.LISTENING) {
                        startListeningInternal()
                    }
                } else {
                    endSession(keepError = message, status = "오류 — 듣기 버튼을 눌러 다시 시도하세요")
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Session control
    // ---------------------------------------------------------------------

    fun toggleSession() {
        if (sessionActive) stopSession() else startSession()
    }

    fun startSession() {
        if (sessionActive) return
        if (settings.apiKey.isBlank()) {
            _uiState.update {
                it.copy(errorMessage = "Gemini API 키가 필요합니다. 오른쪽 위 설정(⚙)에서 Google AI Studio에서 발급받은 무료 키를 입력하세요.")
            }
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(app)) {
            _uiState.update {
                it.copy(errorMessage = "이 기기에 사용할 수 있는 음성 인식 서비스가 없습니다. Google 앱의 음성 인식 설정을 확인하세요.")
            }
            return
        }
        stopImageSpeech(updateStatus = false)
        sessionActive = true
        retryCount = 0
        speakToken++
        _uiState.update {
            it.copy(
                sessionActive = true,
                phase = UiPhase.LISTENING,
                errorMessage = null,
                partialText = "",
                statusMessage = "블루투스 오디오 연결 중…",
            )
        }
        router.startSco()
        viewModelScope.launch {
            refreshAudioState()
            delay(700) // give Bluetooth SCO time to come up
            if (sessionActive) startListeningInternal()
        }
    }

    fun stopSession() {
        restartJob?.cancel()
        sessionActive = false
        speakToken++
        try {
            recognizer?.stopListening()
            recognizer?.cancel()
        } catch (_: Exception) {
        }
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        router.stopSco()
        _uiState.update {
            it.copy(
                sessionActive = false,
                phase = UiPhase.IDLE,
                partialText = "",
                statusMessage = "대기 중 — 아래 듣기 버튼을 눌러 시작하세요",
            )
        }
    }

    /** Stops the session and optionally keeps/replaces the error banner. */
    private fun endSession(keepError: String?, status: String) {
        restartJob?.cancel()
        sessionActive = false
        speakToken++
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        router.stopSco()
        _uiState.update {
            it.copy(
                sessionActive = false,
                phase = UiPhase.IDLE,
                partialText = "",
                statusMessage = status,
                errorMessage = keepError ?: it.errorMessage,
            )
        }
    }

    // ---------------------------------------------------------------------
    // Settings / languages / misc
    // ---------------------------------------------------------------------

    fun setSource(lang: Lang) {
        val current = _uiState.value
        val target = if (lang == current.target) current.source else current.target
        _uiState.update { it.copy(source = lang, target = target) }
    }

    fun setTarget(lang: Lang) {
        val current = _uiState.value
        val source = if (lang == current.source) current.target else current.source
        _uiState.update { it.copy(source = source, target = lang) }
    }

    fun swapLanguages() {
        _uiState.update { it.copy(source = it.target, target = it.source) }
    }

    fun applyPreset(preset: LanguagePreset) {
        _uiState.update { it.copy(source = preset.source, target = preset.target) }
    }

    fun setContinuous(enabled: Boolean) {
        _uiState.update { it.copy(continuousMode = enabled) }
    }

    fun saveSettings(apiKey: String, model: String) {
        settings.apiKey = apiKey
        settings.model = model
        _uiState.update {
            it.copy(
                apiKeySet = settings.apiKey.isNotBlank(),
                model = settings.model,
                errorMessage = null,
            )
        }
    }

    fun currentApiKey(): String = settings.apiKey

    fun currentModel(): String = settings.model

    fun clearConversation() {
        _uiState.update { it.copy(entries = emptyList()) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun onPermissionDenied() {
        _uiState.update {
            it.copy(errorMessage = "마이크와 블루투스 권한을 모두 허용해야 스마트안경 번역을 사용할 수 있습니다.")
        }
    }

    fun refreshAudioState() {
        val info = router.routeInfo()
        _uiState.update {
            if (it.bluetoothAudioConnected == info.bluetoothAudioConnected &&
                it.connectedDeviceNames == info.connectedDeviceNames
            ) {
                it
            } else {
                it.copy(
                    bluetoothAudioConnected = info.bluetoothAudioConnected,
                    connectedDeviceNames = info.connectedDeviceNames,
                )
            }
        }
    }

    // ---------------------------------------------------------------------
    // Image translation / question answering
    // ---------------------------------------------------------------------

    fun loadImageFromUri(uri: Uri) {
        imageLoadJob?.cancel()
        imageAnalyzeJob?.cancel()
        stopImageSpeech(updateStatus = false)
        _imageState.update {
            it.copy(
                phase = ImagePhase.LOADING,
                statusMessage = "사진 준비 중…",
                resultText = "",
                errorMessage = null,
            )
        }
        imageLoadJob = viewModelScope.launch {
            try {
                val prepared = withContext(Dispatchers.IO) { ImageProcessor.load(app, uri) }
                pendingImageBytes = prepared.jpegBytes
                _imageState.update {
                    it.copy(
                        hasImage = true,
                        preview = prepared.bitmap.asImageBitmap(),
                        phase = ImagePhase.IDLE,
                        statusMessage = "사진 준비 완료 — 번역·질문하기를 누르세요",
                        resultText = "",
                        errorMessage = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                pendingImageBytes = null
                _imageState.update {
                    it.copy(
                        hasImage = false,
                        preview = null,
                        phase = ImagePhase.IDLE,
                        statusMessage = "사진을 불러오지 못했습니다 — 다시 선택하세요",
                        errorMessage = e.message ?: "사진을 불러오지 못했습니다.",
                    )
                }
            }
        }
    }

    fun onCameraPermissionDenied() {
        _imageState.update {
            it.copy(errorMessage = "카메라 권한을 허용해야 사진을 촬영할 수 있습니다. 갤러리 선택은 권한 없이도 사용할 수 있습니다.")
        }
    }

    fun onCameraCaptureFailed() {
        _imageState.update {
            it.copy(errorMessage = "카메라 촬영이 취소되었거나 실패했습니다. 다시 시도하세요.")
        }
    }

    fun setImageQuestion(question: String) {
        _imageState.update { it.copy(question = question) }
    }

    fun setAutoReadImage(enabled: Boolean) {
        settings.imageAutoRead = enabled
        _imageState.update { it.copy(autoRead = enabled) }
    }

    fun clearImage() {
        imageLoadJob?.cancel()
        imageAnalyzeJob?.cancel()
        stopImageSpeech(updateStatus = false)
        pendingImageBytes = null
        _imageState.update { ImageUiState(autoRead = it.autoRead) }
    }

    fun dismissImageError() {
        _imageState.update { it.copy(errorMessage = null) }
    }

    fun analyzeImage() {
        val current = _imageState.value
        if (current.phase == ImagePhase.ANALYZING || current.phase == ImagePhase.LOADING) return
        val bytes = pendingImageBytes
        if (bytes == null) {
            _imageState.update { it.copy(errorMessage = "먼저 사진을 촬영하거나 갤러리에서 선택하세요.") }
            return
        }
        if (settings.apiKey.isBlank()) {
            _imageState.update {
                it.copy(errorMessage = "Gemini API 키가 필요합니다. 오른쪽 위 설정(⚙)에서 Google AI Studio에서 발급받은 무료 키를 입력하세요.")
            }
            return
        }
        // 음성 세션(마이크·SCO)과 이미지 TTS가 겹치지 않도록 정리한다.
        if (sessionActive) stopSession()
        stopImageSpeech(updateStatus = false)

        val target = _uiState.value.target
        val question = current.question
        val model = settings.model
        val apiKey = settings.apiKey
        _imageState.update {
            it.copy(
                phase = ImagePhase.ANALYZING,
                statusMessage = "Gemini($model)가 사진 분석 중…",
                resultText = "",
                speaking = false,
                errorMessage = null,
            )
        }
        imageAnalyzeJob = viewModelScope.launch {
            try {
                val answer = gemini.analyzeImage(
                    apiKey = apiKey,
                    model = model,
                    target = target,
                    question = question,
                    imageBytes = bytes,
                    mimeType = "image/jpeg",
                )
                val autoRead = _imageState.value.autoRead
                _imageState.update {
                    it.copy(
                        phase = ImagePhase.RESULT,
                        resultText = answer,
                        statusMessage = if (autoRead) "분석 완료" else "분석 완료 — ‘다시 듣기’를 누르면 읽어 줍니다",
                        errorMessage = null,
                    )
                }
                if (autoRead) speakImageResult(answer, target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _imageState.update {
                    it.copy(
                        phase = if (it.resultText.isBlank()) ImagePhase.IDLE else ImagePhase.RESULT,
                        statusMessage = "오류 — 다시 시도하세요",
                        errorMessage = e.message ?: e.javaClass.simpleName,
                    )
                }
            }
        }
    }

    fun speakImageResult(text: String? = null, target: Lang? = null) {
        val content = (text ?: _imageState.value.resultText).trim()
        if (content.isEmpty()) return
        if (sessionActive) stopSession()
        val targetLang = target ?: _uiState.value.target
        val speechText = sanitizeForSpeech(content).ifBlank { content }
        val token = ++imageSpeakToken
        _imageState.update { it.copy(speaking = false, errorMessage = null) }
        viewModelScope.launch {
            var waited = 0
            while (!ttsReady && waited < 2500) {
                delay(150)
                waited += 150
            }
            if (token != imageSpeakToken) return@launch
            val engine = tts
            if (!ttsReady || engine == null) {
                _imageState.update {
                    if (imageSpeakToken == token) it.copy(speaking = false, statusMessage = "TTS를 사용할 수 없어 화면 표시만 합니다") else it
                }
                return@launch
            }
            val langResult = try {
                engine.setLanguage(targetLang.ttsLocale)
            } catch (_: Exception) {
                TextToSpeech.LANG_NOT_SUPPORTED
            }
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                _imageState.update {
                    if (imageSpeakToken == token) {
                        it.copy(speaking = false, statusMessage = "TTS 음성 데이터가 없어 화면 표시만 합니다 (${targetLang.displayName})")
                    } else it
                }
                return@launch
            }
            try {
                engine.setSpeechRate(1.0f)
            } catch (_: Exception) {
            }
            // 안경 스피커(HFP/SCO)로 출력한다.
            router.startSco()
            delay(400)
            if (token != imageSpeakToken) {
                if (!sessionActive) router.stopSco()
                return@launch
            }
            val result = try {
                engine.speak(speechText, TextToSpeech.QUEUE_FLUSH, null, "$IMAGE_UTTERANCE_PREFIX$token")
            } catch (_: Exception) {
                TextToSpeech.ERROR
            }
            if (result == TextToSpeech.ERROR) {
                if (!sessionActive) router.stopSco()
                _imageState.update {
                    if (imageSpeakToken == token) it.copy(speaking = false, statusMessage = "답변은 준비됐지만 음성 출력에 실패했습니다") else it
                }
            } else {
                _imageState.update {
                    if (imageSpeakToken == token) it.copy(speaking = true, statusMessage = "안경으로 읽는 중…") else it
                }
            }
        }
    }

    fun stopImageSpeech() {
        stopImageSpeech(updateStatus = true)
    }

    private fun stopImageSpeech(updateStatus: Boolean) {
        imageSpeakToken++
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        if (!sessionActive) router.stopSco()
        _imageState.update {
            it.copy(
                speaking = false,
                statusMessage = if (updateStatus && it.resultText.isNotBlank()) "읽기 정지 — ‘다시 듣기’를 누르면 다시 읽습니다" else it.statusMessage,
            )
        }
    }

    private fun destroyRecognizer() {
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }

    override fun onCleared() {
        super.onCleared()
        sessionActive = false
        speakToken++
        imageSpeakToken++
        restartJob?.cancel()
        imageAnalyzeJob?.cancel()
        imageLoadJob?.cancel()
        pendingImageBytes = null
        destroyRecognizer()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        router.stopSco()
    }

    companion object {
        private const val IMAGE_UTTERANCE_PREFIX = "img:"
    }
}
