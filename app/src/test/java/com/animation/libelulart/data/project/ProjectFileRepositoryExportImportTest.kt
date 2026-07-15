package com.animation.libelulart.data.project

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.Scene
import com.animation.libelulart.test.TestProjectFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProjectFileRepositoryExportImportTest {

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
        createdProjectIds.forEach { id ->
            repository.deleteProject(id)
        }
    }

    @Test
    fun exportAndImport_roundTripPreservesMetadataAndImages() {
        // 1. Create a project
        val project = TestProjectFactory.project(
            name = "Export Project",
            canvasColor = Color.GREEN
        )
        project.scenes.clear()
        project.scenes.add(Scene(name = "Original Scene"))
        
        val projectId = repository.generateProjectId()
        createdProjectIds.add(projectId)

        // Save project to disk
        assertTrue(repository.saveProject(projectId, project))

        // Create some frames / raster data by manually saving a bitmap in the frames directory
        val projectDir = File(context.filesDir, "projects/$projectId")
        val framesDir = File(projectDir, "frames")
        framesDir.mkdirs()
        val mockFrameFile = File(framesDir, "mock_layer_0.png")
        
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        mockFrameFile.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()

        // 2. Export the project to a byte array stream
        val outStream = ByteArrayOutputStream()
        assertTrue(repository.exportProject(projectId, outStream))

        // 3. Import the project from the byte array stream
        val inStream = ByteArrayInputStream(outStream.toByteArray())
        val importedSummary = repository.importProject(inStream)

        assertNotNull(importedSummary)
        val importedId = importedSummary!!.id
        createdProjectIds.add(importedId)

        // Verify collision name adjustment (since "Export Project" already exists, it should be appended with " (Importado 1)")
        assertEquals("Export Project (Importado 1)", importedSummary.name)

        // 4. Load the imported project and verify structural integrity
        val importedProject = repository.loadProject(importedId)
        assertNotNull(importedProject)
        assertEquals("Export Project (Importado 1)", importedProject!!.name)
        assertEquals(Color.GREEN, importedProject.canvasColor)
        assertEquals(project.fps, importedProject.fps)
        assertEquals(project.canvasWidth, importedProject.canvasWidth)
        assertEquals(project.canvasHeight, importedProject.canvasHeight)
        
        // Verify scenes
        assertEquals(1, importedProject.scenes.size)
        assertEquals("Original Scene", importedProject.scenes.first().name)

        // Verify the PNG file was unzipped and exists under the imported directory
        val importedProjectDir = File(context.filesDir, "projects/$importedId")
        val importedMockFrameFile = File(importedProjectDir, "frames/mock_layer_0.png")
        assertTrue(importedMockFrameFile.exists())
    }
}
