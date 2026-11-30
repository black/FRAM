package com.example.fram.data.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import com.example.fram.data.local.PhotoDatabase.PhotoRow
import com.example.fram.data.model.MediaKind

/**
 * Reads the device's images and videos through [MediaStore].
 * Blocking – call from a background dispatcher.
 *
 * Images and videos share MediaStore's files table, so their `_ID`s never
 * collide and can be used as one key space.
 */
class MediaStoreSource(private val context: Context) {

    fun queryAll(): List<PhotoRow> =
        (query(MediaKind.IMAGE) + query(MediaKind.VIDEO)).sortedByDescending { it.dateTaken }

    private fun query(kind: MediaKind): List<PhotoRow> {
        val collection: Uri = when (kind) {
            MediaKind.IMAGE -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            MediaKind.VIDEO -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(DATE_TAKEN)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            add(BUCKET_ID)
            add(BUCKET_NAME)
            if (kind == MediaKind.VIDEO) add(MediaStore.Video.VideoColumns.DURATION)
        }.toTypedArray()

        val result = mutableListOf<PhotoRow>()
        try {
            context.contentResolver.query(collection, projection, null, null, null)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val takenCol = c.getColumnIndexOrThrow(DATE_TAKEN)
                val addedCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val wCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                val hCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                val bucketIdCol = c.getColumnIndex(BUCKET_ID)
                val bucketNameCol = c.getColumnIndex(BUCKET_NAME)
                val durCol = if (kind == MediaKind.VIDEO) c.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1

                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val taken = c.getLong(takenCol)
                    // DATE_ADDED is in seconds, DATE_TAKEN in millis.
                    val date = if (taken > 0) taken else c.getLong(addedCol) * 1000L
                    result += PhotoRow(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        name = c.getString(nameCol) ?: "media_$id",
                        dateTaken = date,
                        width = c.getInt(wCol),
                        height = c.getInt(hCol),
                        kind = kind,
                        durationMs = if (durCol >= 0) c.getLong(durCol) else 0,
                        folderId = (if (bucketIdCol >= 0) c.getString(bucketIdCol) else null).orEmpty(),
                        folderName = (if (bucketNameCol >= 0) c.getString(bucketNameCol) else null).orEmpty(),
                    )
                }
            }
        } catch (e: SecurityException) {
            // E.g. video permission not granted: return what we're allowed to see.
            Log.w(TAG, "No access to $kind", e)
        }
        return result
    }

    private companion object {
        const val TAG = "MediaStoreSource"

        /** DATE_TAKEN lives on MediaColumns from Q; Images/Video columns before. */
        @Suppress("InlinedApi")
        val DATE_TAKEN: String = MediaStore.Images.ImageColumns.DATE_TAKEN

        /**
         * Source folder ("bucket") of the file, e.g. "WhatsApp Images", "Download".
         * Same column names for images and videos on every API level.
         */
        const val BUCKET_ID: String = MediaStore.Images.ImageColumns.BUCKET_ID
        const val BUCKET_NAME: String = MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME
    }
}
