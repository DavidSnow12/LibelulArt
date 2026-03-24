package com.animation.libelulart.data.project

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProjectFileRepositoryLegacyMigrationTest {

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
    fun loadProject_migratesLegacyLayerTimelineIntoScenesAndBlocks() {
        val projectId = repository.generateProjectId()
        createdProjectIds += projectId
        val projectDir = File(context.filesDir, "projects/$projectId").apply { mkdirs() }
        val jsonText = checkNotNull(javaClass.classLoader?.getResource("fixtures/project_legacy_layers.json")) {
            "Missing legacy fixture"
        }.readText()
        File(projectDir, "project.json").writeText(jsonText)

        val project = repository.loadProject(projectId)

        assertNotNull(project)
        project!!
        assertEquals("Legacy Project", project.name)
        assertEquals(10, project.fps)
        assertEquals(1, project.scenes.size)
        assertEquals(project.scenes.first().id, project.activeSceneId)
        assertEquals("Legacy Scene", project.scenes.first().name)
        assertEquals(2, project.scenes.first().blocks.size)
        assertEquals(0, project.scenes.first().blocks[0].timeIndex)
        assertEquals(1, project.scenes.first().blocks[1].timeIndex)
        assertEquals(2, project.scenes.first().blocks[0].frame.layers.size)
        assertEquals("Ink", project.scenes.first().blocks[0].frame.layers[0].name)
        assertFalse(project.scenes.first().blocks[0].frame.layers[1].isVisible)
        assertTrue(project.scenes.first().blocks[0].frame.layers[1].isLocked)
        assertEquals(2f, project.scenes.first().blocks[1].frame.durationMultiplier)
        assertEquals(-16777216, project.canvasColor)
    }
}
