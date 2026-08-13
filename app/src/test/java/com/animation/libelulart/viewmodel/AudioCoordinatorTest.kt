package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.AudioClip
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TimelineBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioCoordinatorTest {

    private lateinit var application: Application
    private lateinit var coordinator: AudioCoordinator
    private lateinit var scene: Scene
    private var timelineVersion = 0
    private var frameVersion = 0
    private var autosaveCount = 0

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        scene = Scene(name = "Test Scene")
        timelineVersion = 0
        frameVersion = 0
        autosaveCount = 0
        coordinator = AudioCoordinator(
            appContext = application,
            coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            getCurrentProjectId = { "test-project" },
            getCurrentScene = { scene },
            getCurrentFrameIndex = { 0 },
            getProjectFps = { 12 },
            incrementTimelineVersion = { timelineVersion++ },
            incrementFrameVersion = { frameVersion++ },
            scheduleAutosave = { autosaveCount++ }
        )
    }

    @After
    fun tearDown() {
        coordinator.release()
    }

    private fun addClip(
        id: Long = 1L,
        startSlot: Int = 0,
        durationMs: Long = 2000L,
        loop: Boolean = false,
        muted: Boolean = false,
        volume: Float = 1f
    ): AudioClip {
        val clip = AudioClip(
            id = id,
            name = "Test",
            fileName = "clip_$id.mp3",
            startSlot = startSlot,
            startOffsetMs = 0L,
            volume = volume,
            muted = muted,
            loop = loop,
            durationMs = durationMs
        )
        scene.audioClips.add(clip)
        return clip
    }

    @Test
    fun removeAudioClip_removesClipFromScene() {
        val clip = addClip(id = 42)
        assertEquals(1, scene.audioClips.size)
        coordinator.removeAudioClip(42)
        assertTrue(scene.audioClips.isEmpty())
    }

    @Test
    fun removeAudioClip_removesAssociatedTimelineBlock() {
        val clip = addClip(id = 99)
        scene.blocks.add(
            TimelineBlock(
                name = "Audio Block",
                timeIndex = 0,
                laneIndex = 0,
                zOrder = 0
            ).apply { isAudio = true; audioClipId = 99 }
        )
        coordinator.removeAudioClip(99)
        assertTrue(scene.blocks.none { it.isAudio })
    }

    @Test
    fun removeAudioClip_bumpsVersions() {
        addClip(id = 1)
        val beforeTimeline = timelineVersion
        val beforeFrame = frameVersion
        coordinator.removeAudioClip(1)
        assertTrue(timelineVersion > beforeTimeline)
        assertTrue(frameVersion > beforeFrame)
    }

    @Test
    fun removeAudioClip_triggersAutosave() {
        addClip(id = 1)
        coordinator.removeAudioClip(1)
        assertTrue(autosaveCount > 0)
    }

    @Test
    fun removeAudioClip_nonExistentId_isNoOp() {
        coordinator.removeAudioClip(999)
        assertEquals(0, timelineVersion)
        assertEquals(0, autosaveCount)
    }

    @Test
    fun syncAudioClipFromBlock_updatesStartSlot() {
        val clip = addClip(id = 10, startSlot = 0)
        coordinator.syncAudioClipFromBlock(audioClipId = 10, startSlot = 5, durationSlots = 3)
        assertEquals(5, scene.audioClips[0].startSlot)
    }

    @Test
    fun syncAudioClipFromBlock_loopExtendsDuration() {
        val clip = addClip(id = 20, startSlot = 0, durationMs = 1000L, loop = true)
        // 3 slots at 12fps = 250ms. With loop and durationSlots > naturalSlots(12),
        // durationMs should be extended
        coordinator.syncAudioClipFromBlock(audioClipId = 20, startSlot = 2, durationSlots = 48)
        assertEquals(2, scene.audioClips[0].startSlot)
        assertTrue("Duration should be extended for loop", scene.audioClips[0].durationMs > 1000L)
    }

    @Test
    fun syncAudioClipFromBlock_leftEdgeShrink_advancesStartOffset() {
        addClip(id = 32, startSlot = 0, durationMs = 5000L, loop = false)
        // 12 fps, pull left edge from 0 → 12 and shrink 60 slots to 48.
        coordinator.syncAudioClipFromBlock(audioClipId = 32, startSlot = 12, durationSlots = 48)
        assertEquals(12, scene.audioClips[0].startSlot)
        assertEquals(1000L, scene.audioClips[0].startOffsetMs)
        assertEquals(4000L, scene.audioClips[0].durationMs)
    }

    @Test
    fun syncAudioClipFromBlock_moveKeepsStartOffset() {
        addClip(id = 33, startSlot = 0, durationMs = 2000L, loop = false)
        // Same visual length (24 slots at 12 fps) — this is a drag, not a trim.
        coordinator.syncAudioClipFromBlock(audioClipId = 33, startSlot = 6, durationSlots = 24)
        assertEquals(6, scene.audioClips[0].startSlot)
        assertEquals(0L, scene.audioClips[0].startOffsetMs)
        assertEquals(2000L, scene.audioClips[0].durationMs)
    }

    @Test
    fun syncAudioClipFromBlock_shrinkTrimsDuration() {
        addClip(id = 31, startSlot = 0, durationMs = 5000L, loop = false)
        // 12 fps → 12 slots = 1000ms
        coordinator.syncAudioClipFromBlock(audioClipId = 31, startSlot = 0, durationSlots = 12)
        assertEquals(0, scene.audioClips[0].startSlot)
        assertEquals(1000L, scene.audioClips[0].durationMs)
    }

    @Test
    fun syncAudioClipFromBlock_nonLoopPreservesDuration() {
        val clip = addClip(id = 30, startSlot = 0, durationMs = 5000L, loop = false)
        coordinator.syncAudioClipFromBlock(audioClipId = 30, startSlot = 3, durationSlots = 100)
        assertEquals(3, scene.audioClips[0].startSlot)
        assertEquals(5000L, scene.audioClips[0].durationMs)
    }

    @Test
    fun syncAudioClipFromBlock_bumpsVersions() {
        addClip(id = 40)
        val beforeTimeline = timelineVersion
        val beforeFrame = frameVersion
        coordinator.syncAudioClipFromBlock(audioClipId = 40, startSlot = 1, durationSlots = 2)
        assertTrue(timelineVersion > beforeTimeline)
        assertTrue(frameVersion > beforeFrame)
    }

    @Test
    fun syncAudioClipFromBlock_nonExistentClip_isNoOp() {
        coordinator.syncAudioClipFromBlock(audioClipId = 999, startSlot = 5, durationSlots = 3)
        assertEquals(0, timelineVersion)
    }

    @Test
    fun updateAudioClip_updatesFields() {
        addClip(id = 50, volume = 1f, muted = false)
        coordinator.updateAudioClip(clipId = 50, volume = 0.5f, muted = true)
        assertEquals(0.5f, scene.audioClips[0].volume, 0.001f)
        assertTrue(scene.audioClips[0].muted)
    }

    @Test
    fun updateAudioClip_bumpsVersions() {
        addClip(id = 60)
        coordinator.updateAudioClip(clipId = 60, volume = 0.3f)
        assertTrue(timelineVersion > 0)
        assertTrue(frameVersion > 0)
    }

    @Test
    fun updateAudioClip_nonExistent_isNoOp() {
        coordinator.updateAudioClip(clipId = 999, volume = 0f)
        assertEquals(0, timelineVersion)
    }

    @Test
    fun importFeedback_initiallyNull() {
        assertNull(coordinator.importFeedback)
    }

    @Test
    fun isAudioBusy_initiallyFalse() {
        assertFalse(coordinator.isAudioBusy)
    }

    @Test
    fun clearImportFeedback_setsNull() {
        coordinator.clearImportFeedback()
        assertNull(coordinator.importFeedback)
    }

    @Test
    fun onPlaybackStopped_isSafeWhenNoPlayers() {
        coordinator.onPlaybackStopped()
    }

    @Test
    fun onScrubbedFrame_isSafeWithMutedAndMissingFiles() {
        addClip(id = 80, muted = true, durationMs = 1500L)
        coordinator.onScrubbedFrame(0)
        coordinator.onScrubbedFrame(12)
        coordinator.onScrubbedSlot(12.5f)
        coordinator.setAudioScrubAuditionEnabled(false)
        coordinator.onScrubbedFrame(3)
        coordinator.setAudioScrubAuditionEnabled(true)
    }

    @Test
    fun onProjectLoaded_clearsState() {
        addClip(id = 70)
        coordinator.onProjectLoaded("test-project")
        assertFalse(coordinator.isAudioBusy)
    }
}
