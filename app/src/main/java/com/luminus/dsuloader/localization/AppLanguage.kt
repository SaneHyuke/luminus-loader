package com.luminus.dsuloader.localization

import java.util.Locale

enum class AppLanguage(val preferenceValue: String) {
    AUTO("auto"),
    PORTUGUESE("pt"),
    ENGLISH("en"),
    SPANISH("es"),
}

object LanguageResolver {
    fun resolve(preference: String?, systemLanguage: String = Locale.getDefault().language): String {
        when (preference?.lowercase(Locale.ROOT)) {
            "pt", "en", "es" -> return preference.lowercase(Locale.ROOT)
        }
        return when (systemLanguage.lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')) {
            "en" -> "en"
            "es" -> "es"
            else -> "pt"
        }
    }
}
