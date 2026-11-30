package com.example.fram.ai

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.util.Log
import com.cactus.CactusCompletionParams
import com.cactus.CactusContextInitializer
import com.cactus.CactusInitParams
import com.cactus.CactusLM
import com.cactus.ChatMessage
import com.cactus.services.CactusConfig
import kotlinx.coroutines.runBlocking
import kotlin.concurrent.thread

/**
 * Runs the on-device model in its OWN process (`:ai`, see AndroidManifest).
 *
 * Why: a single inference call is one blocking native call that can't be
 * cancelled. If it misbehaves (memory runaway), Android would otherwise kill
 * the whole app – the UI included – and the phone starts thrashing. Here only
 * this process dies:
 *  - a watchdog thread kills this process when native memory grows more than
 *    [RUNAWAY_BYTES] above the loaded-model baseline;
 *  - the app ([AiProcessClient]) notices, marks that photo as failed and goes on.
 *
 * Protocol (Messenger): MSG_TAG {slug, image, system, user, maxTokens} ->
 * MSG_RESULT {text} or MSG_ERROR {message}. MSG_UNLOAD frees the model.
 */
class AiProcessService : Service() {

    private lateinit var worker: HandlerThread
    private lateinit var messenger: Messenger
    private val lm by lazy { CactusLM() }
    private var loadedSlug: String? = null

    @Volatile private var baselineBytes = 0L
    @Volatile private var busy = false

    override fun onCreate() {
        super.onCreate()
        CactusContextInitializer.initialize(this)
        CactusConfig.isTelemetryEnabled = false
        // Background priority: inference must never compete with the UI.
        worker = HandlerThread("fram-ai", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
        messenger = Messenger(Handler(worker.looper, ::handle))
        startWatchdog()
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        runCatching { lm.unload() }
        worker.quitSafely()
        super.onDestroy()
    }

    private fun handle(msg: Message): Boolean {
        val reply = msg.replyTo ?: return true
        when (msg.what) {
            MSG_TAG -> {
                val data = msg.data
                val out = Message.obtain(null, MSG_RESULT)
                try {
                    out.data = Bundle().apply { putString(KEY_TEXT, tag(data)) }
                } catch (e: Throwable) {
                    Log.w(TAG, "Tagging failed", e)
                    out.what = MSG_ERROR
                    out.data = Bundle().apply {
                        putString(KEY_ERROR, e.message ?: e::class.simpleName)
                        putBoolean(KEY_NOT_DOWNLOADED, e is ModelNotDownloadedException)
                    }
                }
                runCatching { reply.send(out) }
            }
            MSG_UNLOAD -> {
                runCatching { lm.unload() }
                loadedSlug = null
                runCatching { reply.send(Message.obtain(null, MSG_RESULT)) }
            }
        }
        return true
    }

    /** Loads the model if needed and runs one vision completion. */
    private fun tag(data: Bundle): String = runBlocking {
        val slug = data.getString(KEY_SLUG)!!
        if (loadedSlug != slug || !lm.isLoaded()) {
            if (!com.cactus.CactusModelManager.isModelDownloaded(slug)) throw ModelNotDownloadedException(slug)
            if (lm.isLoaded()) lm.unload()
            lm.initializeModel(CactusInitParams(model = slug, contextSize = CONTEXT_SIZE))
            loadedSlug = slug
            baselineBytes = Debug.getNativeHeapAllocatedSize()
            Log.i(TAG, "Model $slug loaded, native heap ${baselineBytes / MB} MB")
        }
        lm.reset() // each photo is independent
        busy = true
        try {
            val result = lm.generateCompletion(
                messages = listOf(
                    ChatMessage(content = data.getString(KEY_SYSTEM)!!, role = "system"),
                    ChatMessage(content = data.getString(KEY_USER)!!, role = "user", images = listOf(data.getString(KEY_IMAGE)!!)),
                ),
                params = CactusCompletionParams(model = slug, maxTokens = data.getInt(KEY_MAX_TOKENS), temperature = 0.2),
            )
            if (result == null || !result.success) error(result?.response ?: "Model returned no result")
            result.response.orEmpty()
        } finally {
            busy = false
        }
    }

    /** Kills this process if one inference makes native memory run away. */
    private fun startWatchdog() = thread(isDaemon = true, name = "fram-ai-watchdog") {
        while (true) {
            Thread.sleep(WATCH_INTERVAL_MS)
            val base = baselineBytes
            if (!busy || base == 0L) continue
            val now = Debug.getNativeHeapAllocatedSize()
            if (now - base > RUNAWAY_BYTES) {
                Log.e(TAG, "Native memory runaway (${now / MB} MB, model ${base / MB} MB): restarting AI process")
                Process.killProcess(Process.myPid())
            }
        }
    }

    companion object {
        private const val TAG = "AiProcessService"
        private const val MB = 1_048_576L
        private const val CONTEXT_SIZE = 2048
        /**
         * Normal peak while tagging one photo is ~0.9 GB above the loaded model
         * (lfm2-vl-450m); a runaway grows ~100 MB/s, so this catches it within seconds.
         */
        private const val RUNAWAY_BYTES = 1_600L * MB
        private const val WATCH_INTERVAL_MS = 500L

        const val MSG_TAG = 1
        const val MSG_UNLOAD = 2
        const val MSG_RESULT = 10
        const val MSG_ERROR = 11

        const val KEY_SLUG = "slug"
        const val KEY_IMAGE = "image"
        const val KEY_SYSTEM = "system"
        const val KEY_USER = "user"
        const val KEY_MAX_TOKENS = "maxTokens"
        const val KEY_TEXT = "text"
        const val KEY_ERROR = "error"
        const val KEY_NOT_DOWNLOADED = "notDownloaded"
    }
}
