package com.animation.libelulart.data.project

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ProjectPackager {
    /**
     * Compresses the entire project directory into the specified OutputStream.
     */
    fun zipProjectDir(projectDir: File, outputStream: OutputStream) {
        ZipOutputStream(outputStream).use { zos ->
            zipFileOrDirectory(projectDir, projectDir, zos)
        }
    }

    private fun zipFileOrDirectory(root: File, file: File, zos: ZipOutputStream) {
        if (file.isDirectory) {
            val children = file.listFiles() ?: return
            for (child in children) {
                zipFileOrDirectory(root, child, zos)
            }
        } else {
            val relativePath = file.relativeTo(root).path.replace('\\', '/')
            val entry = ZipEntry(relativePath)
            zos.putNextEntry(entry)
            file.inputStream().use { input ->
                input.copyTo(zos)
            }
            zos.closeEntry()
        }
    }

    /**
     * Extracts a zipped project stream into the specified targetDir with Zip Slip protection.
     */
    fun unzipProject(inputStream: InputStream, targetDir: File) {
        targetDir.mkdirs()
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(targetDir, entry.name)
                
                // Security check: Prevent Zip Slip directory traversal vulnerability
                val canonicalTarget = targetDir.canonicalPath
                val canonicalOut = outFile.canonicalPath
                if (!canonicalOut.startsWith(canonicalTarget + File.separator) && canonicalOut != canonicalTarget) {
                    throw SecurityException("Zip Slip directory traversal attempt blocked: ${entry.name}")
                }

                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().use { output ->
                        zis.copyTo(output)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }
}
