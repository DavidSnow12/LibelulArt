package com.animation.libelulart.data.project

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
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
class ProjectPackagerTest {

    private lateinit var context: Context
    private lateinit var testDir: File
    private lateinit var targetDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testDir = File(context.cacheDir, "test_project_source")
        testDir.mkdirs()
        targetDir = File(context.cacheDir, "test_project_target")
        targetDir.mkdirs()
    }

    @After
    fun tearDown() {
        testDir.deleteRecursively()
        targetDir.deleteRecursively()
    }

    @Test
    fun zipAndUnzip_roundTripPreservesDirectoryStructureAndContents() {
        val file1 = File(testDir, "project.json")
        file1.writeText("{\"id\": 12345, \"name\": \"Test\"}")

        val subDir = File(testDir, "frames")
        subDir.mkdirs()
        val file2 = File(subDir, "frame_0.png")
        file2.writeText("mock_png_data")

        // Zip to OutputStream
        val baos = ByteArrayOutputStream()
        ProjectPackager.zipProjectDir(testDir, baos)

        // Unzip to targetDir
        val bais = ByteArrayInputStream(baos.toByteArray())
        ProjectPackager.unzipProject(bais, targetDir)

        // Verify targetDir files
        val targetFile1 = File(targetDir, "project.json")
        assertTrue(targetFile1.exists())
        assertEquals("{\"id\": 12345, \"name\": \"Test\"}", targetFile1.readText())

        val targetSubDir = File(targetDir, "frames")
        assertTrue(targetSubDir.exists())
        assertTrue(targetSubDir.isDirectory)

        val targetFile2 = File(targetSubDir, "frame_0.png")
        assertTrue(targetFile2.exists())
        assertEquals("mock_png_data", targetFile2.readText())
    }

    @Test
    fun unzipProject_withMaliciousRelativePaths_throwsSecurityExceptionAndBlocksWrite() {
        val baos = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(baos).use { zos ->
            val entry = java.util.zip.ZipEntry("../attacker.txt")
            zos.putNextEntry(entry)
            zos.write("malicious payload".toByteArray())
            zos.closeEntry()
        }

        val bais = ByteArrayInputStream(baos.toByteArray())
        assertThrows(SecurityException::class.java) {
            ProjectPackager.unzipProject(bais, targetDir)
        }

        val externalFile = File(targetDir.parentFile, "attacker.txt")
        assertFalse(externalFile.exists())
    }
}
