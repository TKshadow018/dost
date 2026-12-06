package com.snigtus.dost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PostsTest {
    @Test
    fun postEligibilityRestrictsPublicToAdultsWithAnActiveClaim() {
        assertEquals(
            PostsEligibility(canUsePosts = true, canUsePublic = false),
            postsEligibility("teen", false, null, nowSeconds = 100L)
        )
        assertEquals(
            PostsEligibility(canUsePosts = true, canUsePublic = false),
            postsEligibility("adult", true, 100L, nowSeconds = 100L)
        )
        assertEquals(
            PostsEligibility(canUsePosts = true, canUsePublic = true),
            postsEligibility("adult", true, 101L, nowSeconds = 100L)
        )
        assertEquals(
            PostsEligibility(canUsePosts = false, canUsePublic = false),
            postsEligibility(null, true, 101L, nowSeconds = 100L)
        )
    }

    @Test
    fun commentsByAuthorsBlockedByTheViewerAreHidden() {
        val comments = listOf(
            PostComment("one", "alice", "Alice", "Visible", emptyList(), 1L),
            PostComment("two", "blocked", "Blocked user", "Hidden", emptyList(), 2L)
        )

        assertEquals(
            listOf("one"),
            visiblePostComments(comments, setOf("blocked")).map { it.id }
        )
    }

    @Test
    fun newestFirstHandlesFractionalTimestampsAndNanosecondTies() {
        fun post(id: String, timestamp: String) = PostItem(
            id, "author", "Author", PostsAudience.PUBLIC, "", timestamp, 0, emptyList()
        )
        val posts = listOf(
            post("a", "2026-01-01T00:00:00Z"),
            post("b", "2026-01-01T00:00:00.123000001Z"),
            post("c", "2026-01-01T00:00:00.123Z"),
            post("d", "2026-01-01T00:00:00.123000001Z")
        )
        assertEquals(listOf("d", "b", "c", "a"), sortPostsNewestFirst(posts).map { it.id })
    }

    @Test
    fun mediaLimitsAllowMixedContentWithinThePerPostCap() {
        val mib = 1024L * 1024
        val current = (1..9).map { media("image", 20 * mib) } +
            listOf(media("audio", mib), media("video", 100 * mib))

        assertNull(postsMediaLimitError("image", 19 * mib, current))
        assertEquals(
            "Attachments in one post cannot exceed 300 MB.",
            postsMediaLimitError("image", 19 * mib + 1, current)
        )
    }

    @Test
    fun mediaLimitsEnforceImageAndSingleAudioVideoCounts() {
        val tenImages = (1..10).map { media("image", 1) }
        assertEquals(
            "A post can include up to 10 images.",
            postsMediaLimitError("image", 1, tenImages)
        )
        assertEquals(
            "A post can include one audio clip.",
            postsMediaLimitError("audio", 1, listOf(media("audio", 1)))
        )
        assertEquals(
            "A post can include one video.",
            postsMediaLimitError("video", 1, listOf(media("video", 1)))
        )
    }

    @Test
    fun mediaDurationCapsAreStrict() {
        assertNull(postsDurationLimitError("video", POSTS_VIDEO_MAX_DURATION_MS))
        assertEquals(
            "Videos must be 15 seconds or shorter.",
            postsDurationLimitError("video", POSTS_VIDEO_MAX_DURATION_MS + 1)
        )
        assertNull(postsDurationLimitError("audio", POSTS_AUDIO_MAX_DURATION_MS))
        assertEquals(
            "Audio clips must be 30 seconds or shorter.",
            postsDurationLimitError("audio", POSTS_AUDIO_MAX_DURATION_MS + 1)
        )
    }

    private fun media(type: String, size: Long) = PostDraftMedia(
        assetId = "00000000-0000-4000-8000-000000000001",
        mediaType = type,
        mimeType = "$type/octet-stream",
        sizeBytes = size,
        localPath = "unused-in-limit-test"
    )
}
