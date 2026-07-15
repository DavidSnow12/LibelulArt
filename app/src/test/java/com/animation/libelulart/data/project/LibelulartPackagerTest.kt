package com.animation.libelulart.data.project

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.viewmodel.AnimationViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibelulartPackagerTest {

    private val application: Application = ApplicationProvider.getApplicationContext()
    private val packager = LibelulartPackager(application)

    @After
    fun tearDown() {
        val cleanup = AnimationViewModel(application)
        cleanup.availableProjects.toList().forEach { cleanup.deleteProjectById(it.id) }
    }

    @Test
    fun exportAndImport_roundTripPreservesProjectNameAndFps() {
        // Create and save a project
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Round Trip QA", fps = 15, projectWidth = 8, projectHeight = 6)
        assertTrue(viewModel.saveProjectNow())
        val originalId = viewModel.currentProjectId

        // Export to bytes
        val baos = ByteArrayOutputStream()
        val exportOk = packager.exportProject(originalId, baos)
        assertTrue(exportOk)
        assertTrue(baos.size() > 0)

        // Import from bytes
        val bais = ByteArrayInputStream(baos.toByteArray())
        val result = packager.importProject(bais)
        assertTrue(result is PackageImportResult.Success)
        val success = result as PackageImportResult.Success

        // Verify: different ID, same name
        assertNotEquals(originalId, success.projectId)
        assertEquals("Round Trip QA", success.projectName)

        // Verify: the imported project can be loaded
        val reader = AnimationViewModel(application)
        assertTrue(reader.loadProject(success.projectId))
        assertEquals("Round Trip QA", reader.project.name)
        assertEquals(15, reader.project.fps)
    }

    @Test
    fun exportedZip_containsManifestWithFormatVersion() {
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Manifest QA", fps = 10, projectWidth = 4, projectHeight = 4)
        assertTrue(viewModel.saveProjectNow())

        val baos = ByteArrayOutputStream()
        assertTrue(packager.exportProject(viewModel.currentProjectId, baos))

        // Read ZIP and check for manifest.json
        val zis = ZipInputStream(ByteArrayInputStream(baos.toByteArray()))
        val entries = mutableListOf<String>()
        var entry = zis.nextEntry
        var manifestContent = ""
        while (entry != null) {
            entries.add(entry.name)
            if (entry.name == "manifest.json") {
                manifestContent = zis.bufferedReader().readText()
            }
            zis.closeEntry()
            entry = zis.nextEntry
        }
        zis.close()

        assertTrue("manifest.json should be in ZIP", entries.contains("manifest.json"))
        assertTrue("manifest should contain formatVersion", manifestContent.contains("formatVersion"))
        assertTrue("manifest should contain project name", manifestContent.contains("Manifest QA"))
    }

    @Test
    fun importInvalidZip_returnsError() {
        val invalidBytes = "not a zip file".toByteArray()
        val result = packager.importProject(ByteArrayInputStream(invalidBytes))
        assertTrue(result is PackageImportResult.Error)
    }

    @Test
    fun importZipWithoutProjectJson_returnsError() {
        // Create a valid ZIP but without project.json
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val entry = ZipEntry("random_file.txt")
            zos.putNextEntry(entry)
            zos.write("hello".toByteArray())
            zos.closeEntry()
        }

        val result = packager.importProject(ByteArrayInputStream(baos.toByteArray()))
        assertTrue(result is PackageImportResult.Error)
        assertTrue((result as PackageImportResult.Error).message.contains("project.json"))
    }

    @Test
    fun importWithFutureFormatVersion_returnsError() {
        // Create a ZIP with a manifest having formatVersion = 999
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            // Add project.json
            zos.putNextEntry(ZipEntry("project.json"))
            zos.write("{\"name\":\"Future\",\"fps\":8}".toByteArray())
            zos.closeEntry()
            // Add manifest.json with future version
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write("{\"formatVersion\":999}".toByteArray())
            zos.closeEntry()
        }

        val result = packager.importProject(ByteArrayInputStream(baos.toByteArray()))
        assertTrue(result is PackageImportResult.Error)
        assertTrue((result as PackageImportResult.Error).message.contains("versión más reciente"))
    }

    @Test
    fun importWithCollidingIds_generatesNewId() {
        // Create first project
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Original", fps = 8, projectWidth = 4, projectHeight = 4)
        assertTrue(viewModel.saveProjectNow())
        val originalId = viewModel.currentProjectId

        // Export
        val baos = ByteArrayOutputStream()
        assertTrue(packager.exportProject(originalId, baos))

        // Import twice — should get unique IDs
        val result1 = packager.importProject(ByteArrayInputStream(baos.toByteArray()))
        val result2 = packager.importProject(ByteArrayInputStream(baos.toByteArray()))

        assertTrue(result1 is PackageImportResult.Success)
        assertTrue(result2 is PackageImportResult.Success)
        val id1 = (result1 as PackageImportResult.Success).projectId
        val id2 = (result2 as PackageImportResult.Success).projectId
        assertNotEquals(originalId, id1)
        assertNotEquals(originalId, id2)
        assertNotEquals(id1, id2)
    }

    @Test
    fun exportNonExistentProject_returnsFalse() {
        val baos = ByteArrayOutputStream()
        val result = packager.exportProject("nonexistent_project_id", baos)
        assertFalse(result)
    }
}
