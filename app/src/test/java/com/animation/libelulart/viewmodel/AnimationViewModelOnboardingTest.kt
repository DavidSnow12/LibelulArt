package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.data.onboarding.OnboardingPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnimationViewModelOnboardingTest {

    private lateinit var application: Application
    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        application.getSharedPreferences(OnboardingPreferences.PREFS_NAME, 0)
            .edit()
            .clear()
            .commit()
        viewModel = AnimationViewModel(application)
    }

    @Test
    fun firstLaunch_showsEditorOnboarding() {
        assertTrue(viewModel.showEditorOnboarding)
    }

    @Test
    fun completeEditorOnboarding_hidesAndPersists() {
        viewModel.completeEditorOnboarding()
        assertFalse(viewModel.showEditorOnboarding)

        val reopened = AnimationViewModel(application)
        assertFalse(reopened.showEditorOnboarding)
    }

    @Test
    fun showEditorOnboardingTutorial_reopensAfterComplete() {
        viewModel.completeEditorOnboarding()
        assertFalse(viewModel.showEditorOnboarding)

        viewModel.showEditorOnboardingTutorial()
        assertTrue(viewModel.showEditorOnboarding)
    }

    @Test
    fun resetEditorOnboardingForTesting_forcesShow() {
        viewModel.completeEditorOnboarding()
        viewModel.resetEditorOnboardingForTesting()
        assertTrue(viewModel.showEditorOnboarding)
    }
}
