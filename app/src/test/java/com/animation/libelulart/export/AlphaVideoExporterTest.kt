package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AlphaVideoExporterTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val exporter = AlphaVideoExporter(context)

    @Test
    fun toEncodedColorBytes_reusesScratchBuffersAcrossFrames() {
        val scratch = AlphaVideoExporter.FrameScratchBuffers()
        val red = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val blue = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }

        try {
            val first = exporter.toEncodedColorBytes(
                red,
                android.media.MediaCodecInfo.CodecCapabilities.COLOR_Format32bitARGB8888,
                scratch
            )
            val second = exporter.toEncodedColorBytes(
                blue,
                android.media.MediaCodecInfo.CodecCapabilities.COLOR_Format32bitARGB8888,
                scratch
            )

            assertSame(first.bytes, second.bytes)
            assertEquals(16, first.size)
            assertEquals(16, second.size)
            assertEquals(0xFF.toByte(), second.bytes[0])
            assertEquals(0x00.toByte(), second.bytes[1])
            assertEquals(0x00.toByte(), second.bytes[2])
            assertEquals(0xFF.toByte(), second.bytes[3])
        } finally {
            red.recycle()
            blue.recycle()
        }
    }
}
