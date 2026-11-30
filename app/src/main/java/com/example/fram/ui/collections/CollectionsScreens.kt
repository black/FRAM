package com.example.fram.ui.collections

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fram.R
import com.example.fram.data.model.MediaFilter
import com.example.fram.data.model.Photo
import com.example.fram.domain.Tags
import com.example.fram.ui.PhotoSource
import com.example.fram.ui.common.CollectionGrid
import com.example.fram.ui.common.EmptyState
import com.example.fram.ui.common.FramTopBar
import com.example.fram.ui.common.LayoutActions
import com.example.fram.data.model.CollectionKind
import com.example.fram.domain.SmartCollections
import com.example.fram.ui.selection.SelectionTopBar
import com.example.fram.ui.selection.rememberSelection
import com.example.fram.ui.common.ShowHiddenAction
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.example.fram.ui.common.PhotoGrid
import com.example.fram.ui.common.Thumbnail
import com.example.fram.ui.common.fullWidth
import com.example.fram.ui.common.rememberAppContainer
import com.example.fram.ui.common.thumbnailModel
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Collections tab:
 *  - two built-in collections at the top: all Images and all Videos;
 *  - below them, auto-generated collections (one per shared tag), which
 *    update by themselves as items get tagged.
 */
@Composable
fun CollectionsScreen(onOpenCollection: (key: String) -> Unit, onOpenKind: (MediaFilter) -> Unit) {
    val c = rememberAppContainer()
    val collections by c.library.collections.collectAsStateWithLifecycle()
    val photos by c.library.photos.collectAsStateWithLifecycle()
    val hiddenCount by c.library.hiddenCount.collectAsStateWithLifecycle()
    val showHidden by c.settings.showHidden.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val layout by c.settings.collectionLayout.collectAsStateWithLifecycle()

    // Group smart collections into sections, in this order.
    val sectionTitles = mapOf(
        CollectionKind.CATEGORY to stringResource(R.string.section_categories),
        CollectionKind.EVENT to stringResource(R.string.section_events),
        CollectionKind.TOPIC to stringResource(R.string.section_topics),
    )
    val sections = remember(collections, sectionTitles) {
        CollectionKind.entries.map { kind -> sectionTitles.getValue(kind) to collections.filter { it.kind == kind } }
            .filter { it.second.isNotEmpty() }
    }

    // First image / first video + counts for the two media-type cards.
    val kinds = remember(photos) {
        val images = photos.filter { !it.isVideo }
        val videos = photos.filter { it.isVideo }
        KindSummary(images.size, images.firstOrNull(), videos.size, videos.firstOrNull())
    }

    Column {
        FramTopBar(
            title = stringResource(R.string.nav_collections),
            actions = {
                ShowHiddenAction(hiddenCount, showHidden) { c.settings.setShowHidden(!showHidden) }
                LayoutActions(layout, c.settings::setCollectionLayout)
            },
        )
        CollectionGrid(
            sections = sections,
            prefs = layout,
            onClick = { onOpenCollection(it.key) },
            // Long-press: hide / unhide this collection inside FRAM.
            onToggleHidden = { col ->
                c.settings.setCollectionHidden(col.key, !col.isHidden)
                if (!col.isHidden && !showHidden) {
                    Toast.makeText(context, R.string.hidden_toast, Toast.LENGTH_SHORT).show()
                }
            },
            header = {
                fullWidth("kinds") {
                    Row(
                        Modifier.padding(Space.xs),
                        horizontalArrangement = Arrangement.spacedBy(Space.s),
                    ) {
                        KindCard(
                            title = stringResource(R.string.kind_images),
                            count = kinds.imageCount,
                            cover = kinds.imageCover,
                            onClick = { onOpenKind(MediaFilter.IMAGES) },
                            modifier = Modifier.weight(1f),
                        )
                        KindCard(
                            title = stringResource(R.string.kind_videos),
                            count = kinds.videoCount,
                            cover = kinds.videoCover,
                            onClick = { onOpenKind(MediaFilter.VIDEOS) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (collections.isEmpty()) {
                    fullWidth("empty") {
                        Box(Modifier.height(320.dp)) {
                            EmptyState(
                                icon = R.drawable.ic_collections,
                                title = stringResource(R.string.empty_collections_title),
                                body = stringResource(R.string.empty_collections_body),
                            )
                        }
                    }
                }
            },
        )
    }
}

private data class KindSummary(val imageCount: Int, val imageCover: Photo?, val videoCount: Int, val videoCover: Photo?)

/** Card for the built-in Images / Videos collections. */
@Composable
private fun KindCard(title: String, count: Int, cover: Photo?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(Space.xs)
    ) {
        // Same "stacked album" accent as other collections, wide format.
        Box(Modifier.padding(top = 8.dp)) {
            Box(
                Modifier.matchParentSize().padding(horizontal = 10.dp).offset(y = (-8).dp)
                    .clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.primaryContainer)
            )
            Thumbnail(cover?.thumbnailModel(), Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(MaterialTheme.shapes.medium))
        }
        Spacer(Modifier.height(Space.s))
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            pluralStringResource(R.plurals.item_count, count, count),
            style = MaterialTheme.typography.labelMedium,
            color = FramColors.OnSurfaceVariant,
        )
    }
}

/**
 * A list of media described by [source]: a tag collection, or the built-in
 * Images / Videos collections. Live: edits elsewhere update it immediately.
 */
@Composable
fun BrowseScreen(source: PhotoSource, onBack: () -> Unit, onOpenPhoto: (index: Int) -> Unit) {
    val c = rememberAppContainer()
    val itemsFlow = remember(source) {
        c.library.photos.map { source.resolve(it) }.flowOn(Dispatchers.Default)
    }
    val items by itemsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val layout by c.settings.photoLayout.collectAsStateWithLifecycle()

    val title = when (source) {
        is PhotoSource.Tag -> Tags.display(source.tag)
        is PhotoSource.All -> when (source.filter) {
            MediaFilter.IMAGES -> stringResource(R.string.kind_images)
            MediaFilter.VIDEOS -> stringResource(R.string.kind_videos)
            MediaFilter.ALL -> stringResource(R.string.nav_photos)
        }
        is PhotoSource.Search -> source.query.trim()
        // Smart collection: use its built title (events include their name), else derive one.
        is PhotoSource.Smart -> c.library.collections.value.firstOrNull { it.key == source.key }?.title
            ?: SmartCollections.titleFor(source.key, items)
        // Folder name comes from its items (bucket name reported by Android).
        is PhotoSource.Folder -> items.firstOrNull()?.folderName?.ifBlank { null }
            ?: com.example.fram.domain.FolderBuilder.UNKNOWN_FOLDER
    }

    val selection = rememberSelection()

    Column {
        if (selection.active) {
            SelectionTopBar(selection, items)
        } else FramTopBar(
            title = title,
            onBack = onBack,
            actions = { LayoutActions(layout, c.settings::setPhotoLayout) },
        )
        PhotoGrid(
            photos = items,
            prefs = layout,
            selectedIds = selection.ids,
            onPhotoClick = { i -> if (selection.active) selection.toggle(items[i].id) else onOpenPhoto(i) },
            onPhotoLongClick = { i -> selection.toggle(items[i].id) },
        )
    }
}
