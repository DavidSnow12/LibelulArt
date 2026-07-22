package com.animation.libelulart.data.onboarding

import android.content.Context

/**
 * First-run / replay flags for the editor gesture tutorial (Fase 7).
 */
class OnboardingPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun hasCompletedEditorOnboarding(): Boolean {
        return prefs.getBoolean(KEY_EDITOR_ONBOARDING_COMPLETED, false)
    }

    fun markEditorOnboardingCompleted() {
        prefs.edit().putBoolean(KEY_EDITOR_ONBOARDING_COMPLETED, true).apply()
    }

    fun resetEditorOnboarding() {
        prefs.edit().putBoolean(KEY_EDITOR_ONBOARDING_COMPLETED, false).apply()
    }

    companion object {
        const val PREFS_NAME = "libelulart_onboarding"
        const val KEY_EDITOR_ONBOARDING_COMPLETED = "editor_onboarding_completed"
    }
}
