package com.animation.libelulart.model

import android.graphics.Color
import android.graphics.Typeface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextLayerRendererTest {

    @Test
    fun measureText_emptyUsesPlaceholderSize() {
        val content = TextLayerContent(text = "")
        val metrics = TextLayerRenderer.measureText(content, Typeface.SANS_SERIF)
        assertTrue(metrics.width > 0f)
        assertTrue(metrics.height > 0f)
        assertEquals(1, metrics.lineCount)
    }

    @Test
    fun measureText_usesIntrinsicWidth_notMaxCanvasWidth() {
        val metrics = TextLayerRenderer.measureText(
            content = TextLayerContent(text = "Hi", sizeSp = 24f),
            typeface = Typeface.SANS_SERIF,
            maxCanvasWidth = 4096
        )
        // Previously this returned 4096 (StaticLayout width). Must be natural text size.
        assertTrue("width=${metrics.width}", metrics.width < 512f)
        assertTrue("width=${metrics.width}", metrics.width >= 1f)
        assertTrue(metrics.width < 4096f * 0.5f)
    }

    @Test
    fun measureText_multilineIncreasesHeight() {
        val single = TextLayerRenderer.measureText(
            TextLayerContent(text = "Hola"),
            Typeface.SANS_SERIF
        )
        val multi = TextLayerRenderer.measureText(
            TextLayerContent(text = "Hola\nMundo\nLibelulArt"),
            Typeface.SANS_SERIF
        )
        assertTrue(multi.height > single.height)
        assertTrue(multi.lineCount >= 3)
    }

    @Test
    fun render_producesNonEmptyBitmap() {
        val content = TextLayerContent(
            text = "Hola",
            sizeSp = 32f,
            color = Color.BLACK,
            backgroundBubble = BubbleShape.NONE
        )
        val bmp = TextLayerRenderer.render(content, Typeface.SANS_SERIF)
        assertFalse(bmp.isRecycled)
        assertTrue(bmp.width > 0)
        assertTrue(bmp.height > 0)
        assertTrue("unexpected full-canvas bake width=${bmp.width}", bmp.width < 800)
        assertEquals(android.graphics.Bitmap.Config.ARGB_8888, bmp.config)
    }

    @Test
    fun render_nonUniformScale_widensBitmap() {
        val base = TextLayerRenderer.render(
            TextLayerContent(text = "Wide", sizeSp = 32f, scaleX = 1f, scaleY = 1f),
            Typeface.SANS_SERIF
        )
        val stretched = TextLayerRenderer.render(
            TextLayerContent(text = "Wide", sizeSp = 32f, scaleX = 2f, scaleY = 1f),
            Typeface.SANS_SERIF
        )
        assertTrue(
            "scaleX=2 should roughly double width: base=${base.width} stretched=${stretched.width}",
            stretched.width >= base.width * 1.7f
        )
        assertTrue(
            "scaleY=1 should keep height similar: base=${base.height} stretched=${stretched.height}",
            abs(stretched.height - base.height) <= base.height * 0.25f + 2f
        )
    }

    @Test
    fun render_hasOpaquePixelsForBlackText() {
        val bmp = TextLayerRenderer.render(
            TextLayerContent(text = "X", sizeSp = 48f, color = Color.BLACK),
            Typeface.SANS_SERIF
        )
        var opaque = 0
        val stepX = (bmp.width / 8).coerceAtLeast(1)
        val stepY = (bmp.height / 8).coerceAtLeast(1)
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                if (Color.alpha(bmp.getPixel(x, y)) > 16) opaque++
                x += stepX
            }
            y += stepY
        }
        assertTrue("expected painted text pixels, opaqueSamples=$opaque", opaque > 0)
    }

    @Test
    fun render_speechBubbleLargerThanBareText() {
        val bare = TextLayerRenderer.render(
            TextLayerContent(text = "Bubble", backgroundBubble = BubbleShape.NONE),
            Typeface.SANS_SERIF
        )
        val speech = TextLayerRenderer.render(
            TextLayerContent(text = "Bubble", backgroundBubble = BubbleShape.SPEECH),
            Typeface.SANS_SERIF
        )
        assertTrue(speech.width >= bare.width)
        assertTrue(speech.height >= bare.height)
    }

    @Test
    fun render_allBubbleShapesSucceed() {
        BubbleShape.entries.forEach { shape ->
            val bmp = TextLayerRenderer.render(
                TextLayerContent(text = "X", backgroundBubble = shape, sizeSp = 24f),
                Typeface.SANS_SERIF
            )
            assertNotNull(bmp)
            assertTrue("$shape width", bmp.width > 0)
            assertTrue("$shape height", bmp.height > 0)
        }
    }

    @Test
    fun render_capsOversizedScaledBitmap() {
        val bitmap = TextLayerRenderer.render(
            content = TextLayerContent(
                text = "Huge",
                sizeSp = 400f,
                scaleX = 8f,
                scaleY = 8f
            ),
            typeface = Typeface.SANS_SERIF,
            maxCanvasWidth = 256
        )
        assertTrue(bitmap.width <= 256)
        assertTrue(bitmap.height <= 256)
        bitmap.recycle()
    }

    @Test
    fun resolveTypeface_systemFamilies() {
        listOf("sans-serif", "serif", "monospace", "cursive").forEach { family ->
            val tf = TextLayerRenderer.resolveTypeface(TextLayerContent(fontFamily = family))
            assertNotNull(tf)
        }
    }

    @Test
    fun resolveSafeChild_rejectsTraversal() {
        val root = File(System.getProperty("java.io.tmpdir"), "libelulart_font_test_${System.nanoTime()}")
        root.mkdirs()
        try {
            assertNull(TextLayerRenderer.resolveSafeChild(root, "../escape.ttf"))
            assertNull(TextLayerRenderer.resolveSafeChild(root, "/absolute.ttf"))
            assertNull(TextLayerRenderer.resolveSafeChild(root, "C:\\Windows\\fonts\\arial.ttf"))
            assertNull(TextLayerRenderer.resolveSafeChild(root, ""))
            val ok = File(root, "fonts").apply { mkdirs() }
            File(ok, "a.ttf").writeText("fake")
            val resolved = TextLayerRenderer.resolveSafeChild(root, "fonts/a.ttf")
            assertNotNull(resolved)
            assertTrue(resolved!!.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun resolveTypeface_missingCustomFallsBack() {
        val root = File(System.getProperty("java.io.tmpdir"), "libelulart_font_missing_${System.nanoTime()}")
        root.mkdirs()
        try {
            val tf = TextLayerRenderer.resolveTypeface(
                TextLayerContent(
                    fontFamily = "serif",
                    fontPathRelativeToProject = "fonts/missing.ttf"
                ),
                projectDir = root
            )
            assertNotNull(tf)
        } finally {
            root.deleteRecursively()
        }
    }
}
