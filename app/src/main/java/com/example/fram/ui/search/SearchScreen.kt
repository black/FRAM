package com.example.fram.ui.search

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.fram.R
import com.example.fram.domain.PhotoSearch
import com.example.fram.ui.common.EmptyState
import com.example.fram.ui.common.FramIcon
import com.example.fram.ui.common.FramTopBar
import com.example.fram.ui.common.LayoutActions
import com.example.fram.ui.selection.SelectionTopBar
import com.example.fram.ui.selection.rememberSelection
import com.example.fram.ui.common.PhotoGrid
import com.example.fram.ui.common.TagChip
import com.example.fram.ui.common.rememberAppContainer
import com.example.fram.ui.theme.FramColors
import com.example.fram.ui.theme.Space

/**
 * Offline search across tags and file names.
 * Tapping a suggestion completes the word being typed (or appends the tag).
 */
@Composable
fun SearchScreen(onOpenPhoto: (query: String, index: Int) -> Unit) {
    val c = rememberAppContainer()
    // Searches the visible library (folders hidden in FRAM are excluded).
    val vm = viewModel { SearchViewModel(c.library.photos) }
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val layout by c.settings.photoLayout.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current

    val selection = rememberSelection()

    Column {
        if (selection.active) {
            SelectionTopBar(selection, results.photos)
        } else FramTopBar(
            title = stringResource(R.string.nav_search),
            actions = { LayoutActions(layout, c.settings::setPhotoLayout) },
        )

        // ---- search field
        TextField(
            value = query,
            onValueChange = vm::setQuery,
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { FramIcon(R.drawable.ic_search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { vm.setQuery("") }) { FramIcon(R.drawable.ic_close, null) }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = FramColors.SurfaceContainer,
                unfocusedContainerColor = FramColors.SurfaceContainer,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.m),
        )

        // ---- tag suggestions
        if (results.suggestions.isNotEmpty()) {
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = Space.m, vertical = Space.xs),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                results.suggestions.forEach { tag ->
                    TagChip(tag, onClick = { vm.setQuery(applySuggestion(query, tag)) })
                }
            }
        }

        // ---- results
        val hasQuery = query.isNotBlank()
        when {
            !hasQuery -> EmptyState(
                icon = R.drawable.ic_search,
                title = stringResource(R.string.empty_search_title),
                body = stringResource(R.string.empty_search_body),
            )
            results.photos.isEmpty() && results.query == query -> EmptyState(
                icon = R.drawable.ic_search,
                title = stringResource(R.string.no_results, query.trim()),
            )
            else -> {
                Text(
                    pluralStringResource(R.plurals.photo_count, results.photos.size, results.photos.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = FramColors.OnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Space.m, vertical = Space.xs),
                )
                PhotoGrid(
                    photos = results.photos,
                    prefs = layout,
                    selectedIds = selection.ids,
                    onPhotoClick = { i ->
                        if (selection.active) selection.toggle(results.photos[i].id)
                        else onOpenPhoto(results.query, i)
                    },
                    onPhotoLongClick = { i -> selection.toggle(results.photos[i].id) },
                )
            }
        }
    }
}

/** Replaces the word being typed with [tag], or appends it after a space. */
internal fun applySuggestion(current: String, tag: String): String {
    val terms = PhotoSearch.terms(current).toMutableList()
    val typingNewWord = current.isEmpty() || current.last().isWhitespace() || current.last() == ','
    if (terms.isNotEmpty() && !typingNewWord) terms.removeAt(terms.lastIndex)
    if (tag !in terms) terms += tag
    return terms.joinToString(" ") + " "
}
