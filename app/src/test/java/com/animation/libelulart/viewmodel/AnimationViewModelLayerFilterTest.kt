package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.LayerFilter
import com.animation.libelulart.model.LayerFilterType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnimationViewModelLayerFilterTest {

    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        viewModel = AnimationViewModel(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun defaultFilter_isNone() {
        val layer = viewModel.getCurrentLayer()!!
        assertEquals(LayerFilterType.NONE, layer.filter.type)
        assertFalse(layer.filter.isActive)
    }

    @Test
    fun setLayerFilterType_grayscale() {
        viewModel.setLayerFilterType(0, LayerFilterType.GRAYSCALE)
        assertEquals(LayerFilterType.GRAYSCALE, viewModel.getCurrentLayer()!!.filter.type)
        assertTrue(viewModel.getCurrentLayer()!!.filter.isActive)
    }

    @Test
    fun setLayerFilterAmount_updates() {
        viewModel.setLayerFilterType(0, LayerFilterType.BLUR)
        viewModel.setLayerFilterAmount(0, 0.7f)
        assertEquals(0.7f, viewModel.getCurrentLayer()!!.filter.amount, 0.001f)
    }

    @Test
    fun setLayerFilter_clampsSaturation() {
        viewModel.setLayerFilter(0, LayerFilter(LayerFilterType.SATURATION, 5f))
        assertEquals(2f, viewModel.getCurrentLayer()!!.filter.amount, 0.001f)
    }

    @Test
    fun setLayerFilter_clampsBlur() {
        viewModel.setLayerFilter(0, LayerFilter(LayerFilterType.BLUR, 3f))
        assertEquals(1f, viewModel.getCurrentLayer()!!.filter.amount, 0.001f)
    }

    @Test
    fun cloneLayer_preservesFilter() {
        viewModel.setLayerFilterType(0, LayerFilterType.PIXELATE)
        viewModel.setLayerFilterAmount(0, 0.4f)
        viewModel.duplicateCurrentLayer()
        val layers = viewModel.getCurrentLayers()
        assertTrue(layers.any { it.filter.type == LayerFilterType.PIXELATE })
    }
}
