package com.snigtus.dost

import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLocalizationTest {
    @Test
    fun allAppLanguagesRoundTripThroughStorageCodes() {
        AppLanguage.entries.forEach { language ->
            assertEquals(language, AppLanguage.fromStorageCode(language.storageCode))
            assertTrue(language.nativeName.isNotBlank())
        }
        assertEquals(null, AppLanguage.fromStorageCode("xx"))
    }

    @Test
    fun centralizedStringGetterFormatsEverySupportedLanguage() {
        AppLanguage.entries.forEach { language ->
            val message = AppLocalizations.getString(
                language,
                "Link sent to %s. Verify it, then return here.",
                "person@example.com"
            )
            assertTrue(message.isNotBlank())
            assertTrue(message.contains("person@example.com"))
        }
        assertNotEquals(
            AppLocalizations.getString(AppLanguage.JAPANESE, "Gender"),
            AppLocalizations.getString(AppLanguage.URDU, "Gender")
        )
    }

    @Test
    fun rightToLeftLanguageUsesRtlComposeDirection() {
        assertEquals(LayoutDirection.Ltr, layoutDirectionFor(AppLanguage.JAPANESE))
        assertEquals(LayoutDirection.Rtl, layoutDirectionFor(AppLanguage.URDU))
    }

    @Test
    fun catalogEntriesAreTranslatedForEveryLanguage() {
        LocalizedText.entries.forEach { entry ->
            AppLanguage.entries.forEach { language ->
                assertTrue("$entry is blank in $language", entry.resolve(language).isNotBlank())
            }
        }
        assertNotNull(LocalizedText.SCHEDULE_STARTS.resolve(AppLanguage.URDU, "8:00").takeIf(String::isNotBlank))
    }
}
