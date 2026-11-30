package com.example.fram

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.fram.ui.FramRoot
import com.example.fram.ui.splash.SplashScreen
import com.example.fram.ui.theme.FramTheme
import com.example.fram.ui.theme.isDark
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Single activity: branded splash, then the Compose app ([FramRoot]). */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Dark app: light (white) system bar icons on transparent bars.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            val settings = appContainer.settings
            val mode by settings.themeMode.collectAsStateWithLifecycle()
            val accent by settings.accent.collectAsStateWithLifecycle()
            val dark = mode.isDark()
            // Status / navigation bar icons: light on dark theme, dark on light theme.
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            FramTheme(mode = mode, accent = Color(accent)) {
                // Shown once per launch (not again on rotation). The library
                // loads in the background meanwhile, so the app is ready after it.
                var showSplash by rememberSaveable { mutableStateOf(savedInstanceState == null) }
                Crossfade(targetState = showSplash, animationSpec = tween(300), label = "splash") { splash ->
                    if (splash) SplashScreen(onFinished = { showSplash = false })
                    else FramRoot(appContainer)
                }
            }
        }
    }
}
