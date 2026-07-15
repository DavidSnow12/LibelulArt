package com.animation.libelulart.viewmodel

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Tests that projects saved before audio support was added (and thus do
 * NOT include an `audioClips` JSON field) still load cleanly with the
 * audioClips list defaulting to empty rather than crashing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioPersistenceLegacyTest {

    private lateinit var application: Application

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun legacyProjectJsonWithoutAudioClips_loadsWithEmptyAudioList() {
        val repository = com.animation.libelulart.data.project.ProjectFileRepository(application)

        // Synthesize a minimal legacy project.json: it has all the
        // required scene fields but NO "audioClips" array (mirroring
        // anything saved before Fase 8 shipped).
        val legacyJson = JSONObject().apply {
            put("id", 1234L)
            put("name", "Legacy")
            put("fps", 12)
            put("canvasColor", -1)
            put("canvasWidth", 1920)
            put("canvasHeight", 1080)
            put("workspaceWidth", 5760)
            put("workspaceHeight", 3240)
            put("stageLeft", 1920)
            put("stageTop", 1080)
            put("activeSceneId", JSONObject.NULL)
            put("scenes", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", 9999L)
                    put("name", "Only Scene")
                    put("blocks", JSONArray().apply {
                        put(JSONObject().apply {
                            put("id", 1111L)
                            put("name", "Frame 1")
                            put("timeIndex", 0)
                            put("laneIndex", 0)
                            put("zOrder", 0)
                            put("frame", JSONObject().apply {
                                put("id", 2222L)
                                put("activeLayerId", JSONObject.NULL)
                                put("durationMs", 125)
                                put("durationMultiplier", 1f)
                                put("layers", JSONArray())
                            })
                        })
                    })
                    put("markers", JSONArray())
                    // NOTE: no "audioClips" key — this is the legacy form
                })
            })
        }

        // Write the legacy project directly to the projects directory
        val projectsRoot = File(application.filesDir, "projects")
        projectsRoot.mkdirs()
        val projectId = "legacy_no_audio_${System.currentTimeMillis()}"
        val projectDir = File(projectsRoot, projectId)
        projectDir.mkdirs()
        File(projectDir, "project.json").writeText(legacyJson.toString(2))

        // Load it via the repository
        val loaded = repository.loadProject(projectId)
        assertTrue("Legacy project should load", loaded != null)
        assertEquals("Legacy", loaded!!.name)
        assertEquals(1, loaded.scenes.size)
        val scene = loaded.scenes[0]
        // Critical assertion: audioClips must be empty (not crash, not null)
        assertTrue("audioClips should default to empty for legacy projects", scene.audioClips.isEmpty())
        // And the existing markers/blocks should remain intact
        assertEquals(0, scene.markers.size)
        assertEquals(1, scene.blocks.size)
        assertEquals("Frame 1", scene.blocks[0].name)

        // Clean up
        projectDir.deleteRecursively()
    }

    @Test
    fun projectWithAudioClips_roundTripsThroughRepository() {
        val repository = com.animation.libelulart.data.project.ProjectFileRepository(application)

        val project = com.animation.libelulart.model.AnimationProject(
            name = "Roundtrip",
            fps = 24
        )
        val clip = com.animation.libelulart.model.AudioClip(
            id = 333L,
            name = "Round",
            fileName = "round.mp3",
            startSlot = 6,
            startOffsetMs = 100L,
            volume = 0.55f,
            muted = false,
            loop = true,
            durationMs = 8800L
        )
        project.scenes[0].audioClips.add(clip)

        val projectId = "roundtrip_${System.currentTimeMillis()}"
        val saved = repository.saveProject(projectId, project)
        assertTrue(saved)

        val loaded = repository.loadProject(projectId)
        assertTrue(loaded != null)
        assertEquals("Roundtrip", loaded!!.name)
        val loadedClips = loaded.scenes[0].audioClips
        assertEquals(1, loadedClips.size)
        val loadedClip = loadedClips[0]
        assertEquals(333L, loadedClip.id)
        assertEquals("Round", loadedClip.name)
        assertEquals("round.mp3", loadedClip.fileName)
        assertEquals(6, loadedClip.startSlot)
        assertEquals(100L, loadedClip.startOffsetMs)
        assertEquals(0.55f, loadedClip.volume, 0.001f)
        assertTrue(loadedClip.loop)
        assertEquals(8800L, loadedClip.durationMs)

        // Clean up
        File(File(application.filesDir, "projects"), projectId).deleteRecursively()
    }
}
