package com.example.fram.ui.common

import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.example.fram.AppContainer
import com.example.fram.R
import com.example.fram.appContainer
import com.example.fram.data.model.LayoutPrefs
import com.example.fram.data.model.ViewMode
import com.example.fram.domain.Tags
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.Space
import java.util.Date

/** Access the app's dependency container from any composable. */
@Composable
fun rememberAppContainer(): AppContainer {
    val context = LocalContext.current
    return remember(context) { context.appContainer }
}

/** "12 Aug 2025" in the user's locale. */
@Composable
fun rememberDateFormatter(): (Long) -> String {
    val context = LocalContext.current
    return remember(context) {
        val fmt = DateFormat.getMediumDateFormat(context)
        val f: (Long) -> String = { fmt.format(Date(it)) }
        f
    }
}

/** Icon from the app's vector drawables (keeps the APK free of icon libraries). */
@Composable
fun FramIcon(@DrawableRes id: Int, contentDescription: String?, modifier: Modifier = Modifier) {
    Icon(painterResource(id), contentDescription, modifier)
}

/**
 * Photo thumbnail. Coil sizes the decode to the composable's constraints, so
 * grid cells never decode full-resolution images (key to smooth scrolling).
 */
@Composable
fun Thumbnail(model: Any?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier.background(FramColors.SurfaceContainer),
    )
}

/**
 * Opens the Settings page. Provided by FramRoot; top-level screens show it in
 * their ⋮ menu (deeper screens have a back arrow instead).
 */
val LocalOpenSettings = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Standard top bar used by every list screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FramTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
) {
    TopAppBar(
        title = { Text(title, maxLines = 1) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    FramIcon(R.drawable.ic_back, stringResource(R.string.action_back))
                }
            }
        },
        actions = {
            actions()
            // ⋮ menu on top-level screens.
            val openSettings = LocalOpenSettings.current
            if (onBack == null && openSettings != null) OverflowMenu(openSettings)
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

/**
 * Shared grid / list toggle + 1/2/3 column picker for top bars.
 * Columns are only offered in grid mode.
 */
@Composable
fun LayoutActions(prefs: LayoutPrefs, onChange: (LayoutPrefs) -> Unit) {
    val isGrid = prefs.viewMode == ViewMode.GRID
    IconButton(onClick = { onChange(prefs.copy(viewMode = if (isGrid) ViewMode.LIST else ViewMode.GRID)) }) {
        // The icon shows what you'll switch TO.
        FramIcon(if (isGrid) R.drawable.ic_list else R.drawable.ic_grid, stringResource(R.string.action_toggle_view))
    }
    if (!isGrid) return

    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            FramIcon(R.drawable.ic_columns, stringResource(R.string.action_columns))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val labels = listOf(R.string.columns_1, R.string.columns_2, R.string.columns_3)
            LayoutPrefs.COLUMN_OPTIONS.forEachIndexed { i, columns ->
                DropdownMenuItem(
                    text = { Text(stringResource(labels[i])) },
                    leadingIcon = { RadioButton(selected = prefs.gridColumns == columns, onClick = null) },
                    onClick = {
                        onChange(prefs.copy(gridColumns = columns))
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun OverflowMenu(openSettings: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            FramIcon(R.drawable.ic_more_vert, stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.settings_title)) },
                onClick = { open = false; openSettings() },
            )
        }
    }
}

/**
 * Top-bar eye button: temporarily reveals folders / collections hidden in FRAM.
 * Only shown when something is hidden (or currently revealed). When a PIN is
 * set (Settings), revealing asks for it first; hiding again never does.
 */
@Composable
fun ShowHiddenAction(hiddenCount: Int, showing: Boolean, onToggle: () -> Unit) {
    if (hiddenCount == 0 && !showing) return
    val settings = rememberAppContainer().settings
    val hasPin by settings.hasPin.collectAsStateWithLifecycle()
    var askPin by remember { mutableStateOf(false) }
    if (askPin) {
        val wrong = stringResource(R.string.pin_wrong)
        PinDialog(
            title = stringResource(R.string.pin_unlock_title),
            message = stringResource(R.string.pin_unlock_message),
            fields = listOf(stringResource(R.string.pin_label)),
            onDismiss = { askPin = false },
            onSubmit = { (pin) ->
                if (settings.checkPin(pin)) { askPin = false; onToggle(); null } else wrong
            },
        )
    }
    IconButton(onClick = { if (!showing && hasPin) askPin = true else onToggle() }) {
        FramIcon(
            if (showing) R.drawable.ic_visibility else R.drawable.ic_visibility_off,
            if (showing) stringResource(R.string.action_hide_hidden)
            else stringResource(R.string.action_show_hidden, hiddenCount),
        )
    }
}

/** Centered empty / permission state. */
@Composable
fun EmptyState(
    @DrawableRes icon: Int,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionText: String? = null,
    onAction: () -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxSize().padding(Space.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(48.dp), tint = FramColors.OnSurfaceVariant)
        Spacer(Modifier.height(Space.m))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(Space.s))
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = FramColors.OnSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 320.dp),
            )
        }
        if (actionText != null) {
            Spacer(Modifier.height(Space.l))
            FilledTonalButton(onClick = onAction) { Text(actionText) }
        }
    }
}

/** Tag pill. With [onRemove] it shows a ✕. */
@Composable
fun TagChip(tag: String, onClick: () -> Unit, onRemove: (() -> Unit)? = null) {
    InputChip(
        selected = false,
        onClick = onClick,
        label = { Text(Tags.display(tag)) },
        shape = MaterialTheme.shapes.large,
        border = null,
        colors = InputChipDefaults.inputChipColors(containerColor = FramColors.SurfaceContainer),
        trailingIcon = onRemove?.let {
            {
                IconButton(onClick = it, modifier = Modifier.size(18.dp)) {
                    FramIcon(R.drawable.ic_close, null, Modifier.size(16.dp))
                }
            }
        },
    )
}

/** "Add tags" dialog. Accepts several comma-separated tags at once. */
@Composable
fun AddTagDialog(onDismiss: () -> Unit, onAdd: (List<String>) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val submit = {
        val tags = Tags.parse(text)
        if (tags.isNotEmpty()) onAdd(tags)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FramColors.SurfaceContainer,
        title = { Text(stringResource(R.string.add_tag_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.add_tag_hint)) },
                supportingText = { Text(stringResource(R.string.add_tag_helper)) },
                leadingIcon = { FramIcon(R.drawable.ic_tag, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = submit) { Text(stringResource(R.string.action_add)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
