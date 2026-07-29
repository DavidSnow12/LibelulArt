package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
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
class BlockAttributeClipboardTest {

    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        val application: Application = ApplicationProvider.getApplicationContext()
        viewModel = AnimationViewModel(application)
        viewModel.createNewProject(
            name = "Attrs",
            fps = 12,
            projectWidth = 640,
            projectHeight = 360
        )
    }

    @Test
    fun copyPaste_appliesNameColorAndDuration() {
        val scene = viewModel.getCurrentScene()!!
        scene.blocks.clear()
        val source = TimelineBlock(
            name = "Hero",
            timeIndex = 0,
            labelColor = 0xFFE53935.toInt(),
            frame = Frame(durationMultiplier = 5f)
        )
        val target = TimelineBlock(
            name = "Other",
            timeIndex = 5,
            labelColor = 0,
            frame = Frame(durationMultiplier = 1f)
        )
        scene.blocks.add(source)
        scene.blocks.add(target)

        assertTrue(viewModel.copyBlockAttributes(source.id))
        assertTrue(viewModel.hasBlockAttributeClipboard)
        assertTrue(viewModel.pasteBlockAttributes(target.id))

        assertEquals("Hero", target.name)
        assertEquals(0xFFE53935.toInt(), target.labelColor)
        assertEquals(5f, target.frame.durationMultiplier, 0.001f)
    }

    @Test
    fun pasteWithoutCopy_fails() {
        assertFalse(viewModel.hasBlockAttributeClipboard)
        assertFalse(viewModel.pasteBlockAttributes())
    }
}
