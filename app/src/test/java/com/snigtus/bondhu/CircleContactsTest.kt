package com.snigtus.dost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CircleContactsTest {
    @Test
    fun handleNormalizationAndValidation() {
        assertEquals("alice_one", normalizeCircleHandle(" @Alice_One "))
        assertTrue(isValidCircleHandle("alice"))
        assertTrue(isValidCircleHandle("a" + "b".repeat(19)))
        assertFalse(isValidCircleHandle("ab"))
        assertFalse(isValidCircleHandle("Alice"))
        assertFalse(isValidCircleHandle("1alice"))
    }

    @Test
    fun inviteLinksParseFromWebAndDeepLinks() {
        val token = "a".repeat(64)
        assertEquals(token, parseCircleInviteToken("dost://circle/invite/$token"))
        assertEquals(token, parseCircleInviteToken("https://bisque-bear-900175.hostingersite.com/api/circle_invite.php?t=$token"))
        assertEquals(token, parseCircleInviteToken(token))
        assertNull(parseCircleInviteToken("dost://circle/invite/not-a-token"))
        assertNull(parseCircleInviteToken("https://example.com/?t=$token"))
        assertTrue(newCircleInviteToken().matches(Regex("^[a-f0-9]{64}$")))
        assertEquals("dost://circle/invite/$token", circleInviteDeepLink(token))
    }

    @Test
    fun directChatIdsAreStableAndSorted() {
        assertEquals("alice_bob", circleDirectChatId("bob", "alice"))
        assertEquals("alice_bob", circleDirectChatId("alice", "bob"))
    }

    @Test
    fun homeDirectItemsListRecentChatsThenContactsWithoutAChat() {
        val chats = listOf(
            CircleDirectChat("a_me", "a", "older", 1_000L),
            CircleDirectChat("b_me", "b", "newer", 5_000L)
        )
        val contacts = listOf(
            CircleContact("a", "accepted", "invite", incoming = false),
            CircleContact("c", "accepted", "handle", incoming = false),
            CircleContact("d", "pending", "handle", incoming = true),
            CircleContact("me", "accepted", "handle", incoming = false)
        )
        val items = buildCircleHomeDirectItems("me", chats, contacts)
        assertEquals(listOf("b", "a", "c"), items.map { it.peerUid })
        assertEquals(listOf(true, true, false), items.map { it.hasChat })
        assertEquals(circleDirectChatId("me", "c"), items.last().chatId)
        assertEquals(CircleDirectChat("b_me", "b", "newer", 5_000L), items.first().toDirectChat())
        assertTrue(buildCircleHomeDirectItems("", chats, contacts).isEmpty())
    }

    @Test
    fun peerLabelsNeverShowTheRawUid() {
        assertEquals("Tushar", circlePeerLabel(CircleProfileCard("uid1", "Tushar", "tkshadow"), "Circle friend"))
        assertEquals("@gamercastle", circlePeerLabel(CircleProfileCard("uid2", "", "gamercastle"), "Circle friend"))
        assertEquals("Circle friend", circlePeerLabel(CircleProfileCard("uid3", "", ""), "Circle friend"))
        assertEquals("Circle friend", circlePeerLabel(null, "Circle friend"))
        assertEquals("A B", sanitizeCircleDisplayName("  A\n\tB  "))
        assertEquals(CIRCLE_PROFILE_CARD_NAME_MAX, sanitizeCircleDisplayName("x".repeat(100)).length)
    }

    @Test
    fun messageTimesShowTimeTodayAndDateOtherwise() {
        val zone = java.time.ZoneId.of("Asia/Tokyo")
        val now = java.time.ZonedDateTime.of(2026, 12, 6, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
        val today = java.time.ZonedDateTime.of(2026, 12, 6, 9, 41, 0, 0, zone).toInstant().toEpochMilli()
        val earlier = java.time.ZonedDateTime.of(2026, 12, 4, 21, 5, 0, 0, zone).toInstant().toEpochMilli()
        val lastYear = java.time.ZonedDateTime.of(2025, 1, 2, 8, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("9:41 AM", circleMessageTimeLabel(today, now, zone, java.util.Locale.ENGLISH))
        assertEquals("Dec 4, 9:05 PM", circleMessageTimeLabel(earlier, now, zone, java.util.Locale.ENGLISH))
        assertEquals("Jan 2 2025, 8:00 AM", circleMessageTimeLabel(lastYear, now, zone, java.util.Locale.ENGLISH))
        assertEquals("", circleMessageTimeLabel(0L, now, zone, java.util.Locale.ENGLISH))
    }

    @Test
    fun conversationPreferenceKeysAcceptCircleChats() {
        // circle_direct_message pushes build "circle:<chatId>"; this used to throw and crash the FCM service.
        assertTrue(isValidConversationPreferenceKey("circle:mbgluxafk2chvTdRqO1anSz6Y9L2_DV66LO7mXpNMsU0EZysiw4Q8P4n1"))
        assertTrue(isValidConversationPreferenceKey("circle:group123"))
        assertTrue(isValidConversationPreferenceKey("people:abc"))
        assertTrue(isValidConversationPreferenceKey("ai:friend-1"))
        assertFalse(isValidConversationPreferenceKey("circle:"))
        assertFalse(isValidConversationPreferenceKey("cipher:abc"))
        assertFalse(isValidConversationPreferenceKey("circle:bad/key"))
    }

    @Test
    fun alreadyConnectedMessagesAreSpecific() {
        assertEquals(
            "You're already Circle contacts. Open Chats to message them.",
            circleContactFailureMessage(CircleAlreadyConnectedException(pending = false), AppLanguage.ENGLISH, "fallback")
        )
        assertEquals(
            "Your request is already waiting for them to accept.",
            circleContactFailureMessage(CircleAlreadyConnectedException(pending = true), AppLanguage.ENGLISH, "fallback")
        )
    }
}
