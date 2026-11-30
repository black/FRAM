package com.example.fram.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.fram.R
import com.example.fram.ai.CactusModelService
import com.example.fram.data.model.AiState
import com.example.fram.ui.common.FramIcon
import com.example.fram.ui.common.FramTopBar
import com.example.fram.ui.common.rememberAppContainer
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.SectionHeaderStyle
import com.example.fram.ui.theme.Space
import com.example.fram.ui.common.MediaPermission
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * AI tab: pick / download the Cactus vision model, run batch tagging,
 * toggle auto-tagging and see library stats.
 */
@Composable
fun AiSettingsScreen() {
    val c = rememberAppContainer()
    val vm = viewModel { AiSettingsViewModel(c.modelService, c.settings) }
    val state by vm.state.collectAsStateWithLifecycle()
    val engine by c.modelService.state.collectAsStateWithLifecycle()
    val photos by c.repository.photos.collectAsStateWithLifecycle()
    val collections by c.library.collections.collectAsStateWithLifecycle()
    val progress by c.taggingManager.progress.collectAsStateWithLifecycle()
    val slug by c.settings.modelSlug.collectAsStateWithLifecycle()
    val autoTag by c.settings.autoTagNew.collectAsStateWithLifecycle()

    var toDelete by remember { mutableStateOf<AiSettingsViewModel.ModelItem?>(null) }

    Column {
        FramTopBar(title = stringResource(R.string.title_ai))
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.m)
                .padding(bottom = Space.l),
        ) {
            Text(stringResource(R.string.ai_intro), style = MaterialTheme.typography.bodyMedium, color = FramColors.OnSurfaceVariant)

            // ===== Model
            SectionHeader(stringResource(R.string.ai_section_model))
            Text(
                when (val s = engine) {
                    CactusModelService.State.Idle -> stringResource(R.string.ai_status_idle)
                    is CactusModelService.State.Downloading -> stringResource(R.string.ai_status_downloading, s.slug)
                    is CactusModelService.State.Loading -> stringResource(R.string.ai_status_loading, s.slug)
                    is CactusModelService.State.Ready -> stringResource(R.string.ai_status_ready, s.slug)
                    is CactusModelService.State.Error -> s.message
                },
                style = MaterialTheme.typography.labelMedium,
                color = FramColors.OnSurfaceVariant,
                modifier = Modifier.padding(bottom = Space.s),
            )
            if (state.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!state.isLoading && state.catalogUnavailable) {
                Text(
                    stringResource(R.string.ai_models_offline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = FramColors.OnSurfaceVariant,
                    modifier = Modifier.padding(vertical = Space.s),
                )
            }
            state.items.forEach { item ->
                ModelCard(
                    item = item,
                    onDownload = { vm.download(item.slug) },
                    onSelect = { vm.select(item.slug) },
                    onDelete = { toDelete = item },
                )
            }
            TextButton(onClick = vm::loadModels) { Text(stringResource(R.string.ai_refresh_models)) }

            // ===== Tagging
            SectionHeader(stringResource(R.string.ai_section_tagging))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ai_auto_tag), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.ai_auto_tag_desc),
                        style = MaterialTheme.typography.labelMedium,
                        color = FramColors.OnSurfaceVariant,
                    )
                }
                Switch(checked = autoTag, onCheckedChange = c.settings::setAutoTagNew)
            }

            val tagged = photos.count { it.aiTagged }
            // Failed items aren't retried automatically (re-tag them from the viewer).
            val untagged = photos.count { it.aiState == AiState.PENDING }
            val modelReady = slug?.let { c.modelService.isDownloaded(it) } == true
            Spacer(Modifier.height(Space.m))
            Button(
                onClick = { if (progress.isRunning) c.taggingManager.cancel() else c.taggingManager.tagAllUntagged() },
                enabled = progress.isRunning || (untagged > 0 && modelReady),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FramIcon(R.drawable.ic_ai, null, Modifier.size(18.dp))
                Spacer(Modifier.width(Space.s))
                Text(
                    when {
                        progress.isRunning -> stringResource(R.string.ai_stop)
                        untagged == 0 -> stringResource(R.string.ai_all_tagged)
                        else -> stringResource(R.string.ai_tag_all, untagged)
                    }
                )
            }
            if (progress.isRunning) progress.lastPhotoMs?.let { ms ->
                Text(
                    stringResource(R.string.ai_speed, ms / 1000f),
                    style = MaterialTheme.typography.labelMedium,
                    color = FramColors.OnSurfaceVariant,
                    modifier = Modifier.padding(top = Space.s),
                )
            }
            progress.lastError?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = Space.s))
            }

            // ===== Library
            // ===== Hidden folders on device
            SectionHeader(stringResource(R.string.ai_section_hidden))
            HiddenFoldersSetting()

            SectionHeader(stringResource(R.string.ai_section_library))
            Text(
                stringResource(R.string.ai_library_stats, photos.size, tagged, collections.size),
                style = MaterialTheme.typography.bodyMedium,
                color = FramColors.OnSurfaceVariant,
            )
        }
    }

    toDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            containerColor = FramColors.SurfaceContainer,
            text = { Text(stringResource(R.string.ai_delete_confirm, item.name)) },
            confirmButton = {
                TextButton(onClick = { vm.delete(item.slug); toDelete = null }) { Text(stringResource(R.string.ai_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text.uppercase(),
        style = SectionHeaderStyle,
        color = FramColors.OnSurfaceVariant,
        modifier = Modifier.padding(top = Space.l, bottom = Space.s),
    )
}

/** One model: Download → Use → In use, plus Delete for downloaded ones. */
@Composable
private fun ModelCard(
    item: AiSettingsViewModel.ModelItem,
    onDownload: () -> Unit,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = Space.s)
            .background(FramColors.Surface, MaterialTheme.shapes.medium)
            .padding(Space.m),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleMedium)
                if (item.isRecommended) {
                    Text(
                        stringResource(R.string.ai_recommended),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    listOfNotNull(
                        item.slug.takeIf { it != item.name },
                        item.sizeMb?.let { stringResource(R.string.ai_size_mb, it) },
                        if (item.isDownloaded) stringResource(R.string.ai_downloaded) else null,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = FramColors.OnSurfaceVariant,
                )
            }
            if (item.isDownloaded && !item.isDownloading) {
                TextButton(onClick = onDelete) { Text(stringResource(R.string.ai_delete)) }
            }
            FilledTonalButton(
                onClick = { if (item.isDownloaded) onSelect() else onDownload() },
                enabled = !item.isDownloading && !(item.isDownloaded && item.isSelected),
            ) {
                Text(
                    stringResource(
                        when {
                            !item.isDownloaded -> R.string.ai_download
                            item.isSelected -> R.string.ai_in_use
                            else -> R.string.ai_use
                        }
                    )
                )
            }
        }
        if (item.isDownloading) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = Space.s))
        }
    }
}

/**
 * "Include hidden folders" switch. Reading .nomedia / dot folders needs All
 * files access, which Android only grants from its own settings page, so the
 * switch opens that page; returning to the app re-scans automatically.
 */
@Composable
private fun HiddenFoldersSetting() {
    val c = rememberAppContainer()
    val context = LocalContext.current
    val include by c.settings.includeDeviceHidden.collectAsStateWithLifecycle()
    var hasAccess by remember { mutableStateOf(c.hiddenScanner.hasAccess()) }

    // Re-check when coming back from the system settings page.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasAccess = c.hiddenScanner.hasAccess()
    }

    fun openAccessSettings() = MediaPermission.openAllFilesAccess(context)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.hidden_include), style = MaterialTheme.typography.titleMedium)
        }
        Switch(
            checked = include,
            onCheckedChange = { on ->
                c.settings.setIncludeDeviceHidden(on)
                if (on && !c.hiddenScanner.hasAccess()) openAccessSettings()
                // Re-scan now: adds hidden items, or removes them when switched off.
                else c.syncAndAutoTag(force = true)
            },
        )
    }
    Text(
        stringResource(R.string.hidden_include_desc),
        style = MaterialTheme.typography.labelMedium,
        color = FramColors.OnSurfaceVariant,
    )
    if (include && !hasAccess) {
        Text(
            stringResource(R.string.hidden_needs_access),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = Space.s),
        )
        TextButton(onClick = ::openAccessSettings) { Text(stringResource(R.string.hidden_grant)) }
    }
    Text(
        stringResource(R.string.hidden_tip),
        style = MaterialTheme.typography.labelMedium,
        color = FramColors.OnSurfaceVariant,
        modifier = Modifier.padding(top = Space.s),
    )
}
