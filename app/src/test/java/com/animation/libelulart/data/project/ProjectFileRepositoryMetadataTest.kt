package com.animation.libelulart.data.project

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.test.TestProjectFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProjectFileRepositoryMetadataTest {

    private lateinit var context: Context
    private lateinit var repository: ProjectFileRepository
    private val createdProjectIds = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = ProjectFileRepository(context)
    }

    @After
    fun tearDown() {
        createdProjectIds.forEach(repository::deleteProject)
    }

    @Test
    fun metadataOperations_updateSummaryAndDeleteProject() {
        val projectId = repository.generateProjectId()
        createdProjectIds += projectId
        val project = TestProjectFactory.project(name = "Original", fps = 8, canvasColor = 0xFFFFFFFF.toInt())

        assertTrue(repository.saveProject(projectId, project))
        assertTrue(repository.renameProject(projectId, "Renamed"))
        assertTrue(repository.updateProjectFps(projectId, 15))
        assertTrue(repository.updateProjectMetadata(projectId, "Final", 24, 0xFF334455.toInt()))

        val summary = repository.listProjects().first { it.id == projectId }
        assertEquals("Final", summary.name)
        assertEquals(24, summary.fps)
        assertEquals(0xFF334455.toInt(), summary.canvasColor)

        assertTrue(repository.deleteProject(projectId))
        assertFalse(repository.listProjects().any { it.id == projectId })
    }
}
