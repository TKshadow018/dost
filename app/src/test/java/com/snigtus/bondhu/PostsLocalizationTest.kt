package com.snigtus.dost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PostsLocalizationTest {
    @Test
    fun everyPostsCopyHasTextForAllSupportedLanguages() {
        postsTextKeys().forEach { key ->
            AppLanguage.entries.forEach { language ->
                assertTrue("$key is blank in $language", postsText(language, key).isNotBlank())
            }
        }
        listOf("Posts", "No posts yet.", "Write a comment", "Record video").forEach { key ->
            assertNotEquals(postsText(AppLanguage.ENGLISH, key), postsText(AppLanguage.BANGLA, key))
            assertNotEquals(postsText(AppLanguage.ENGLISH, key), postsText(AppLanguage.HINDI, key))
            assertNotEquals(postsText(AppLanguage.ENGLISH, key), postsText(AppLanguage.JAPANESE, key))
            assertNotEquals(postsText(AppLanguage.ENGLISH, key), postsText(AppLanguage.URDU, key))
        }
        assertEquals(
            "3/5 characters · Emoji and links are supported.",
            postsText(
                AppLanguage.ENGLISH,
                "%1\$d/%2\$d characters · Emoji and links are supported.",
                3,
                5
            )
        )
    }

    @Test
    fun timestampsFollowTheSelectedLanguageAndTimeZone() {
        val timestamp = 1_704_110_400_000L
        val utc = postTimeLabel(timestamp, AppLanguage.ENGLISH, "UTC")
        val losAngeles = postTimeLabel(timestamp, AppLanguage.ENGLISH, "America/Los_Angeles")

        assertNotEquals(utc, losAngeles)
        assertNotEquals(
            utc,
            postTimeLabel(timestamp, AppLanguage.JAPANESE, "UTC")
        )
        assertEquals(postsText(AppLanguage.URDU, "Just now"), postTimeLabel(0L, AppLanguage.URDU, "UTC"))
    }
}
