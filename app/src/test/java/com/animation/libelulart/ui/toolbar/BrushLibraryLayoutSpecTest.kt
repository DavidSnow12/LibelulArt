package com.animation.libelulart.ui.toolbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushLibraryLayoutSpecTest {

    @Test
    fun phoneLandscape_usesStackedPaneAndFitsHeight() {
        val spec = brushLibraryLayoutSpec(screenWidthDp = 800, screenHeightDp = 360)
        assertEquals(BrushLibraryPaneMode.STACKED, spec.paneMode)
        assertTrue(spec.isCompact)
        assertTrue(spec.dropdownMaxHeight.value <= 360f - 50f)
        assertTrue(spec.dropdownWidth.value <= 800f)
    }

    @Test
    fun midTablet_usesSplitPane() {
        val spec = brushLibraryLayoutSpec(screenWidthDp = 1024, screenHeightDp = 640)
        assertEquals(BrushLibraryPaneMode.SPLIT, spec.paneMode)
        assertTrue(spec.railWidth.value > 0f)
        assertTrue(spec.tuningPanelWidth.value >= 180f)
    }

    @Test
    fun largeTablet_usesWidePane() {
        val spec = brushLibraryLayoutSpec(screenWidthDp = 1400, screenHeightDp = 900)
        assertEquals(BrushLibraryPaneMode.WIDE, spec.paneMode)
        assertTrue(spec.dropdownWidth.value >= 860f)
        assertTrue(spec.tuningPanelWidth.value >= 300f)
        assertTrue(spec.dropdownMaxHeight.value < 900f)
    }

    @Test
    fun shortWideDisplay_stillStacksToAvoidOverflow() {
        val spec = brushLibraryLayoutSpec(screenWidthDp = 1280, screenHeightDp = 400)
        assertEquals(BrushLibraryPaneMode.STACKED, spec.paneMode)
        assertTrue(spec.dropdownMaxHeight.value <= 360f)
    }
}
