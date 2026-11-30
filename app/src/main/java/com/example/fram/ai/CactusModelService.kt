package com.example.fram.ai

import android.content.Context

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
class CactusModelService(context: Context) {

    /** Inference runs in the :ai process; this instance only manages downloads. */
    private val ai = AiProcessClient(context.applicationContext)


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
        ai.unload() // free it in the AI process before deleting the files
        lock.withLock {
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
    ): String {
        if (_state.value !is State.Ready) _state.value = State.Loading(slug)
        return try {
            // Runs in the separate :ai process (see AiProcessService): a runaway
            // inference can't crash the app or freeze the UI.
            ai.describeImage(slug, imagePath, systemPrompt, userPrompt, maxTokens)
                .also { _state.value = State.Ready(slug) }
        } catch (e: ModelNotDownloadedException) {
            _state.value = State.Idle
            throw e
        } catch (e: AiProcessDiedException) {
            _state.value = State.Idle // the process (and model) restarts on the next photo
            throw e
        }
    }

    /** Releases the model from memory (weights stay on disk). */
    suspend fun unload() {
        ai.unload()
        _state.value = State.Idle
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
