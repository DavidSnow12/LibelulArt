package com.animation.libelulart.test

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

class TestDocumentsProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        TestDocumentsStore.rootDir(context ?: return false)
        return true
    }

    override fun query(
        uri: android.net.Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun openAssetFile(uri: android.net.Uri, mode: String): android.content.res.AssetFileDescriptor {
        val pfd = openFile(uri, normalizeMode(mode))
        return android.content.res.AssetFileDescriptor(pfd, 0, android.content.res.AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun openFile(uri: android.net.Uri, mode: String): ParcelFileDescriptor {
        val documentId = TestDocumentsStore.documentIdFromUri(uri)
        val file = requireFile(documentId)
        if (TestDocumentsStore.shouldFailOnOpen(documentId, file.name)) {
            throw FileNotFoundException("Simulated write failure for $documentId")
        }
        if (file.canonicalFile == TestDocumentsStore.rootDir(context!!).canonicalFile || file.isDirectory) {
            throw FileNotFoundException("Cannot open directory $documentId")
        }
        if (!file.exists()) {
            file.parentFile?.mkdirs()
            file.createNewFile()
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(normalizeMode(mode)))
    }

    private fun normalizeMode(mode: String): String {
        return when (mode) {
            "wt", "w", "rw", "rwt" -> mode
            else -> "w"
        }
    }

    override fun getType(uri: android.net.Uri): String = mimeTypeFor(requireFile(TestDocumentsStore.documentIdFromUri(uri)))

    override fun insert(uri: android.net.Uri, values: ContentValues?): android.net.Uri? = null

    override fun delete(uri: android.net.Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: android.net.Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    private fun requireFile(documentId: String): File {
        val file = TestDocumentsStore.fileForDocumentId(documentId, context!!)
        val root = TestDocumentsStore.rootDir(context!!).canonicalFile
        val canonical = file.canonicalFile
        require(canonical.path.startsWith(root.path)) { "Document escapes provider root: $documentId" }
        return canonical
    }

    private fun mimeTypeFor(file: File): String {
        return when {
            file.isDirectory -> "vnd.android.document/directory"
            file.extension.equals("png", ignoreCase = true) -> "image/png"
            file.extension.equals("gif", ignoreCase = true) -> "image/gif"
            file.extension.equals("mp4", ignoreCase = true) -> "video/mp4"
            else -> "application/octet-stream"
        }
    }
}
