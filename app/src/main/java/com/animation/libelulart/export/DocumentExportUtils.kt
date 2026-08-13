package com.animation.libelulart.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.OutputStream

interface DocumentExportGateway {

    fun treeRootDocumentUri(treeUri: Uri): Uri

    fun createDirectory(
        context: Context,
        parentTreeUri: Uri,
        displayName: String
    ): Uri

    fun createChildDirectory(
        context: Context,
        parentDocumentUri: Uri,
        displayName: String
    ): Uri

    fun createDocument(
        context: Context,
        parentDocumentUri: Uri,
        mimeType: String,
        displayName: String
    ): Uri

    fun openOutputStream(
        context: Context,
        documentUri: Uri,
        mode: String = "w"
    ): OutputStream

    fun deleteDocument(context: Context, documentUri: Uri): Boolean = false
}

object DocumentExportUtils : DocumentExportGateway {

    override fun treeRootDocumentUri(treeUri: Uri): Uri {
        val documentId = DocumentsContract.getTreeDocumentId(treeUri)
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
    }

    override fun createDirectory(
        context: Context,
        parentTreeUri: Uri,
        displayName: String
    ): Uri {
        val rootDocumentUri = treeRootDocumentUri(parentTreeUri)
        return DocumentsContract.createDocument(
            context.contentResolver,
            rootDocumentUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            displayName
        ) ?: throw IllegalStateException("No se pudo crear la carpeta de exportacion")
    }

    override fun createChildDirectory(
        context: Context,
        parentDocumentUri: Uri,
        displayName: String
    ): Uri {
        return DocumentsContract.createDocument(
            context.contentResolver,
            parentDocumentUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            displayName
        ) ?: throw IllegalStateException("No se pudo crear la subcarpeta de exportacion")
    }

    override fun createDocument(
        context: Context,
        parentDocumentUri: Uri,
        mimeType: String,
        displayName: String
    ): Uri {
        return DocumentsContract.createDocument(
            context.contentResolver,
            parentDocumentUri,
            mimeType,
            displayName
        ) ?: throw IllegalStateException("No se pudo crear el archivo $displayName")
    }

    override fun openOutputStream(
        context: Context,
        documentUri: Uri,
        mode: String
    ): OutputStream {
        return context.contentResolver.openOutputStream(documentUri, mode)
            ?: throw IllegalStateException("No se pudo abrir el destino de exportacion")
    }

    override fun deleteDocument(context: Context, documentUri: Uri): Boolean {
        return runCatching {
            DocumentsContract.deleteDocument(context.contentResolver, documentUri)
        }.getOrDefault(false)
    }
}
