package com.luminus.dsuloader.config

/**
 * Preferências de comportamento do LUMINUS (tema e confirmação de reinício).
 * Persistidas em SharedPreferences; resolução pura e testável fora do Android.
 */
enum class AppTheme(val preferenceValue: String) {
    LIGHT("light"),
    DARK("dark"),
    SYSTEM("system"),
}

object Preferences {
    const val NAME = "luminus_settings"
    const val KEY_LANGUAGE = "language"
    const val KEY_THEME = "theme"
    const val KEY_CONFIRM_REBOOT = "confirm_reboot"
    const val KEY_DOWNLOAD_HISTORY = "download_history"

    fun resolveTheme(preference: String?): AppTheme = when (preference?.lowercase()) {
        AppTheme.DARK.preferenceValue -> AppTheme.DARK
        AppTheme.LIGHT.preferenceValue -> AppTheme.LIGHT
        else -> AppTheme.SYSTEM
    }
}
