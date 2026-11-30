package com.example.fram.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.example.fram.R
import com.example.fram.data.settings.PinHash
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.Space

/**
 * PIN entry dialog used to unlock hidden items and to set / change / remove the PIN.
 *
 * @param fields labels of the PIN fields to show (e.g. ["New PIN", "Confirm PIN"]).
 * @param onSubmit receives the entered values; return an error message to keep
 *        the dialog open, or null when done.
 */
@Composable
fun PinDialog(
    title: String,
    message: String?,
    fields: List<String>,
    onDismiss: () -> Unit,
    onSubmit: (List<String>) -> String?,
) {
    val values = remember { fields.map { mutableStateOf("") } }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val submit = { error = onSubmit(values.map { it.value }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FramColors.SurfaceContainer,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                message?.let { Text(it, color = FramColors.OnSurfaceVariant) }
                fields.forEachIndexed { i, label ->
                    var value by values[i]
                    OutlinedTextField(
                        value = value,
                        onValueChange = { new -> if (new.length <= PinHash.LENGTH.last && new.all(Char::isDigit)) value = new },
                        label = { Text(label) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = if (i == fields.lastIndex) ImeAction.Done else ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        isError = error != null,
                        modifier = if (i == 0) Modifier.focusRequester(focus) else Modifier,
                    )
                }
                error?.let { Text(it, color = FramColors.Error) }
            }
        },
        confirmButton = { TextButton(onClick = submit) { Text(stringResource(R.string.action_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
