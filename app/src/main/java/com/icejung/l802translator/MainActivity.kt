package com.icejung.l802translator

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            L802TranslatorTheme {
                val vm: TranslatorViewModel = viewModel()
                TranslatorScreen(vm)
            }
        }
    }
}

private fun requiredPermissions(): Array<String> {
    val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        perms.add(Manifest.permission.BLUETOOTH_CONNECT)
    }
    return perms.toTypedArray()
}

private fun hasRequiredPermissions(context: Context): Boolean =
    requiredPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslatorScreen(viewModel: TranslatorViewModel) {
    val state by viewModel.uiState.collectAsState()
    val imageState by viewModel.imageState.collectAsState()
    val context = LocalContext.current
    var showSettings by remember { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        if (hasRequiredPermissions(context)) {
            viewModel.toggleSession()
        } else {
            viewModel.onPermissionDenied()
        }
    }

    val onMainButtonClick: () -> Unit = {
        when {
            state.sessionActive -> viewModel.stopSession()
            hasRequiredPermissions(context) -> viewModel.toggleSession()
            else -> permissionLauncher.launch(requiredPermissions())
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            viewModel.refreshAudioState()
            delay(2000)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("L802 번역") },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Gemini 설정")
                    }
                },
            )
        },
        bottomBar = {
            if (selectedTab == 0) {
                ControlBar(
                    state = state,
                    onMainButtonClick = onMainButtonClick,
                    onContinuousChange = viewModel::setContinuous,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("음성 번역") },
                    icon = { Icon(Icons.Filled.Mic, contentDescription = null) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = {
                        if (state.sessionActive) viewModel.stopSession()
                        selectedTab = 1
                    },
                    text = { Text("이미지 번역") },
                    icon = { Icon(Icons.Filled.PhotoCamera, contentDescription = null) },
                )
            }
            if (selectedTab == 0) {
                VoiceTabContent(
                    state = state,
                    viewModel = viewModel,
                    onOpenSettings = { showSettings = true },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                ImageTabContent(
                    state = state,
                    imageState = imageState,
                    viewModel = viewModel,
                    onOpenSettings = { showSettings = true },
                )
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            initialApiKey = viewModel.currentApiKey(),
            initialModel = viewModel.currentModel(),
            onDismiss = { showSettings = false },
            onSave = { key, model ->
                viewModel.saveSettings(key, model)
                showSettings = false
            },
        )
    }
}

@Composable
private fun VoiceTabContent(
    state: TranslatorUiState,
    viewModel: TranslatorViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 16.dp),
    ) {
        BluetoothStatusBar(state)
        LanguageSelector(state, viewModel)
        StatusArea(state)

        val error = state.errorMessage
        if (error != null) {
            ErrorCard(
                message = error,
                onOpenSettings = onOpenSettings,
                onDismiss = viewModel::dismissError,
            )
        }

        ConversationList(
            entries = state.entries,
            onClear = viewModel::clearConversation,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ImageTabContent(
    state: TranslatorUiState,
    imageState: ImageUiState,
    viewModel: TranslatorViewModel,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            viewModel.loadImageFromUri(uri)
        } else if (!success) {
            viewModel.onCameraCaptureFailed()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createCameraCaptureUri(context)
            if (uri == null) {
                viewModel.onCameraCaptureFailed()
            } else {
                pendingCameraUri = uri
                takePictureLauncher.launch(uri)
            }
        } else {
            viewModel.onCameraPermissionDenied()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.loadImageFromUri(uri)
    }

    val launchCamera: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        } else {
            val uri = createCameraCaptureUri(context)
            if (uri == null) {
                viewModel.onCameraCaptureFailed()
            } else {
                pendingCameraUri = uri
                takePictureLauncher.launch(uri)
            }
        }
    }

    val launchGallery: () -> Unit = {
        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val busy = imageState.phase == ImagePhase.LOADING || imageState.phase == ImagePhase.ANALYZING

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        BluetoothStatusBar(state)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LanguageDropdown(
                label = "번역·답변 언어 (읽기)",
                selected = state.target,
                modifier = Modifier.weight(1f),
                onSelect = viewModel::setTarget,
            )
        }
        Spacer(Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp, max = 260.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            val preview = imageState.preview
            if (preview != null) {
                Image(
                    bitmap = preview,
                    contentDescription = "선택한 사진 미리보기",
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 244.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Filled.PhotoCamera,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (imageState.phase == ImagePhase.LOADING) "사진 준비 중…" else "사진을 촬영하거나 갤러리에서 선택하세요",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = launchCamera,
                modifier = Modifier.weight(1f),
                enabled = imageState.phase != ImagePhase.ANALYZING,
            ) {
                Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("카메라 촬영")
            }
            OutlinedButton(
                onClick = launchGallery,
                modifier = Modifier.weight(1f),
                enabled = imageState.phase != ImagePhase.ANALYZING,
            ) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("갤러리 선택")
            }
        }

        if (imageState.hasImage) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = viewModel::clearImage) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("사진 지우기")
                }
            }
        }

        OutlinedTextField(
            value = imageState.question,
            onValueChange = viewModel::setImageQuestion,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            label = { Text("질문 (선택)") },
            placeholder = { Text("예: 이 메뉴 뭐야?, 가격만 알려줘") },
            supportingText = { Text("비워 두면 사진 속 글자를 번역하고, 글자가 없으면 장면을 설명합니다") },
            maxLines = 3,
            enabled = imageState.phase != ImagePhase.ANALYZING,
        )

        Button(
            onClick = viewModel::analyzeImage,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            enabled = imageState.hasImage && !busy,
        ) {
            if (imageState.phase == ImagePhase.ANALYZING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(8.dp))
                Text("Gemini 분석 중…")
            } else {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (imageState.question.isBlank()) "번역·설명하기" else "질문하기")
            }
        }

        Text(
            text = imageState.statusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )

        val imageError = imageState.errorMessage
        if (imageError != null) {
            ErrorCard(
                message = imageError,
                onOpenSettings = onOpenSettings,
                onDismiss = viewModel::dismissImageError,
            )
        }

        if (imageState.resultText.isNotBlank()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "결과 (${state.target.displayName})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (imageState.speaking) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        IconButton(
                            onClick = { clipboard.setText(AnnotatedString(imageState.resultText)) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                Icons.Filled.ContentCopy,
                                contentDescription = "결과 복사",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Text(
                        text = imageState.resultText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (imageState.speaking) {
                            TextButton(onClick = { viewModel.stopImageSpeech() }) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("읽기 정지")
                            }
                        }
                        TextButton(onClick = { viewModel.speakImageResult() }) {
                            Icon(Icons.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("다시 듣기")
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("결과 자동 읽기", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "결과가 나오면 블루투스 안경(L802-03DC) 스피커로 바로 읽어 줍니다",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = imageState.autoRead, onCheckedChange = viewModel::setAutoReadImage)
        }

        Spacer(
            Modifier
                .height(24.dp)
                .navigationBarsPadding(),
        )
    }
}

private fun createCameraCaptureUri(context: Context): Uri? = try {
    val dir = File(context.cacheDir, "camera")
    if (!dir.exists()) dir.mkdirs()
    val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
    dir.listFiles()?.forEach { old ->
        if (old.isFile && old.lastModified() < cutoff) old.delete()
    }
    val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
} catch (_: Exception) {
    null
}

@Composable
private fun BluetoothStatusBar(state: TranslatorUiState) {
    val connected = state.bluetoothAudioConnected
    val bg = if (connected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (connected) Icons.Filled.BluetoothConnected else Icons.Filled.Bluetooth,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            if (connected) {
                Text("블루투스 오디오 연결됨", style = MaterialTheme.typography.labelLarge)
                Text(
                    text = state.connectedDeviceNames.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text("블루투스 안경 미연결", style = MaterialTheme.typography.labelLarge)
                Text(
                    text = "폰 설정에서 L802-03DC를 연결하면 안경 마이크·스피커로 동작합니다 (지금은 폰 마이크/스피커 사용)",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun LanguageSelector(state: TranslatorUiState, viewModel: TranslatorViewModel) {
    Column(modifier = Modifier.padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LanguageDropdown(
                label = "원문 (듣기)",
                selected = state.source,
                modifier = Modifier.weight(1f),
                onSelect = viewModel::setSource,
            )
            IconButton(onClick = viewModel::swapLanguages) {
                Icon(Icons.Filled.SwapHoriz, contentDescription = "원문/번역 언어 바꾸기")
            }
            LanguageDropdown(
                label = "번역 (읽기)",
                selected = state.target,
                modifier = Modifier.weight(1f),
                onSelect = viewModel::setTarget,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LANGUAGE_PRESETS.forEach { preset ->
                FilterChip(
                    selected = state.source == preset.source && state.target == preset.target,
                    onClick = { viewModel.applyPreset(preset) },
                    label = { Text(preset.label) },
                )
            }
        }
    }
}

@Composable
private fun LanguageDropdown(
    label: String,
    selected: Lang,
    modifier: Modifier = Modifier,
    onSelect: (Lang) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = selected.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Lang.entries.forEach { lang ->
                DropdownMenuItem(
                    text = { Text(lang.displayName) },
                    onClick = {
                        expanded = false
                        onSelect(lang)
                    },
                )
            }
        }
    }
}

@Composable
private fun StatusArea(state: TranslatorUiState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.phase == UiPhase.LISTENING || state.phase == UiPhase.TRANSLATING) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = state.statusMessage,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        if (state.partialText.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "“${state.partialText}”",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun ErrorCard(message: String, onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onOpenSettings) { Text("설정 열기") }
                TextButton(onClick = onDismiss) { Text("닫기") }
            }
        }
    }
}

@Composable
private fun ConversationList(
    entries: List<ConversationEntry>,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(top = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "대화 기록",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (entries.isNotEmpty()) {
                TextButton(onClick = onClear) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("지우기")
                }
            }
        }
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "아직 번역 기록이 없습니다.\n아래 ‘듣기’ 버튼을 누르고 말하면 여기에 원문과 번역이 쌓입니다.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                items(entries, key = { it.id }) { entry ->
                    ConversationEntryCard(entry)
                }
            }
        }
    }
}

@Composable
private fun ConversationEntryCard(entry: ConversationEntry) {
    val clipboard = LocalClipboardManager.current
    val time = remember(entry.timestampMillis) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(entry.timestampMillis))
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${entry.source.displayName} → ${entry.target.displayName} · $time",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(entry.translatedText)) },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = "번역 복사",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                text = entry.sourceText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = entry.translatedText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun ControlBar(
    state: TranslatorUiState,
    onMainButtonClick: () -> Unit,
    onContinuousChange: (Boolean) -> Unit,
) {
    Surface(tonalElevation = 3.dp, shadowElevation = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("연속 대화", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = if (state.continuousMode) "번역을 읽고 나면 자동으로 다시 듣습니다" else "한 번 듣고 번역·읽기 후 정지합니다",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = state.continuousMode, onCheckedChange = onContinuousChange)
            Spacer(Modifier.width(16.dp))
            val active = state.sessionActive
            val buttonColor = if (active) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FilledIconButton(
                    onClick = onMainButtonClick,
                    modifier = Modifier.size(64.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = buttonColor,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(
                        imageVector = if (active) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = if (active) "중지" else "듣기 시작",
                        modifier = Modifier.size(32.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(if (active) "중지" else "듣기", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun SettingsDialog(
    initialApiKey: String,
    initialModel: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var apiKey by remember { mutableStateOf(initialApiKey) }
    var model by remember { mutableStateOf(initialModel) }
    var showKey by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gemini 설정") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Google AI Studio에서 발급한 무료 Gemini API 키를 입력하세요. 키는 이 휴대폰의 앱 전용 저장소에만 저장되고 코드·저장소에는 포함되지 않습니다.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Gemini API 키") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showKey) "키 숨기기" else "키 보기",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("모델명") },
                    singleLine = true,
                    supportingText = { Text("기본값: ${AppSettings.DEFAULT_MODEL} (무료 등급 Flash)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = { uriHandler.openUri("https://aistudio.google.com/apikey") },
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("API 키 발급 페이지 열기 (aistudio.google.com)")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(apiKey.trim(), model.trim()) }) { Text("저장") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        },
    )
}
