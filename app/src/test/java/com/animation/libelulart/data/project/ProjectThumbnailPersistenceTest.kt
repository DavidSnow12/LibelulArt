package com.animation.libelulart.data.project

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import com.animation.libelulart.test.TestProjectFactory
import com.animation.libelulart.test.assertBitmapHasVisiblePixels
import com.animation.libelulart.ui.preview.PreviewBitmapCache
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProjectThumbnailPersistenceTest {

    private lateinit var context: Context
    private lateinit var repository: ProjectFileRepository
    private val createdProjectIds = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = ProjectFileRepository(context)
        PreviewBitmapCache.clear()
    }

    @After
    fun tearDown() {
        PreviewBitmapCache.clear()
        createdProjectIds.forEach(repository::deleteProject)
    }

    @Test
    fun loadProjectThumbnail_returnsBitmapWithoutBreakingSummaryMetadata() {
        val project = TestProjectFactory.project(
            name = "Thumb Project",
            canvasColor = Color.WHITE
        )
        project.scenes.first().blocks.first().frame.layers.clear()
        project.scenes.first().blocks.first().frame.layers += TestProjectFactory.solidStageLayer(
            project = project,
            color = Color.MAGENTA
        )
        val projectId = repository.generateProjectId()
        createdProjectIds += projectId

        assertTrue(repository.saveProject(projectId, project))
        val summaryBefore = repository.listProjects().first { it.id == projectId }

        val thumbnail = repository.loadProjectThumbnail(projectId, summaryBefore.updatedAt)

        assertNotNull(thumbnail)
        assertBitmapHasVisiblePixels(thumbnail!!.asAndroidBitmap())

        val summaryAfter = repository.listProjects().first { it.id == projectId }
        assertEquals(summaryBefore.name, summaryAfter.name)
        assertEquals(summaryBefore.activeSceneName, summaryAfter.activeSceneName)
    }
}
