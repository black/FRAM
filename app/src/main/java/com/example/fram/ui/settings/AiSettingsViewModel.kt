package com.example.fram.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cactus.CactusModel
import com.example.fram.ai.CactusModelService
import com.example.fram.data.settings.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Model catalogue + download management for the AI screen.
 * The catalogue needs network; downloaded models are always listed, even offline.
 */
class AiSettingsViewModel(
    private val models: CactusModelService,
    private val settings: SettingsStore,
) : ViewModel() {

    /** UI row for one model. */
    data class ModelItem(
        val slug: String,
        val name: String,
        val sizeMb: Int?,
        val isDownloaded: Boolean,
        val isDownloading: Boolean,
        val isSelected: Boolean,
        /** Smallest vision model: fastest and lightest on memory, best for bulk tagging. */
        val isRecommended: Boolean = false,
    )

    data class UiState(
        val isLoading: Boolean = false,
        val catalogUnavailable: Boolean = false,
        val items: List<ModelItem> = emptyList(),
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var catalog: List<CactusModel> = emptyList()
    private val downloading = mutableSetOf<String>()

    init {
        loadModels()
    }

    fun loadModels() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            catalog = models.visionModels()
            _state.update { it.copy(isLoading = false, catalogUnavailable = catalog.isEmpty()) }

            // First run: preselect the preferred model if the user hasn't chosen one.
            if (settings.modelSlug.value == null) {
                val preferred = catalog.firstOrNull { it.slug == CactusModelService.PREFERRED_MODEL }
                    ?: catalog.minByOrNull { it.size_mb }
                preferred?.let { settings.setModelSlug(it.slug) }
            }
            rebuild()
        }
    }

    /** Download, then select. */
    fun download(slug: String) {
        viewModelScope.launch {
            downloading += slug
            rebuild()
            runCatching { models.download(slug) }.onSuccess { settings.setModelSlug(slug) }
            downloading -= slug
            rebuild()
        }
    }

    fun select(slug: String) {
        settings.setModelSlug(slug)
        rebuild()
    }

    fun delete(slug: String) {
        viewModelScope.launch {
            models.delete(slug)
            rebuild()
        }
    }

    /** Merges catalogue entries with what is on disk. */
    private fun rebuild() {
        val selected = settings.modelSlug.value
        val onDisk = models.downloadedModels().toSet()
        val fastest = catalog.minByOrNull { it.size_mb }?.slug
        val fromCatalog = catalog.map { m ->
            ModelItem(
                slug = m.slug,
                name = m.name,
                sizeMb = m.size_mb,
                isDownloaded = m.slug in onDisk || models.isDownloaded(m.slug),
                isDownloading = m.slug in downloading,
                isSelected = m.slug == selected,
                isRecommended = m.slug == fastest,
            )
        }
        // Offline: still show downloaded models (they're all we can use anyway).
        // CactusModelManager lists every downloaded model, so when the catalogue
        // is unreachable non-vision models could appear here too.
        val offlineOnly = if (catalog.isNotEmpty()) emptyList() else onDisk.map { slug ->
            ModelItem(slug, slug, null, isDownloaded = true, isDownloading = false, isSelected = slug == selected)
        }
        _state.update { it.copy(items = fromCatalog + offlineOnly) }
    }
}
