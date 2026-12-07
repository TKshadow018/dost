package com.snigtus.dost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CircleCallTest {
    @Test
    fun circleCallPushMustNameTheCallersOneToOneChat() {
        assertTrue(isCircleDirectCallChat("child_parent", "parent", "child"))
        assertTrue(isCircleDirectCallChat("child_parent", "child", "parent"))
        assertFalse(isCircleDirectCallChat("parent_child", "parent", "child"))
        assertFalse(isCircleDirectCallChat("child_mallory", "parent", "child"))
        assertFalse(isCircleDirectCallChat("parent_parent", "parent", "parent"))
        assertFalse(isCircleDirectCallChat("_child", "", "child"))
    }

    @Test
    fun circleCallUiStateDefaultsToPeopleCalls() {
        assertFalse(PeopleCallUiState().circle)
        assertTrue(PeopleCallUiState(circle = true).circle)
    }

    @Test
    fun incomingCallsDoNotReplaceAnInProgressCall() {
        assertTrue(isPeopleCallInProgress(PeopleCallPhase.INCOMING))
        assertTrue(isPeopleCallInProgress(PeopleCallPhase.STARTING))
        assertTrue(isPeopleCallInProgress(PeopleCallPhase.RINGING))
        assertTrue(isPeopleCallInProgress(PeopleCallPhase.CONNECTING))
        assertTrue(isPeopleCallInProgress(PeopleCallPhase.CONNECTED))
        assertFalse(isPeopleCallInProgress(PeopleCallPhase.LOADING))
        assertFalse(isPeopleCallInProgress(PeopleCallPhase.FINISHED))
        assertFalse(isPeopleCallInProgress(PeopleCallPhase.FAILED))
    }

    @Test
    fun circleCallTitlesAreNeutralAndLocalized() {
        assertEquals("Video call", LocalizedText.CIRCLE_VIDEO_CALL.resolve(AppLanguage.ENGLISH))
        assertEquals("Voice call", LocalizedText.CIRCLE_AUDIO_CALL.resolve(AppLanguage.ENGLISH))
        AppLanguage.values().forEach { language ->
            assertTrue(LocalizedText.CIRCLE_VIDEO_CALL.resolve(language).isNotBlank())
            assertFalse(LocalizedText.CIRCLE_AUDIO_CALL.resolve(language).contains("People"))
        }
    }

    @Test
    fun incomingCallStyleRequiresFullScreenIntentAccessOnAndroid14AndLater() {
        assertTrue(shouldUseIncomingCallStyle(33, canUseFullScreenIntent = false))
        assertTrue(shouldUseIncomingCallStyle(34, canUseFullScreenIntent = true))
        assertFalse(shouldUseIncomingCallStyle(34, canUseFullScreenIntent = false))
    }
}
