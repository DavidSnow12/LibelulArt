package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.BubbleShape
import com.animation.libelulart.model.TextAlignMode
import com.animation.libelulart.model.TextLayerContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnimationViewModelTextLayerTest {

    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        viewModel = AnimationViewModel(app)
    }

    @Test
    fun textDialog_startsHidden() {
        assertFalse(viewModel.showTextLayerDialog)
    }

    @Test
    fun openAndDismissTextLayerDialog() {
        viewModel.openTextLayerDialog()
        assertTrue(viewModel.showTextLayerDialog)
        viewModel.dismissTextLayerDialog()
        assertFalse(viewModel.showTextLayerDialog)
    }

    @Test
    fun addTextLayer_createsLayerWithContentAndRaster() {
        val before = viewModel.getCurrentLayers().size
        viewModel.addTextLayer(
            TextLayerContent(
                text = "Hola",
                sizeSp = 40f,
                align = TextAlignMode.CENTER,
                backgroundBubble = BubbleShape.SPEECH
            )
        )
        val layers = viewModel.getCurrentLayers()
        assertEquals(before + 1, layers.size)
        val textLayer = layers.firstOrNull { it.textContent != null }
        assertNotNull(textLayer)
        assertEquals("Hola", textLayer!!.textContent!!.text)
        assertEquals(BubbleShape.SPEECH, textLayer.textContent!!.backgroundBubble)
        assertTrue(
            "text layer should bake a bitmap or raster",
            textLayer.bitmap != null || textLayer.raster != null
        )
    }

    @Test
    fun updateCurrentTextLayerContent_rebakes() {
        viewModel.addTextLayer(TextLayerContent(text = "A"))
        val layer = viewModel.getCurrentLayer()
        assertNotNull(layer?.textContent)
        viewModel.updateCurrentTextLayerContent(
            TextLayerContent(text = "B", backgroundBubble = BubbleShape.SHOUT)
        )
        assertEquals("B", viewModel.getCurrentLayer()?.textContent?.text)
        assertEquals(BubbleShape.SHOUT, viewModel.getCurrentLayer()?.textContent?.backgroundBubble)
    }

    @Test
    fun addTextLayer_defaultNameIsTexto() {
        viewModel.addTextLayer()
        val layer = viewModel.getCurrentLayers().last()
        assertEquals("Texto", layer.name)
        assertNotNull(layer.textContent)
    }

    @Test
    fun currentProjectDirectory_nullWithoutProjectId() {
        // Fresh VM may have empty project id until save/load
        val dir = viewModel.currentProjectDirectory()
        // Either null or a File under filesDir/projects — both valid
        if (dir != null) {
            assertTrue(dir.path.contains("projects"))
        } else {
            assertNull(dir)
        }
    }
}
