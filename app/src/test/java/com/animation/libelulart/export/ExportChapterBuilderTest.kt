package com.animation.libelulart.export

import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.TimelineMarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportChapterBuilderTest {

    @Test
    fun slotToPresentationUs_sameFps_isFrameIndexMicros() {
        val us = ExportChapterBuilder.slotToPresentationUs(
            globalSlot = 24,
            rangeStart = 0,
            sourceFps = 12,
            outputFps = 12
        )
        assertEquals(24 * 1_000_000L / 12, us)
    }

    @Test
    fun slotToPresentationUs_respectsRangeStart() {
        val us = ExportChapterBuilder.slotToPresentationUs(
            globalSlot = 30,
            rangeStart = 10,
            sourceFps = 10,
            outputFps = 10
        )
        assertEquals(20 * 1_000_000L / 10, us)
    }

    @Test
    fun build_mapsMarkersWithSceneOffset() {
        val sceneA = Scene(
            name = "A",
            blocks = mutableListOf(
                TimelineBlock(timeIndex = 0).also { it.frame.durationMultiplier = 10f }
            ),
            markers = mutableListOf(TimelineMarker(name = "Intro", timeSlot = 2))
        )
        val sceneB = Scene(
            name = "B",
            blocks = mutableListOf(
                TimelineBlock(timeIndex = 0).also { it.frame.durationMultiplier = 10f }
            ),
            markers = mutableListOf(TimelineMarker(name = "Act 2", timeSlot = 1))
        )
        val project = AnimationProject(
            name = "P",
            scenes = mutableListOf(sceneA, sceneB)
        )
        val chapters = ExportChapterBuilder.build(
            project = project,
            rangeStart = 0,
            rangeEnd = 19,
            sourceFps = 10,
            outputFps = 10
        )
        assertEquals(2, chapters.size)
        assertEquals("Intro", chapters[0].title)
        assertEquals(2, chapters[0].startSlot)
        assertEquals("Act 2", chapters[1].title)
        // Scene A is 10 slots wide → marker at local 1 → global 11
        assertEquals(11, chapters[1].startSlot)
    }

    @Test
    fun ffmetadata_containsChapterBlocks() {
        val chapters = listOf(
            ExportChapter("One", 0L, 0),
            ExportChapter("Two", 2_000_000L, 24)
        )
        val text = ExportChapterBuilder.toFfmetadata(chapters, totalDurationUs = 5_000_000L)
        assertTrue(text.startsWith(";FFMETADATA1"))
        assertTrue(text.contains("[CHAPTER]"))
        assertTrue(text.contains("title=One"))
        assertTrue(text.contains("title=Two"))
        assertTrue(text.contains("START=0"))
        assertTrue(text.contains("START=2000"))
    }
}
