package com.animation.libelulart.data.project

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Result of importing a `.libelulart` package.
 */
sealed class PackageImportResult {
    data class Success(val projectId: String, val projectName: String) : PackageImportResult()
    data class Error(val message: String) : PackageImportResult()
}

/**
 * Handles export/import of `.libelulart` project packages.
 *
 * Format: A standard ZIP file with extension `.libelulart` containing:
 * ```
 * manifest.json          ← format version, name, dimensions, metadata
 * project.json           ← full AnimationProject serialization
 * frames/                ← tile PNGs for all scenes/blocks/layers
 * ```
 *
 * The packager leverages [ProjectPackager] for low-level ZIP operations
 * and [ProjectFileRepository] for project persistence.
 */
class LibelulartPackager(private val context: Context) {

    private val projectRepository = ProjectFileRepository(context)

    /**
     * Exports a saved project to a `.libelulart` ZIP package.
     *
     * @param projectId The ID of the project to export (must already be saved).
     * @param outputStream Destination stream for the ZIP archive.
     * @return `true` if the export succeeded, `false` otherwise.
     */
    fun exportProject(projectId: String, outputStream: OutputStream): Boolean {
        return runCatching {
            val projectDir = projectDirFor(projectId)
            if (!projectDir.exists() || !File(projectDir, PROJECT_JSON).exists()) {
                return false
            }

            // Build and write manifest alongside project files
            val manifest = buildManifest(projectId, projectDir)
            val manifestFile = File(projectDir, MANIFEST_JSON)
            val hadManifest = manifestFile.exists()
            try {
                manifestFile.writeText(manifest.toString(2))
                ProjectPackager.zipProjectDir(projectDir, outputStream)
                true
            } finally {
                // Clean up transient manifest if it wasn't there before
                if (!hadManifest) manifestFile.delete()
            }
        }.getOrDefault(false)
    }

    /**
     * Imports a `.libelulart` ZIP package as a new project.
     *
     * - Validates the manifest format version.
     * - Generates a new unique project ID to avoid collisions.
     * - Registers the imported project so it appears in the project list.
     *
     * @param inputStream Source stream for the ZIP archive.
     * @return [PackageImportResult.Success] with the new project ID and name, or
     *         [PackageImportResult.Error] with a descriptive message.
     */
    fun importProject(inputStream: InputStream): PackageImportResult {
        val tempDir = File(context.cacheDir, "libelulart_import_${System.currentTimeMillis()}")
        return try {
            // Step 1: Unzip into temp directory
            ProjectPackager.unzipProject(inputStream, tempDir)

            // Step 2: Validate contents
            val projectJsonFile = File(tempDir, PROJECT_JSON)
            if (!projectJsonFile.exists()) {
                return PackageImportResult.Error("El archivo no contiene un proyecto válido (falta project.json).")
            }

            // Step 3: Validate manifest. BUG-18.14: a package without a
            // manifest is rejected unconditionally — previously it was
            // accepted because the format-version check only ran when the
            // manifest existed, allowing malformed archives to bypass
            // validation.
            val manifestFile = File(tempDir, MANIFEST_JSON)
            if (!manifestFile.exists()) {
                return PackageImportResult.Error(
                    "El archivo no contiene un manifiesto válido (falta manifest.json). " +
                    "Solo se pueden importar proyectos exportados por LibelulArt (*.libelulart)."
                )
            }
            val manifest = JSONObject(manifestFile.readText())
            val formatVersion = manifest.optInt("formatVersion", 1)
            if (formatVersion > CURRENT_FORMAT_VERSION) {
                return PackageImportResult.Error(
                    "Este proyecto fue creado con una versión más reciente de LibelulArt " +
                    "(formato v$formatVersion). Actualiza la app para abrirlo."
                )
            }

            // Step 4: Read project name from project.json
            val projectObj = JSONObject(projectJsonFile.readText())
            val projectName = projectObj.optString("name", "Proyecto importado")

            // Step 5: Generate new project ID to avoid collisions
            val newProjectId = projectRepository.generateProjectId()
            val targetDir = projectDirFor(newProjectId)

            // Step 6: Move temp contents to the new project directory
            if (targetDir.exists()) targetDir.deleteRecursively()
            targetDir.parentFile?.mkdirs()
            val moved = tempDir.renameTo(targetDir)
            if (!moved) {
                // Fallback: copy if rename fails (cross-filesystem)
                tempDir.copyRecursively(targetDir, overwrite = true)
                tempDir.deleteRecursively()
            }

            // Step 7: Remove manifest from the project dir (transient metadata)
            File(targetDir, MANIFEST_JSON).delete()

            PackageImportResult.Success(projectId = newProjectId, projectName = projectName)
        } catch (e: SecurityException) {
            PackageImportResult.Error("El archivo contiene rutas inseguras y fue rechazado.")
        } catch (e: Exception) {
            PackageImportResult.Error("Error al importar el proyecto: ${e.message}")
        } finally {
            if (tempDir.exists()) tempDir.deleteRecursively()
        }
    }

    // ── Internal ─────────────────────────────────────────────────────────

    private fun buildManifest(projectId: String, projectDir: File): JSONObject {
        val projectJson = File(projectDir, PROJECT_JSON)
        val projectObj = if (projectJson.exists()) JSONObject(projectJson.readText()) else JSONObject()
        return JSONObject().apply {
            put("formatVersion", CURRENT_FORMAT_VERSION)
            put("appVersion", APP_VERSION)
            put("name", projectObj.optString("name", projectId))
            put("canvasWidth", projectObj.optInt("canvasWidth", 1920))
            put("canvasHeight", projectObj.optInt("canvasHeight", 1080))
            put("fps", projectObj.optInt("fps", 8))
            put("sceneCount", projectObj.optJSONArray("scenes")?.length() ?: 1)
            put("createdAt", System.currentTimeMillis())
        }
    }

    private fun projectDirFor(projectId: String): File {
        return File(context.filesDir, "projects/$projectId")
    }

    private companion object {
        const val MANIFEST_JSON = "manifest.json"
        const val PROJECT_JSON = "project.json"
        const val CURRENT_FORMAT_VERSION = 2
        const val APP_VERSION = "1.0"
    }
}
