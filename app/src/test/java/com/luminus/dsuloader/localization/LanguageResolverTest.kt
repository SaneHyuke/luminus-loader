package com.luminus.dsuloader.localization

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageResolverTest {
    @Test
    fun detectsSupportedSystemLanguagesAndDefaultsToPortuguese() {
        assertEquals("en", LanguageResolver.resolve("auto", "en-US"))
        assertEquals("es", LanguageResolver.resolve("auto", "es_MX"))
        assertEquals("pt", LanguageResolver.resolve("auto", "fr-FR"))
    }

    @Test
    fun manualLanguageOverridesSystemLanguage() {
        assertEquals("es", LanguageResolver.resolve("es", "en-US"))
        assertEquals("en", LanguageResolver.resolve("EN", "pt-BR"))
    }

    @Test
    fun providesLocalizedLabelsForAllSupportedLanguages() {
        assertEquals("Copiado!", AppText("pt").get("copied"))
        assertEquals("Copied!", AppText("en").get("copied"))
        assertEquals("¡Copiado!", AppText("es").get("copied"))
    }

    @Test
    fun providesWirelessPairingLabelsForAllSupportedLanguages() {
        assertEquals("PAREAMENTO ADB SEM FIO", AppText("pt").get("wireless_pairing_title"))
        assertEquals("WIRELESS ADB PAIRING", AppText("en").get("wireless_pairing_title"))
        assertEquals("EMPAREJAMIENTO ADB INALÁMBRICO", AppText("es").get("wireless_pairing_title"))
    }
}
