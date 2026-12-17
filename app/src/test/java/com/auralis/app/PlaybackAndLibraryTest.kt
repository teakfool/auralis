package com.auralis.app

import com.auralis.app.audio.PlaybackQueueMath
import com.auralis.app.data.SampleLibrarySeeder
import com.auralis.app.model.CuratedVoices
import com.auralis.app.model.NarrationStylePreset
import com.auralis.app.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackAndLibraryTest {

    @Test
    fun `PlaybackQueueMath handles passage boundaries and skip clamping`() {
        assertEquals(1, PlaybackQueueMath.nextChunkIndex(0, 3))
        assertNull(PlaybackQueueMath.nextChunkIndex(2, 3))
        assertEquals(2, PlaybackQueueMath.previousChunkIndex(2, positionMs = 5_000L))
        assertEquals(1, PlaybackQueueMath.previousChunkIndex(2, positionMs = 1_200L))
        assertEquals(45_000L, PlaybackQueueMath.clampedSeekPositionMs(15_000L, 30, 60_000L))
        assertEquals(0L, PlaybackQueueMath.clampedSeekPositionMs(5_000L, -15, 60_000L))
    }

    @Test
    fun `sleep timer volume fades smoothly during final 10 seconds`() {
        assertEquals(1.0f, PlaybackQueueMath.computeFadeVolume(25), 0.001f)
        assertEquals(0.5f, PlaybackQueueMath.computeFadeVolume(5), 0.001f)
        assertEquals(0.0f, PlaybackQueueMath.computeFadeVolume(0), 0.001f)
    }

    @Test
    fun `starter library seeds two complete multi-chapter books ready to play`() {
        val bundles = SampleLibrarySeeder.createStarterBundles()
        assertEquals(2, bundles.size)
        bundles.forEach { bundle ->
            assertTrue(bundle.book.title.isNotBlank())
            assertTrue(bundle.chapters.size >= 2)
            assertTrue(bundle.chunks.isNotEmpty())
            assertTrue(bundle.book.estimatedDurationSec > 10)
        }
    }

    @Test
    fun `user preferences resolve custom style prompt and curated voices cleanly`() {
        val defaultPrefs = UserPreferences(stylePreset = NarrationStylePreset.CALM_BEDTIME)
        assertEquals(NarrationStylePreset.CALM_BEDTIME.styleInstruction, defaultPrefs.effectiveStylePrompt)

        val customPrefs = defaultPrefs.copy(customStyleOverride = "whispered fireside storytelling")
        assertEquals("whispered fireside storytelling", customPrefs.effectiveStylePrompt)

        val voice = CuratedVoices.findById("Sulafat")
        assertEquals("Warm", voice.toneTag)
    }
}
