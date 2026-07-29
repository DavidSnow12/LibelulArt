package com.animation.libelulart.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Sprint3 E-24: write project/export metadata as portable sidecars
 * (XMP packet + JSON profile) next to the primary export document.
 */
object ExportMetadataWriter {

    data class WriteResult(
        val jsonPath: String?,
        val xmpPath: String?,
        val warnings: List<String> = emptyList()
    )

    fun writeSidecars(
        context: Context,
        primaryUri: Uri,
        suggestedName: String,
        meta: ExportSettingsResolver.ResolvedExportMetadata,
        extra: Map<String, Any?> = emptyMap()
    ): WriteResult {
        val warnings = mutableListOf<String>()
        val base = suggestedName.substringBeforeLast('.').ifBlank { "export" }
        val jsonBody = buildJsonProfile(meta, extra).toString(2)
        val xmpBody = buildXmpPacket(meta)

        val jsonUri = writeSibling(context, primaryUri, "$base.meta.json", "application/json", jsonBody)
        val xmpUri = writeSibling(context, primaryUri, "$base.xmp", "application/rdf+xml", xmpBody)

        if (jsonUri == null || xmpUri == null) {
            // Cache fallback
            val dir = File(context.cacheDir, "export_meta").apply { mkdirs() }
            val jsonFile = File(dir, "$base.meta.json")
            val xmpFile = File(dir, "$base.xmp")
            if (jsonUri == null) {
                jsonFile.writeText(jsonBody, StandardCharsets.UTF_8)
                warnings.add("Metadata JSON en cache: ${jsonFile.absolutePath}")
            }
            if (xmpUri == null) {
                xmpFile.writeText(xmpBody, StandardCharsets.UTF_8)
                warnings.add("XMP en cache: ${xmpFile.absolutePath}")
            }
            return WriteResult(
                jsonPath = jsonUri?.toString() ?: jsonFile.absolutePath,
                xmpPath = xmpUri?.toString() ?: xmpFile.absolutePath,
                warnings = warnings
            )
        }
        return WriteResult(
            jsonPath = jsonUri.toString(),
            xmpPath = xmpUri.toString(),
            warnings = warnings
        )
    }

    /**
     * Append global title/artist tags into FFMETADATA text (E-12 chapters body).
     */
    fun prependFfmetadataGlobal(
        body: String,
        meta: ExportSettingsResolver.ResolvedExportMetadata
    ): String {
        val sb = StringBuilder()
        sb.appendLine(";FFMETADATA1")
        if (meta.title.isNotBlank()) sb.appendLine("title=${escapeFf(meta.title)}")
        if (meta.author.isNotBlank()) sb.appendLine("artist=${escapeFf(meta.author)}")
        if (meta.copyright.isNotBlank()) sb.appendLine("copyright=${escapeFf(meta.copyright)}")
        if (meta.description.isNotBlank()) sb.appendLine("comment=${escapeFf(meta.description)}")
        if (meta.license.isNotBlank()) sb.appendLine("genre=${escapeFf(meta.license)}")
        sb.appendLine("encoder=${escapeFf(meta.software)}")
        // Drop leading ;FFMETADATA1 from body if present to avoid double header.
        val rest = body.lineSequence()
            .dropWhile { it.trim().startsWith(";FFMETADATA") || it.isBlank() }
            .joinToString("\n")
        if (rest.isNotBlank()) {
            sb.appendLine()
            sb.append(rest)
        }
        return sb.toString()
    }

    fun buildJsonProfile(
        meta: ExportSettingsResolver.ResolvedExportMetadata,
        extra: Map<String, Any?> = emptyMap()
    ): JSONObject {
        return JSONObject().apply {
            put("format", "libelulart-export-meta")
            put("version", 1)
            put("title", meta.title)
            put("author", meta.author)
            put("license", meta.license)
            put("description", meta.description)
            put("copyright", meta.copyright)
            put("software", meta.software)
            put("createdAt", isoNow())
            extra.forEach { (k, v) ->
                when (v) {
                    null -> Unit
                    is Int -> put(k, v)
                    is Long -> put(k, v)
                    is Double -> put(k, v)
                    is Float -> put(k, v.toDouble())
                    is Boolean -> put(k, v)
                    is String -> put(k, v)
                    else -> put(k, v.toString())
                }
            }
        }
    }

    fun buildXmpPacket(meta: ExportSettingsResolver.ResolvedExportMetadata): String {
        fun esc(s: String) = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
        return """
            <?xpacket begin="" id="W5M0MpCehiHzreSzNTczkc9d"?>
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
             <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
              <rdf:Description rdf:about=""
                xmlns:dc="http://purl.org/dc/elements/1.1/"
                xmlns:xmp="http://ns.adobe.com/xap/1.0/"
                xmlns:xmpRights="http://ns.adobe.com/xap/1.0/rights/">
               <dc:title>${esc(meta.title)}</dc:title>
               <dc:creator>${esc(meta.author)}</dc:creator>
               <dc:description>${esc(meta.description)}</dc:description>
               <dc:rights>${esc(meta.copyright.ifBlank { meta.license })}</dc:rights>
               <xmp:CreatorTool>${esc(meta.software)}</xmp:CreatorTool>
               <xmp:CreateDate>${esc(isoNow())}</xmp:CreateDate>
               <xmpRights:UsageTerms>${esc(meta.license)}</xmpRights:UsageTerms>
              </rdf:Description>
             </rdf:RDF>
            </x:xmpmeta>
            <?xpacket end="w"?>
        """.trimIndent()
    }

    private fun escapeFf(value: String): String =
        value.replace("\\", "\\\\").replace("=", "\\=").replace(";", "\\;").replace("#", "\\#")
            .replace("\n", " ")

    private fun isoNow(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }

    private fun writeSibling(
        context: Context,
        primaryUri: Uri,
        fileName: String,
        mime: String,
        body: String
    ): Uri? {
        return runCatching {
            if (!DocumentsContract.isDocumentUri(context, primaryUri)) return@runCatching null
            val docId = DocumentsContract.getDocumentId(primaryUri)
            if (DocumentsContract.isTreeUri(primaryUri) || primaryUri.toString().contains("/tree/")) {
                val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(primaryUri) }.getOrNull()
                if (treeDocId != null) {
                    val parentId = docId.substringBeforeLast(':', missingDelimiterValue = treeDocId)
                    val parentUri = DocumentsContract.buildDocumentUriUsingTree(primaryUri, parentId)
                    val created = DocumentsContract.createDocument(
                        context.contentResolver, parentUri, mime, fileName
                    ) ?: return@runCatching null
                    context.contentResolver.openOutputStream(created)?.use {
                        it.write(body.toByteArray(StandardCharsets.UTF_8))
                    }
                    return@runCatching created
                }
            }
            val slash = docId.lastIndexOf('/')
            if (slash > 0) {
                val parentUri = DocumentsContract.buildDocumentUri(
                    primaryUri.authority,
                    docId.substring(0, slash)
                )
                val created = DocumentsContract.createDocument(
                    context.contentResolver, parentUri, mime, fileName
                ) ?: return@runCatching null
                context.contentResolver.openOutputStream(created)?.use {
                    it.write(body.toByteArray(StandardCharsets.UTF_8))
                }
                return@runCatching created
            }
            null
        }.getOrNull()
    }
}
