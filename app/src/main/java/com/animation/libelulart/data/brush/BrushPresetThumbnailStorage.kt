package com.animation.libelulart.data.brush

import android.content.Context
import com.animation.libelulart.model.BrushPreset
import java.io.File

class BrushPresetThumbnailStorage(context: Context) {

    private val appContext = context.applicationContext
    private val renderer = BrushPreviewRenderer(appContext)

    fun refreshThumbnails(presets: List<BrushPreset>): Map<String, String> {
        val directory = thumbnailDirectory().apply { mkdirs() }
        val resolved = LinkedHashMap<String, String>(presets.size)
        val validNames = HashSet<String>(presets.size)

        presets.forEach { preset ->
            val fileName = buildFileName(preset)
            validNames += fileName
            val file = File(directory, fileName)
            if (!file.exists() || file.length() <= 0L) {
                renderThumbnail(preset, file)
            }
            resolved[preset.id] = file.absolutePath
            directory.listFiles { existing ->
                existing.isFile && existing.name.startsWith(filePrefixFor(preset.id)) && existing.name != fileName
            }?.forEach { stale -> stale.delete() }
        }

        directory.listFiles()?.forEach { file ->
            if (file.isFile && file.name !in validNames) {
                file.delete()
            }
        }

        return resolved
    }

    fun deleteThumbnail(presetId: String) {
        val prefix = filePrefixFor(presetId)
        thumbnailDirectory().listFiles { candidate ->
            candidate.isFile && candidate.name.startsWith(prefix)
        }?.forEach { stale -> stale.delete() }
    }

    fun clearAll() {
        thumbnailDirectory().listFiles()?.forEach { file ->
            if (file.isFile) {
                file.delete()
            }
        }
    }

    fun thumbnailDirectory(): File = File(appContext.filesDir, THUMBNAIL_DIRECTORY_NAME)

    private fun renderThumbnail(preset: BrushPreset, outputFile: File) {
        val bitmap = renderer.renderPresetBitmap(
            preset = preset,
            previewKind = BrushPreviewKind.LIBRARY_PRESET,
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

    private fun buildFileName(preset: BrushPreset): String {
        val signature = renderer.signatureFor(BrushPreviewSpec.fromPreset(preset, BrushPreviewKind.LIBRARY_PRESET))
        return "${filePrefixFor(preset.id)}$signature.png"
    }

    private fun filePrefixFor(presetId: String): String {
        val safeId = presetId.filter { it.isLetterOrDigit() }.take(24).ifBlank { "preset" }
        return "brush-thumb-$safeId-"
    }

    companion object {
        const val THUMBNAIL_DIRECTORY_NAME = "brush_preset_thumbnails"
        private const val THUMBNAIL_WIDTH_PX = 360
        private const val THUMBNAIL_HEIGHT_PX = 176
    }
}
