package com.icejung.l802translator

import android.content.Context

/**
 * Stores the user's Gemini API key and model name on the device only
 * (private SharedPreferences). Nothing here is ever written to the repository.
 */
class AppSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "").orEmpty().trim()
        set(value) {
            prefs.edit().putString(KEY_API_KEY, value.trim()).apply()
        }

    var model: String
        get() = prefs.getString(KEY_MODEL, DEFAULT_MODEL).orEmpty().trim().ifBlank { DEFAULT_MODEL }
        set(value) {
            prefs.edit().putString(KEY_MODEL, value.trim().ifBlank { DEFAULT_MODEL }).apply()
        }

    /** Whether an image analysis result is read aloud on the glasses automatically. */
    var imageAutoRead: Boolean
        get() = prefs.getBoolean(KEY_IMAGE_AUTO_READ, true)
        set(value) {
            prefs.edit().putBoolean(KEY_IMAGE_AUTO_READ, value).apply()
        }

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        private const val PREFS_NAME = "l802_translator_settings"
        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_MODEL = "gemini_model"
        private const val KEY_IMAGE_AUTO_READ = "image_auto_read"
    }
}
