package com.metrolist.music.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFocusControllerTest {
    @Test
    fun muted_isZero() {
        assertEquals(
            0f,
            calculateEffectiveVolume(
                volume = 0.8f,
                muted = true,
                sleepTimerMultiplier = 1f,
                focusMultiplier = 1f,
            ),
            EPS,
        )
    }

    @Test
    fun unmuted_multipliesAllFactors() {
        assertEquals(
            0.4f,
            calculateEffectiveVolume(
                volume = 0.8f,
                muted = false,
                sleepTimerMultiplier = 0.5f,
                focusMultiplier = 1f,
            ),
            EPS,
        )
    }

    @Test
    fun duckedFocus_scalesDown() {
        assertEquals(
            0.16f,
            calculateEffectiveVolume(
                volume = 0.8f,
                muted = false,
                sleepTimerMultiplier = 1f,
                focusMultiplier = 0.2f,
            ),
            EPS,
        )
    }

    @Test
    fun result_isCoercedToUnitRange() {
        assertEquals(
            1f,
            calculateEffectiveVolume(
                volume = 1.5f,
                muted = false,
                sleepTimerMultiplier = 2f,
                focusMultiplier = 1f,
            ),
            EPS,
        )
        assertEquals(
            0f,
            calculateEffectiveVolume(
                volume = 0.8f,
                muted = false,
                sleepTimerMultiplier = -1f,
                focusMultiplier = 1f,
            ),
            EPS,
        )
    }

    private companion object {
        const val EPS = 0.0001f
    }
}
