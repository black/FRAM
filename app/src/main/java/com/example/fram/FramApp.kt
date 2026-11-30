package com.example.fram

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import android.os.Build
import com.example.fram.ui.common.VideoThumbnailFetcher
import com.cactus.CactusContextInitializer
import com.cactus.services.CactusConfig
import com.example.fram.ai.CactusImageTagger
import com.example.fram.ai.CactusModelService
import com.example.fram.ai.ImagePreprocessor
import com.example.fram.ai.TaggingManager
import com.example.fram.data.PhotoRepository
import com.example.fram.data.VisibleLibrary
import com.example.fram.data.media.HiddenMediaScanner
import com.example.fram.data.media.MediaActions
import com.example.fram.data.local.PhotoDatabase
import com.example.fram.data.media.MediaStoreSource
import com.example.fram.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application entry point. Initialises Cactus and builds the [AppContainer].
 */
class FramApp : Application(), SingletonImageLoader.Factory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()

        // Cactus needs an Android context before any model call.
        CactusContextInitializer.initialize(this)
        // Fully offline app: never send usage telemetry.
        CactusConfig.isTelemetryEnabled = false

        container = AppContainer(this)
        container.appScope.launch { container.repository.loadCached() }
    }

    /**
     * Coil image loader used by every thumbnail:
     *  - video thumbnails via [VideoThumbnailFetcher];
     *  - animated GIF / WebP (and HEIF sequences) play in thumbnails and the
     *    viewer. Android 9+ uses the platform's animated decoder (GIF + WebP);
     *    older versions fall back to Coil's GIF decoder (GIF only).
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(VideoThumbnailFetcher.Factory(context))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .build()
}

/**
 * Minimal manual dependency injection: one place that wires every singleton.
 * Swap implementations here (e.g. a different [com.example.fram.ai.ImageTagger]).
 */
class AppContainer(context: Context) {
    /** Lives as long as the process – used for work that must outlive screens. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsStore(context)

    val hiddenScanner = HiddenMediaScanner(context)

    val repository = PhotoRepository(
        db = PhotoDatabase(context),
        mediaStore = MediaStoreSource(context),
        hiddenScanner = hiddenScanner,
        appScope = appScope,
    )

    /** Delete / move / share for selected items. */
    val mediaActions = MediaActions(context)

    /** Whether the hidden-folder scan should run (switch on + access granted). */
    val includeHiddenNow: Boolean
        get() = settings.includeDeviceHidden.value && hiddenScanner.hasAccess()

    /** What screens display: the library minus folders / collections hidden in FRAM. */
    val library = VisibleLibrary(repository, settings, appScope)

    val modelService = CactusModelService()

    val taggingManager = TaggingManager(
        scope = appScope,
        repository = repository,
        preprocessor = ImagePreprocessor(context),
        tagger = CactusImageTagger(modelService) { settings.modelSlug.value },
    )

    private var syncJob: Job? = null

    /**
     * Re-scan the library, then auto-tag new photos if enabled and possible.
     * Calls while a scan is already running are ignored, unless [force] is set
     * (e.g. right after a permission change), which queues one more scan.
     */
    fun syncAndAutoTag(force: Boolean = false) {
        val running = syncJob?.takeIf { it.isActive }
        if (running != null && !force) return
        syncJob = appScope.launch {
            running?.join()
            // Hidden-folder media only when switched on AND All files access is granted.
            repository.syncWithDevice(includeHiddenNow)
            val slug = settings.modelSlug.value
            if (settings.autoTagNew.value && slug != null && modelService.isDownloaded(slug)) {
                taggingManager.tagAllUntagged()
            }
        }
    }
}

/** Convenience accessor: `context.appContainer`. */
val Context.appContainer: AppContainer
    get() = (applicationContext as FramApp).container
