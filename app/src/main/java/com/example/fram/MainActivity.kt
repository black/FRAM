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
            FramTheme {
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
