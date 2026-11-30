package com.example.fram.ai

import android.os.SystemClock
import android.util.Log
import com.example.fram.data.PhotoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Background queue that runs AI tagging photo-by-photo.
 *
 * - Lives in the application scope, so it keeps going while you browse.
 * - Photos are processed one at a time (on-device models use a lot of RAM).
 * - Inference threads are kept at background priority ([WorkerPriority]) so
 *   scrolling stays smooth while tagging runs.
 * - Progress is exposed through [progress] for the UI.
 */
class TaggingManager(
    private val scope: CoroutineScope,
    private val repository: PhotoRepository,
    private val preprocessor: ImagePreprocessor,
    private val tagger: ImageTagger,
    private val inFlight: InFlightStore,
) {
    /**
     * Remembers the item being tagged right now, on disk. If the app dies in
     * the middle (e.g. out of memory), that item is marked FAILED on the next
     * start, so one problematic photo can never cause a crash loop.
     */
    interface InFlightStore {
        var inFlightId: Long?
    }

    /** Consecutive items whose AI process died; too many -> stop and tell the user. */
    private var consecutiveDeaths = 0

    /** Call once at startup, after the library is loaded. */
    suspend fun recoverFromCrash() {
        val id = inFlight.inFlightId ?: return
        Log.w(TAG, "App stopped while tagging $id last time: skipping it")
        runCatching { repository.markAiFailed(id) }
        inFlight.inFlightId = null
    }

    data class Progress(
        val isRunning: Boolean = false,
        val done: Int = 0,
        val total: Int = 0,
        val currentPhotoId: Long? = null,
        val lastError: String? = null,
        /** Duration of the last tagged photo, for the UI's time estimate. */
        val lastPhotoMs: Long? = null,
    ) {
        val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total
    }

    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    /** Pending photo ids, insertion ordered, no duplicates. Guarded by `synchronized(queue)`. */
    private val queue = LinkedHashSet<Long>()
    private var worker: Job? = null

    /**
     * Queue every item the model hasn't processed yet. Progress is stored per
     * item in the DB, so after a restart this continues where it left off.
     */
    fun tagAllUntagged() = enqueue(repository.untaggedPhotos().map { it.id })

    /** Queue specific photos (e.g. "Auto-tag" in the viewer re-tags one photo). */
    fun enqueue(ids: List<Long>) {
        if (ids.isEmpty()) return
        synchronized(queue) {
            val before = queue.size
            queue.addAll(ids)
            val added = queue.size - before
            _progress.update {
                if (it.isRunning) it.copy(total = it.total + added)
                else Progress(isRunning = true, total = queue.size)
            }
        }
        if (worker?.isActive != true) worker = scope.launch { runQueue() }
    }

    /** Stops after the current photo; remaining photos stay untagged. */
    fun cancel() {
        synchronized(queue) { queue.clear() }
        worker?.cancel()
        _progress.update { it.copy(isRunning = false, currentPhotoId = null) }
    }

    /**
     * Drains the queue. Inference itself runs in the `:ai` process at
     * background priority (see AiProcessService), so the UI stays smooth.
     */
    private suspend fun runQueue() = drain()

    private suspend fun drain() {
        while (true) {
            val id = synchronized(queue) {
                queue.firstOrNull()?.also { queue.remove(it) }
            } ?: break

            _progress.update { it.copy(currentPhotoId = id) }
            val start = SystemClock.elapsedRealtime()
            try {
                tagOne(id)
                consecutiveDeaths = 0
                val ms = SystemClock.elapsedRealtime() - start
                Log.i(TAG, "Tagged photo $id in $ms ms")
                _progress.update { it.copy(lastError = null, lastPhotoMs = ms) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ModelNotDownloadedException) {
                // No point continuing: every photo would fail the same way.
                fail(e.message)
                return
            } catch (e: NoModelSelectedException) {
                fail(e.message)
                return
            } catch (e: AiProcessDiedException) {
                // The AI process ran out of memory on this item: skip it for good.
                Log.w(TAG, "AI process died on $id", e)
                runCatching { repository.markAiFailed(id) }
                if (++consecutiveDeaths >= MAX_CONSECUTIVE_DEATHS) {
                    fail("Tagging stopped: the AI keeps running out of memory. Try a smaller model in the AI tab.")
                    return
                }
            } catch (e: Throwable) {
                // One bad item shouldn't stop the batch: remember the failure (so it
                // isn't retried on every launch), log and move on.
                Log.w(TAG, "Tagging failed for $id", e)
                runCatching { repository.markAiFailed(id) }
                _progress.update { it.copy(lastError = e.message ?: "Tagging failed") }
            }
            _progress.update { it.copy(done = it.done + 1) }
        }
        _progress.update { it.copy(isRunning = false, currentPhotoId = null) }
    }

    private suspend fun tagOne(id: Long) {
        val photo = repository.photo(id) ?: return
        inFlight.inFlightId = photo.id
        val file = withContext(Dispatchers.IO) { preprocessor.prepare(photo) }
        Log.i(TAG, "Tagging ${photo.id} '${photo.name}' (${photo.kind}, ${photo.folderName}) input=${describe(file)}")
        try {
            val tags = tagger.tag(file)
            repository.setAiTags(photo.id, tags)
        } finally {
            file.delete()
            inFlight.inFlightId = null
        }
    }

    /** "512x384 41 KB" – size of the JPEG handed to the model (for diagnostics). */
    private fun describe(file: java.io.File): String {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.absolutePath, o)
        return "${o.outWidth}x${o.outHeight} ${file.length() / 1024} KB"
    }

    private fun fail(message: String?) {
        synchronized(queue) { queue.clear() }
        _progress.update { it.copy(isRunning = false, currentPhotoId = null, lastError = message) }
    }

    private companion object {
        const val TAG = "TaggingManager"
        const val PRIORITY_REFRESH_MS = 1_000L
        const val MAX_CONSECUTIVE_DEATHS = 3
    }
}
