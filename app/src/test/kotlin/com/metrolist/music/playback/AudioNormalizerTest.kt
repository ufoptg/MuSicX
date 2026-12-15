package com.metrolist.music.playback

import com.metrolist.music.constants.LoudnessLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioNormalizerTest {
    @Test
    fun noMeasurements_returnsNull() {
        assertNull(normalizationGainMb(null, null, LoudnessLevel.BALANCED.targetLufs))
    }

    @Test
    fun atTarget_isZeroGain() {
        assertEquals(
            0,
            normalizationGainMb(
                loudnessDb = null,
                perceptualLoudnessDb = -14.0,
                targetLufs = LoudnessLevel.BALANCED.targetLufs,
            ),
        )
    }

    @Test
    fun louderThanTarget_reducesGain() {
        // measured -9 LUFS vs target -14 -> -5 * 100 = -500 mB
        assertEquals(
            -500,
            normalizationGainMb(
                loudnessDb = null,
                perceptualLoudnessDb = -9.0,
                targetLufs = LoudnessLevel.BALANCED.targetLufs,
            ),
        )
    }

    @Test
    fun gain_isClampedToRange() {
        // very quiet: -( -20 + 14 ) * 100 = 600 -> clamped to 300
        assertEquals(
            300,
            normalizationGainMb(
                loudnessDb = null,
                perceptualLoudnessDb = -20.0,
                targetLufs = LoudnessLevel.BALANCED.targetLufs,
            ),
        )
        // very loud: -( 10 + 14 ) * 100 = -2400 -> clamped to -1500
        assertEquals(
            -1500,
            normalizationGainMb(
                loudnessDb = null,
                perceptualLoudnessDb = 10.0,
                targetLufs = LoudnessLevel.BALANCED.targetLufs,
            ),
        )
    }

    @Test
    fun loudnessOnly_usesAggressiveOffset() {
        // measured = loudnessDb + AGGRESSIVE.targetLufs = -7 + -7 = -14 -> 0 gain at BALANCED
        assertEquals(
            0,
            normalizationGainMb(
                loudnessDb = -7.0,
                perceptualLoudnessDb = null,
                targetLufs = LoudnessLevel.BALANCED.targetLufs,
            ),
        )
    }

    @Test
    fun perceptualTakesPrecedenceOverLoudness() {
        assertEquals(
            -500,
            normalizationGainMb(
                loudnessDb = -7.0,
                perceptualLoudnessDb = -9.0,
                targetLufs = LoudnessLevel.BALANCED.targetLufs,
            ),
        )
    }
}
