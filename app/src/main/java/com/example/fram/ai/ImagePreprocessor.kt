package com.example.fram.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.example.fram.data.media.MediaThumbnails
import com.example.fram.data.model.Photo
import java.io.File
import kotlin.math.max

/**
 * Prepares an image for the model: Cactus takes a file *path*, while gallery
 * items are content URIs – so we write a small JPEG copy into the cache.
 *
 *  - Photos: the system's cached MediaStore thumbnail (fast), falling back to
 *    a down-scaled decode of the original.
 *  - Videos: the system's video thumbnail (a representative frame), so videos
 *    get tagged by what they show.
 *
 * The vision model downsizes its input anyway, so quality is unaffected.
 */
class ImagePreprocessor(private val context: Context) {

    private val dir = File(context.cacheDir, "tagging").apply { mkdirs() }

    /** Writes a down-scaled JPEG for [item] and returns it. Caller deletes it. */
    fun prepare(item: Photo): File {
        val bitmap = MediaThumbnails.load(context, item.uri, item.isVideo, MAX_SIDE)
            ?: if (item.isVideo) throw IllegalStateException("No thumbnail for video ${item.id}")
            else decodeScaled(item.uri, MAX_SIDE)
        val out = File(dir, "${item.id}.jpg")
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        bitmap.recycle()
        return out
    }

    private fun decodeScaled(uri: Uri, maxSide: Int): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder also applies EXIF rotation.
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val (w, h) = info.size.width to info.size.height
                val scale = maxSide.toFloat() / max(w, h)
                if (scale < 1f) decoder.setTargetSize((w * scale).toInt(), (h * scale).toInt())
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        // Legacy path: two-pass decode with inSampleSize.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: throw IllegalArgumentException("Cannot decode $uri")
    }

    private companion object {
        const val MAX_SIDE = 512
        const val JPEG_QUALITY = 85
    }
}
