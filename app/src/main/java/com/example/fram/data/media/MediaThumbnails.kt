package com.example.fram.data.media

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import java.io.File
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size

/**
 * System-generated thumbnails from MediaStore. They are cached by Android,
 * so they are far cheaper than decoding a full photo or a video frame.
 * Blocking – call from a background thread.
 */
object MediaThumbnails {

    /**
     * Thumbnail for an image or video content URI, at most [maxSide] px.
     * Returns null when the system has none (caller can fall back).
     */
    fun load(context: Context, uri: Uri, isVideo: Boolean, maxSide: Int): Bitmap? = try {
        if (uri.scheme == "file") {
            // Hidden-folder files aren't in MediaStore: build the thumbnail ourselves.
            fromFile(File(uri.path!!), isVideo, maxSide)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.loadThumbnail(uri, Size(maxSide, maxSide), null)
        } else {
            legacy(context, uri, isVideo)
        }
    } catch (e: Exception) {
        null
    }

    @Suppress("DEPRECATION")
    private fun fromFile(file: File, isVideo: Boolean, maxSide: Int): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val size = Size(maxSide, maxSide)
            if (isVideo) ThumbnailUtils.createVideoThumbnail(file, size, null)
            else ThumbnailUtils.createImageThumbnail(file, size, null)
        } else if (isVideo) {
            ThumbnailUtils.createVideoThumbnail(file.absolutePath, MediaStore.Video.Thumbnails.MINI_KIND)
        } else {
            null // caller decodes the image itself
        }

    @Suppress("DEPRECATION")
    private fun legacy(context: Context, uri: Uri, isVideo: Boolean): Bitmap? {
        val id = ContentUris.parseId(uri)
        return if (isVideo) {
            MediaStore.Video.Thumbnails.getThumbnail(context.contentResolver, id, MediaStore.Video.Thumbnails.MINI_KIND, null)
        } else {
            MediaStore.Images.Thumbnails.getThumbnail(context.contentResolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null)
        }
    }
}
