package com.example.fram.ui.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import android.widget.Toast
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import com.example.fram.ui.common.thumbnailModel
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.example.fram.R
import com.example.fram.data.model.Photo
import com.example.fram.ui.PhotoSource
import com.example.fram.ui.common.AddTagDialog
import com.example.fram.ui.common.FramIcon
import com.example.fram.ui.common.TagChip
import com.example.fram.ui.common.rememberAppContainer
import com.example.fram.ui.common.rememberDateFormatter
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Full-screen photo preview.
 *  - Swipe left/right through the list it was opened from ([source]).
 *  - Tap the photo to hide / show the overlay.
 *  - Tags: tap to open its collection, ✕ to remove, "Add tag" for manual tags,
 *    "Auto-tag" to (re)run the on-device AI on this photo.
 */
@Composable
fun ViewerScreen(
    source: PhotoSource,
    startIndex: Int,
    onBack: () -> Unit,
    onOpenTag: (String) -> Unit,
    onOpenAi: () -> Unit,
) {
    val c = rememberAppContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    // Live list for this source, computed off the main thread.
    val photos by produceState<List<Photo>?>(initialValue = null, source) {
        c.library.photos
            .map { source.resolve(it) }
            .flowOn(Dispatchers.Default)
            .collect { value = it }
    }
    val list = photos ?: return // still loading (first frame)
    if (list.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, list.lastIndex)) { list.size }
    val progress by c.taggingManager.progress.collectAsStateWithLifecycle()
    var overlay by rememberSaveable { mutableStateOf(true) }
    var addingTag by remember { mutableStateOf(false) }
    val current = list.getOrNull(pager.currentPage) ?: list.last()
    val needModelMsg = stringResource(R.string.ai_select_model_first)
    val aiLabel = stringResource(R.string.nav_ai)

    // True while the visible photo is zoomed: one-finger drags then pan the
    // image instead of swiping to the next photo.
    var pagerLocked by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            key = { list[it].id },
            beyondViewportPageCount = 1, // preload neighbours for instant swipes
            userScrollEnabled = !pagerLocked,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = list[page]
            val isCurrent = page == pager.currentPage
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (item.isVideo) {
                    // Videos show their thumbnail; playback opens the system player.
                    AsyncImage(
                        model = item.thumbnailModel(),
                        contentDescription = item.tags.joinToString(),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { overlay = !overlay },
                    )
                    PlayButton(onClick = { playVideo(context, item) })
                } else {
                    // Photos: pinch to zoom, drag to pan, double-tap to zoom in / out.
                    val zoom = remember(item.id) { ZoomState() }
                    if (isCurrent) {
                        LaunchedEffect(zoom) { snapshotFlow { zoom.isZoomed }.collect { pagerLocked = it } }
                    }
                    ZoomableImage(
                        model = item.thumbnailModel(),
                        contentDescription = item.tags.joinToString(),
                        state = zoom,
                        isCurrentPage = isCurrent,
                        onTap = { overlay = !overlay },
                    )
                }
            }
        }

        // ---- top overlay
        AnimatedVisibility(overlay, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = Space.xs)
                    .padding(bottom = Space.l),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    FramIcon(R.drawable.ic_back, stringResource(R.string.action_back))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.viewer_counter, pager.currentPage + 1, list.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(end = Space.m),
                )
            }
        }

        // ---- bottom overlay
        AnimatedVisibility(overlay, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            InfoPanel(
                photo = current,
                isTagging = progress.currentPhotoId == current.id,
                onTagClick = onOpenTag,
                onRemoveTag = { tag -> scope.launch { c.repository.removeTag(current.id, tag) } },
                onAddTag = { addingTag = true },
                onAutoTag = {
                    val slug = c.settings.modelSlug.value
                    if (slug != null && c.modelService.isDownloaded(slug)) {
                        c.taggingManager.enqueue(listOf(current.id))
                    } else scope.launch {
                        val result = snackbar.showSnackbar(
                            message = needModelMsg,
                            actionLabel = aiLabel,
                        )
                        if (result == SnackbarResult.ActionPerformed) onOpenAi()
                    }
                },
            )
        }

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    if (addingTag) {
        val id = current.id
        AddTagDialog(
            onDismiss = { addingTag = false },
            onAdd = { tags -> scope.launch { c.repository.addUserTags(id, tags) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoPanel(
    photo: Photo,
    isTagging: Boolean,
    onTagClick: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    onAddTag: () -> Unit,
    onAutoTag: () -> Unit,
) {
    val formatDate = rememberDateFormatter()
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
            .navigationBarsPadding()
            .padding(horizontal = Space.m)
            .padding(top = Space.xl, bottom = Space.m),
    ) {
        Text(
            photo.name,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            buildString {
                append(formatDate(photo.dateTaken))
                if (photo.width > 0 && photo.height > 0) append(" · ${photo.width} × ${photo.height}")
            },
            style = MaterialTheme.typography.labelMedium,
            color = FramColors.OnSurfaceVariant,
        )

        Spacer(Modifier.size(Space.s))
        if (photo.tags.isEmpty()) {
            Text(stringResource(R.string.no_tags), style = MaterialTheme.typography.bodyMedium, color = FramColors.OnSurfaceVariant)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                photo.tags.forEach { tag ->
                    TagChip(tag, onClick = { onTagClick(tag) }, onRemove = { onRemoveTag(tag) })
                }
            }
        }

        Spacer(Modifier.size(Space.s))
        Row {
            FilledTonalButton(onClick = onAddTag, modifier = Modifier.weight(1f)) {
                FramIcon(R.drawable.ic_add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(Space.s))
                Text(stringResource(R.string.action_add_tag))
            }
            Spacer(Modifier.width(Space.s))
            Button(onClick = onAutoTag, enabled = !isTagging, modifier = Modifier.weight(1f)) {
                FramIcon(R.drawable.ic_ai, null, Modifier.size(18.dp))
                Spacer(Modifier.width(Space.s))
                Text(stringResource(if (isTagging) R.string.tagging_this_photo else R.string.action_auto_tag))
            }
        }
    }
}

/** Large round play button over a video thumbnail. */
@Composable
private fun PlayButton(onClick: () -> Unit) {
    Box(
        Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(Color(0x99000000))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        FramIcon(R.drawable.ic_play, stringResource(R.string.action_play), Modifier.size(40.dp))
    }
}

/**
 * Plays a video in the user's video player app (keeps FRAM free of a
 * heavy media library; the system player handles every codec/format).
 */
private fun playVideo(context: Context, item: Photo) {
    // Files from hidden folders are file:// URIs, which can't be shared with
    // other apps directly: wrap them in a content:// URI via FileProvider.
    val uri = if (item.isFromHiddenFolder) {
        FileProvider.getUriForFile(context, context.packageName + ".files", java.io.File(item.uri.path!!))
    } else item.uri
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "video/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_video_player, Toast.LENGTH_SHORT).show()
    }
}
