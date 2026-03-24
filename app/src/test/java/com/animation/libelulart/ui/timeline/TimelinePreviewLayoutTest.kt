package com.animation.libelulart.ui.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelinePreviewLayoutTest {

    @Test
    fun computeTimelinePreviewCardSize_keepsCanvasAspectRatio() {
        val size = requireNotNull(
            computeTimelinePreviewCardSize(
                clipWidthPx = 180f,
                clipHeightPx = 60f,
                canvasAspectRatio = 16f / 9f
            )
        )

        assertEquals(60f, size.heightPx, 0.001f)
        assertEquals(60f * (16f / 9f), size.widthPx, 0.001f)
    }

    @Test
    fun computeTimelinePreviewCardOffset_centersWhenTravelIsSmall() {
        val offset = computeTimelinePreviewCardOffset(
            clipLeftPx = 24f,
            clipWidthPx = 120f,
            cardWidthPx = 116f,
            viewportWidthPx = 320f
        )

        assertEquals(2f, offset, 0.001f)
    }

    @Test
    fun computeTimelinePreviewCardOffset_slidesTowardEdgesOnLongBlocks() {
        val startOffset = computeTimelinePreviewCardOffset(
            clipLeftPx = 40f,
            clipWidthPx = 300f,
            cardWidthPx = 100f,
            viewportWidthPx = 120f
        )
        val centerOffset = computeTimelinePreviewCardOffset(
            clipLeftPx = 40f,
            clipWidthPx = 300f,
            cardWidthPx = 100f,
            viewportWidthPx = 380f
        )
        val endOffset = computeTimelinePreviewCardOffset(
            clipLeftPx = 40f,
            clipWidthPx = 300f,
            cardWidthPx = 100f,
            viewportWidthPx = 640f
        )

        assertTrue(startOffset < centerOffset)
        assertTrue(centerOffset < endOffset)
    }

    @Test
    fun computeTimelinePreviewCardLayout_keepsFixedCardSizeWhenBlockWidthChanges() {
        val compactLayout = requireNotNull(
            computeTimelinePreviewCardLayout(
                clipLeftPx = 20f,
                clipTopPx = 10f,
                clipRightPx = 120f,
                clipBottomPx = 70f,
                canvasAspectRatio = 16f / 9f,
                viewportWidthPx = 360f
            )
        )
        val wideLayout = requireNotNull(
            computeTimelinePreviewCardLayout(
                clipLeftPx = 20f,
                clipTopPx = 10f,
                clipRightPx = 320f,
                clipBottomPx = 70f,
                canvasAspectRatio = 16f / 9f,
                viewportWidthPx = 360f
            )
        )

        assertEquals(compactLayout.cardWidthPx, wideLayout.cardWidthPx, 0.001f)
        assertEquals(compactLayout.cardHeightPx, wideLayout.cardHeightPx, 0.001f)
    }
}
