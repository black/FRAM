package com.example.fram.data

import android.util.Log
import androidx.core.net.toUri
import com.example.fram.data.local.PhotoDatabase
import com.example.fram.data.media.HiddenMediaScanner
import com.example.fram.data.media.MediaStoreSource
import com.example.fram.data.model.AiState
import com.example.fram.data.model.MediaKind
import com.example.fram.data.model.Photo
import com.example.fram.data.model.TagSource
import com.example.fram.domain.FolderBuilder
import com.example.fram.domain.Tags
import com.example.fram.data.model.MediaFolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Single source of truth for photos, tags and collections.
 *
 * The full library is kept in memory as a [StateFlow] (fast, offline search),
 * and every write goes to SQLite first and then refreshes the flow.
 */
class PhotoRepository(
    private val db: PhotoDatabase,
    private val mediaStore: MediaStoreSource,
    private val hiddenScanner: HiddenMediaScanner,
    appScope: CoroutineScope,
) {
    private val _photos = MutableStateFlow<List<Photo>>(emptyList())
    /** All photos, newest first. */
    val photos: StateFlow<List<Photo>> = _photos.asStateFlow()

    /** Source folders (WhatsApp, Download, Camera…), most recently updated first. */
    val folders: StateFlow<List<MediaFolder>> = photos
        .map { FolderBuilder.build(it) }
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val writeLock = Mutex()

    /** Loads cached data from the DB without touching MediaStore (fast startup). */
    // Under the lock so a slow cache read can't overwrite a newer scan result.
    suspend fun loadCached() = withContext(Dispatchers.IO) { writeLock.withLock { reload() } }

    /**
     * Re-scans the device library and mirrors it into the DB.
     *
     * @param includeHidden also walk storage for media in `.nomedia` / dot
     *        folders, which MediaStore never lists (needs All files access).
     *        When false, previously found hidden items are removed again.
     */
    suspend fun syncWithDevice(includeHidden: Boolean) = withContext(Dispatchers.IO) {
        _isSyncing.value = true
        try {
            writeLock.withLock {
                val indexed = mediaStore.queryAll()
                val hidden = if (includeHidden) hiddenScanner.scan() else emptyList()
                val items = indexed + hidden
                Log.i(TAG, "Scan: ${indexed.size} indexed + ${hidden.size} hidden items (${items.count { it.kind == MediaKind.VIDEO }} videos)")
                // Skip the (expensive) full reload when nothing changed.
                if (db.syncPhotos(items) || _photos.value.isEmpty()) reload()
            }
        } catch (e: Exception) {
            // Never crash the app because of a scan; keep the cached library.
            Log.e(TAG, "Library scan failed", e)
        } finally {
            _isSyncing.value = false
        }
    }

    fun photo(id: Long): Photo? = _photos.value.firstOrNull { it.id == id }

    fun photosWithTag(tag: String): List<Photo> = _photos.value.filter { tag in it.tags }

    /**
     * Items still waiting for the AI, newest first. Already tagged and
     * previously failed items are excluded, so a new run resumes where the
     * last one stopped instead of starting over.
     */
    fun untaggedPhotos(): List<Photo> = _photos.value.filter { it.aiState == AiState.PENDING }

    /** Adds user tags to a photo. */
    suspend fun addUserTags(photoId: Long, tags: List<String>) = writePhoto(photoId) {
        db.addTags(photoId, tags, TagSource.USER)
    }

    suspend fun removeTag(photoId: Long, tag: String) = writePhoto(photoId) {
        db.removeTag(photoId, tag)
    }

    /** Replaces the AI tags of a photo (user tags are preserved) and marks it processed. */
    suspend fun setAiTags(photoId: Long, tags: List<String>) = writePhoto(photoId) {
        db.replaceAiTags(photoId, tags)
    }

    // ------------------------------------------------------------ batch (multi-select)

    /** Adds the same user tags to many items at once. */
    suspend fun addUserTags(photoIds: Collection<Long>, tags: List<String>) = writePhotos(photoIds) { id ->
        db.addTags(id, tags, TagSource.USER)
    }

    /** Removes the given tags from many items at once. */
    suspend fun removeTags(photoIds: Collection<Long>, tags: Collection<String>) = writePhotos(photoIds) { id ->
        tags.forEach { db.removeTag(id, it) }
    }

    /**
     * After a move/delete: re-scan, then carry tags + AI state over to items
     * whose id changed ([newIds] old -> new), so nothing is lost.
     */
    suspend fun refreshAfterFileChanges(includeHidden: Boolean, newIds: Map<Long, Long> = emptyMap()) {
        syncWithDevice(includeHidden)
        if (newIds.isEmpty()) return
        withContext(Dispatchers.IO) {
            writeLock.withLock {
                newIds.forEach { (old, new) -> db.carryOver(old, new) }
                reload()
            }
        }
    }

    /** Removes prompt-echo / control-token tags saved by older versions. */
    suspend fun removeJunkTags(): Int = withContext(Dispatchers.IO) {
        writeLock.withLock {
            db.deleteTagsWhere(Tags::isJunk).also { if (it > 0) reload() }
        }
    }

    /** Retries items that failed (after a fix to the tagging pipeline). */
    suspend fun retryFailed(): Int = withContext(Dispatchers.IO) {
        writeLock.withLock {
            db.resetFailed().also { if (it > 0) reload() }
        }
    }

    /** Marks an item the AI couldn't process, so automatic runs skip it next time. */
    suspend fun markAiFailed(photoId: Long) = writePhoto(photoId) {
        db.setAiState(photoId, AiState.FAILED)
    }

    // --------------------------------------------------------------- helpers

    /**
     * Runs a DB write for ONE photo, then patches only that photo in memory.
     *
     * Re-reading the whole library after every tag (12k+ rows) caused heavy
     * allocation, GC pauses and dropped frames while tagging; this is O(1) DB
     * work plus a cheap list copy.
     */
    private suspend fun writePhoto(photoId: Long, block: () -> Unit) = withContext(Dispatchers.IO) {
        writeLock.withLock {
            block()
            val tags = db.getTags(photoId)
            val aiState = db.getAiState(photoId)
            _photos.update { list ->
                list.map { if (it.id == photoId) it.copy(tags = tags, aiState = aiState) else it }
            }
        }
    }

    /** Like [writePhoto] for many items: one DB pass, one in-memory update. */
    private suspend fun writePhotos(photoIds: Collection<Long>, block: (Long) -> Unit) = withContext(Dispatchers.IO) {
        writeLock.withLock {
            photoIds.forEach(block)
            val updated = photoIds.associateWith { db.getTags(it) to db.getAiState(it) }
            _photos.update { list ->
                list.map { p -> updated[p.id]?.let { (tags, state) -> p.copy(tags = tags, aiState = state) } ?: p }
            }
        }
    }

    /** Reads DB -> domain models and publishes them. Must run on IO. */
    private fun reload() {
        val tags = db.getAllTags()
        _photos.value = db.getAllPhotos().map { row ->
            Photo(
                id = row.id,
                uri = row.uri.toUri(),
                name = row.name,
                dateTaken = row.dateTaken,
                width = row.width,
                height = row.height,
                tags = tags[row.id].orEmpty(),
                aiState = row.aiState,
                kind = row.kind,
                durationMs = row.durationMs,
                folderId = row.folderId,
                folderName = row.folderName,
            )
        }
    }

    private companion object {
        const val TAG = "PhotoRepository"
    }
}
