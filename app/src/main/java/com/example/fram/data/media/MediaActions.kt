package com.example.fram.data.media

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import com.example.fram.data.model.Photo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/**
 * File operations on the user's media: delete (to trash), move, share.
 *
 * Two kinds of items need different handling:
 *  - MediaStore items (content:// URIs): changed through MediaStore so the
 *    system stays in sync. On Android 11+ deleting goes to the system TRASH
 *    (restorable for ~30 days) after a system confirmation dialog.
 *  - Hidden-folder items (file:// URIs, see [HiddenMediaScanner]): plain files,
 *    changed directly (needs All files access). There is no trash for these, so
 *    deleting them is permanent – the UI confirms first.
 */
class MediaActions(private val context: Context) {

    // ------------------------------------------------------------------ delete

    /**
     * Android 11+: a system dialog that moves [items] to the trash.
     * Launch it with an IntentSender launcher; null on older versions.
     */
    fun trashRequest(items: List<Photo>): IntentSender? {
        val uris = items.filter { !it.isFromHiddenFolder }.map { it.uri }
        if (uris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return MediaStore.createTrashRequest(context.contentResolver, uris, true).intentSender
    }

    /**
     * Android 10 and older: deletes MediaStore items directly (no system trash).
     * @return number deleted.
     */
    suspend fun deleteIndexedLegacy(items: List<Photo>): Int = withContext(Dispatchers.IO) {
        items.filter { !it.isFromHiddenFolder }.count { item ->
            runCatching { context.contentResolver.delete(item.uri, null, null) > 0 }
                .onFailure { Log.w(TAG, "Delete failed for ${item.uri}", it) }
                .getOrDefault(false)
        }
    }

    /** Permanently deletes hidden-folder files. @return number deleted. */
    suspend fun deleteHiddenFiles(items: List<Photo>): Int = withContext(Dispatchers.IO) {
        items.filter { it.isFromHiddenFolder }.count { File(it.uri.path!!).delete() }
    }

    // -------------------------------------------------------------------- move

    /**
     * Android 11+ without All files access: MediaStore needs the user's
     * one-time approval before FRAM may change other apps' files.
     */
    fun writeRequest(items: List<Photo>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) return null
        val uris = items.filter { !it.isFromHiddenFolder }.map { it.uri }
        if (uris.isEmpty()) return null
        return MediaStore.createWriteRequest(context.contentResolver, uris).intentSender
    }

    /** Folder path relative to storage root, e.g. "Pictures/Trip/". Null if unknown. */
    suspend fun relativePathOf(item: Photo): String? = withContext(Dispatchers.IO) {
        absolutePathOf(item)?.let { abs ->
            val root = Environment.getExternalStorageDirectory().absolutePath
            File(abs).parentFile?.absolutePath?.removePrefix(root)?.trim('/')?.plus("/")
        }
    }

    /**
     * Moves [items] into [relativeDir] (e.g. "Pictures/Trip/").
     *
     * MediaStore items are moved by updating RELATIVE_PATH, which keeps their
     * id (so tags stay attached). If MediaStore refuses (some folders only
     * accept certain file types) and All files access is granted, the file is
     * moved on disk instead and re-indexed.
     *
     * @return map of old id -> new id for items whose id changed (to carry tags
     *         over), plus how many failed.
     */
    suspend fun move(items: List<Photo>, relativeDir: String): MoveResult = withContext(Dispatchers.IO) {
        val dir = relativeDir.trim('/') + "/"
        val targetDir = File(Environment.getExternalStorageDirectory(), dir)
        val newIds = mutableMapOf<Long, Long>()
        var failed = 0
        for (item in items) {
            val ok = try {
                if (!item.isFromHiddenFolder && moveViaMediaStore(item, dir)) {
                    true // same id, nothing to migrate
                } else {
                    moveOnDisk(item, targetDir)?.let { newId -> newIds[item.id] = newId } != null
                }
            } catch (e: Exception) {
                Log.w(TAG, "Move failed for ${item.uri}", e)
                false
            }
            if (!ok) failed++
        }
        MoveResult(newIds, failed)
    }

    data class MoveResult(val newIds: Map<Long, Long>, val failed: Int)

    private fun moveViaMediaStore(item: Photo, dir: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return try {
            val values = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, dir) }
            context.contentResolver.update(item.uri, values, null, null) > 0
        } catch (e: Exception) {
            Log.d(TAG, "MediaStore move refused for ${item.uri}: ${e.message}")
            false
        }
    }

    /** Renames the file into [targetDir] and re-indexes it. Returns the new id, or null. */
    private suspend fun moveOnDisk(item: Photo, targetDir: File): Long? {
        if (!HiddenMediaScanner.hasAllFilesAccess(context)) return null
        val source = File(absolutePathOf(item) ?: return null)
        targetDir.mkdirs()
        val target = uniqueTarget(targetDir, source.name)
        if (!source.renameTo(target)) return null

        // Tell MediaStore: forget the old path, index the new one.
        val scanned = scan(listOf(source.absolutePath, target.absolutePath))
        val newUri = scanned[target.absolutePath]
        return when {
            newUri != null -> ContentUris.parseId(newUri)
            else -> HiddenMediaScanner.idFor(target) // target is a hidden folder: not indexed
        }
    }

    private fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        var n = 1
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        while (candidate.exists()) {
            candidate = File(dir, if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext")
            n++
        }
        return candidate
    }

    private suspend fun scan(paths: List<String>): Map<String, Uri?> =
        suspendCancellableCoroutine { cont ->
            val results = mutableMapOf<String, Uri?>()
            MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { path, uri ->
                synchronized(results) {
                    results[path] = uri
                    if (results.size == paths.size && cont.isActive) cont.resume(results.toMap())
                }
            }
        }

    @Suppress("DEPRECATION")
    private fun absolutePathOf(item: Photo): String? {
        if (item.isFromHiddenFolder) return item.uri.path
        return context.contentResolver.query(item.uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }

    // ------------------------------------------------------------------- share

    /** URIs other apps can open (hidden-folder files go through FileProvider). */
    fun shareableUri(item: Photo): Uri =
        if (item.isFromHiddenFolder) {
            FileProvider.getUriForFile(context, context.packageName + ".files", File(item.uri.path!!))
        } else item.uri

    private companion object {
        const val TAG = "MediaActions"
    }
}
