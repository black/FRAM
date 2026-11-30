package com.example.fram.ai

import com.cactus.CactusCompletionParams
import com.cactus.CactusInitParams
import com.cactus.CactusLM
import com.cactus.CactusModel
import com.cactus.CactusModelManager
import com.cactus.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Owns the single [CactusLM] instance and serialises every call to it
 * (the native context is not thread-safe).
 *
 * Responsibilities:
 *  - list vision-capable models from the Cactus catalog (needs network once)
 *  - download / delete model weights
 *  - load the model into memory and run multimodal completions (offline)
 */
class CactusModelService {

    /** Observable state for the AI settings screen. */
    sealed interface State {
        data object Idle : State
        data class Downloading(val slug: String) : State
        data class Loading(val slug: String) : State
        data class Ready(val slug: String) : State
        data class Error(val message: String) : State
    }

    private val lm = CactusLM()
    private val lock = Mutex()
    private var loadedSlug: String? = null

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /**
     * Vision models from the Cactus catalog. Requires network the first time;
     * offline it falls back to the models already on disk.
     */
    suspend fun visionModels(): List<CactusModel> = withContext(Dispatchers.IO) {
        runCatching { lm.getModels().filter { it.supports_vision } }.getOrDefault(emptyList())
    }

    /** Slugs present on disk – usable fully offline. */
    fun downloadedModels(): List<String> =
        runCatching { CactusModelManager.getDownloadedModels() }.getOrDefault(emptyList())

    fun isDownloaded(slug: String): Boolean =
        runCatching { CactusModelManager.isModelDownloaded(slug) }.getOrDefault(false)

    /** Downloads model weights (one-time, needs internet). */
    suspend fun download(slug: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            _state.value = State.Downloading(slug)
            try {
                lm.downloadModel(slug)
                _state.value = State.Idle
            } catch (e: Throwable) {
                _state.value = State.Error("Download failed: ${e.message ?: e::class.simpleName}")
                throw e
            }
        }
    }

    /** Frees memory and deletes the weights of [slug]. */
    suspend fun delete(slug: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (loadedSlug == slug) {
                lm.unload()
                loadedSlug = null
            }
            CactusModelManager.deleteModel(slug)
            _state.value = State.Idle
        }
    }

    /**
     * Runs a vision completion for one image file and returns the raw model text.
     * Loads (or switches) the model on first use. Fully on-device.
     *
     * @throws ModelNotDownloadedException if [slug] isn't on disk.
     */
    suspend fun describeImage(
        slug: String,
        imagePath: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
    ): String = withContext(Dispatchers.IO) {
        lock.withLock {
            ensureLoaded(slug)
            // Each photo is independent: clear the KV cache from the previous one.
            lm.reset()
            val result = lm.generateCompletion(
                messages = listOf(
                    ChatMessage(content = systemPrompt, role = "system"),
                    ChatMessage(content = userPrompt, role = "user", images = listOf(imagePath)),
                ),
                params = CactusCompletionParams(
                    model = slug,
                    maxTokens = maxTokens,
                    temperature = 0.2,
                ),
            )
            if (result == null || !result.success) {
                throw IllegalStateException("Model returned no result")
            }
            result.response.orEmpty()
        }
    }

    /** Releases the model from memory (weights stay on disk). */
    suspend fun unload() = withContext(Dispatchers.IO) {
        lock.withLock {
            lm.unload()
            loadedSlug = null
            _state.value = State.Idle
        }
    }

    /** Must be called while holding [lock]. */
    private suspend fun ensureLoaded(slug: String) {
        if (loadedSlug == slug && lm.isLoaded()) return
        if (!isDownloaded(slug)) throw ModelNotDownloadedException(slug)
        _state.value = State.Loading(slug)
        try {
            if (lm.isLoaded()) lm.unload()
            lm.initializeModel(CactusInitParams(model = slug, contextSize = CONTEXT_SIZE))
            loadedSlug = slug
            _state.value = State.Ready(slug)
        } catch (e: Throwable) {
            loadedSlug = null
            _state.value = State.Error("Could not load model: ${e.message ?: e::class.simpleName}")
            throw e
        }
    }

    companion object {
        /** Context window; images + a short prompt + ~64 output tokens fit easily. */
        private const val CONTEXT_SIZE = 2048

        /**
         * Preferred default when the catalog offers it (small & fast vision model).
         * Any `supports_vision` model from the catalog works.
         */
        const val PREFERRED_MODEL = "lfm2-vl-450m"
    }
}

class ModelNotDownloadedException(slug: String) :
    IllegalStateException("Model \"$slug\" is not downloaded yet")
