package com.example.fram.data.settings

import android.content.Context
import androidx.core.content.edit
import com.example.fram.data.model.LayoutPrefs
import com.example.fram.data.model.ViewMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Small key/value settings store backed by SharedPreferences, exposed as
 * [StateFlow]s so every screen reacts instantly to changes.
 */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("fram_settings", Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- layout

    private val _photoLayout = MutableStateFlow(readLayout(KEY_PHOTO_PREFIX, defaultColumns = 3))
    /** Layout used for photo grids (Photos, Search, Collection detail). */
    val photoLayout: StateFlow<LayoutPrefs> = _photoLayout.asStateFlow()

    private val _collectionLayout = MutableStateFlow(readLayout(KEY_COLLECTION_PREFIX, defaultColumns = 2))
    /** Layout used for the Collections screen. */
    val collectionLayout: StateFlow<LayoutPrefs> = _collectionLayout.asStateFlow()

    fun setPhotoLayout(value: LayoutPrefs) {
        writeLayout(KEY_PHOTO_PREFIX, value)
        _photoLayout.value = value
    }

    fun setCollectionLayout(value: LayoutPrefs) {
        writeLayout(KEY_COLLECTION_PREFIX, value)
        _collectionLayout.value = value
    }

    // -------------------------------------------------------------------- AI

    private val _modelSlug = MutableStateFlow(prefs.getString(KEY_MODEL, null))
    /** Slug of the Cactus vision model chosen by the user (null = not chosen yet). */
    val modelSlug: StateFlow<String?> = _modelSlug.asStateFlow()

    fun setModelSlug(slug: String?) {
        prefs.edit { putString(KEY_MODEL, slug) }
        _modelSlug.value = slug
    }

    private val _autoTagNew = MutableStateFlow(prefs.getBoolean(KEY_AUTO_TAG, true))
    /** When true, untagged photos are processed automatically after each library sync. */
    val autoTagNew: StateFlow<Boolean> = _autoTagNew.asStateFlow()

    fun setAutoTagNew(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_AUTO_TAG, enabled) }
        _autoTagNew.value = enabled
    }

    // ------------------------------------------------------------ hiding

    private val _hiddenFolders = MutableStateFlow(prefs.getStringSet(KEY_HIDDEN_FOLDERS, emptySet())!!.toSet())
    /** Folder keys (see FolderBuilder.folderKey) the user hid inside FRAM. */
    val hiddenFolders: StateFlow<Set<String>> = _hiddenFolders.asStateFlow()

    private val _hiddenCollections = MutableStateFlow(prefs.getStringSet(KEY_HIDDEN_COLLECTIONS, emptySet())!!.toSet())
    /** Tag collections the user hid inside FRAM. */
    val hiddenCollections: StateFlow<Set<String>> = _hiddenCollections.asStateFlow()

    fun setFolderHidden(key: String, hidden: Boolean) {
        val next = if (hidden) _hiddenFolders.value + key else _hiddenFolders.value - key
        prefs.edit { putStringSet(KEY_HIDDEN_FOLDERS, next) }
        _hiddenFolders.value = next
    }

    fun setCollectionHidden(tag: String, hidden: Boolean) {
        val next = if (hidden) _hiddenCollections.value + tag else _hiddenCollections.value - tag
        prefs.edit { putStringSet(KEY_HIDDEN_COLLECTIONS, next) }
        _hiddenCollections.value = next
    }

    private val _showHidden = MutableStateFlow(false)
    /**
     * Temporarily reveal hidden folders / collections. Deliberately NOT saved:
     * hidden things are hidden again every time the app starts.
     */
    val showHidden: StateFlow<Boolean> = _showHidden.asStateFlow()

    fun setShowHidden(show: Boolean) {
        _showHidden.value = show
    }

    // ------------------------------------------------------ hidden on device

    private val _includeDeviceHidden = MutableStateFlow(prefs.getBoolean(KEY_INCLUDE_DEVICE_HIDDEN, false))
    /** Also read media from `.nomedia` / dot folders (needs All files access). */
    val includeDeviceHidden: StateFlow<Boolean> = _includeDeviceHidden.asStateFlow()

    fun setIncludeDeviceHidden(include: Boolean) {
        prefs.edit { putBoolean(KEY_INCLUDE_DEVICE_HIDDEN, include) }
        _includeDeviceHidden.value = include
    }

    private val _hiddenPromptDismissed = MutableStateFlow(prefs.getBoolean(KEY_HIDDEN_PROMPT_DISMISSED, false))
    /** User closed the "include hidden folders" card on the Folders view. */
    val hiddenPromptDismissed: StateFlow<Boolean> = _hiddenPromptDismissed.asStateFlow()

    fun setHiddenPromptDismissed(dismissed: Boolean) {
        prefs.edit { putBoolean(KEY_HIDDEN_PROMPT_DISMISSED, dismissed) }
        _hiddenPromptDismissed.value = dismissed
    }

    // ------------------------------------------------------------ permission

    /**
     * Version of the media permission set we last asked for. Bumped when new
     * permissions are added (2 = videos), so existing users are asked once for
     * the new access instead of on every launch.
     */
    var askedMediaPermissionVersion: Int
        get() = prefs.getInt(KEY_PERMISSION_VERSION, 0)
        set(value) = prefs.edit { putInt(KEY_PERMISSION_VERSION, value) }

    // --------------------------------------------------------------- helpers

    private fun readLayout(prefix: String, defaultColumns: Int): LayoutPrefs {
        val mode = runCatching {
            ViewMode.valueOf(prefs.getString(prefix + "mode", ViewMode.GRID.name)!!)
        }.getOrDefault(ViewMode.GRID)
        val columns = prefs.getInt(prefix + "columns", defaultColumns)
            .coerceIn(LayoutPrefs.COLUMN_OPTIONS.first(), LayoutPrefs.COLUMN_OPTIONS.last())
        return LayoutPrefs(mode, columns)
    }

    private fun writeLayout(prefix: String, value: LayoutPrefs) {
        prefs.edit {
            putString(prefix + "mode", value.viewMode.name)
            putInt(prefix + "columns", value.gridColumns)
        }
    }

    private companion object {
        const val KEY_PHOTO_PREFIX = "layout_photo_"
        const val KEY_COLLECTION_PREFIX = "layout_collection_"
        const val KEY_MODEL = "model_slug"
        const val KEY_AUTO_TAG = "auto_tag_new"
        const val KEY_PERMISSION_VERSION = "asked_media_permission_version"
        const val KEY_HIDDEN_FOLDERS = "hidden_folders"
        const val KEY_HIDDEN_COLLECTIONS = "hidden_collections"
        const val KEY_INCLUDE_DEVICE_HIDDEN = "include_device_hidden"
        const val KEY_HIDDEN_PROMPT_DISMISSED = "hidden_prompt_dismissed"
    }
}
