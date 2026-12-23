package com.icejung.l802translator

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Error raised while talking to the Gemini API. The message is user-readable (Korean). */
class GeminiException(message: String) : Exception(message)

/**
 * Minimal Gemini REST client (generateContent) for:
 *  - voice translation: one utterance of text in, translation out
 *  - image translation / description / question answering: inline JPEG + text in, answer out
 * The API key is sent in the x-goog-api-key header and never logged.
 */
class GeminiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun translate(
        apiKey: String,
        model: String,
        source: Lang,
        target: Lang,
        text: String,
    ): String = withContext(Dispatchers.IO) {
        val key = requireApiKey(apiKey)
        val modelName = resolveModel(model)

        val systemPrompt = buildString {
            append("You are a real-time speech interpreter built into smart glasses. ")
            append("The user's utterance is transcribed by speech recognition and may contain minor recognition errors. ")
            append("Translate the text from ${source.englishName} to ${target.englishName}. ")
            append("Output ONLY the translation: no explanations, no quotes, no notes, no romanization. ")
            append("Keep it natural, concise and suitable for being read aloud. ")
            append("If the input is already in ${target.englishName}, return it lightly corrected.")
        }

        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", text)))
            }))
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            put("generationConfig", generationConfig(modelName, maxOutputTokens = 1024, temperature = 0.2))
        }

        executeGenerate(
            modelName = modelName,
            key = key,
            body = body,
            blockedMessage = "Gemini가 이 발화의 번역을 차단했습니다",
            emptyMessage = "Gemini 응답에 번역 결과가 없습니다.",
        )
    }

    /**
     * Sends a compressed JPEG to Gemini as an inline_data part.
     *  - [question] blank  -> translation mode: translate the visible text into [target], or describe the scene
     *  - [question] filled -> question mode: answer the user's short question about the photo in [target]
     * The answer is written as plain spoken sentences (no markdown) so TTS can read it aloud naturally.
     */
    suspend fun analyzeImage(
        apiKey: String,
        model: String,
        target: Lang,
        question: String,
        imageBytes: ByteArray,
        mimeType: String = "image/jpeg",
    ): String = withContext(Dispatchers.IO) {
        val key = requireApiKey(apiKey)
        val modelName = resolveModel(model)
        val trimmedQuestion = question.trim()
        val questionMode = trimmedQuestion.isNotEmpty()

        val systemPrompt = buildString {
            append("You are a vision interpreter built into smart glasses for a traveler. ")
            append("The user takes a photo with the phone camera or picks one from the gallery, and the app sends it to you. ")
            append("Always answer in ${target.englishName}. ")
            append("Your answer is shown on the screen AND read aloud by a text-to-speech engine, so write plain spoken sentences: ")
            append("no markdown symbols (no **, ##, backticks, bullet asterisks), no long preamble, no meta commentary. ")
            if (questionMode) {
                append("The user asks a short question about the photo. Answer that question directly, accurately and concisely based on what is visible in the image. ")
                append("If the question asks only for part of the information (for example only prices), give only that. ")
                append("If the photo is unclear or the answer cannot be found in it, say so briefly in ${target.englishName}.")
            } else {
                append("READ the text: if there is visible text (signs, menus, labels, documents, screens, handwriting), transcribe its meaning and translate it naturally into ${target.englishName}. ")
                append("Keep the structure easy to follow (for example one item per line), and keep prices, numbers and names accurate. ")
                append("If the photo has no readable text, briefly describe the scene in ${target.englishName}. ")
                append("Do not explain what you are doing.")
            }
        }

        val imagePart = JSONObject().put("inline_data", JSONObject().apply {
            put("mime_type", mimeType)
            put("data", Base64.encodeToString(imageBytes, Base64.NO_WRAP))
        })
        val textPrompt = if (questionMode) {
            "Question about this photo: $trimmedQuestion"
        } else {
            "Translate the text in this photo into ${target.englishName}. If there is no text, describe the scene in ${target.englishName}."
        }

        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().apply {
                    put(imagePart)
                    put(JSONObject().put("text", textPrompt))
                })
            }))
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            put("generationConfig", generationConfig(modelName, maxOutputTokens = 2048, temperature = 0.2))
        }

        executeGenerate(
            modelName = modelName,
            key = key,
            body = body,
            blockedMessage = "Gemini가 이 이미지의 분석을 차단했습니다",
            emptyMessage = "Gemini 응답에 이미지 분석 결과가 없습니다.",
        )
    }

    private fun requireApiKey(apiKey: String): String {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            throw GeminiException("Gemini API 키가 없습니다. 오른쪽 위 설정(⚙)에서 Google AI Studio에서 발급받은 무료 API 키를 입력하세요.")
        }
        return key
    }

    private fun resolveModel(model: String): String =
        model.trim().ifBlank { AppSettings.DEFAULT_MODEL }

    private fun generationConfig(modelName: String, maxOutputTokens: Int, temperature: Double): JSONObject =
        JSONObject().apply {
            put("temperature", temperature)
            put("maxOutputTokens", maxOutputTokens)
            // Gemini 2.5 Flash: disable "thinking" for low latency. Gemini 3.5 Flash-Lite defaults to minimal thinking.
            if (modelName.contains("2.5") && modelName.contains("flash")) {
                put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            }
        }

    private fun executeGenerate(
        modelName: String,
        key: String,
        body: JSONObject,
        blockedMessage: String,
        emptyMessage: String,
    ): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent"
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", key)
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val serverMessage = try {
                        JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                    throw GeminiException(httpErrorMessage(response.code, serverMessage.ifBlank { raw.take(300) }))
                }
                val json = JSONObject(raw)
                val candidates = json.optJSONArray("candidates")
                if (candidates == null || candidates.length() == 0) {
                    val blockReason = json.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
                    if (blockReason.isNotBlank()) {
                        throw GeminiException("$blockedMessage ($blockReason)")
                    }
                    throw GeminiException(emptyMessage)
                }
                val candidate = candidates.getJSONObject(0)
                val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
                val builder = StringBuilder()
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val partText = parts.optJSONObject(i)?.optString("text").orEmpty()
                        if (partText.isNotEmpty()) builder.append(partText)
                    }
                }
                val output = builder.toString().trim()
                if (output.isEmpty()) {
                    val finishReason = candidate.optString("finishReason").orEmpty()
                    throw GeminiException(
                        emptyMessage + if (finishReason.isNotBlank()) " ($finishReason)" else ""
                    )
                }
                output
            }
        } catch (e: GeminiException) {
            throw e
        } catch (e: java.net.UnknownHostException) {
            throw GeminiException("네트워크에 연결할 수 없습니다. 인터넷 연결을 확인하세요.")
        } catch (e: java.net.SocketTimeoutException) {
            throw GeminiException("Gemini 응답이 시간 초과되었습니다. 잠시 후 다시 시도하세요.")
        } catch (e: Exception) {
            throw GeminiException("Gemini 요청 실패: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun httpErrorMessage(code: Int, serverMessage: String): String = when (code) {
        400 -> "Gemini 요청 오류(400): $serverMessage"
        401, 403 -> "Gemini API 키가 올바르지 않거나 권한이 없습니다($code). 설정에서 키를 다시 확인하세요. $serverMessage"
        404 -> "모델을 찾을 수 없습니다(404). 설정의 모델명을 확인하세요. $serverMessage"
        413 -> "사진이 너무 커서 요청이 거부됐습니다(413). 다시 촬영하거나 다른 사진으로 시도하세요."
        429 -> "Gemini 무료 등급 사용 한도를 초과했습니다(429). 잠시 후 다시 시도하세요. $serverMessage"
        500, 503 -> "Gemini 서버가 일시적으로 응답하지 않습니다($code). 잠시 후 다시 시도하세요."
        else -> "Gemini 오류($code): $serverMessage"
    }
}
