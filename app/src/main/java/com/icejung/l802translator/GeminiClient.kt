package com.icejung.l802translator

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
 * Minimal Gemini REST client (generateContent) used to translate one utterance.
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
        val key = apiKey.trim()
        if (key.isEmpty()) {
            throw GeminiException("Gemini API 키가 없습니다. 오른쪽 위 설정(⚙)에서 Google AI Studio에서 발급받은 무료 API 키를 입력하세요.")
        }
        val modelName = model.trim().ifBlank { AppSettings.DEFAULT_MODEL }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent"

        val systemPrompt = buildString {
            append("You are a real-time speech interpreter built into smart glasses. ")
            append("The user's utterance is transcribed by speech recognition and may contain minor recognition errors. ")
            append("Translate the text from ${source.englishName} to ${target.englishName}. ")
            append("Output ONLY the translation: no explanations, no quotes, no notes, no romanization. ")
            append("Keep it natural, concise and suitable for being read aloud. ")
            append("If the input is already in ${target.englishName}, return it lightly corrected.")
        }

        val generationConfig = JSONObject().apply {
            put("temperature", 0.2)
            put("maxOutputTokens", 1024)
            // Disable "thinking" on Gemini 2.5 Flash models for low-latency live translation.
            if (modelName.contains("2.5") && modelName.contains("flash")) {
                put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            }
        }

        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", text)))
            }))
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            put("generationConfig", generationConfig)
        }

        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", key)
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        try {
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
                        throw GeminiException("Gemini가 이 발화의 번역을 차단했습니다 ($blockReason)")
                    }
                    throw GeminiException("Gemini 응답에 번역 결과가 없습니다.")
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
                val translated = builder.toString().trim()
                if (translated.isEmpty()) {
                    val finishReason = candidate.optString("finishReason").orEmpty()
                    throw GeminiException(
                        "Gemini가 빈 응답을 반환했습니다" + if (finishReason.isNotBlank()) " ($finishReason)" else ""
                    )
                }
                translated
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
        429 -> "Gemini 무료 등급 사용 한도를 초과했습니다(429). 잠시 후 다시 시도하세요. $serverMessage"
        500, 503 -> "Gemini 서버가 일시적으로 응답하지 않습니다($code). 잠시 후 다시 시도하세요."
        else -> "Gemini 오류($code): $serverMessage"
    }
}
