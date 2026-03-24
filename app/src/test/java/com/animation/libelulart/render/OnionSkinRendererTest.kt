package com.animation.libelulart.render

import android.graphics.Bitmap
import android.graphics.Color
import com.animation.libelulart.ui.canvas.OnionSkinRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnionSkinRendererTest {

    @Test
    fun createReadableMask_preservesTransparentPixelsAndBuildsReadableAlpha() {
        val source = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, Color.TRANSPARENT)
            setPixel(1, 0, Color.BLACK)
        }

        val mask = OnionSkinRenderer.createReadableMask(source)

        assertEquals(Color.TRANSPARENT, mask.getPixel(0, 0))
        assertEquals(255, Color.red(mask.getPixel(1, 0)))
        assertEquals(255, Color.green(mask.getPixel(1, 0)))
        assertEquals(255, Color.blue(mask.getPixel(1, 0)))
        assertTrue(Color.alpha(mask.getPixel(1, 0)) > 0)

        source.recycle()
        mask.recycle()
    }
}
