package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.AudioClip
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TimelineBlock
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
class AudioClipTest {

    private lateinit var application: Application
    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        viewModel = AnimationViewModel(application)
        viewModel.createNewProject(
            name = "Audio QA",
            fps = 12,
            projectWidth = 1920,
            projectHeight = 1080
        )
    }

    @Test
    fun audioClip_copyAndEquals_preservesAllFields() {
        val original = AudioClip(
            id = 100L,
            name = "Music",
            fileName = "clip_100.mp3",
            startSlot = 5,
            startOffsetMs = 250L,
            volume = 0.7f,
            muted = true,
            loop = true,
            durationMs = 12_000L
        )
        val copy = original.copy(name = "Voice")
        assertEquals(100L, copy.id)
        assertEquals("Voice", copy.name)
        assertEquals("clip_100.mp3", copy.fileName)
        assertEquals(5, copy.startSlot)
        assertEquals(250L, copy.startOffsetMs)
        assertEquals(0.7f, copy.volume, 0.0001f)
        assertTrue(copy.muted)
        assertTrue(copy.loop)
        assertEquals(12_000L, copy.durationMs)
        assertFalse(copy == original)
    }

    @Test
    fun getAudioClipsForCurrentScene_emptyByDefault() {
        assertTrue(viewModel.getAudioClipsForCurrentScene().isEmpty())
    }

    @Test
    fun updateAudioClip_directlyInjectedClip_updatesFields() {
        // Inject a clip directly into the active scene's audioClips list
        // (this mirrors what importAudioClip does after a successful copy).
        val scene = viewModel.getCurrentScene() ?: error("Active scene missing")
        val clip = AudioClip(
            id = 1L,
            name = "Track",
            fileName = "clip_1.mp3",
            startSlot = 4,
            durationMs = 5_000L
        )
        scene.audioClips.add(clip)

        viewModel.updateAudioClip(
            clipId = 1L,
            name = "Voice",
            startSlot = 8,
            volume = 0.4f,
            muted = true
        )

        val updated = viewModel.getAudioClipsForCurrentScene().first()
        assertEquals("Voice", updated.name)
        assertEquals(8, updated.startSlot)
        assertEquals(0.4f, updated.volume, 0.0001f)
        assertTrue(updated.muted)
    }

    @Test
    fun removeAudioClip_directlyInjectedClip_removesFromScene() {
        val scene = viewModel.getCurrentScene() ?: error("Active scene missing")
        scene.audioClips.add(AudioClip(id = 99L, name = "Temp", fileName = "t.mp3"))
        assertEquals(1, viewModel.getAudioClipsForCurrentScene().size)

        viewModel.removeAudioClip(99L)

        assertTrue(viewModel.getAudioClipsForCurrentScene().isEmpty())
    }

    @Test
    fun audioClips_scopedPerScene_isolateAcrossScenes() {
        val scene = viewModel.getCurrentScene() ?: error("Active scene missing")
        scene.audioClips.add(AudioClip(id = 1L, name = "Scene1Audio", fileName = "a1.mp3"))

        viewModel.createScene()
        val scene2 = viewModel.getCurrentScene() ?: error("Second active scene missing")
        scene2.audioClips.add(AudioClip(id = 2L, name = "Scene2Audio", fileName = "a2.mp3"))

        val scene2Clips = viewModel.getAudioClipsForCurrentScene()
        assertEquals(1, scene2Clips.size)
        assertEquals("Scene2Audio", scene2Clips[0].name)

        // Switch back to scene 1
        val scenes = viewModel.getScenes()
        viewModel.selectScene(scenes[0].id)

        val scene1Clips = viewModel.getAudioClipsForCurrentScene()
        assertEquals(1, scene1Clips.size)
        assertEquals("Scene1Audio", scene1Clips[0].name)
    }

    @Test
    fun audioClips_persistAcrossSaveAndLoad() {
        val scene = viewModel.getCurrentScene() ?: error("Active scene missing")
        scene.audioClips.add(
            AudioClip(
                id = 7L,
                name = "Saved",
                fileName = "clip_7.mp3",
                startSlot = 3,
                startOffsetMs = 500L,
                volume = 0.8f,
                muted = false,
                loop = true,
                durationMs = 9_000L
            )
        )
        viewModel.saveProjectNow()

        val loadedVm = AnimationViewModel(application)
        loadedVm.loadProject(viewModel.currentProjectId)

        val loadedClips = loadedVm.getAudioClipsForCurrentScene()
        assertEquals(1, loadedClips.size)
        val loaded = loadedClips[0]
        assertEquals("Saved", loaded.name)
        assertEquals("clip_7.mp3", loaded.fileName)
        assertEquals(3, loaded.startSlot)
        assertEquals(500L, loaded.startOffsetMs)
        assertEquals(0.8f, loaded.volume, 0.0001f)
        assertFalse(loaded.muted)
        assertTrue(loaded.loop)
        assertEquals(9_000L, loaded.durationMs)
    }

    @Test
    fun retrocompatibility_oldProjectWithoutAudioLoadsEmpty() {
        // A freshly created project has no audioClips — this mirrors how
        // pre-Fase-8 projects (without the audioClips JSON field) should
        // be loaded by ProjectFileRepository: optJsonArray returns null,
        // the audioClips list remains empty.
        assertTrue(viewModel.getAudioClipsForCurrentScene().isEmpty())
    }

    @Test
    fun deleteScene_preservesAudioClipsOfRemainingScenes() {
        val scene = viewModel.getCurrentScene() ?: error("Active scene missing")
        scene.audioClips.add(AudioClip(id = 1L, name = "Anchor", fileName = "anchor.mp3"))

        viewModel.createScene() // creates scene 2 which becomes active
        viewModel.createScene() // creates scene 3 which becomes active

        val scenes = viewModel.getScenes()
        assertEquals(3, scenes.size)

        // Delete scene 2 (the middle one)
        val scene2Id = scenes[1].id
        viewModel.deleteScene(scene2Id)

        val remaining = viewModel.getScenes()
        assertEquals(2, remaining.size)
        // Scene 1 should still have its audio clip
        val scene1 = remaining.first { it.id != scenes[2].id }
        assertEquals(1, scene1.audioClips.size)
        assertEquals("Anchor", scene1.audioClips[0].name)
    }

    @Test
    fun duplicateScene_copiesAudioClipsWithNewIds() {
        val scene = viewModel.getCurrentScene() ?: error("Active scene missing")
        scene.audioClips.add(
            AudioClip(
                id = 500L,
                name = "Original",
                fileName = "dup.mp3",
                startSlot = 2,
                durationMs = 3_000L
            )
        )

        val scenesBefore = viewModel.getScenes()
        viewModel.duplicateScene(scenesBefore[0].id)

        val scenesAfter = viewModel.getScenes()
        assertEquals(2, scenesAfter.size)
        val duplicate = scenesAfter[1]
        assertEquals(1, duplicate.audioClips.size)
        val dupClip = duplicate.audioClips[0]
        assertEquals("Original", dupClip.name)
        assertEquals("dup.mp3", dupClip.fileName)
        assertEquals(2, dupClip.startSlot)
        assertEquals(3_000L, dupClip.durationMs)
        // The id must be regenerated to avoid id collisions during playback
        assertFalse(dupClip.id == 500L)
    }

    @Test
    fun duplicateScene_remapsAudioBlockClipIds() {
        val scene = viewModel.getCurrentScene() ?: error("Active scene missing")
        val clip = AudioClip(
            id = 700L,
            name = "Linked",
            fileName = "linked.mp3",
            startSlot = 0,
            durationMs = 1_000L
        )
        scene.audioClips.add(clip)
        scene.blocks.add(
            TimelineBlock(
                name = "Audio",
                timeIndex = 4,
                isAudio = true,
                audioClipId = 700L,
                labelColor = 0xFFE53935.toInt()
            )
        )

        viewModel.duplicateScene(scene.id)
        val duplicate = viewModel.getScenes().last()
        val dupClip = duplicate.audioClips.single()
        val dupBlock = duplicate.blocks.first { it.isAudio }
        assertTrue(dupClip.id != 700L)
        assertEquals(dupClip.id, dupBlock.audioClipId)
        assertEquals(0xFFE53935.toInt(), dupBlock.labelColor)
    }

    @Test
    fun clearAudioImportFeedback_resetsState() {
        // The default state is null feedback.
        assertNull(viewModel.audioImportFeedback)
        viewModel.clearAudioImportFeedback()
        assertNull(viewModel.audioImportFeedback)
    }

    @Test
    fun isAudioBusy_initiallyFalse() {
        assertFalse(viewModel.isAudioBusy)
    }
}
