package com.example.fram.data

import android.util.Log
import com.example.fram.data.model.MediaFolder
import com.example.fram.data.model.Photo
import com.example.fram.data.model.PhotoCollection
import com.example.fram.data.settings.SettingsStore
import com.example.fram.domain.SmartCollections
import com.example.fram.domain.FolderBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/**
 * What the user should SEE: the library minus folders / collections they hid
 * inside FRAM (unless "show hidden" is switched on).
 *
 * Screens that display media read from here; work that must cover everything
 * (AI tagging, library stats) keeps using [PhotoRepository] directly.
 *
 * Rules:
 *  - Hiding a folder hides its items everywhere: Images, Videos, search,
 *    tag collections and the viewer.
 *  - Hiding a collection only hides that collection's card (keyed by PhotoCollection.key).
 *  - With "show hidden" on, everything is listed and hidden cards are marked.
 */
class VisibleLibrary(
    repository: PhotoRepository,
    settings: SettingsStore,
    scope: CoroutineScope,
) {
    /** Visible items, newest first. */
    val photos: StateFlow<List<Photo>> =
        combine(repository.photos, settings.hiddenFolders, settings.showHidden) { all, hidden, show ->
            if (show || hidden.isEmpty()) all else all.filter { FolderBuilder.folderKey(it) !in hidden }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Source folders, each marked if hidden; hidden ones dropped unless shown. */
    val folders: StateFlow<List<MediaFolder>> =
        combine(repository.folders, settings.hiddenFolders, settings.showHidden) { all, hidden, show ->
            all.mapNotNull { f ->
                val isHidden = f.id in hidden
                if (isHidden && !show) null else f.copy(isHidden = isHidden)
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * Smart collections (categories, events, top topics) built from visible
     * items; hidden ones dropped unless shown.
     */
    val collections: StateFlow<List<PhotoCollection>> =
        combine(photos, settings.hiddenCollections, settings.showHidden) { visible, hidden, show ->
            SmartCollections.build(visible)
                .also { all -> Log.i("VisibleLibrary", "Smart collections: " + all.groupingBy { it.kind }.eachCount()) }
                .mapNotNull { c ->
                val isHidden = c.key in hidden
                if (isHidden && !show) null else c.copy(isHidden = isHidden)
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Number of things the user has hidden (for the "show hidden" toggle). */
    val hiddenCount: StateFlow<Int> =
        combine(settings.hiddenFolders, settings.hiddenCollections) { f, c -> f.size + c.size }
            .stateIn(scope, SharingStarted.Eagerly, 0)
}
