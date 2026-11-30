package com.example.fram.ui.photos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.fram.data.model.MediaFilter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fram.R
import com.example.fram.ui.common.EmptyState
import com.example.fram.ui.common.FramIcon
import com.example.fram.ui.common.FramTopBar
import com.example.fram.ui.common.LayoutActions
import com.example.fram.ui.common.MediaAccess
import com.example.fram.ui.common.PhotoGrid
import com.example.fram.ui.common.AlbumGrid
import androidx.compose.runtime.LaunchedEffect
import com.example.fram.ui.selection.SelectionTopBar
import com.example.fram.ui.selection.rememberSelection
import com.example.fram.ui.common.MediaPermission
import com.example.fram.ui.common.fullWidth
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.fram.ui.common.ShowHiddenAction
import android.widget.Toast
import com.example.fram.ui.common.AlbumItem
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.example.fram.ui.common.rememberAppContainer
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.Space

/** What the Home tab shows. */
enum class HomeView { FOLDERS, IMAGES, VIDEOS }

/**
 * Home screen with three views:
 *  - Folders: the library grouped by source folder (Camera, WhatsApp Images,
 *    Download, Instagram, Movies...), like a gallery app;
 *  - Images / Videos: every image or video, newest first.
 * Pull to refresh re-scans the library (and auto-tags new items if enabled).
 *
 * With limited ("Select photos") access a banner explains why photos are
 * missing and lets the user pick more or allow the whole library.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotosScreen(
    access: MediaAccess,
    onRequestAccess: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPhoto: (filter: MediaFilter, index: Int) -> Unit,
    onOpenFolder: (folderId: String) -> Unit,
) {
    val c = rememberAppContainer()
    // Visible library: folders hidden in FRAM are left out (unless shown).
    val all by c.library.photos.collectAsStateWithLifecycle()
    val folders by c.library.folders.collectAsStateWithLifecycle()
    val hiddenCount by c.library.hiddenCount.collectAsStateWithLifecycle()
    val showHidden by c.settings.showHidden.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Hidden-on-device folders: prompt until enabled + granted (or dismissed).
    val includeDeviceHidden by c.settings.includeDeviceHidden.collectAsStateWithLifecycle()
    val promptDismissed by c.settings.hiddenPromptDismissed.collectAsStateWithLifecycle()
    var hasAllFilesAccess by remember { mutableStateOf(c.hiddenScanner.hasAccess()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val granted = c.hiddenScanner.hasAccess()
        // Just came back from the settings page with access: scan right away.
        if (granted && !hasAllFilesAccess && c.settings.includeDeviceHidden.value) c.syncAndAutoTag(force = true)
        hasAllFilesAccess = granted
    }
    val showHiddenPrompt = !(includeDeviceHidden && hasAllFilesAccess) && !promptDismissed
    // Selected view (kept across navigation and rotation). Folders first.
    var view by rememberSaveable { mutableStateOf(HomeView.FOLDERS) }
    val filter = if (view == HomeView.VIDEOS) MediaFilter.VIDEOS else MediaFilter.IMAGES
    val photos = remember(all, view) { if (view == HomeView.FOLDERS) all else all.filter(filter::matches) }
    val counts = remember(all) { all.count { !it.isVideo } to all.count { it.isVideo } }
    val syncing by c.repository.isSyncing.collectAsStateWithLifecycle()
    // Folders use the album layout; Images / Videos use the photo layout.
    val photoLayout by c.settings.photoLayout.collectAsStateWithLifecycle()
    val albumLayout by c.settings.collectionLayout.collectAsStateWithLifecycle()
    val resources = context.resources
    val hiddenOnDevice = stringResource(R.string.hidden_on_device)
    val folderItems = remember(folders, hiddenOnDevice) {
        folders.map { f ->
            AlbumItem(
                key = f.id,
                title = f.name,
                count = f.count,
                cover = f.cover,
                previews = f.previews,
                // Mixed folders show how many videos they hold.
                subtitle = listOfNotNull(
                    if (f.videoCount > 0 && f.videoCount < f.count)
                        resources.getQuantityString(R.plurals.video_count, f.videoCount, f.videoCount) else null,
                    if (f.isHiddenOnDevice) hiddenOnDevice else null,
                ).joinToString(" · ").ifEmpty { null },
                isHidden = f.isHidden,
            )
        }
    }

    // Multi-select (Images / Videos views). Cleared when switching views.
    val selection = rememberSelection()
    LaunchedEffect(view) { selection.clear() }

    Column {
        if (selection.active && view != HomeView.FOLDERS) {
            SelectionTopBar(selection, photos)
        } else FramTopBar(
            title = stringResource(R.string.nav_photos),
            actions = {
                ShowHiddenAction(hiddenCount, showHidden) { c.settings.setShowHidden(!showHidden) }
                if (view == HomeView.FOLDERS) LayoutActions(albumLayout, c.settings::setCollectionLayout)
                else LayoutActions(photoLayout, c.settings::setPhotoLayout)
            },
        )
        if (access == MediaAccess.NONE) {
            EmptyState(
                icon = R.drawable.ic_lock,
                title = stringResource(R.string.permission_title),
                body = stringResource(R.string.permission_body),
                actionText = stringResource(R.string.permission_action),
                onAction = onRequestAccess,
            )
            return@Column
        }

        // With zero visible photos the empty state below already explains it.
        if (access == MediaAccess.PARTIAL && all.isNotEmpty()) {
            LimitedAccessBanner(all.size, onSelectMore = onRequestAccess, onOpenSettings = onOpenSettings)
        }

        if (all.isNotEmpty()) {
            HomeViewChips(
                selected = view,
                folderCount = folders.size,
                imageCount = counts.first,
                videoCount = counts.second,
                onChange = { view = it },
            )
        }

        PullToRefreshBox(isRefreshing = syncing, onRefresh = { c.syncAndAutoTag() }) {
            when {
                view == HomeView.FOLDERS && folderItems.isNotEmpty() -> AlbumGrid(
                    items = folderItems,
                    prefs = albumLayout,
                    onClick = { onOpenFolder(it.key) },
                    // Prompt to include folders hidden on the device (WhatsApp Sent, Status…).
                    header = if (showHiddenPrompt) {
                        {
                            fullWidth("hidden-prompt") {
                                HiddenFoldersPrompt(
                                    waitingForAccess = includeDeviceHidden && !hasAllFilesAccess,
                                    onEnable = {
                                        c.settings.setIncludeDeviceHidden(true)
                                        if (c.hiddenScanner.hasAccess()) c.syncAndAutoTag(force = true)
                                        else MediaPermission.openAllFilesAccess(context)
                                    },
                                    onDismiss = { c.settings.setHiddenPromptDismissed(true) },
                                )
                            }
                        }
                    } else null,
                    // Long-press: hide / unhide this folder inside FRAM.
                    onToggleHidden = { item ->
                        c.settings.setFolderHidden(item.key, !item.isHidden)
                        if (!item.isHidden && !showHidden) {
                            Toast.makeText(context, R.string.hidden_toast, Toast.LENGTH_SHORT).show()
                        }
                    },
                )
                view != HomeView.FOLDERS && photos.isNotEmpty() -> PhotoGrid(
                    photos = photos,
                    prefs = photoLayout,
                    selectedIds = selection.ids,
                    // While selecting, taps toggle; otherwise they open the viewer.
                    onPhotoClick = { i ->
                        if (selection.active) selection.toggle(photos[i].id) else onOpenPhoto(filter, i)
                    },
                    onPhotoLongClick = { i -> selection.toggle(photos[i].id) },
                )
                all.isNotEmpty() -> EmptyState(
                    icon = if (view == HomeView.VIDEOS) R.drawable.ic_play else R.drawable.ic_photos,
                    title = stringResource(R.string.empty_filter),
                )
                syncing -> Unit // pull-to-refresh indicator is showing
                access == MediaAccess.PARTIAL -> EmptyState(
                    icon = R.drawable.ic_lock,
                    title = stringResource(R.string.limited_empty_title),
                    body = stringResource(R.string.limited_empty_body),
                    actionText = stringResource(R.string.limited_allow_all),
                    onAction = onRequestAccess,
                )
                else -> EmptyState(icon = R.drawable.ic_photos, title = stringResource(R.string.empty_photos))
            }
        }
    }
}

/** "Folders · Images · Videos" selector with counts. */
@Composable
private fun HomeViewChips(
    selected: HomeView,
    folderCount: Int,
    imageCount: Int,
    videoCount: Int,
    onChange: (HomeView) -> Unit,
) {
    Row(
        Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Space.m, vertical = Space.xs),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        val options = listOf(
            HomeView.FOLDERS to stringResource(R.string.filter_folders, folderCount),
            HomeView.IMAGES to stringResource(R.string.filter_images, imageCount),
            HomeView.VIDEOS to stringResource(R.string.filter_videos, videoCount),
        )
        options.forEach { (value, label) ->
            FilterChip(
                selected = selected == value,
                onClick = { onChange(value) },
                label = { Text(label) },
                shape = MaterialTheme.shapes.large,
                border = null,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = FramColors.SurfaceContainer,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        }
    }
}

/** Card at the top of Folders offering to include folders hidden on the device. */
@Composable
private fun HiddenFoldersPrompt(waitingForAccess: Boolean, onEnable: () -> Unit, onDismiss: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(Space.xs)
            .background(FramColors.Surface, MaterialTheme.shapes.medium)
            .padding(start = Space.m, top = Space.m, end = Space.s, bottom = Space.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FramIcon(R.drawable.ic_visibility_off, null, Modifier.size(18.dp))
            Spacer(Modifier.width(Space.s))
            Text(stringResource(R.string.hidden_prompt_title), style = MaterialTheme.typography.titleSmall)
        }
        Text(
            stringResource(if (waitingForAccess) R.string.hidden_needs_access else R.string.hidden_prompt_body),
            style = MaterialTheme.typography.bodySmall,
            color = if (waitingForAccess) MaterialTheme.colorScheme.error else FramColors.OnSurfaceVariant,
            modifier = Modifier.padding(top = Space.xs, end = Space.s),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.hidden_prompt_dismiss)) }
            FilledTonalButton(onClick = onEnable) {
                Text(stringResource(if (waitingForAccess) R.string.hidden_grant else R.string.hidden_prompt_action))
            }
        }
    }
}

@Composable
private fun LimitedAccessBanner(visibleCount: Int, onSelectMore: () -> Unit, onOpenSettings: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.m, vertical = Space.xs)
            .background(FramColors.Surface, MaterialTheme.shapes.medium)
            .padding(start = Space.m, top = Space.m, end = Space.s, bottom = Space.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FramIcon(R.drawable.ic_lock, null, Modifier.size(18.dp))
            Spacer(Modifier.width(Space.s))
            Text(stringResource(R.string.limited_title, visibleCount), style = MaterialTheme.typography.titleSmall)
        }
        Text(
            stringResource(R.string.limited_body),
            style = MaterialTheme.typography.bodySmall,
            color = FramColors.OnSurfaceVariant,
            modifier = Modifier.padding(top = Space.xs, end = Space.s),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.limited_settings)) }
            FilledTonalButton(onClick = onSelectMore) { Text(stringResource(R.string.limited_allow_all)) }
        }
    }
}
