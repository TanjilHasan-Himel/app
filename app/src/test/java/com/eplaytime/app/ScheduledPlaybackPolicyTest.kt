package com.eplaytime.app

import com.eplaytime.app.util.ScheduledPlaybackPolicy as Policy
import org.junit.Assert.*
import org.junit.Test

class ScheduledPlaybackPolicyTest {
    @Test fun savedTargetDoesNotDependOnOldPhoneVolume() {
        assertEquals(8, Policy.targetIndex(0.56f, 15))
        assertEquals(15, Policy.targetIndex(1f, 15))
        assertEquals(0, Policy.targetIndex(0f, 15))
        assertEquals(1, Policy.targetIndex(0.01f, 100))
    }

    @Test fun fadeOffIsImmediateAndFadeInUsesAudibleTime() {
        assertEquals(1f, Policy.gain(0, 0, null, 0), 0.0001f)
        assertEquals(0f, Policy.gain(0, 10_000, null, 0), 0.0001f)
        assertEquals(0.5f, Policy.gain(5_000, 10_000, null, 0), 0.0001f)
        assertEquals(1f, Policy.gain(20_000, 10_000, null, 0), 0.0001f)
    }

    @Test fun fadeOutReachesSilenceAtDeadlineAndBoundsShortContent() {
        assertEquals(0.5f, Policy.gain(20_000, 10_000, 5_000, 10_000), 0.0001f)
        assertEquals(0f, Policy.gain(20_000, 10_000, 0, 10_000), 0.0001f)
        assertEquals(0.2f, Policy.gain(2_000, 10_000, 3_000, 10_000), 0.0001f)
        assertEquals(1f, Policy.gain(20_000, 0, 500, 0), 0.0001f)
    }

    @Test fun earliestOfFinalContentAndWallDeadlineWins() {
        assertEquals(2_000L, Policy.remainingMs(10_000, 7_000, 2_000))
        assertEquals(3_000L, Policy.remainingMs(10_000, 7_000, null))
        assertEquals(2_000L, Policy.remainingMs(0, 7_000, 2_000))
        assertNull(Policy.remainingMs(0, 7_000, null))
        assertEquals(0L, Policy.remainingMs(10_000, 12_000, null))
    }

    @Test fun recoveryCannotExtendExpiredOrStaleSessions() {
        assertTrue(Policy.canRecover(1_000, 10_000, 1, 5_000))
        assertFalse(Policy.canRecover(1_000, 10_000, 1, 10_000))
        assertFalse(Policy.canRecover(1_000, 0, 2, 5_000))
        assertFalse(Policy.canRecover(1_000, 0, 0, 8_000_000))
        assertFalse(Policy.canRecover(5_000, 0, 0, 1_000))
    }

    @Test fun restoreRespectsUserVolumeAndOutputChanges() {
        assertTrue(Policy.shouldRestore(2, 8, 8, true))
        assertFalse(Policy.shouldRestore(2, 8, 3, true))
        assertFalse(Policy.shouldRestore(2, 8, 8, false))
        assertFalse(Policy.shouldRestore(2, -1, 8, true))
    }

    @Test fun invalidTargetsAndNonLocalInputsAreRejected() {
        for (value in listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f, 1.01f)) {
            assertThrows(IllegalArgumentException::class.java) { Policy.targetIndex(value, 15) }
        }
        assertTrue(Policy.isLocalContent("content://media/external/audio/media/42"))
        assertFalse(Policy.isLocalContent("https://example.com/song.mp3"))
        assertFalse(Policy.isLocalContent("file:///data/user/0/private"))
        assertFalse(Policy.isLocalContent("content://media/42\ncontent://media/43"))
    }
}
