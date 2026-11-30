package com.example.fram.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import com.example.fram.ui.settings.SettingsScreen
import com.example.fram.ui.common.LocalOpenSettings
import androidx.compose.runtime.CompositionLocalProvider
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.Space
import com.example.fram.ui.viewer.ViewerScreen

/**
 * App shell, using the standard two-level navigation structure:
 *
 *  Root NavHost (full screen)
 *   ├─ MAIN ─────────── tab host: bottom navigation + the 4 tabs (inner NavHost)
 *   ├─ BROWSE ───────── a folder / collection        ┐ pushed full screen ABOVE the
 *   ├─ SETTINGS ─────── app settings                 │ tab host: they simply have no
 *   └─ VIEWER ───────── full-screen photo viewer     ┘ bottom bar (nothing is hidden)
 *
 * Opening a folder slides a new screen over the whole tab host; Back slides it
 * away and the tabs are exactly as they were (each tab keeps its own state).
 *
 * Also owns the media permission and the background-tagging banner.
 */
@Composable
fun FramRoot(container: AppContainer) {
    val context = LocalContext.current
    val rootNav = rememberNavController()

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

    // A detail screen can ask to switch tabs (e.g. viewer -> AI tab): handled by the tab host.
    var pendingTab by remember { mutableStateOf<String?>(null) }

    // Navigation actions shared by all screens.
    val open = remember(rootNav) {
        object : Navigator {
            override fun browse(source: PhotoSource) = rootNav.navigate(Routes.browse(source))
            override fun viewer(source: PhotoSource, index: Int) = rootNav.navigate(Routes.viewer(source, index))
            override fun settings() = rootNav.navigate(Routes.SETTINGS)
            override fun back() { rootNav.popBackStack() }
            override fun tab(route: String) {
                rootNav.popBackStack(Routes.MAIN, inclusive = false)
                pendingTab = route
            }
        }
    }

    CompositionLocalProvider(LocalOpenSettings provides open::settings) {
        NavHost(
            navController = rootNav,
            startDestination = Routes.MAIN,
            modifier = Modifier.background(MaterialTheme.colorScheme.background),
            // Standard "push" motion: new screen slides in from the end, the
            // screen below shifts slightly; Back reverses it.
            enterTransition = { slideIntoContainer(SlideDirection.Start, tween(PUSH_MS)) },
            exitTransition = { slideOutOfContainer(SlideDirection.Start, tween(PUSH_MS), targetOffset = { it / 4 }) + fadeOut(tween(PUSH_MS)) },
            popEnterTransition = { slideIntoContainer(SlideDirection.End, tween(PUSH_MS), initialOffset = { it / 4 }) + fadeIn(tween(PUSH_MS)) },
            popExitTransition = { slideOutOfContainer(SlideDirection.End, tween(PUSH_MS)) },
        ) {
            // ---- level 0: tab host
            composable(Routes.MAIN) {
                MainTabs(
                    container = container,
                    access = access,
                    requestAccess = requestAccess,
                    open = open,
                    pendingTab = pendingTab,
                    onPendingTabHandled = { pendingTab = null },
                )
            }

            // ---- level 1+: full-screen destinations above the tab host
            composable(
                Routes.BROWSE,
                arguments = listOf(navArgument(Routes.ARG_SOURCE) { type = NavType.StringType }),
            ) { entry ->
                val source = PhotoSource.decode(entry.arguments?.getString(Routes.ARG_SOURCE).orEmpty())
                DetailScreen {
                    BrowseScreen(
                        source = source,
                        onBack = open::back,
                        onOpenPhoto = { i -> open.viewer(source, i) },
                    )
                }
            }
            composable(Routes.SETTINGS) {
                DetailScreen { SettingsScreen(onBack = open::back) }
            }
            composable(
                Routes.VIEWER,
                arguments = listOf(
                    navArgument(Routes.ARG_SOURCE) { type = NavType.StringType },
                    navArgument(Routes.ARG_INDEX) { type = NavType.IntType },
                ),
                // The viewer zooms in like opening a photo, rather than sliding.
                enterTransition = { fadeIn(tween(PUSH_MS)) + scaleIn(tween(PUSH_MS), initialScale = 0.92f) },
                popExitTransition = { fadeOut(tween(PUSH_MS)) + scaleOut(tween(PUSH_MS), targetScale = 0.92f) },
            ) { entry ->
                ViewerScreen(
                    source = PhotoSource.decode(entry.arguments?.getString(Routes.ARG_SOURCE).orEmpty()),
                    startIndex = entry.arguments?.getInt(Routes.ARG_INDEX) ?: 0,
                    onBack = open::back,
                    onOpenTag = { tag -> open.browse(PhotoSource.Tag(tag)) },
                    onOpenAi = { open.tab(Routes.AI) },
                )
            }
        }
    }
}

/** Navigation actions available to screens (implemented in [FramRoot]). */
interface Navigator {
    fun browse(source: PhotoSource)
    fun viewer(source: PhotoSource, index: Int)
    fun settings()
    fun back()
    /** Return to the tab host and select [route]. */
    fun tab(route: String)
}

/** Push/pop animation length. */
private const val PUSH_MS = 280

/**
 * Wrapper for full-screen destinations: opaque background (so the screen
 * below doesn't show through while sliding) and room for the system
 * navigation bar, since there's no bottom bar here.
 */
@Composable
private fun DetailScreen(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) { content() }
}

/**
 * Level 0: the four tabs with the bottom navigation bar and the tagging banner.
 * The tabs live in their own NavHost, so switching tabs keeps each tab's state
 * (scroll position, search text…), and detail screens open above all of this.
 */
@Composable
private fun MainTabs(
    container: AppContainer,
    access: MediaAccess,
    requestAccess: () -> Unit,
    open: Navigator,
    pendingTab: String?,
    onPendingTabHandled: () -> Unit,
) {
    val context = LocalContext.current
    val tabNav = rememberNavController()
    val backStack by tabNav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val progress by container.taggingManager.progress.collectAsStateWithLifecycle()

    LaunchedEffect(pendingTab) {
        if (pendingTab != null) {
            selectTab(tabNav, pendingTab)
            onPendingTabHandled()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0), // each screen handles its own insets
        bottomBar = {
            Column {
                TaggingBanner(progress, container, onStop = container.taggingManager::cancel)
                BottomBar(tabNav, route)
            }
        },
    ) { padding ->
        NavHost(
            navController = tabNav,
            startDestination = START_ROUTE, // Search
            modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
            // Switching tabs: a quick cross-fade (tabs are siblings, not a push).
            enterTransition = { fadeIn(tween(150)) },
            exitTransition = { fadeOut(tween(150)) },
        ) {
            composable(Routes.SEARCH) {
                SearchScreen(onOpenPhoto = { query, i -> open.viewer(PhotoSource.Search(query), i) })
            }
            composable(Routes.PHOTOS) {
                PhotosScreen(
                    access = access,
                    onRequestAccess = requestAccess,
                    onOpenSettings = { MediaPermission.openAppSettings(context) },
                    onOpenPhoto = { filter, i -> open.viewer(PhotoSource.All(filter), i) },
                    onOpenFolder = { id -> open.browse(PhotoSource.Folder(id)) },
                )
            }
            composable(Routes.COLLECTIONS) {
                CollectionsScreen(
                    onOpenCollection = { key -> open.browse(PhotoSource.Smart(key)) },
                    onOpenKind = { filter -> open.browse(PhotoSource.All(filter)) },
                )
            }
            composable(Routes.AI) { AiSettingsScreen() }
        }
    }
}

@Composable
private fun BottomBar(tabNav: NavHostController, currentRoute: String?) {
    NavigationBar(containerColor = FramColors.Surface) {
        TopLevel.entries.forEach { dest ->
            NavigationBarItem(
                selected = currentRoute == dest.route,
                onClick = { selectTab(tabNav, dest.route) },
                icon = { Icon(painterResource(dest.icon), contentDescription = null) },
                label = { Text(stringResource(dest.label)) },
            )
        }
    }
}

/** Standard bottom-nav behaviour: single copy per tab, state saved/restored. */
private fun selectTab(tabNav: NavHostController, route: String) {
    tabNav.navigate(route) {
        popUpTo(tabNav.graph.findStartDestination().id) { saveState = true }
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
