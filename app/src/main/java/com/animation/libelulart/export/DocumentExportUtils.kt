package com.animation.libelulart.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.OutputStream

object DocumentExportUtils {

    fun treeRootDocumentUri(treeUri: Uri): Uri {
        val documentId = DocumentsContract.getTreeDocumentId(treeUri)
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
    }

    fun createDirectory(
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
        ) ?: throw IllegalStateException("No se pudo crear la carpeta de exportación")
    }

    fun createDocument(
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

    fun openOutputStream(
        context: Context,
        documentUri: Uri,
        mode: String = "w"
    ): OutputStream {
        return context.contentResolver.openOutputStream(documentUri, mode)
            ?: throw IllegalStateException("No se pudo abrir el destino de exportación")
    }
}
