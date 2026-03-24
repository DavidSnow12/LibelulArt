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
}
