package com.animation.libelulart

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.animation.libelulart.ui.AnimationScreen
import com.animation.libelulart.ui.home.HomeScreen
import com.animation.libelulart.ui.theme.LibelulArtTheme
import com.animation.libelulart.viewmodel.AnimationViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: AnimationViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Fullscreen immersive mode
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        setContent {
            // Sprint4 U-2: observe AppSettings for real light/dark/system theme.
            val settings = viewModel.appSettings
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val darkTheme = when (settings.themeMode) {
                com.animation.libelulart.data.AppSettings.ThemeMode.SYSTEM -> systemDark
                com.animation.libelulart.data.AppSettings.ThemeMode.DARK -> true
                com.animation.libelulart.data.AppSettings.ThemeMode.LIGHT -> false
            }
            LibelulArtTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor,
                highContrast = settings.highContrast,
                fontScaleBoost = settings.fontScaleBoost
            ) {
                var showHome by rememberSaveable { mutableStateOf(true) }

                if (showHome) {
                    HomeScreen(
                        viewModel = viewModel,
                        onOpenEditor = { showHome = false },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    AnimationScreen(
                        viewModel = viewModel,
                        onHomeClick = {
                            viewModel.stopPlayback()
                            viewModel.exitProjectCleanlyAsync()
                            showHome = true
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.stopPlayback()
        viewModel.persistForBackground()
    }
}