package com.example.fram.ai

import android.os.Process
import android.util.Log
import java.io.File

/**
 * Keeps on-device inference from starving the UI thread.
 *
 * Cactus runs its native compute on `Dispatchers.Default`, and the native
 * worker threads it spawns inherit that thread's name ("DefaultDispatch…")
 * and normal priority. They use every CPU core, so while tagging runs the
 * UI thread has to compete with them, causing dropped frames.
 *
 * While tagging is active we lower every such thread to background priority
 * (Linux nice 10). The UI and render threads keep their higher priority, so
 * the scheduler always serves them first. Tagging still uses all idle CPU.
 *
 * Side effect: other Default/IO coroutine work (e.g. thumbnail decoding)
 * also runs at background priority during tagging, which is acceptable.
 */
object WorkerPriority {

    private const val TAG = "WorkerPriority"
    private const val THREAD_NAME_PREFIX = "DefaultDispatch"

    /** Lowers all matching threads. Cheap; call periodically (new threads appear). */
    fun lower() = apply(Process.THREAD_PRIORITY_BACKGROUND)

    /** Restores normal priority once tagging stops. */
    fun restore() = apply(Process.THREAD_PRIORITY_DEFAULT)

    private fun apply(priority: Int) {
        val tasks = File("/proc/self/task").listFiles() ?: return
        for (task in tasks) {
            val tid = task.name.toIntOrNull() ?: continue
            val name = runCatching { File(task, "comm").readText().trim() }.getOrNull() ?: continue
            if (!name.startsWith(THREAD_NAME_PREFIX)) continue
            try {
                if (Process.getThreadPriority(tid) != priority) Process.setThreadPriority(tid, priority)
            } catch (e: Exception) {
                // Thread exited between listing and update – ignore.
                Log.v(TAG, "Could not set priority of $tid: ${e.message}")
            }
        }
    }
}
