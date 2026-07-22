package com.animation.libelulart.data.onboarding

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OnboardingPreferencesTest {

    private lateinit var prefs: OnboardingPreferences

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.getSharedPreferences(OnboardingPreferences.PREFS_NAME, 0).edit().clear().commit()
        prefs = OnboardingPreferences(context)
    }

    @Test
    fun hasCompleted_defaultsToFalse() {
        assertFalse(prefs.hasCompletedEditorOnboarding())
    }

    @Test
    fun markCompleted_persistsTrue() {
        prefs.markEditorOnboardingCompleted()
        assertTrue(prefs.hasCompletedEditorOnboarding())
        // Fresh instance reads same store
        val again = OnboardingPreferences(ApplicationProvider.getApplicationContext())
        assertTrue(again.hasCompletedEditorOnboarding())
    }

    @Test
    fun reset_clearsCompletionFlag() {
        prefs.markEditorOnboardingCompleted()
        prefs.resetEditorOnboarding()
        assertFalse(prefs.hasCompletedEditorOnboarding())
    }
}
