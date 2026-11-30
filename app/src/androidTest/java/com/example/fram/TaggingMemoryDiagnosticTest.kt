package com.example.fram

import android.graphics.Bitmap
import android.os.Debug
import android.os.Process
import android.util.Log
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cactus.CactusCompletionParams
import com.cactus.CactusContextInitializer
import com.cactus.CactusInitParams
import com.cactus.CactusLM
import com.cactus.ChatMessage
import com.cactus.services.CactusConfig
import com.example.fram.data.media.MediaThumbnails
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.concurrent.thread

/**
 * Diagnostic (not part of the normal test run): runs one on-device tagging
 * call and logs native memory over time under tag "FramDiag".
 *
 *   adb shell am instrument -w -e class com.example.fram.TaggingMemoryDiagnosticTest \
 *       -e uri content://media/external/images/media/<id> -e model lfm2-vl-450m \
 *       com.example.fram.test/androidx.test.runner.AndroidJUnitRunner
 *
 * Safety: kills its own process if native memory passes [LIMIT_BYTES], so a
 * runaway call can't make the phone thrash.
 */
@RunWith(AndroidJUnit4::class)
class TaggingMemoryDiagnosticTest {

    @Test
    fun tagOneImageAndWatchMemory() {
        val args = InstrumentationRegistry.getArguments()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val uri = (args.getString("uri") ?: return).toUri()
        val model = args.getString("model") ?: "lfm2-vl-450m"
        val side = args.getString("side")?.toInt() ?: 384 // same cap as ImagePreprocessor.MAX_SIDE
        val maxTokens = args.getString("maxTokens")?.toInt() ?: 48

        CactusContextInitializer.initialize(ctx)
        CactusConfig.isTelemetryEnabled = false

        val bitmap = MediaThumbnails.load(ctx, uri, isVideo = false, maxSide = side) ?: error("no thumbnail")
        val file = File(ctx.cacheDir, "diag.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        log("input ${bitmap.width}x${bitmap.height} ${file.length() / 1024} KB, model=$model maxTokens=$maxTokens")

        // Watchdog: sample native heap, abort before the phone starts thrashing.
        var running = true
        val start = System.currentTimeMillis()
        thread(isDaemon = true) {
            while (running) {
                val mb = Debug.getNativeHeapAllocatedSize() / 1_048_576
                log("t=${(System.currentTimeMillis() - start) / 1000}s nativeHeap=${mb} MB")
                if (mb * 1_048_576 > LIMIT_BYTES) {
                    log("ABORT: native heap over limit")
                    Process.killProcess(Process.myPid())
                }
                Thread.sleep(1000)
            }
        }

        runBlocking {
            val lm = CactusLM()
            lm.initializeModel(CactusInitParams(model = model, contextSize = 2048))
            log("model loaded, nativeHeap=${Debug.getNativeHeapAllocatedSize() / 1_048_576} MB")
            lm.reset()
            val result = lm.generateCompletion(
                messages = listOf(
                    ChatMessage("You are a photo tagging assistant. You reply only with comma-separated keywords.", "system"),
                    ChatMessage(
                        "List 5 to 8 short tags for this photo. Reply with the tags only, separated by commas.",
                        "user",
                        images = listOf(file.absolutePath),
                    ),
                ),
                params = CactusCompletionParams(model = model, maxTokens = maxTokens, temperature = 0.2),
            )
            log("done in ${System.currentTimeMillis() - start} ms: success=${result?.success} tokens=${result?.decodeTokens} response=${result?.response}")
            lm.unload()
        }
        running = false
    }

    private fun log(msg: String) = Log.i("FramDiag", msg)

    private companion object {
        const val LIMIT_BYTES = 3L * 1024 * 1024 * 1024
    }
}
