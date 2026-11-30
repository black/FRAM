package com.example.fram.ui.selection

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fram.AppContainer
import com.example.fram.R
import com.example.fram.data.media.HiddenMediaScanner
import com.example.fram.data.model.MediaFolder
import com.example.fram.data.model.Photo
import com.example.fram.domain.Tags
import com.example.fram.ui.common.AddTagDialog
import com.example.fram.ui.common.FramIcon
import com.example.fram.ui.common.rememberAppContainer
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.Space
import kotlinx.coroutines.launch

/*
 * Multi-select for photo grids.
 *
 * Usage in a screen:
 *   val selection = rememberSelection()
 *   if (selection.active) SelectionTopBar(selection, items) else FramTopBar(...)
 *   PhotoGrid(..., selectedIds = selection.ids,
 *       onPhotoClick = { i -> if (selection.active) selection.toggle(items[i].id) else open(i) },
 *       onPhotoLongClick = { i -> selection.toggle(items[i].id) })
 */

/** Selected item ids. Survives rotation; empty = not selecting. */
@Stable
class SelectionState(initial: Set<Long> = emptySet()) {
    var ids by mutableStateOf(initial)
        private set

    val active: Boolean get() = ids.isNotEmpty()
    val count: Int get() = ids.size

    fun toggle(id: Long) {
        ids = if (id in ids) ids - id else ids + id
    }

    fun selectAll(all: Collection<Long>) {
        ids = all.toSet()
    }

    /** Drops ids that are no longer in the list (deleted / moved away). */
    fun retain(existing: Set<Long>) {
        if (ids.any { it !in existing }) ids = ids.filterTo(HashSet()) { it in existing }
    }

    fun clear() {
        ids = emptySet()
    }

    companion object {
        val Saver = Saver<SelectionState, LongArray>(
            save = { it.ids.toLongArray() },
            restore = { SelectionState(it.toSet()) },
        )
    }
}

@Composable
fun rememberSelection(): SelectionState = rememberSaveable(saver = SelectionState.Saver) { SelectionState() }

/** Which dialog is open. */
private enum class Dialog { NONE, ADD_TAGS, REMOVE_TAGS, MOVE, DELETE }

/** Work waiting for the user's answer in a system dialog (trash / write access). */
private sealed interface Pending {
    data class Delete(val items: List<Photo>) : Pending
    data class Move(val items: List<Photo>, val dir: String) : Pending
}

/**
 * Top bar shown while selecting: count, Select all, Add tags, Share, Delete,
 * and an overflow with Remove tags, Auto-tag with AI and Move to folder.
 * Also owns the dialogs and file operations for those actions.
 *
 * @param items the list currently on screen (Select all uses it).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionTopBar(selection: SelectionState, items: List<Photo>) {
    val c = rememberAppContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf(Dialog.NONE) }
    var menuOpen by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pending?>(null) }

    BackHandler(enabled = selection.active) { selection.clear() }
    // Keep the selection valid when items disappear (deleted, moved, hidden).
    LaunchedEffect(items) { selection.retain(items.mapTo(HashSet()) { it.id }) }

    val selected = remember(selection.ids, items) { items.filter { it.id in selection.ids } }
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    // ---- operations ------------------------------------------------------

    fun finishDelete(items: List<Photo>, deletedIndexed: Int) = scope.launch {
        val hidden = c.mediaActions.deleteHiddenFiles(items)
        c.repository.refreshAfterFileChanges(c.includeHiddenNow)
        selection.clear()
        toast(context.getString(R.string.delete_done, deletedIndexed + hidden))
    }

    fun finishMove(items: List<Photo>, dir: String) = scope.launch {
        val result = c.mediaActions.move(items, dir)
        c.repository.refreshAfterFileChanges(c.includeHiddenNow, result.newIds)
        selection.clear()
        val moved = items.size - result.failed
        toast(
            if (result.failed == 0) context.getString(R.string.move_done, moved)
            else context.getString(R.string.move_partial, moved, result.failed)
        )
    }

    // System dialogs (trash / write access) report back here.
    val systemDialog = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val op = pending
        pending = null
        if (res.resultCode != Activity.RESULT_OK || op == null) return@rememberLauncherForActivityResult
        when (op) {
            is Pending.Delete -> finishDelete(op.items, op.items.count { !it.isFromHiddenFolder })
            is Pending.Move -> finishMove(op.items, op.dir)
        }
    }

    fun delete(items: List<Photo>) {
        val trash = c.mediaActions.trashRequest(items)
        if (trash != null) {
            // Android 11+: the system's own dialog confirms and moves to trash.
            pending = Pending.Delete(items)
            systemDialog.launch(IntentSenderRequest.Builder(trash).build())
        } else scope.launch {
            // Android 10-: no trash; our dialog already confirmed.
            val deleted = c.mediaActions.deleteIndexedLegacy(items)
            finishDelete(items, deleted)
        }
    }

    fun move(items: List<Photo>, dir: String) {
        val write = c.mediaActions.writeRequest(items)
        if (write != null) {
            pending = Pending.Move(items, dir)
            systemDialog.launch(IntentSenderRequest.Builder(write).build())
        } else finishMove(items, dir)
    }

    fun share(items: List<Photo>) {
        val shareItems = items.take(MAX_SHARE)
        if (items.size > MAX_SHARE) toast(context.getString(R.string.share_limited, MAX_SHARE))
        val uris = ArrayList<Uri>(shareItems.map { c.mediaActions.shareableUri(it) })
        val type = when {
            shareItems.all { it.isVideo } -> "video/*"
            shareItems.none { it.isVideo } -> "image/*"
            else -> "*/*"
        }
        val send = Intent(Intent.ACTION_SEND_MULTIPLE)
            .setType(type)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // ClipData makes the read grant cover every URI.
        if (uris.isNotEmpty()) {
            send.clipData = ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        }
        context.startActivity(Intent.createChooser(send, context.getString(R.string.share_chooser, uris.size)))
    }

    fun autoTag(items: List<Photo>) {
        val slug = c.settings.modelSlug.value
        if (slug == null || !c.modelService.isDownloaded(slug)) {
            toast(context.getString(R.string.ai_select_model_first))
            return
        }
        c.taggingManager.enqueue(items.map { it.id })
        toast(context.getString(R.string.auto_tag_queued, items.size))
        selection.clear()
    }

    // ---- bar -------------------------------------------------------------

    TopAppBar(
        title = { Text(stringResource(R.string.selected_count, selection.count)) },
        navigationIcon = {
            IconButton(onClick = selection::clear) {
                FramIcon(R.drawable.ic_close, stringResource(R.string.action_close_selection))
            }
        },
        actions = {
            IconButton(onClick = { selection.selectAll(items.map { it.id }) }) {
                FramIcon(R.drawable.ic_select_all, stringResource(R.string.action_select_all))
            }
            IconButton(onClick = { dialog = Dialog.ADD_TAGS }) {
                FramIcon(R.drawable.ic_tag, stringResource(R.string.action_tag_selected))
            }
            IconButton(onClick = { share(selected) }) {
                FramIcon(R.drawable.ic_share, stringResource(R.string.action_share))
            }
            IconButton(onClick = {
                // Skip our dialog when the system trash dialog will confirm anyway.
                val needsOwnConfirm = selected.any { it.isFromHiddenFolder } || Build.VERSION.SDK_INT < Build.VERSION_CODES.R
                if (needsOwnConfirm) dialog = Dialog.DELETE else delete(selected)
            }) {
                FramIcon(R.drawable.ic_delete, stringResource(R.string.action_delete))
            }
            Column {
                IconButton(onClick = { menuOpen = true }) {
                    FramIcon(R.drawable.ic_more_vert, stringResource(R.string.action_more))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_remove_tags)) },
                        leadingIcon = { FramIcon(R.drawable.ic_tag, null) },
                        onClick = { menuOpen = false; dialog = Dialog.REMOVE_TAGS },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_auto_tag_selected)) },
                        leadingIcon = { FramIcon(R.drawable.ic_ai, null) },
                        onClick = { menuOpen = false; autoTag(selected) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_move)) },
                        leadingIcon = { FramIcon(R.drawable.ic_move, null) },
                        onClick = { menuOpen = false; dialog = Dialog.MOVE },
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    )

    // ---- dialogs ---------------------------------------------------------

    when (dialog) {
        Dialog.NONE -> Unit
        Dialog.ADD_TAGS -> AddTagDialog(
            onDismiss = { dialog = Dialog.NONE },
            onAdd = { tags ->
                val ids = selection.ids
                scope.launch {
                    c.repository.addUserTags(ids, tags)
                    toast(context.getString(R.string.tags_added, ids.size))
                    selection.clear()
                }
            },
        )
        Dialog.REMOVE_TAGS -> RemoveTagsDialog(
            tags = remember(selected) { selected.flatMap { it.tags }.distinct().sorted() },
            onDismiss = { dialog = Dialog.NONE },
            onRemove = { tags ->
                dialog = Dialog.NONE
                val ids = selection.ids
                scope.launch { c.repository.removeTags(ids, tags) }
            },
        )
        Dialog.MOVE -> MoveDialog(
            container = c,
            count = selected.size,
            onDismiss = { dialog = Dialog.NONE },
            onMove = { dir ->
                dialog = Dialog.NONE
                move(selected, dir)
            },
        )
        Dialog.DELETE -> {
            val hiddenCount = selected.count { it.isFromHiddenFolder }
            AlertDialog(
                onDismissRequest = { dialog = Dialog.NONE },
                containerColor = FramColors.SurfaceContainer,
                title = { Text(stringResource(R.string.delete_title, selected.size)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            if (hiddenCount < selected.size) Text(stringResource(R.string.delete_trash_body))
                        } else {
                            Text(stringResource(R.string.delete_legacy_body))
                        }
                        if (hiddenCount > 0) {
                            Text(stringResource(R.string.delete_hidden_body, hiddenCount), color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { dialog = Dialog.NONE; delete(selected) }) {
                        Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { dialog = Dialog.NONE }) { Text(stringResource(R.string.action_cancel)) }
                },
            )
        }
    }
}

/** Share intents carry URIs in one binder transaction: keep it reasonable. */
private const val MAX_SHARE = 200

/** Pick tags (union of the selection's tags) to remove. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoveTagsDialog(tags: List<String>, onDismiss: () -> Unit, onRemove: (Set<String>) -> Unit) {
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FramColors.SurfaceContainer,
        title = { Text(stringResource(R.string.remove_tags_title)) },
        text = {
            if (tags.isEmpty()) {
                Text(stringResource(R.string.no_tags_selected))
            } else {
                Column {
                    Text(stringResource(R.string.remove_tags_body), color = FramColors.OnSurfaceVariant)
                    Spacer(Modifier.padding(top = Space.s))
                    FlowRow(
                        Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(Space.s),
                    ) {
                        tags.forEach { tag ->
                            FilterChip(
                                selected = tag in chosen,
                                onClick = { chosen = if (tag in chosen) chosen - tag else chosen + tag },
                                label = { Text(Tags.display(tag)) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onRemove(chosen) }, enabled = chosen.isNotEmpty()) {
                Text(stringResource(R.string.action_remove))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * Choose a target folder (existing source folders) or create a new one in
 * Pictures. Hidden-on-device folders are offered only with All files access.
 */
@Composable
private fun MoveDialog(container: AppContainer, count: Int, onDismiss: () -> Unit, onMove: (dir: String) -> Unit) {
    val folders by container.library.folders.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val canUseHidden = remember { HiddenMediaScanner.hasAllFilesAccess(context) }
    val targets = remember(folders) { folders.filter { canUseHidden || !it.isHiddenOnDevice } }
    val scope = rememberCoroutineScope()
    var newName by remember { mutableStateOf("") }

    fun pick(folder: MediaFolder) = scope.launch {
        val dir = container.mediaActions.relativePathOf(folder.cover)
        if (dir != null) onMove(dir) else Toast.makeText(context, R.string.move_unknown_folder, Toast.LENGTH_SHORT).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FramColors.SurfaceContainer,
        title = { Text(stringResource(R.string.move_title, count)) },
        text = {
            Column {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.move_new_folder)) },
                    placeholder = { Text(stringResource(R.string.move_new_folder_hint)) },
                    supportingText = { Text(stringResource(R.string.move_new_folder_helper)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                HorizontalDivider(Modifier.padding(vertical = Space.s))
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    targets.forEach { f ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { pick(f) }
                                .padding(vertical = Space.s),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FramIcon(R.drawable.ic_collections, null)
                            Spacer(Modifier.width(Space.m))
                            Text(f.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {
            // Creates "Pictures/<name>/" (a location MediaStore accepts for images and videos).
            val clean = newName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "")
            TextButton(onClick = { onMove("Pictures/$clean/") }, enabled = clean.isNotEmpty()) {
                Text(stringResource(R.string.move_new_folder))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
