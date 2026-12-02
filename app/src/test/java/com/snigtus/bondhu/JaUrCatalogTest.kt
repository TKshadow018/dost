package com.snigtus.dost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JaUrCatalogTest {
    @Test
    fun exactStringsAreTranslatedForJapaneseAndUrdu() {
        assertEquals("ピン留めを解除", JaUrCatalog.translate(AppLanguage.JAPANESE, "Unpin"))
        assertEquals("پن ہٹائیں", JaUrCatalog.translate(AppLanguage.URDU, "Unpin"))
    }

    @Test
    fun otherLanguagesKeepTheSourceText() {
        assertEquals("Unpin", JaUrCatalog.translate(AppLanguage.ENGLISH, "Unpin"))
    }

    @Test
    fun templatesKeepInterpolatedValues() {
        assertEquals("{0}のプロフィール".replace("{0}", "Aiko"), JaUrCatalog.translate(AppLanguage.JAPANESE, "Aiko's profile"))
        assertEquals("آپ: 3 · Dost: 5۔ Draw", JaUrCatalog.translate(AppLanguage.URDU, "You: 3 · Dost: 5. Draw"))
    }

    @Test
    fun unknownStringsFallBackToEnglish() {
        assertEquals("zzz not in catalog", JaUrCatalog.translate(AppLanguage.JAPANESE, "zzz not in catalog"))
        assertTrue(JaUrCatalog.size() >= 600)
    }
}
