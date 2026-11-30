package com.example.fram.ui.common

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.fram.data.model.CollectionKind
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.example.fram.R
import com.example.fram.data.model.LayoutPrefs
import com.example.fram.data.model.Photo
import com.example.fram.data.model.PhotoCollection
import com.example.fram.data.model.ViewMode
import com.example.fram.domain.Tags
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.Space

/*
 * Lazy grids for photos and collections. One LazyVerticalGrid handles both
 * grid and list modes (list = 1 span with a row layout), with stable keys and
 * content types so Compose reuses item slots efficiently while scrolling.
 */

private fun LayoutPrefs.spans(): Int = if (viewMode == ViewMode.LIST) 1 else gridColumns

/**
 * Grid / list of photos with optional multi-select.
 *
 * Selection: long-press an item to start selecting ([onPhotoLongClick]);
 * while [selectedIds] is non-empty, taps should toggle selection (the caller
 * decides in [onPhotoClick]). Selected items show a check and shrink slightly.
 *
 * @param header optional full-width item(s) rendered above the photos.
 */
@Composable
fun PhotoGrid(
    photos: List<Photo>,
    prefs: LayoutPrefs,
    onPhotoClick: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedIds: Set<Long> = emptySet(),
    onPhotoLongClick: ((index: Int) -> Unit)? = null,
    header: (LazyGridScope.() -> Unit)? = null,
) {
    val formatDate = rememberDateFormatter()
    val isList = prefs.viewMode == ViewMode.LIST
    val selecting = selectedIds.isNotEmpty()
    LazyVerticalGrid(
        columns = GridCells.Fixed(prefs.spans()),
        state = rememberLazyGridState(),
        contentPadding = PaddingValues(Space.gridGap),
        modifier = modifier.fillMaxSize(),
    ) {
        header?.invoke(this)
        itemsIndexed(
            items = photos,
            key = { _, p -> p.id },
            contentType = { _, _ -> if (isList) 1 else 0 },
        ) { index, photo ->
            val selected = photo.id in selectedIds
            val onLong = onPhotoLongClick?.let { { it(index) } }
            if (isList) {
                PhotoRow(photo, formatDate, selecting, selected, onClick = { onPhotoClick(index) }, onLongClick = onLong)
            } else {
                PhotoCell(photo, selecting, selected, onClick = { onPhotoClick(index) }, onLongClick = onLong)
            }
        }
    }
}

/** Full-width header helper for [PhotoGrid]. */
fun LazyGridScope.fullWidth(key: Any, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = "header") { content() }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoCell(
    photo: Photo,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    // Selected cells shrink a little so the selection reads at a glance.
    val inset by animateDpAsState(if (selected) 10.dp else 0.dp, label = "selectInset")
    Box(
        Modifier
            .padding(Space.gridGap)
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else FramColors.Background)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Thumbnail(
            model = photo.thumbnailModel(),
            modifier = Modifier
                .fillMaxSize()
                .padding(inset)
                .clip(MaterialTheme.shapes.small),
        )
        if (photo.isVideo) {
            VideoBadge(photo.durationMs, Modifier.align(Alignment.BottomStart).padding(6.dp + inset))
        }
        if (selecting) {
            SelectionMark(selected, Modifier.align(Alignment.TopStart).padding(6.dp))
        } else if (!photo.aiTagged && photo.tags.isEmpty()) {
            // Marker: not processed by the AI yet and no manual tags.
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(FramColors.OnSurfaceVariant)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoRow(
    photo: Photo,
    formatDate: (Long) -> String,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else FramColors.Background)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            SelectionMark(selected)
            Spacer(Modifier.width(Space.s))
        }
        Box {
            Thumbnail(photo.thumbnailModel(), Modifier.size(Space.listThumb).clip(MaterialTheme.shapes.small))
            if (photo.isVideo) VideoBadge(photo.durationMs, Modifier.align(Alignment.BottomStart).padding(4.dp))
        }
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f)) {
            Text(photo.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (photo.tags.isNotEmpty()) {
                Text(
                    photo.tags.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(formatDate(photo.dateTaken), style = MaterialTheme.typography.labelMedium, color = FramColors.OnSurfaceVariant)
        }
    }
}

/** Round check shown on every item while selecting (filled when selected). */
@Composable
private fun SelectionMark(selected: Boolean, modifier: Modifier = Modifier) {
    Icon(
        painterResource(if (selected) R.drawable.ic_check_circle else R.drawable.ic_circle_outline),
        contentDescription = null,
        tint = if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.White,
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color(0x55000000)),
    )
}

/**
 * One card in an album-style grid: a tag collection or a source folder.
 * Lets both screens share the same card / row UI.
 */
data class AlbumItem(
    val key: String,
    val title: String,
    val count: Int,
    val cover: Photo,
    val previews: List<Photo>,
    /** Optional second line, e.g. "12 videos". */
    val subtitle: String? = null,
    /** Hidden by the user in FRAM: drawn dimmed with an eye-off mark. */
    val isHidden: Boolean = false,
    /** Folder or collection: each gets its own recognisable look. */
    val style: AlbumStyle = AlbumStyle.FOLDER,
    /** Small badge icon on collections (category / event / topic). */
    @DrawableRes val badge: Int? = null,
)

/**
 * Visual style of an album card, so a folder never looks like a collection
 * (and neither looks like a single photo):
 *  - FOLDER: folder silhouette (tab on top, framed cover) + folder icon;
 *  - COLLECTION: stacked "album" with accent cards behind + kind badge.
 */
enum class AlbumStyle { FOLDER, COLLECTION }

/** A titled group of album cards (e.g. "Categories", "Events"). */
data class AlbumSection(val title: String?, val items: List<AlbumItem>)

/**
 * Smart collections grouped into titled sections, as album cards (grid) or
 * mosaic rows (list). Long-press offers Hide / Unhide when [onToggleHidden] is given.
 */
@Composable
fun CollectionGrid(
    sections: List<Pair<String, List<PhotoCollection>>>,
    prefs: LayoutPrefs,
    onClick: (PhotoCollection) -> Unit,
    modifier: Modifier = Modifier,
    onToggleHidden: ((PhotoCollection) -> Unit)? = null,
    header: (LazyGridScope.() -> Unit)? = null,
) {
    val byKey = sections.flatMap { it.second }.associateBy { it.key }
    SectionedAlbumGrid(
        sections = sections.map { (title, cols) ->
            AlbumSection(title, cols.map {
                AlbumItem(
                    it.key, it.title, it.photoCount, it.cover, it.previews,
                    isHidden = it.isHidden,
                    style = AlbumStyle.COLLECTION,
                    badge = when (it.kind) {
                        CollectionKind.CATEGORY -> R.drawable.ic_category
                        CollectionKind.EVENT -> R.drawable.ic_event
                        CollectionKind.TOPIC -> R.drawable.ic_tag
                    },
                )
            })
        },
        prefs = prefs,
        onClick = { item -> byKey[item.key]?.let(onClick) },
        modifier = modifier,
        hideLabel = R.string.action_hide_collection,
        unhideLabel = R.string.action_unhide_collection,
        onToggleHidden = onToggleHidden?.let { toggle -> { item -> byKey[item.key]?.let(toggle) } },
        header = header,
    )
}

/** Single-section convenience overload (Folders view). */
@Composable
fun AlbumGrid(
    items: List<AlbumItem>,
    prefs: LayoutPrefs,
    onClick: (AlbumItem) -> Unit,
    modifier: Modifier = Modifier,
    @StringRes hideLabel: Int = R.string.action_hide_folder,
    @StringRes unhideLabel: Int = R.string.action_unhide_folder,
    onToggleHidden: ((AlbumItem) -> Unit)? = null,
    header: (LazyGridScope.() -> Unit)? = null,
) = SectionedAlbumGrid(
    sections = listOf(AlbumSection(null, items)),
    prefs = prefs,
    onClick = onClick,
    modifier = modifier,
    hideLabel = hideLabel,
    unhideLabel = unhideLabel,
    onToggleHidden = onToggleHidden,
    header = header,
)

/**
 * Generic album grid: cover cards in grid mode, mosaic rows in list mode.
 *
 * @param onToggleHidden when set, long-pressing a card opens a menu with
 *        Hide ([hideLabel]) or Unhide ([unhideLabel]).
 */
@Composable
fun SectionedAlbumGrid(
    sections: List<AlbumSection>,
    prefs: LayoutPrefs,
    onClick: (AlbumItem) -> Unit,
    modifier: Modifier = Modifier,
    @StringRes hideLabel: Int = R.string.action_hide_folder,
    @StringRes unhideLabel: Int = R.string.action_unhide_folder,
    onToggleHidden: ((AlbumItem) -> Unit)? = null,
    header: (LazyGridScope.() -> Unit)? = null,
) {
    val isList = prefs.viewMode == ViewMode.LIST
    LazyVerticalGrid(
        columns = GridCells.Fixed(prefs.spans()),
        contentPadding = PaddingValues(Space.xs),
        modifier = modifier.fillMaxSize(),
    ) {
        header?.invoke(this)
        sections.forEach { section ->
        if (section.title != null && section.items.isNotEmpty()) {
            fullWidth("section-${section.title}") { SectionTitle(section.title) }
        }
        itemsIndexed(
            items = section.items,
            key = { _, a -> a.key },
            contentType = { _, _ -> if (isList) 1 else 0 },
        ) { _, a ->
            var menuOpen by remember { mutableStateOf(false) }
            val onLongClick: (() -> Unit)? = onToggleHidden?.let { { menuOpen = true } }
            Box {
                if (isList) AlbumRow(a, onClick = { onClick(a) }, onLongClick = onLongClick)
                else AlbumCard(a, onClick = { onClick(a) }, onLongClick = onLongClick)

                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (a.isHidden) unhideLabel else hideLabel)) },
                        leadingIcon = {
                            FramIcon(if (a.isHidden) R.drawable.ic_visibility else R.drawable.ic_visibility_off, null)
                        },
                        onClick = {
                            menuOpen = false
                            onToggleHidden?.invoke(a)
                        },
                    )
                }
            }
        }
        }
    }
}

/** Small uppercase heading between album sections. */
@Composable
fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = FramColors.OnSurfaceVariant,
        modifier = Modifier.padding(start = Space.s, top = Space.m, bottom = Space.xs),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumCard(a: AlbumItem, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    Column(
        Modifier
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .alpha(if (a.isHidden) HIDDEN_ALPHA else 1f)
            .padding(Space.xs)
    ) {
        Box {
            when (a.style) {
                AlbumStyle.FOLDER -> FolderThumb(a, Modifier.fillMaxWidth())
                AlbumStyle.COLLECTION -> StackThumb(a, Modifier.fillMaxWidth())
            }
            if (a.isHidden) HiddenMark(Modifier.align(Alignment.TopEnd).padding(Space.m))
        }
        Spacer(Modifier.height(Space.s))
        AlbumTitle(a)
        Text(
            albumSubtitle(a),
            style = MaterialTheme.typography.labelMedium,
            color = FramColors.OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = Space.s),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumRow(a: AlbumItem, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .alpha(if (a.isHidden) HIDDEN_ALPHA else 1f)
            .padding(Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (a.style) {
            AlbumStyle.FOLDER -> FolderThumb(a, Modifier.width(Space.listThumb), compact = true)
            AlbumStyle.COLLECTION -> StackThumb(a, Modifier.width(Space.listThumb), compact = true)
        }
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f)) {
            AlbumTitle(a)
            Text(albumSubtitle(a), style = MaterialTheme.typography.labelMedium, color = FramColors.OnSurfaceVariant)
        }
        if (a.isHidden) HiddenMark(Modifier.padding(end = Space.s))
        FramIcon(R.drawable.ic_chevron_right, null, Modifier.size(20.dp))
    }
}

/** Title with a small type icon: folder icon for folders, kind icon (accent) for collections. */
@Composable
private fun AlbumTitle(a: AlbumItem) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val (icon, tint) = when (a.style) {
            AlbumStyle.FOLDER -> R.drawable.ic_folder to FramColors.OnSurfaceVariant
            AlbumStyle.COLLECTION -> (a.badge ?: R.drawable.ic_collections) to MaterialTheme.colorScheme.primary
        }
        Icon(painterResource(icon), null, Modifier.size(16.dp), tint = tint)
        Spacer(Modifier.width(6.dp))
        Text(a.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Folder silhouette: a tab on the top-left and a frame around the cover,
 * in a neutral colour (folders are "where files live").
 */
@Composable
private fun FolderThumb(a: AlbumItem, modifier: Modifier, compact: Boolean = false) {
    val frame = FramColors.SurfaceContainerHigh
    val tabHeight = if (compact) 5.dp else 10.dp
    val radius = if (compact) 6.dp else 12.dp
    val inset = if (compact) 2.dp else 4.dp
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth(0.42f)
                .height(tabHeight)
                .clip(RoundedCornerShape(topStart = radius, topEnd = radius))
                .background(frame)
        )
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(if (compact) 1.15f else 1.1f)
                .clip(RoundedCornerShape(topStart = 0.dp, topEnd = radius, bottomEnd = radius, bottomStart = radius))
                .background(frame)
                .padding(inset)
        ) {
            Thumbnail(a.cover.thumbnailModel(), Modifier.fillMaxSize().clip(RoundedCornerShape(radius - inset)))
        }
    }
}

/**
 * Album stack: two accent-tinted cards peek out behind the cover, plus a
 * badge for the collection kind (collections are "groups of memories").
 */
@Composable
private fun StackThumb(a: AlbumItem, modifier: Modifier, compact: Boolean = false) {
    val back1 = MaterialTheme.colorScheme.primaryContainer
    val back2 = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val peek = if (compact) 3.dp else 6.dp
    val radius = if (compact) 6.dp else 14.dp
    Box(modifier.padding(top = peek * 2)) {
        // Back cards (drawn first, offset upwards and narrower).
        Box(
            Modifier
                .matchParentSize()
                .padding(horizontal = if (compact) 8.dp else 16.dp)
                .offset(y = -peek * 2)
                .clip(RoundedCornerShape(radius))
                .background(back2)
        )
        Box(
            Modifier
                .matchParentSize()
                .padding(horizontal = if (compact) 4.dp else 8.dp)
                .offset(y = -peek)
                .clip(RoundedCornerShape(radius))
                .background(back1)
        )
        Thumbnail(
            a.cover.thumbnailModel(),
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(radius)),
        )
        if (!compact && a.badge != null) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(Space.s)
                    .clip(CircleShape)
                    .background(androidx.compose.ui.graphics.Color(0x99000000))
                    .padding(5.dp)
            ) {
                Icon(painterResource(a.badge), null, Modifier.size(14.dp), tint = androidx.compose.ui.graphics.Color.White)
            }
        }
    }
}

/** Small eye-off badge on cards the user hid. */
@Composable
private fun HiddenMark(modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(CircleShape)
            .background(androidx.compose.ui.graphics.Color(0x99000000))
            .padding(4.dp)
    ) {
        FramIcon(R.drawable.ic_visibility_off, null, Modifier.size(14.dp))
    }
}

private const val HIDDEN_ALPHA = 0.5f

@Composable
private fun albumSubtitle(a: AlbumItem): String {
    val count = pluralStringResource(R.plurals.item_count, a.count, a.count)
    return if (a.subtitle != null) "$count · ${a.subtitle}" else count
}

/** 2x2 preview of up to four photos. */
@Composable
private fun Mosaic(photos: List<Photo>, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (row in 0..1) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (col in 0..1) {
                    Thumbnail(
                        photos.getOrNull(row * 2 + col)?.thumbnailModel(),
                        Modifier.weight(1f).fillMaxSize().clip(MaterialTheme.shapes.extraSmall),
                    )
                }
            }
        }
    }
}

/** Small pill with a play icon and duration, shown on video thumbnails. */
@Composable
fun VideoBadge(durationMs: Long, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(androidx.compose.ui.graphics.Color(0x99000000))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FramIcon(R.drawable.ic_play, null, Modifier.size(12.dp))
        if (durationMs > 0) {
            Spacer(Modifier.width(2.dp))
            Text(formatDuration(durationMs), style = MaterialTheme.typography.labelSmall, color = androidx.compose.ui.graphics.Color.White)
        }
    }
}

/** 75_000 ms -> "1:15", 3_725_000 ms -> "1:02:05". */
fun formatDuration(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
