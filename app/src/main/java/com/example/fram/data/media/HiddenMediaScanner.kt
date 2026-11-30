package com.example.fram.data.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.fram.data.local.PhotoDatabase.PhotoRow
import com.example.fram.data.model.MediaKind
import java.io.File
import java.util.UUID

/**
 * Finds photos and videos that Android's media index (MediaStore) hides:
 *  - folders containing a `.nomedia` file (e.g. WhatsApp "Sent", "Private",
 *    stickers, many app folders);
 *  - dot-folders such as `.Statuses` or `.Shared`.
 *
 * MediaStore never lists these files, so the only way to read them is to walk
 * the storage directly, which needs "All files access" on Android 11+
 * ([hasAccess]). Blocking: call from a background thread.
 *
 * Deliberately skipped (not real photos, or would duplicate / resurrect items):
 *  - `.thumbnails` and similar caches: thousands of tiny copies of photos;
 *  - `.trashed-*` / `.pending-*` files: Android's trash bin and unfinished files;
 *  - `Android/data` and `Android/obb`: private app storage.
 */
class HiddenMediaScanner(private val context: Context) {

    fun hasAccess(): Boolean = hasAllFilesAccess(context)

    /**
     * @return hidden media as DB rows. Ids are negative (derived from the file
     *         path) so they can never collide with MediaStore ids.
     */
    fun scan(): List<PhotoRow> {
        if (!hasAccess()) return emptyList()
        val start = System.currentTimeMillis()
        val result = findHiddenMedia(Environment.getExternalStorageDirectory()).map { toRow(it) }
        Log.i(TAG, "Hidden scan: ${result.size} items in ${System.currentTimeMillis() - start} ms")
        return result
    }

    private fun toRow(found: HiddenFile): PhotoRow {
        val file = found.file
        val parent = file.parentFile ?: file
        return PhotoRow(
            id = idFor(file),
            uri = Uri.fromFile(file).toString(),
            name = file.name,
            dateTaken = file.lastModified(),
            width = 0,  // not read: would mean decoding thousands of files per scan
            height = 0,
            kind = found.kind,
            durationMs = 0,
            folderId = HIDDEN_FOLDER_PREFIX + parent.absolutePath,
            folderName = folderName(parent),
        )
    }

    /** "Sent" alone is ambiguous (images? videos?), so generic names get their parent. */
    private fun folderName(dir: File): String {
        val name = dir.name
        val parentName = dir.parentFile?.name
        return if (name.lowercase() in GENERIC_NAMES && parentName != null) "$parentName · $name" else name
    }

    companion object {
        private const val TAG = "HiddenMediaScanner"
        private const val NOMEDIA = ".nomedia"
        private const val MAX_DEPTH = 14

        /** Prefix of [PhotoRow.folderId] for folders found by this scanner. */
        const val HIDDEN_FOLDER_PREFIX = "fs:"

        private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp")
        private val VIDEO_EXT = setOf("mp4", "3gp", "mkv", "webm", "mov", "m4v")

        private val SKIP_DIR_NAMES = setOf(
            ".thumbnails", ".thumbs", ".cache", ".trash", ".trashbin", ".globaltrash", ".recycle", ".recyclebin",
        )
        private val SKIP_PATH_SUFFIXES = listOf("/Android/data", "/Android/obb")
        private val GENERIC_NAMES = setOf("sent", "private")

        /** A media file found in a hidden folder. */
        data class HiddenFile(val file: File, val kind: MediaKind)

        /**
         * Walks [root] and returns media files that live in hidden folders.
         * Pure java.io code (no Android APIs) so the rules are unit-testable.
         */
        fun findHiddenMedia(root: File): List<HiddenFile> {
            val out = mutableListOf<HiddenFile>()
            walk(root, hidden = false, depth = 0, out = out)
            return out
        }

        private fun walk(dir: File, hidden: Boolean, depth: Int, out: MutableList<HiddenFile>) {
            if (depth > MAX_DEPTH) return
            val children = dir.listFiles() ?: return
            // A folder (and everything below it) is hidden if it is a dot-folder or has .nomedia.
            val isHidden = hidden || (depth > 0 && dir.name.startsWith('.')) ||
                children.any { it.name == NOMEDIA }

            for (child in children) {
                if (child.isDirectory) {
                    if (shouldSkipDir(child)) continue
                    walk(child, isHidden, depth + 1, out)
                } else if (isHidden) {
                    classify(child)?.let { out += HiddenFile(child, it) }
                }
            }
        }

        private fun shouldSkipDir(dir: File): Boolean {
            if (dir.name.lowercase() in SKIP_DIR_NAMES) return true
            val path = dir.absolutePath.replace('\\', '/')
            return SKIP_PATH_SUFFIXES.any { path.endsWith(it) }
        }

        /** Image / video by extension; null for anything else (or trash / pending / empty files). */
        private fun classify(file: File): MediaKind? {
            val name = file.name
            if (name.startsWith(".trashed-") || name.startsWith(".pending-")) return null
            if (file.length() == 0L) return null
            return when (name.substringAfterLast('.', "").lowercase()) {
                in IMAGE_EXT -> MediaKind.IMAGE
                in VIDEO_EXT -> MediaKind.VIDEO
                else -> null
            }
        }

        /** Stable negative id from the absolute path. */
        fun idFor(file: File): Long {
            val bits = UUID.nameUUIDFromBytes(file.absolutePath.toByteArray()).mostSignificantBits
            return -((bits and Long.MAX_VALUE) or 1L)
        }

        /**
         * Android 11+: "All files access" (MANAGE_EXTERNAL_STORAGE).
         * Android 10 and older: regular storage read permission.
         */
        fun hasAllFilesAccess(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else {
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                    PackageManager.PERMISSION_GRANTED
            }
    }
}
