package com.animation.libelulart.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Sprint3 E-12: write an FFMETADATA chapters sidecar next to the exported MP4
 * when SAF allows, otherwise fall back to app cache.
 *
 * Android MediaMuxer cannot emit QuickTime/Nero chapter atoms, so the sidecar
 * is the portable remux source (`ffmpeg -i video.mp4 -i chapters.ffmetadata -map_chapters 1`).
 */
object Mp4ChapterSidecarWriter {

    data class WriteResult(
        val uri: Uri?,
        val displayPath: String,
        val chapterCount: Int
    )

    fun write(
        context: Context,
        videoUri: Uri,
        suggestedVideoName: String,
        chapters: List<ExportChapter>,
        totalDurationUs: Long,
        metadata: ExportSettingsResolver.ResolvedExportMetadata? = null
    ): WriteResult? {
        if (chapters.isEmpty() && metadata == null) return null
        var body = if (chapters.isNotEmpty()) {
            ExportChapterBuilder.toFfmetadata(chapters, totalDurationUs)
        } else {
            ";FFMETADATA1\n"
        }
        // Sprint3 E-24: global title/artist tags.
        if (metadata != null) {
            body = ExportMetadataWriter.prependFfmetadataGlobal(body, metadata)
        }
        val base = suggestedVideoName
            .substringBeforeLast('.')
            .ifBlank { "export" }
        val fileName = "$base.ffmetadata"

        val sibling = writeSiblingDocument(context, videoUri, fileName, body)
        if (sibling != null) {
            return WriteResult(
                uri = sibling,
                displayPath = fileName,
                chapterCount = chapters.size
            )
        }

        val cacheFile = File(context.cacheDir, "export_chapters/$fileName")
        cacheFile.parentFile?.mkdirs()
        cacheFile.writeText(body, StandardCharsets.UTF_8)
        return WriteResult(
            uri = Uri.fromFile(cacheFile),
            displayPath = cacheFile.absolutePath,
            chapterCount = chapters.size
        )
    }

    private fun writeSiblingDocument(
        context: Context,
        videoUri: Uri,
        fileName: String,
        body: String
    ): Uri? {
        return runCatching {
            if (!DocumentsContract.isDocumentUri(context, videoUri)) return@runCatching null
            val docId = DocumentsContract.getDocumentId(videoUri)
            // Tree-backed URIs expose parent via tree document id.
            if (DocumentsContract.isTreeUri(videoUri) || videoUri.toString().contains("/tree/")) {
                val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(videoUri) }.getOrNull()
                if (treeDocId != null) {
                    val parentId = docId.substringBeforeLast(':', missingDelimiterValue = treeDocId)
                    val parentUri = DocumentsContract.buildDocumentUriUsingTree(videoUri, parentId)
                    val created = DocumentsContract.createDocument(
                        context.contentResolver,
                        parentUri,
                        "text/plain",
                        fileName
                    ) ?: return@runCatching null
                    writeBody(context, created, body)
                    return@runCatching created
                }
            }
            // Fallback: try parent document id from hierarchical document paths.
            val slash = docId.lastIndexOf('/')
            if (slash > 0) {
                val parentDocId = docId.substring(0, slash)
                val parentUri = DocumentsContract.buildDocumentUri(
                    videoUri.authority,
                    parentDocId
                )
                val created = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentUri,
                    "text/plain",
                    fileName
                ) ?: return@runCatching null
                writeBody(context, created, body)
                return@runCatching created
            }
            null
        }.getOrNull()
    }

    private fun writeBody(context: Context, uri: Uri, body: String) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(body.toByteArray(StandardCharsets.UTF_8))
            out.flush()
        } ?: error("No output stream for $uri")
    }
}
