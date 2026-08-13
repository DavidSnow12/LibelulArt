package com.animation.libelulart.export

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WebpMuxTest {

    @Test
    fun writeAnimatedWebpFile_writesRiffHeaderAndAnmfWithoutKeepingFrames() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = File(context.cacheDir, "anim_test.webp")
        val exporter = WebpExporter(context)
        val payloads = listOf(byteArrayOf(1, 2, 3, 4), byteArrayOf(5, 6, 7, 8, 9))
        var emits = 0
        try {
            exporter.writeAnimatedWebpFile(
                file = file,
                width = 8,
                height = 6,
                loopCount = 0,
                delayMs = 100,
                hasAlpha = true
            ) { emit ->
                payloads.forEach {
                    emit(it)
                    emits++
                }
            }
            assertEquals(2, emits)
            val bytes = file.readBytes()
            assertTrue(bytes.size > 12)
            assertEquals("RIFF", bytes.copyOfRange(0, 4).toString(Charsets.US_ASCII))
            assertEquals("WEBP", bytes.copyOfRange(8, 12).toString(Charsets.US_ASCII))
            val declared = (bytes[4].toInt() and 0xFF) or
                ((bytes[5].toInt() and 0xFF) shl 8) or
                ((bytes[6].toInt() and 0xFF) shl 16) or
                ((bytes[7].toInt() and 0xFF) shl 24)
            assertEquals(bytes.size - 8, declared)
            assertTrue(String(bytes, Charsets.US_ASCII).contains("ANMF"))
        } finally {
            file.delete()
        }
    }
}
