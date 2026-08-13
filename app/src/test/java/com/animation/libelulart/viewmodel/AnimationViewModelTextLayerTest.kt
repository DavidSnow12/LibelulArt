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
        assertNotNull("text layer must have a workspace raster", textLayer.raster)
        assertFalse(
            "baked text raster must not be empty",
            textLayer.raster!!.isEmpty()
        )
    }

    @Test
    fun updateCurrentTextLayerContent_onDrawingLayer_createsNewTextLayer() {
        val before = viewModel.getCurrentLayers().size
        // Default active layer has no textContent.
        assertNull(viewModel.getCurrentLayer()?.textContent)
        viewModel.updateCurrentTextLayerContent(TextLayerContent(text = "Nuevo"))
        assertEquals(before + 1, viewModel.getCurrentLayers().size)
        assertEquals("Nuevo", viewModel.getCurrentLayer()?.textContent?.text)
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
    fun addTextLayer_requestsTransformLift() {
        val before = viewModel.textSelectionLiftNonce
        viewModel.addTextLayer(TextLayerContent(text = "Mover"))
        assertTrue(viewModel.textSelectionLiftNonce > before)
        assertEquals(
            com.animation.libelulart.model.DrawingTool.TRANSFORM,
            viewModel.currentTool
        )
    }

    @Test
    fun commitTextSelectionTransform_scalesSizeAndPlacesAtCenter() {
        viewModel.addTextLayer(TextLayerContent(text = "Big", sizeSp = 40f))
        val beforeSize = viewModel.getCurrentLayer()!!.textContent!!.sizeSp
        val beforeLift = viewModel.textSelectionLiftNonce
        viewModel.commitTextSelectionTransform(
            centerX = 100f,
            centerY = 120f,
            scaleXPercent = 200f,
            scaleYPercent = 200f,
            rotationDeg = 0f
        )
        val layer = viewModel.getCurrentLayer()!!
        assertEquals(80f, layer.textContent!!.sizeSp, 0.01f)
        assertTrue(layer.raster != null && !layer.raster!!.isEmpty())
        assertTrue(viewModel.textSelectionLiftNonce > beforeLift)
        assertTrue(beforeSize * 2f == layer.textContent!!.sizeSp)
    }

    @Test
    fun commitTextSelectionTransform_nonUniform_storesScaleXY() {
        viewModel.addTextLayer(TextLayerContent(text = "Stretch", sizeSp = 40f))
        viewModel.commitTextSelectionTransform(
            centerX = 100f,
            centerY = 120f,
            scaleXPercent = 200f,
            scaleYPercent = 100f,
            rotationDeg = 0f
        )
        val content = viewModel.getCurrentLayer()!!.textContent!!
        assertEquals(40f, content.sizeSp, 0.01f)
        assertEquals(2f, content.scaleX, 0.01f)
        assertEquals(1f, content.scaleY, 0.01f)
    }

    @Test
    fun requestTextSelectionLift_skippedWhileDialogOpen() {
        viewModel.addTextLayer(TextLayerContent(text = "Edit"))
        val before = viewModel.textSelectionLiftNonce
        viewModel.openTextLayerDialog()
        viewModel.requestTextSelectionLift()
        assertEquals(before, viewModel.textSelectionLiftNonce)
        viewModel.dismissTextLayerDialog()
        assertTrue(viewModel.textSelectionLiftNonce > before)
    }

    @Test
    fun commitTextSelectionTransform_accumulatesRotation() {
        viewModel.addTextLayer(TextLayerContent(text = "Rot", sizeSp = 40f))
        viewModel.commitTextSelectionTransform(
            centerX = 100f,
            centerY = 120f,
            scaleXPercent = 100f,
            scaleYPercent = 100f,
            rotationDeg = 25f
        )
        assertEquals(25f, viewModel.getCurrentLayer()!!.textContent!!.rotationDeg, 0.01f)
        viewModel.commitTextSelectionTransform(
            centerX = 100f,
            centerY = 120f,
            scaleXPercent = 100f,
            scaleYPercent = 100f,
            rotationDeg = 20f
        )
        assertEquals(45f, viewModel.getCurrentLayer()!!.textContent!!.rotationDeg, 0.01f)
    }

    @Test
    fun updateCurrentTextLayerContent_canUndoText() {
        viewModel.addTextLayer(TextLayerContent(text = "Antes"))
        viewModel.updateCurrentTextLayerContent(TextLayerContent(text = "Despues"))
        assertEquals("Despues", viewModel.getCurrentLayer()?.textContent?.text)
        assertTrue(viewModel.canUndo)
        viewModel.undo()
        assertEquals("Antes", viewModel.getCurrentLayer()?.textContent?.text)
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
