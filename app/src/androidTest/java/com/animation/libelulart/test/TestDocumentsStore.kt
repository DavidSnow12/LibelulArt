package com.animation.libelulart.test

import android.content.Context
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

object TestDocumentsStore {

    const val AUTHORITY = "com.animation.libelulart.test.documents"
    const val ROOT_ID = "root"
    const val FAIL_OPEN_SEGMENT = "__fail_open__"

    @Volatile
    private var failOnOpenDocumentId: String? = null
    @Volatile
    private var failOnOpenDisplayName: String? = null

    private fun defaultContext(): Context = InstrumentationRegistry.getInstrumentation().targetContext

    fun rootDir(context: Context = defaultContext()): File {
        val preferred = context.getExternalFilesDir("test-documents-root")
        val resolved = preferred ?: context.getDir("test-documents-root", Context.MODE_PRIVATE)
        return resolved.apply { mkdirs() }
    }

    fun clear(context: Context = defaultContext()) {
        rootDir(context).deleteRecursively()
        rootDir(context).mkdirs()
        failOnOpenDocumentId = null
        failOnOpenDisplayName = null
        TestProviderConfig.reset()
    }

    fun treeUri(): Uri = Uri.Builder()
        .scheme("content")
        .authority(AUTHORITY)
        .appendPath("tree")
        .appendPath(ROOT_ID)
        .build()

    fun rootDocumentUri(): Uri = documentUri(ROOT_ID)

    fun documentUri(documentId: String): Uri = Uri.Builder()
        .scheme("content")
        .authority(AUTHORITY)
        .appendPath("document")
        .appendPath(Uri.encode(documentId))
        .build()

    fun fileForDocumentId(documentId: String, context: Context = defaultContext()): File {
        if (documentId == ROOT_ID) return rootDir(context)
        val relativePath = documentId.removePrefix("$ROOT_ID/").replace('/', File.separatorChar)
        return File(rootDir(context), relativePath)
    }

    fun fileForDocumentUri(uri: Uri, context: Context = defaultContext()): File {
        return fileForDocumentId(documentIdFromUri(uri), context)
    }

    fun documentIdForFile(file: File, context: Context = defaultContext()): String {
        val root = rootDir(context)
        if (file.canonicalFile == root.canonicalFile) return ROOT_ID
        val relative = file.canonicalFile.relativeTo(root.canonicalFile).invariantSeparatorsPath
        return "$ROOT_ID/$relative"
    }

    fun setFailOnOpenDocumentUri(uri: Uri?) {
        failOnOpenDocumentId = uri?.let(::documentIdFromUri)
        TestProviderConfig.setFailOnOpenDocumentId(failOnOpenDocumentId)
    }

    fun setFailOnOpenDisplayName(displayName: String?) {
        failOnOpenDisplayName = displayName
        TestProviderConfig.setFailOnOpenDisplayName(displayName)
    }

    fun shouldFailOnOpen(documentId: String, displayName: String): Boolean {
        return failOnOpenDocumentId == documentId || failOnOpenDisplayName == displayName
    }

    fun documentIdFromUri(uri: Uri): String {
        val segments = uri.pathSegments
        return when (segments.firstOrNull()) {
            "tree" -> segments.getOrElse(1) { ROOT_ID }
            "document" -> segments.getOrNull(1)?.let(Uri::decode) ?: ROOT_ID
            else -> ROOT_ID
        }
    }
}
