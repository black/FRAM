package com.example.fram.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fram.data.model.Photo
import com.example.fram.domain.PhotoSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** Holds the query and computes results + tag suggestions off the main thread. */
@OptIn(FlowPreview::class)
class SearchViewModel(library: StateFlow<List<Photo>>) : ViewModel() {

    data class Results(
        /** The query these results belong to (may lag the typed text by the debounce). */
        val query: String = "",
        val photos: List<Photo> = emptyList(),
        val suggestions: List<String> = emptyList(),
    )

    private val _query = MutableStateFlow("")
    /** Text in the search field – updated on every keystroke. */
    val query: StateFlow<String> = _query.asStateFlow()

    fun setQuery(value: String) {
        _query.value = value
    }

    val results: StateFlow<Results> =
        combine(library, _query.debounce(120)) { photos, q ->
            Results(q, PhotoSearch.search(photos, q), PhotoSearch.suggestions(photos, q))
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Results())
}
