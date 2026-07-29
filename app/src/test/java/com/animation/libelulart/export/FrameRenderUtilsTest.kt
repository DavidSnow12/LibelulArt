package com.animation.libelulart.export

import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TimelineBlock
import org.junit.Assert.assertEquals
import org.junit.Test

class FrameRenderUtilsTest {

    @Test
    fun totalSlots_sumsAllScenesInProjectOrder() {
        val project = AnimationProject(
            scenes = mutableListOf(
                Scene(
                    name = "Intro",
                    blocks = mutableListOf(
                        TimelineBlock(
                            name = "A",
                            timeIndex = 0,
                            frame = Frame(durationMultiplier = 2f)
                        ),
                        TimelineBlock(
                            name = "B",
                            timeIndex = 2,
                            frame = Frame(durationMultiplier = 1f)
                        )
                    )
                ),
                Scene(
                    name = "Outro",
                    blocks = mutableListOf(
                        TimelineBlock(
                            name = "C",
                            timeIndex = 0,
                            frame = Frame(durationMultiplier = 3f)
                        )
                    )
                )
            )
        )

        assertEquals(3, FrameRenderUtils.getTotalSlots(project.scenes[0]))
        assertEquals(3, FrameRenderUtils.getTotalSlots(project.scenes[1]))
        assertEquals(6, FrameRenderUtils.getTotalSlots(project))
    }

    @Test
    fun createFrameProvider_oversamplesWhenOutputFpsDoublesSource() {
        val project = AnimationProject(
            fps = 12,
            canvasWidth = 8,
            canvasHeight = 8,
            scenes = mutableListOf(
                Scene(
                    name = "S",
                    blocks = mutableListOf(
                        TimelineBlock(
                            name = "A",
                            timeIndex = 0,
                            frame = Frame(durationMultiplier = 12f) // 12 slots @ 12fps = 1s
                        )
                    )
                )
            )
        )
        val provider = FrameRenderUtils.createFrameProvider(
            project = project,
            rangeStart = 0,
            rangeEnd = 11,
            outputFps = 24,
            sourceFps = 12
        )
        // 1 second * 24 fps = 24 frames
        assertEquals(24, provider.frameCount)
    }

    @Test
    fun createFrameProvider_oneToOneWhenFpsMatch() {
        val project = AnimationProject(
            fps = 12,
            canvasWidth = 4,
            canvasHeight = 4,
            scenes = mutableListOf(
                Scene(
                    blocks = mutableListOf(
                        TimelineBlock(timeIndex = 0, frame = Frame(durationMultiplier = 5f))
                    )
                )
            )
        )
        val provider = FrameRenderUtils.createFrameProvider(
            project = project,
            rangeStart = 0,
            rangeEnd = 4,
            outputFps = 12,
            sourceFps = 12
        )
        assertEquals(5, provider.frameCount)
    }
}
