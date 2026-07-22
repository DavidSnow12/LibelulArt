package com.animation.libelulart.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingCatalogTest {

    @Test
    fun editorSteps_coverCoreGestures() {
        val steps = OnboardingCatalog.editorSteps
        assertEquals(6, steps.size)
        steps.forEach { step ->
            assertTrue(step.titleRes != 0)
            assertTrue(step.bodyRes != 0)
            assertTrue(step.glyph.isNotBlank())
        }
    }

    @Test
    fun editorSteps_areStableOrdered() {
        val glyphs = OnboardingCatalog.editorSteps.map { it.glyph }
        assertEquals(listOf("✋", "🔍", "✏️", "🎞️", "⬚", "⚙️"), glyphs)
    }
}
