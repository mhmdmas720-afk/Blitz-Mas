package com.blitzmas.app.data

import android.content.Context

enum class ThemeMode { SYSTEM, DARK, LIGHT }
enum class AppLanguage(val code: String, val isRtl: Boolean) {
    AR("ar", true),
    EN("en", false)
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("blitz_mas_prefs", Context.MODE_PRIVATE)

    var language: AppLanguage
        get() = when (prefs.getString("language", "ar")) {
            "en" -> AppLanguage.EN
            else -> AppLanguage.AR
        }
        set(value) {
            prefs.edit().putString("language", value.code).apply()
        }

    var themeMode: ThemeMode
        get() = when (prefs.getString("theme_mode", "dark")) {
            "light" -> ThemeMode.LIGHT
            "system" -> ThemeMode.SYSTEM
            else -> ThemeMode.DARK
        }
        set(value) {
            prefs.edit().putString("theme_mode", value.name.lowercase()).apply()
        }

    var customDataPath: String
        get() = prefs.getString("custom_data_path", "") ?: ""
        set(value) {
            prefs.edit().putString("custom_data_path", value.trim()).apply()
        }
}
