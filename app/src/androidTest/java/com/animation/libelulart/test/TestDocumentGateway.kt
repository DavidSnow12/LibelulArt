package com.animation.libelulart.test

import android.content.Context
import android.net.Uri
import com.animation.libelulart.export.DocumentExportGateway
import java.io.OutputStream

object TestDocumentGateway : DocumentExportGateway {

    override fun treeRootDocumentUri(treeUri: Uri): Uri = TestDocumentsStore.rootDocumentUri()

    override fun createDirectory(
        context: Context,
        parentTreeUri: Uri,
        displayName: String
    ): Uri {
        val parent = TestDocumentsStore.fileForDocumentUri(treeRootDocumentUri(parentTreeUri), context)
        parent.mkdirs()
        val directory = uniqueChild(parent, sanitize(displayName))
        directory.mkdirs()
        return TestDocumentsStore.documentUri(TestDocumentsStore.documentIdForFile(directory, context))
    }

    override fun createChildDirectory(
        context: Context,
        parentDocumentUri: Uri,
        displayName: String
    ): Uri {
        val parent = TestDocumentsStore.fileForDocumentUri(parentDocumentUri, context)
        parent.mkdirs()
        val directory = uniqueChild(parent, sanitize(displayName))
        directory.mkdirs()
        return TestDocumentsStore.documentUri(TestDocumentsStore.documentIdForFile(directory, context))
    }

    override fun createDocument(
        context: Context,
        parentDocumentUri: Uri,
        mimeType: String,
        displayName: String
    ): Uri {
        val parent = TestDocumentsStore.fileForDocumentUri(parentDocumentUri, context)
        parent.mkdirs()
        val file = uniqueChild(parent, sanitize(displayName))
        if (TestDocumentsStore.shouldFailOnOpen(TestDocumentsStore.documentIdForFile(file, context), file.name)) {
            val failureFile = java.io.File(parent, "${TestDocumentsStore.FAIL_OPEN_SEGMENT}/${file.name}")
            failureFile.parentFile?.mkdirs()
            return TestDocumentsStore.documentUri(TestDocumentsStore.documentIdForFile(failureFile, context))
        }
        file.parentFile?.mkdirs()
        if (!file.exists()) {
            try {
                if (!file.createNewFile()) {
                    error("No se pudo crear archivo de prueba en ${file.absolutePath}")
                }
            } catch (error: java.io.IOException) {
                throw java.io.IOException(
                    "No se pudo crear archivo de prueba en ${file.absolutePath} (parent=${file.parentFile?.absolutePath}, parentExists=${file.parentFile?.exists()})",
                    error
                )
            }
        }
        return TestDocumentsStore.documentUri(TestDocumentsStore.documentIdForFile(file, context))
    }

    override fun openOutputStream(
        context: Context,
        documentUri: Uri,
        mode: String
    ): OutputStream {
        return context.contentResolver.openOutputStream(documentUri, mode)
            ?: error("No se pudo abrir el destino de prueba")
    }

    private fun uniqueChild(parent: java.io.File, displayName: String): java.io.File {
        var candidate = java.io.File(parent, displayName)
        if (!candidate.exists()) return candidate

        val stem = candidate.nameWithoutExtension.ifBlank { "item" }
        val extension = candidate.extension.takeIf { it.isNotBlank() }?.let { ".$it" } ?: ""
        var index = 2
        while (candidate.exists()) {
            candidate = java.io.File(parent, "${stem}_$index$extension")
            index++
        }
        return candidate
    }

    private fun sanitize(displayName: String): String {
        return displayName.trim().ifBlank { "item" }
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
    }
}
