package com.example.fram.ai

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import android.app.ActivityManager

/**
 * App-side connection to [AiProcessService] (the separate `:ai` process).
 *
 * If that process dies mid-request (memory watchdog, or Android killing it),
 * the pending call fails with [AiProcessDiedException] instead of taking the
 * app down; the next call simply starts the process again.
 */
class AiProcessClient(private val context: Context) {

    private val lock = Mutex()
    private var service: Messenger? = null
    private var connected: CompletableDeferred<Messenger>? = null
    private var pending: CompletableDeferred<Message>? = null

    private val replies = Messenger(Handler(Looper.getMainLooper()) { msg ->
        pending?.complete(Message.obtain(msg))
        true
    })

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val m = Messenger(binder)
            service = m
            connected?.complete(m)
        }

        override fun onServiceDisconnected(name: ComponentName) {
            // Process died (watchdog / low memory): fail the call in flight.
            service = null
            connected = null
            pending?.completeExceptionally(AiProcessDiedException())
        }

        override fun onBindingDied(name: ComponentName) {
            onServiceDisconnected(name)
            runCatching { context.unbindService(this) }
        }
    }

    /** Runs one tagging request in the AI process. One request at a time. */
    suspend fun describeImage(slug: String, imagePath: String, system: String, user: String, maxTokens: Int): String =
        lock.withLock {
            val reply = request(AiProcessService.MSG_TAG, Bundle().apply {
                putString(AiProcessService.KEY_SLUG, slug)
                putString(AiProcessService.KEY_IMAGE, imagePath)
                putString(AiProcessService.KEY_SYSTEM, system)
                putString(AiProcessService.KEY_USER, user)
                putInt(AiProcessService.KEY_MAX_TOKENS, maxTokens)
            })
            when (reply.what) {
                AiProcessService.MSG_RESULT -> reply.data.getString(AiProcessService.KEY_TEXT).orEmpty()
                else -> {
                    val message = reply.data.getString(AiProcessService.KEY_ERROR) ?: "Tagging failed"
                    if (reply.data.getBoolean(AiProcessService.KEY_NOT_DOWNLOADED)) throw ModelNotDownloadedException(slug)
                    throw IllegalStateException(message)
                }
            }
        }

    /** Frees the model's memory in the AI process (e.g. before deleting it). */
    suspend fun unload() = lock.withLock {
        if (service != null) runCatching { request(AiProcessService.MSG_UNLOAD, Bundle()) }
    }

    private suspend fun request(what: Int, data: Bundle): Message {
        val messenger = connect()
        val answer = CompletableDeferred<Message>()
        pending = answer
        try {
            messenger.send(Message.obtain(null, what).apply {
                this.data = data
                replyTo = replies
            })
            // Generous: a large model on a slow phone can take a minute per photo.
            return withTimeoutOrNull(REQUEST_TIMEOUT_MS) { answer.await() }
                ?: run {
                    // Stuck: stop the AI process and report it like a crash of that process.
                    killAiProcess()
                    throw AiProcessDiedException()
                }
        } finally {
            pending = null
        }
    }

    /** Kills the `:ai` process (same app, so allowed); it restarts on the next request. */
    private fun killAiProcess() {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        am.runningAppProcesses
            ?.firstOrNull { it.processName == context.packageName + AI_PROCESS_SUFFIX }
            ?.let { android.os.Process.killProcess(it.pid) }
        service = null
        connected = null
    }

    private suspend fun connect(): Messenger {
        service?.let { return it }
        val waiting = CompletableDeferred<Messenger>()
        connected = waiting
        val ok = context.bindService(Intent(context, AiProcessService::class.java), connection, Context.BIND_AUTO_CREATE)
        if (!ok) throw IllegalStateException("Could not start the AI process")
        return withTimeout(CONNECT_TIMEOUT_MS) { waiting.await() }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 30_000L
        const val REQUEST_TIMEOUT_MS = 5 * 60_000L
        const val AI_PROCESS_SUFFIX = ":ai"
    }
}

/** The AI process died while working on a photo (memory runaway or killed by Android). */
class AiProcessDiedException : IllegalStateException("The AI stopped while processing this item")
