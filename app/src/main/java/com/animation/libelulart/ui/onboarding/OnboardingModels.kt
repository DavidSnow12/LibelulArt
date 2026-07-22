package com.animation.libelulart.ui.onboarding

/**
 * Ordered gesture-tutorial pages shown over the editor (Fase 7).
 * Titles/bodies are string resource ids resolved in the UI layer.
 */
data class OnboardingStep(
    val titleRes: Int,
    val bodyRes: Int,
    val glyph: String
)

object OnboardingCatalog {

    val editorSteps: List<OnboardingStep> = listOf(
        OnboardingStep(
            titleRes = com.animation.libelulart.R.string.onboarding_step_pan_title,
            bodyRes = com.animation.libelulart.R.string.onboarding_step_pan_body,
            glyph = "✋"
        ),
        OnboardingStep(
            titleRes = com.animation.libelulart.R.string.onboarding_step_zoom_title,
            bodyRes = com.animation.libelulart.R.string.onboarding_step_zoom_body,
            glyph = "🔍"
        ),
        OnboardingStep(
            titleRes = com.animation.libelulart.R.string.onboarding_step_draw_title,
            bodyRes = com.animation.libelulart.R.string.onboarding_step_draw_body,
            glyph = "✏️"
        ),
        OnboardingStep(
            titleRes = com.animation.libelulart.R.string.onboarding_step_timeline_title,
            bodyRes = com.animation.libelulart.R.string.onboarding_step_timeline_body,
            glyph = "🎞️"
        ),
        OnboardingStep(
            titleRes = com.animation.libelulart.R.string.onboarding_step_select_title,
            bodyRes = com.animation.libelulart.R.string.onboarding_step_select_body,
            glyph = "⬚"
        ),
        OnboardingStep(
            titleRes = com.animation.libelulart.R.string.onboarding_step_menu_title,
            bodyRes = com.animation.libelulart.R.string.onboarding_step_menu_body,
            glyph = "⚙️"
        )
    )
}
