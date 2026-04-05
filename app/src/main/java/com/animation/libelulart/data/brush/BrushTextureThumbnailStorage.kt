package com.animation.libelulart.data.brush

import android.content.Context
import com.animation.libelulart.model.BrushTextureEntry
import java.io.File

class BrushTextureThumbnailStorage(context: Context) {

    private val appContext = context.applicationContext
    private val renderer = BrushPreviewRenderer(appContext)

    fun refreshThumbnails(entries: List<BrushTextureEntry>): Map<String, String> {
        val directory = thumbnailDirectory().apply { mkdirs() }
        val resolved = LinkedHashMap<String, String>(entries.size)
        val validNames = HashSet<String>(entries.size)

        entries.forEach { entry ->
            val fileName = buildFileName(entry)
            validNames += fileName
            val file = File(directory, fileName)
            if (!file.exists() || file.length() <= 0L) {
                renderThumbnail(entry, file)
            }
            resolved[entry.id] = file.absolutePath
            directory.listFiles { existing ->
                existing.isFile && existing.name.startsWith(filePrefixFor(entry.id)) && existing.name != fileName
            }?.forEach { stale -> stale.delete() }
        }

        directory.listFiles()?.forEach { file ->
            if (file.isFile && file.name !in validNames) {
                file.delete()
            }
        }

        return resolved
    }

    fun deleteThumbnail(entryId: String) {
        val prefix = filePrefixFor(entryId)
        thumbnailDirectory().listFiles { candidate ->
            candidate.isFile && candidate.name.startsWith(prefix)
        }?.forEach { it.delete() }
    }

    fun clearAll() {
        thumbnailDirectory().listFiles()?.forEach { file ->
            if (file.isFile) {
                file.delete()
            }
        }
    }

    fun thumbnailDirectory(): File = File(appContext.filesDir, THUMBNAIL_DIRECTORY_NAME)

    private fun renderThumbnail(entry: BrushTextureEntry, outputFile: File) {
        val bitmap = renderer.renderTextureBitmap(
            entry = entry,
            previewKind = BrushPreviewKind.LIBRARY_TEXTURE,
            widthPx = THUMBNAIL_WIDTH_PX,
            heightPx = THUMBNAIL_HEIGHT_PX
        )
        outputFile.parentFile?.mkdirs()
        outputFile.outputStream().use { output ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)
            output.flush()
        }
        bitmap.recycle()
    }

    private fun buildFileName(entry: BrushTextureEntry): String {
        val signature = renderer.signatureFor(BrushPreviewSpec.fromTextureEntry(entry, BrushPreviewKind.LIBRARY_TEXTURE))
        return "${filePrefixFor(entry.id)}$signature.png"
    }

    private fun filePrefixFor(entryId: String): String {
        val safeId = entryId.filter { it.isLetterOrDigit() }.take(24).ifBlank { "texture" }
        return "texture-thumb-$safeId-"
    }

    companion object {
        const val THUMBNAIL_DIRECTORY_NAME = "brush_texture_thumbnails"
        private const val THUMBNAIL_WIDTH_PX = 360
        private const val THUMBNAIL_HEIGHT_PX = 176
    }
}
