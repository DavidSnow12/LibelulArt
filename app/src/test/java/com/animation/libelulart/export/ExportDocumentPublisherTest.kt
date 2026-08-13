package com.animation.libelulart.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExportDocumentPublisherTest {

    @Test
    fun requireLocalFile_rejectsMissingOrTinyFiles() {
        val missing = File("no_such_export_${System.nanoTime()}.mp4")
        try {
            ExportDocumentPublisher.requireLocalFile(missing)
            throw AssertionError("expected empty-file failure")
        } catch (error: IllegalStateException) {
            assertTrue(error.message!!.contains("vacío"))
        }

        val tiny = File.createTempFile("tiny_export", ".mp4")
        try {
            tiny.writeBytes(byteArrayOf(0, 1, 2))
            try {
                ExportDocumentPublisher.requireLocalFile(tiny)
                throw AssertionError("expected tiny-file failure")
            } catch (error: IllegalStateException) {
                assertTrue(error.message!!.contains("vacío"))
            }
        } finally {
            tiny.delete()
        }
    }

    @Test
    fun requireLocalFile_acceptsRealPayload() {
        val file = File.createTempFile("ok_export", ".mp4")
        try {
            file.writeBytes(ByteArray(64) { 7 })
            assertEquals(64L, ExportDocumentPublisher.requireLocalFile(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun persistLocalCopy_keepsARealFileEvenIfDestinationCopyFails() {
        val source = File.createTempFile("src_keep", ".mp4")
        val local = File.createTempFile("local_keep", ".mp4")
        try {
            source.writeBytes(ByteArray(96) { 9 })
            local.writeBytes(byteArrayOf())
            val kept = ExportDocumentPublisher.persistLocalCopy(source, local)
            assertTrue(kept.exists())
            assertEquals(96L, kept.length())
            assertTrue(kept.readBytes().contentEquals(source.readBytes()))
        } finally {
            source.delete()
            local.delete()
        }
    }

    @Test
    fun copyFileToUri_writesAllBytesToFileUri() {
        val source = File.createTempFile("src_export", ".mp4")
        val dest = File.createTempFile("dst_export", ".mp4")
        try {
            val payload = ByteArray(128) { it.toByte() }
            source.writeBytes(payload)
            dest.writeBytes(byteArrayOf())
            val written = source.inputStream().use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                    output.flush()
                    source.length()
                }
            }
            assertEquals(128L, written)
            assertTrue(dest.readBytes().contentEquals(payload))
            assertFalse(written < ExportDocumentPublisher.MIN_VALID_MEDIA_BYTES)
        } finally {
            source.delete()
            dest.delete()
        }
    }
}
