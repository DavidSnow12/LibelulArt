package com.animation.libelulart.data.brush

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

class BrushTextureStorage(context: Context) {

    private val appContext = context.applicationContext

    fun importTexture(sourceUri: Uri): String {
        val decoded = decodeScaledBitmap(sourceUri)
            ?: throw IllegalStateException("No se pudo decodificar la textura seleccionada")
        val normalized = normalizeToMask(decoded)
        if (normalized !== decoded && !decoded.isRecycled) {
            decoded.recycle()
        }

        val outputFile = File(textureDirectory(), "brush-texture-${UUID.randomUUID()}.png")
        outputFile.parentFile?.mkdirs()
        outputFile.outputStream().use { output ->
            normalized.compress(Bitmap.CompressFormat.PNG, 100, output)
            output.flush()
        }
        if (!normalized.isRecycled) {
            normalized.recycle()
        }
        return outputFile.absolutePath
    }

    fun textureDirectory(): File = File(appContext.filesDir, TEXTURE_DIRECTORY_NAME)

    fun listImportedTextures(): List<File> {
        return textureDirectory()
            .listFiles()
            ?.filter { file -> file.isFile && file.extension.equals("png", ignoreCase = true) }
            ?.sortedBy { file -> file.name.lowercase() }
            .orEmpty()
    }

    fun clearImportedTextures() {
        textureDirectory()
            .listFiles()
            ?.filter { file -> file.isFile }
            ?.forEach { it.delete() }
    }

    private fun decodeScaledBitmap(sourceUri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        openInputStream(sourceUri).use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_TEXTURE_SIZE_PX)
        }
        val decoded = openInputStream(sourceUri).use { input ->
            BitmapFactory.decodeStream(input, null, decodeOptions)
        } ?: return null

        val maxDimension = max(decoded.width, decoded.height)
        if (maxDimension <= MAX_TEXTURE_SIZE_PX) {
            return if (decoded.config == Bitmap.Config.ARGB_8888) decoded else decoded.copy(Bitmap.Config.ARGB_8888, false)
        }

        val scale = MAX_TEXTURE_SIZE_PX / maxDimension.toFloat()
        val targetWidth = (decoded.width * scale).roundToInt().coerceAtLeast(1)
        val targetHeight = (decoded.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true)
        if (scaled !== decoded && !decoded.isRecycled) {
            decoded.recycle()
        }
        return if (scaled.config == Bitmap.Config.ARGB_8888) scaled else scaled.copy(Bitmap.Config.ARGB_8888, false)
    }

    private fun normalizeToMask(source: Bitmap): Bitmap {
        val width = source.width.coerceAtLeast(1)
        val height = source.height.coerceAtLeast(1)
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val hasMeaningfulAlpha = pixels.any { Color.alpha(it) < 255 }

        for (index in pixels.indices) {
            val pixel = pixels[index]
            val alpha = if (hasMeaningfulAlpha) {
                Color.alpha(pixel)
            } else {
                val luminance = (Color.red(pixel) * 0.299f) +
                    (Color.green(pixel) * 0.587f) +
                    (Color.blue(pixel) * 0.114f)
                luminance.roundToInt().coerceIn(0, 255)
            }
            pixels[index] = Color.argb(alpha, 255, 255, 255)
        }

        output.setPixels(pixels, 0, width, 0, 0, width, height)
        return output
    }

    private fun openInputStream(uri: Uri): InputStream {
        if (uri.scheme == "file") {
            val path = requireNotNull(uri.path) { "Ruta de textura invalida" }
            return FileInputStream(File(path))
        }
        return appContext.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("No se pudo abrir la textura seleccionada")
    }

    private fun computeInSampleSize(width: Int, height: Int, maxSize: Int): Int {
        var sampleSize = 1
        var currentWidth = width
        var currentHeight = height
        while (currentWidth > maxSize || currentHeight > maxSize) {
            sampleSize *= 2
            currentWidth /= 2
            currentHeight /= 2
        }
        return sampleSize.coerceAtLeast(1)
    }

    companion object {
        internal const val TEXTURE_DIRECTORY_NAME = "brush_textures"
        internal const val MAX_TEXTURE_SIZE_PX = 512
    }
}
