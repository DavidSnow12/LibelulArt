package com.animation.libelulart.data.project

import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.CameraKeyframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CameraKeyframePersistenceTest {

    private lateinit var repo: ProjectFileRepository

    @Before
    fun setUp() {
        repo = ProjectFileRepository(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun roundTrip_preservesCameraKeyframes() {
        val project = AnimationProject(name = "CamRoundTrip")
        project.scenes.first().cameraKeyframes.addAll(
            listOf(
                CameraKeyframe(timeSlot = 0, panX = 0f, panY = 0f, zoom = 1f, rotationDeg = 0f),
                CameraKeyframe(timeSlot = 8, panX = 40f, panY = -20f, zoom = 1.8f, rotationDeg = 12f)
            )
        )
        val id = repo.generateProjectId()
        assertTrue(repo.saveProject(id, project))
        val loaded = repo.loadProject(id)
        assertNotNull(loaded)
        val keys = loaded!!.scenes.first().cameraKeyframes
        assertEquals(2, keys.size)
        assertEquals(0, keys[0].timeSlot)
        assertEquals(8, keys[1].timeSlot)
        assertEquals(40f, keys[1].panX, 0.01f)
        assertEquals(-20f, keys[1].panY, 0.01f)
        assertEquals(1.8f, keys[1].zoom, 0.01f)
        assertEquals(12f, keys[1].rotationDeg, 0.01f)
    }

    @Test
    fun legacyProject_emptyCameraKeyframes() {
        val project = AnimationProject(name = "NoCam")
        val id = repo.generateProjectId()
        assertTrue(repo.saveProject(id, project))
        val loaded = repo.loadProject(id)
        assertNotNull(loaded)
        assertTrue(loaded!!.scenes.first().cameraKeyframes.isEmpty())
    }
}
