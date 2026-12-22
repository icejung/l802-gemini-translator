package com.icejung.l802translator

import java.util.Locale

/** Languages supported by the real-time translator. */
enum class Lang(
    val displayName: String,
    val speechTag: String,
    val ttsLocale: Locale,
    val englishName: String,
) {
    KOREAN("한국어", "ko-KR", Locale.KOREAN, "Korean"),
    ENGLISH("English", "en-US", Locale.US, "English"),
    JAPANESE("日本語", "ja-JP", Locale.JAPAN, "Japanese"),
    CHINESE("中文(简体)", "zh-CN", Locale.SIMPLIFIED_CHINESE, "Simplified Chinese"),
}

/** One-tap language direction presets (original -> translated). */
data class LanguagePreset(
    val label: String,
    val source: Lang,
    val target: Lang,
)

val LANGUAGE_PRESETS = listOf(
    LanguagePreset("한↔영", Lang.KOREAN, Lang.ENGLISH),
    LanguagePreset("한↔일", Lang.KOREAN, Lang.JAPANESE),
    LanguagePreset("한↔중", Lang.KOREAN, Lang.CHINESE),
    LanguagePreset("영↔일", Lang.ENGLISH, Lang.JAPANESE),
)
