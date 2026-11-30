package com.example.fram.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.fram.AppContainer
import com.example.fram.R
import com.example.fram.ai.TaggingManager
import com.example.fram.data.model.AiState
import com.example.fram.ui.collections.BrowseScreen
import com.example.fram.ui.collections.CollectionsScreen
import com.example.fram.ui.common.MediaAccess
import com.example.fram.ui.common.MediaPermission
import com.example.fram.ui.photos.PhotosScreen
import com.example.fram.ui.search.SearchScreen
import com.example.fram.ui.settings.AiSettingsScreen
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.Space
import com.example.fram.ui.viewer.ViewerScreen

/**
 * App shell: navigation host, bottom bar, tagging banner and media permission.
 */
@Composable
fun FramRoot(container: AppContainer) {
    val context = LocalContext.current
    val nav = rememberNavController()

    // ---- media permission
    var access by remember { mutableStateOf(MediaPermission.access(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        access = MediaPermission.access(context)
        // Always re-scan: with partial access the selected set may have changed.
        if (access != MediaAccess.NONE) container.syncAndAutoTag(force = true)
    }
    // Also used to "select more / allow all" when access is partial.
    val requestAccess = { permissionLauncher.launch(MediaPermission.required) }

    // Ask on first launch, and once more whenever the app starts needing a new
    // permission (e.g. videos were added in a later version).
    LaunchedEffect(Unit) {
        val settings = container.settings
        val outdated = settings.askedMediaPermissionVersion < MediaPermission.VERSION
        if (access == MediaAccess.NONE || (access != MediaAccess.FULL && outdated)) {
            settings.askedMediaPermissionVersion = MediaPermission.VERSION
            requestAccess()
        }
    }

    // Re-check access and pick up new photos whenever the app comes to the foreground
    // (the user may have changed the permission in system settings).
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        access = MediaPermission.access(context)
        if (access != MediaAccess.NONE) container.syncAndAutoTag()
    }

    // ---- chrome visibility
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val immersive = route == Routes.VIEWER
    val progress by container.taggingManager.progress.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0), // each screen handles its own insets
        bottomBar = {
            if (!immersive) {
                Column {
                    TaggingBanner(progress, container, onStop = container.taggingManager::cancel)
                    BottomBar(nav, route)
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Routes.PHOTOS,
            modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
            // Short fades keep navigation snappy.
            enterTransition = { fadeIn(tween(150)) },
            exitTransition = { fadeOut(tween(150)) },
        ) {
            composable(Routes.PHOTOS) {
                PhotosScreen(
                    access = access,
                    onRequestAccess = requestAccess,
                    onOpenSettings = { MediaPermission.openAppSettings(context) },
                    onOpenPhoto = { filter, i -> nav.navigate(Routes.viewer(PhotoSource.All(filter), i)) },
                    onOpenFolder = { id -> nav.navigate(Routes.browse(PhotoSource.Folder(id))) },
                )
            }
            composable(Routes.COLLECTIONS) {
                CollectionsScreen(
                    onOpenTag = { tag -> nav.navigate(Routes.collection(tag)) },
                    onOpenKind = { filter -> nav.navigate(Routes.browse(PhotoSource.All(filter))) },
                )
            }
            composable(Routes.SEARCH) {
                SearchScreen(onOpenPhoto = { query, i -> nav.navigate(Routes.viewer(PhotoSource.Search(query), i)) })
            }
            composable(Routes.AI) { AiSettingsScreen() }

            composable(
                Routes.BROWSE,
                arguments = listOf(navArgument(Routes.ARG_SOURCE) { type = NavType.StringType }),
            ) { entry ->
                val source = PhotoSource.decode(entry.arguments?.getString(Routes.ARG_SOURCE).orEmpty())
                BrowseScreen(
                    source = source,
                    onBack = { nav.popBackStack() },
                    onOpenPhoto = { i -> nav.navigate(Routes.viewer(source, i)) },
                )
            }

            composable(
                Routes.VIEWER,
                arguments = listOf(
                    navArgument(Routes.ARG_SOURCE) { type = NavType.StringType },
                    navArgument(Routes.ARG_INDEX) { type = NavType.IntType },
                ),
            ) { entry ->
                ViewerScreen(
                    source = PhotoSource.decode(entry.arguments?.getString(Routes.ARG_SOURCE).orEmpty()),
                    startIndex = entry.arguments?.getInt(Routes.ARG_INDEX) ?: 0,
                    onBack = { nav.popBackStack() },
                    onOpenTag = { tag -> nav.navigate(Routes.collection(tag)) },
                    onOpenAi = { navigateTopLevel(nav, Routes.AI) },
                )
            }
        }
    }
}

@Composable
private fun BottomBar(nav: NavHostController, currentRoute: String?) {
    NavigationBar(containerColor = FramColors.Surface) {
        TopLevel.entries.forEach { dest ->
            NavigationBarItem(
                selected = currentRoute == dest.route,
                onClick = { navigateTopLevel(nav, dest.route) },
                icon = { Icon(painterResource(dest.icon), contentDescription = null) },
                label = { Text(stringResource(dest.label)) },
            )
        }
    }
}

/** Standard bottom-nav behaviour: single copy per tab, state saved/restored. */
private fun navigateTopLevel(nav: NavHostController, route: String) {
    nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Thin progress strip shown while the AI tags in the background.
 * Shows LIBRARY-wide progress (tagged / total), so after an app restart it
 * visibly continues where it stopped instead of appearing to start over.
 */
@Composable
private fun TaggingBanner(progress: TaggingManager.Progress, container: AppContainer, onStop: () -> Unit) {
    AnimatedVisibility(visible = progress.isRunning) {
        // Collected here (not in the root) so per-photo updates only recompose the banner.
        val photos by container.repository.photos.collectAsStateWithLifecycle()
        val total = photos.size
        val processed = remember(photos) { photos.count { it.aiState != AiState.PENDING } }
        Surface(color = FramColors.Surface) {
            Column {
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else processed.toFloat() / total },
                    modifier = Modifier.fillMaxWidth(),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                Row(
                    Modifier.padding(start = Space.m, end = Space.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_ai), null,
                        Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(Space.s))
                    Text(
                        stringResource(R.string.tagging_progress, processed, total) +
                            (progress.lastPhotoMs?.let { " · " + stringResource(R.string.tagging_speed, it / 1000f) } ?: ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = FramColors.OnSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onStop) { Text(stringResource(R.string.ai_stop)) }
                }
            }
        }
    }
}
