package com.example.fram.ui.splash

import android.content.Context
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fram.R
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope

/** How long the splash stays on screen. */
const val SPLASH_DURATION_MS = 2_000L

/**
 * Launch splash: FRAM wordmark + tagline, creator credit and version at the
 * bottom. Calls [onFinished] after [SPLASH_DURATION_MS].
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    val version = remember(context) { appVersion(context) }

    // Gentle entrance: fade + slight scale-up of the logo, then the credits.
    val logo = remember { Animatable(0f) }
    val credits = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        coroutineScope {
            launch { logo.animateTo(1f, tween(700)) }
            launch {
                delay(350)
                credits.animateTo(1f, tween(600))
            }
        }
        delay(SPLASH_DURATION_MS - 700)
        onFinished()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(FramColors.Background),
    ) {
        Column(
            Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    alpha = logo.value
                    val scale = 0.92f + 0.08f * logo.value
                    scaleX = scale
                    scaleY = scale
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                painterResource(R.drawable.ic_ai),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
            Spacer(Modifier.height(Space.m))
            Text(
                stringResource(R.string.app_name),
                fontSize = 56.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 14.sp,
                color = FramColors.OnSurface,
                // Letter spacing adds trailing space; nudge to keep it optically centred.
                modifier = Modifier.padding(start = 14.dp),
            )
            Spacer(Modifier.height(Space.s))
            Text(
                stringResource(R.string.splash_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = FramColors.OnSurfaceVariant,
            )
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = Space.xl)
                .alpha(credits.value),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                stringResource(R.string.splash_creator, stringResource(R.string.creator_name)),
                style = MaterialTheme.typography.labelLarge,
                color = FramColors.OnSurface,
            )
            Text(
                stringResource(R.string.splash_version, version),
                style = MaterialTheme.typography.labelMedium,
                color = FramColors.OnSurfaceVariant,
            )
        }
    }
}

/** "1.0 (1)" from the installed package. */
private fun appVersion(context: Context): String = try {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
    else @Suppress("DEPRECATION") info.versionCode.toLong()
    "${info.versionName} ($code)"
} catch (e: Exception) {
    "?"
}
