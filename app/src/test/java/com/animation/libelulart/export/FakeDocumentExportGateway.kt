package com.animation.libelulart.export

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.UUID

class FakeDocumentExportGateway(
    private val rootDir: File = Files.createTempDirectory("libelulart-export-test").toFile()
) : DocumentExportGateway {

    private val uriToFile = linkedMapOf<Uri, File>()
    var failOnOpenOutputStream: Boolean = false

    fun rootTreeUri(): Uri {
        val uri = Uri.parse("content://qa.tree/root")
        uriToFile[uri] = rootDir
        return uri
    }

    fun fileFor(uri: Uri): File = checkNotNull(uriToFile[uri]) { "Unknown uri: $uri" }

    fun cleanup() {
        rootDir.deleteRecursively()
    }

    override fun treeRootDocumentUri(treeUri: Uri): Uri = treeUri

    override fun createDirectory(context: Context, parentTreeUri: Uri, displayName: String): Uri {
        val parent = fileFor(parentTreeUri)
        val dir = File(parent, displayName).apply { mkdirs() }
        return registerDirectoryUri(dir)
    }

    override fun createChildDirectory(context: Context, parentDocumentUri: Uri, displayName: String): Uri {
        val parent = fileFor(parentDocumentUri)
        val dir = File(parent, displayName).apply { mkdirs() }
        return registerDirectoryUri(dir)
    }

    override fun createDocument(
        context: Context,
        parentDocumentUri: Uri,
        mimeType: String,
        displayName: String
    ): Uri {
        val parent = fileFor(parentDocumentUri)
        val file = File(parent, displayName)
        file.parentFile?.mkdirs()
        if (!file.exists()) {
            file.createNewFile()
        }
        return registerFileUri(file)
    }

    override fun deleteDocument(context: Context, documentUri: Uri): Boolean {
        val file = uriToFile[documentUri] ?: return false
        val deleted = if (file.isDirectory) file.deleteRecursively() else file.delete()
        if (deleted) uriToFile.remove(documentUri)
        return deleted
    }

    override fun openOutputStream(
        context: Context,
        documentUri: Uri,
        mode: String
    ): OutputStream {
        if (failOnOpenOutputStream) {
            throw IllegalStateException("Simulated output failure")
        }
        return FileOutputStream(fileFor(documentUri), mode.contains("a"))
    }

    private fun registerDirectoryUri(dir: File): Uri {
        val uri = Uri.parse("content://qa.dir/${UUID.randomUUID()}")
        uriToFile[uri] = dir
        return uri
    }

    private fun registerFileUri(file: File): Uri {
        val uri = Uri.parse("content://qa.file/${UUID.randomUUID()}")
        uriToFile[uri] = file
        return uri
    }
}
