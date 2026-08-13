package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.VectorStroke
import com.animation.libelulart.model.VectorStrokePoint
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
class AnimationViewModelVectorStrokeTest {

    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        viewModel = AnimationViewModel(ApplicationProvider.getApplicationContext<Application>())
        viewModel.createNewProject(name = "Vector QA", projectWidth = 64, projectHeight = 64)
    }

    @Test
    fun onVectorStrokeCompleted_keepsReplayablePenStroke() {
        viewModel.onVectorStrokeCompleted(sampleStroke(DrawingTool.PEN, 0xFF112233.toInt()))
        assertNotNull(viewModel.lastVectorStroke)
        assertEquals(0xFF112233.toInt(), viewModel.lastVectorStroke!!.color)
    }

    @Test
    fun onVectorStrokeCompleted_ignoresNonReplayableFill() {
        viewModel.onVectorStrokeCompleted(sampleStroke(DrawingTool.FILL, 0xFF000000.toInt()))
        assertNull(viewModel.lastVectorStroke)
    }

    @Test
    fun applyVectorStrokeEdit_updatesStrokeAndRequestsReplay() {
        viewModel.onVectorStrokeCompleted(sampleStroke(DrawingTool.BRUSH, 0xFF000000.toInt()))
        val before = viewModel.vectorReplayNonce
        viewModel.openVectorStrokeEditor()
        assertTrue(viewModel.showVectorStrokeEditor)
        viewModel.applyVectorStrokeEdit(color = 0xFFE53935.toInt(), size = 22f, opacity = 0.4f)
        assertFalse(viewModel.showVectorStrokeEditor)
        assertEquals(0xFFE53935.toInt(), viewModel.lastVectorStroke!!.color)
        assertEquals(22f, viewModel.lastVectorStroke!!.size, 0.01f)
        assertEquals(0.4f, viewModel.lastVectorStroke!!.opacity, 0.01f)
        assertTrue(viewModel.vectorReplayNonce > before)
    }

    private fun sampleStroke(tool: DrawingTool, color: Int): VectorStroke {
        return VectorStroke(
            points = listOf(
                VectorStrokePoint(1f, 1f, 0.8f),
                VectorStrokePoint(8f, 4f, 0.6f)
            ),
            color = color,
            size = 10f,
            opacity = 1f,
            tool = tool
        )
    }
}
