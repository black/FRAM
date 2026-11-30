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
) {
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

    /** Drains the queue while a side job keeps inference threads at low priority. */
    private suspend fun runQueue() {
        val priorityKeeper = scope.launch {
            // Native worker threads can be (re)created per inference: re-apply often.
            while (isActive) {
                WorkerPriority.lower()
                delay(PRIORITY_REFRESH_MS)
            }
        }
        try {
            drain()
        } finally {
            priorityKeeper.cancel()
            WorkerPriority.restore()
        }
    }

    private suspend fun drain() {
        while (true) {
            val id = synchronized(queue) {
                queue.firstOrNull()?.also { queue.remove(it) }
            } ?: break

            _progress.update { it.copy(currentPhotoId = id) }
            val start = SystemClock.elapsedRealtime()
            try {
                tagOne(id)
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
        val file = withContext(Dispatchers.IO) { preprocessor.prepare(photo) }
        try {
            val tags = tagger.tag(file)
            repository.setAiTags(photo.id, tags)
        } finally {
            file.delete()
        }
    }

    private fun fail(message: String?) {
        synchronized(queue) { queue.clear() }
        _progress.update { it.copy(isRunning = false, currentPhotoId = null, lastError = message) }
    }

    private companion object {
        const val TAG = "TaggingManager"
        const val PRIORITY_REFRESH_MS = 1_000L
    }
}
