package com.animation.libelulart.export

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Publishes a seekable local export file to a SAF / MediaStore destination.
 *
 * MediaMuxer must write to a real file (it seeks back to finish the moov
 * atom). Writing the muxer directly at a `content://` FileDescriptor often
 * "succeeds" in the UI and leaves a 0-byte or unplayable document.
 */
object ExportDocumentPublisher {

    const val MIN_VALID_MEDIA_BYTES = 32L
    private val WRITE_MODES = listOf("w", "rwt", "wt")

    data class PublishResult(
        val uri: String,
        val bytesWritten: Long,
        val usedFallback: Boolean,
        val warnings: List<String> = emptyList()
    )

    fun requireLocalFile(file: File, minBytes: Long = MIN_VALID_MEDIA_BYTES): Long {
        val length = if (file.exists()) file.length() else 0L
        if (length < minBytes) {
            throw IllegalStateException("El archivo exportado está vacío o incompleto")
        }
        return length
    }

    fun durableExportsDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        return File(base, "exports").also { it.mkdirs() }
    }

    fun durableLocalFile(context: Context, displayName: String): File {
        val safeName = displayName
            .substringAfterLast('/')
            .replace(Regex("[\\\\:*?\"<>|]"), "_")
            .ifBlank { "libelulart_export.mp4" }
        return File(durableExportsDir(context), "${System.currentTimeMillis()}_$safeName")
    }

    fun persistLocalCopy(source: File, destination: File): File {
        requireLocalFile(source)
        destination.parentFile?.mkdirs()
        source.copyTo(destination, overwrite = true)
        requireLocalFile(destination)
        return destination
    }

    fun copyFileToUri(context: Context, source: File, dest: Uri): Long {
        val length = requireLocalFile(source)
        val errors = mutableListOf<String>()
        for (mode in WRITE_MODES) {
            val written = runCatching { writeAndVerify(context, source, dest, mode, length) }
            if (written.isSuccess) return written.getOrThrow()
            errors.add("$mode: ${written.exceptionOrNull()?.message}")
        }
        throw IllegalStateException("No se pudo copiar el export (${errors.joinToString("; ")})")
    }

    private fun writeAndVerify(
        context: Context,
        source: File,
        dest: Uri,
        mode: String,
        expectedBytes: Long
    ): Long {
        val resolver = context.contentResolver
        val pfd = resolver.openFileDescriptor(dest, mode)
            ?: throw IllegalStateException("openFileDescriptor($mode) devolvió null")
        pfd.use { descriptor ->
            java.io.FileOutputStream(descriptor.fileDescriptor).use { out ->
                source.inputStream().use { input ->
                    val copied = input.copyTo(out)
                    out.flush()
                    runCatching { descriptor.fileDescriptor.sync() }
                    if (copied < expectedBytes) {
                        throw IllegalStateException("Solo se copiaron $copied de $expectedBytes bytes")
                    }
                }
            }
        }
        val verified = resolver.openInputStream(dest)?.use { input ->
            var total = 0L
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
            }
            total
        } ?: 0L
        if (verified < expectedBytes) {
            throw IllegalStateException("El destino quedó con $verified bytes (esperados $expectedBytes)")
        }
        return verified
    }

    fun publishOrFallbackToMovies(
        context: Context,
        destinationUri: Uri,
        source: File,
        displayName: String,
        mimeType: String
    ): PublishResult {
        val length = requireLocalFile(source)
        val warnings = mutableListOf<String>()
        val localCopy = persistLocalCopy(source, durableLocalFile(context, displayName))
        warnings.add("Copia local: ${localCopy.absolutePath}")

        val primary = runCatching { copyFileToUri(context, source, destinationUri) }
        if (primary.isSuccess) {
            return PublishResult(
                uri = destinationUri.toString(),
                bytesWritten = length,
                usedFallback = false,
                warnings = warnings
            )
        }
        warnings.add(
            "No se pudo escribir en el archivo elegido: ${primary.exceptionOrNull()?.message}"
        )
        val galleryUri = saveToMoviesCollection(context, source, displayName, mimeType)
        if (galleryUri != null) {
            warnings.add("Guardado también en Películas/LibelulArt")
            return PublishResult(
                uri = galleryUri.toString(),
                bytesWritten = length,
                usedFallback = true,
                warnings = warnings
            )
        }
        return PublishResult(
            uri = Uri.fromFile(localCopy).toString(),
            bytesWritten = length,
            usedFallback = true,
            warnings = warnings
        )
    }

    fun saveToMoviesCollection(
        context: Context,
        source: File,
        displayName: String,
        mimeType: String
    ): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName.ifBlank { "libelulart_export.mp4" })
                put(MediaStore.Video.Media.MIME_TYPE, mimeType.ifBlank { "video/mp4" })
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_MOVIES + "/LibelulArt"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = context.contentResolver.insert(collection, values) ?: return@runCatching null
            context.contentResolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
            } ?: run {
                context.contentResolver.delete(uri, null, null)
                return@runCatching null
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            uri
        }.getOrNull()
    }
}
