package com.example.fram.ui.common

import android.content.Context
import android.net.Uri
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import coil3.size.pxOrElse
import com.example.fram.data.media.MediaThumbnails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Model for Coil: "the thumbnail of this video". Coil can't decode videos on
 * its own, so grids load `VideoThumbnail(uri)` instead of the raw video URI.
 */
data class VideoThumbnail(val uri: Uri)

/**
 * Coil fetcher that returns Android's cached video thumbnail – no extra
 * video-decoding library needed, and it's fast because the system caches it.
 */
class VideoThumbnailFetcher(
    private val context: Context,
    private val data: VideoThumbnail,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val side = max(
            options.size.width.pxOrElse { DEFAULT_SIDE },
            options.size.height.pxOrElse { DEFAULT_SIDE },
        ).coerceIn(MIN_SIDE, MAX_SIDE)
        val bitmap = MediaThumbnails.load(context, data.uri, isVideo = true, maxSide = side)
            ?: return@withContext null
        ImageFetchResult(image = bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    class Factory(private val context: Context) : Fetcher.Factory<VideoThumbnail> {
        override fun create(data: VideoThumbnail, options: Options, imageLoader: ImageLoader): Fetcher =
            VideoThumbnailFetcher(context.applicationContext, data, options)
    }

    private companion object {
        const val DEFAULT_SIDE = 512
        const val MIN_SIDE = 96
        const val MAX_SIDE = 1024
    }
}

/** What to hand Coil for an item: image URI, or its video thumbnail. */
fun com.example.fram.data.model.Photo.thumbnailModel(): Any = if (isVideo) VideoThumbnail(uri) else uri
