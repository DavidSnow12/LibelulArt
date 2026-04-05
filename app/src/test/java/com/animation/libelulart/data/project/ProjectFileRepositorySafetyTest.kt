package com.animation.libelulart.data.project

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.test.TestProjectFactory
import java.io.File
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
class ProjectFileRepositorySafetyTest {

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
    fun saveProject_writesAtomicallyWithoutLeavingTempFile() {
        val projectId = repository.generateProjectId()
        createdProjectIds += projectId

        assertTrue(repository.saveProject(projectId, TestProjectFactory.project(name = "Atomic QA")))

        val projectDir = File(context.filesDir, "projects/$projectId")
        assertTrue(File(projectDir, "project.json").exists())
        assertFalse(File(projectDir, "project.json.tmp").exists())
    }

    @Test
    fun loadProjectResult_marksInvalidJsonAsCorrupt() {
        val projectId = repository.generateProjectId()
        createdProjectIds += projectId
        val projectDir = File(context.filesDir, "projects/$projectId").apply { mkdirs() }
        File(projectDir, "project.json").writeText("{ invalid")

        val result = repository.loadProjectResult(projectId)

        assertTrue(result is ProjectFileRepository.ProjectLoadResult.Corrupt)
    }

    @Test
    fun deleteProject_clearsLastOpenedProjectAndRemovesDirectory() {
        val projectId = repository.generateProjectId()
        createdProjectIds += projectId
        assertTrue(repository.saveProject(projectId, TestProjectFactory.project(name = "Delete QA")))
        repository.setLastOpenedProjectId(projectId)

        val deleted = repository.deleteProject(projectId)

        assertTrue(deleted)
        assertEquals(null, repository.getLastOpenedProjectId())
        assertFalse(File(context.filesDir, "projects/$projectId").exists())
        createdProjectIds.remove(projectId)
    }
}
