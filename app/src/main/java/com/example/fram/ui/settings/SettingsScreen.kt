package com.example.fram.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fram.R
import com.example.fram.data.model.ThemeMode
import com.example.fram.data.settings.PinHash
import com.example.fram.ui.common.FramTopBar
import com.example.fram.ui.common.PinDialog
import com.example.fram.ui.common.rememberAppContainer
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.SectionHeaderStyle
import com.example.fram.ui.theme.Space

/**
 * App settings (opened from the ⋮ menu):
 *  - Appearance: theme (system / dark / light) and accent colour picker.
 *  - Privacy: PIN required to reveal hidden folders and collections.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    Column {
        FramTopBar(title = stringResource(R.string.settings_title), onBack = onBack)
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.m)
                .padding(bottom = Space.xl),
        ) {
            Header(stringResource(R.string.settings_appearance))
            ThemeSetting()
            Spacer(Modifier.height(Space.l))
            AccentSetting()

            Header(stringResource(R.string.settings_privacy))
            PinSetting()
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text.uppercase(),
        style = SectionHeaderStyle,
        color = FramColors.OnSurfaceVariant,
        modifier = Modifier.padding(top = Space.l, bottom = Space.s),
    )
}

// ------------------------------------------------------------------- theme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeSetting() {
    val c = rememberAppContainer()
    val mode by c.settings.themeMode.collectAsStateWithLifecycle()
    val options = listOf(
        ThemeMode.SYSTEM to stringResource(R.string.theme_system),
        ThemeMode.DARK to stringResource(R.string.theme_dark),
        ThemeMode.LIGHT to stringResource(R.string.theme_light),
    )
    Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(Space.s))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (value, label) ->
            SegmentedButton(
                selected = mode == value,
                onClick = { c.settings.setThemeMode(value) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                label = { Text(label) },
            )
        }
    }
}

// ------------------------------------------------------------------ accent

/** Ready-made accents; the hue slider below covers everything in between. */
private val SWATCHES = listOf(
    0xFFC9B8FF, 0xFF8AB4F8, 0xFF7FD6E8, 0xFF81C995, 0xFFC5E478, 0xFFFDD663,
    0xFFFFB870, 0xFFF28B82, 0xFFFF8FB8, 0xFFD7AEFB, 0xFFB0BEC5, 0xFFE6C9A8,
).map { Color(it) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentSetting() {
    val c = rememberAppContainer()
    val accent by c.settings.accent.collectAsStateWithLifecycle()
    val current = Color(accent)
    // Hue of the current accent, for the custom slider.
    val hsl = remember(accent) { FloatArray(3).also { ColorUtils.colorToHSL(accent, it) } }
    var hue by remember(accent) { mutableFloatStateOf(hsl[0]) }

    Text(stringResource(R.string.settings_accent), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(R.string.settings_accent_desc),
        style = MaterialTheme.typography.labelMedium,
        color = FramColors.OnSurfaceVariant,
    )
    Spacer(Modifier.height(Space.m))

    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SWATCHES.forEach { color ->
            val selected = color.toArgb() == accent
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(if (selected) 3.dp else 0.dp, FramColors.OnSurface, CircleShape)
                    .clickable { c.settings.setAccent(color.toArgb()) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(painterResource(R.drawable.ic_check_circle), null, tint = Color(0xFF16161A), modifier = Modifier.size(20.dp))
            }
        }
    }

    // Custom colour: pick any hue on a rainbow slider.
    Spacer(Modifier.height(Space.l))
    Text(stringResource(R.string.settings_accent_custom), style = MaterialTheme.typography.labelLarge)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = Space.s)
            .height(12.dp)
            .clip(CircleShape)
            .background(Brush.horizontalGradient((0..6).map { hueColor(it * 60f) }))
    )
    Slider(
        value = hue,
        onValueChange = { hue = it },
        onValueChangeFinished = { c.settings.setAccent(hueColor(hue).toArgb()) },
        valueRange = 0f..360f,
        colors = SliderDefaults.colors(thumbColor = hueColor(hue), activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(current))
        Spacer(Modifier.width(Space.s))
        Text(
            "#%06X".format(accent and 0xFFFFFF),
            style = MaterialTheme.typography.labelLarge,
            color = FramColors.OnSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { c.settings.setAccent(SWATCHES.first().toArgb()) }) {
            Text(stringResource(R.string.settings_accent_reset))
        }
    }
}

/** A soft, readable colour for a hue (fixed saturation/lightness). */
private fun hueColor(hue: Float): Color =
    Color(ColorUtils.HSLToColor(floatArrayOf(hue.coerceIn(0f, 359.9f), 0.75f, 0.72f)))

// --------------------------------------------------------------------- PIN

private enum class PinAction { SET, CHANGE, REMOVE }

@Composable
private fun PinSetting() {
    val c = rememberAppContainer()
    val context = LocalContext.current
    val hasPin by c.settings.hasPin.collectAsStateWithLifecycle()
    var action by remember { mutableStateOf<PinAction?>(null) }

    Text(stringResource(R.string.pin_title), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(if (hasPin) R.string.pin_on else R.string.pin_off),
        style = MaterialTheme.typography.labelMedium,
        color = if (hasPin) MaterialTheme.colorScheme.primary else FramColors.OnSurfaceVariant,
    )
    Text(
        stringResource(R.string.pin_desc),
        style = MaterialTheme.typography.bodySmall,
        color = FramColors.OnSurfaceVariant,
        modifier = Modifier.padding(top = Space.xs),
    )
    Spacer(Modifier.height(Space.m))
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        if (!hasPin) {
            FilledTonalButton(onClick = { action = PinAction.SET }) { Text(stringResource(R.string.pin_set)) }
        } else {
            FilledTonalButton(onClick = { action = PinAction.CHANGE }) { Text(stringResource(R.string.pin_change)) }
            OutlinedButton(onClick = { action = PinAction.REMOVE }) { Text(stringResource(R.string.pin_remove)) }
        }
    }

    val wrong = stringResource(R.string.pin_wrong)
    val mismatch = stringResource(R.string.pin_mismatch)
    val invalid = context.getString(R.string.pin_invalid, PinHash.LENGTH.first, PinHash.LENGTH.last)
    val current = stringResource(R.string.pin_current)
    val new = stringResource(R.string.pin_new)
    val confirm = stringResource(R.string.pin_confirm)

    when (action) {
        null -> Unit
        PinAction.SET -> PinDialog(
            title = stringResource(R.string.pin_set),
            message = stringResource(R.string.pin_set_message),
            fields = listOf(new, confirm),
            onDismiss = { action = null },
            onSubmit = { (pin, again) ->
                when {
                    !PinHash.isValid(pin) -> invalid
                    pin != again -> mismatch
                    else -> { c.settings.setPin(pin); action = null; null }
                }
            },
        )
        PinAction.CHANGE -> PinDialog(
            title = stringResource(R.string.pin_change),
            message = null,
            fields = listOf(current, new, confirm),
            onDismiss = { action = null },
            onSubmit = { (old, pin, again) ->
                when {
                    !c.settings.checkPin(old) -> wrong
                    !PinHash.isValid(pin) -> invalid
                    pin != again -> mismatch
                    else -> { c.settings.setPin(pin); action = null; null }
                }
            },
        )
        PinAction.REMOVE -> PinDialog(
            title = stringResource(R.string.pin_remove),
            message = stringResource(R.string.pin_remove_message),
            fields = listOf(current),
            onDismiss = { action = null },
            onSubmit = { (old) ->
                if (!c.settings.checkPin(old)) wrong else { c.settings.clearPin(); action = null; null }
            },
        )
    }
}
