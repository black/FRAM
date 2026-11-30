package com.example.fram.domain

import com.example.fram.data.model.MediaFolder
import com.example.fram.data.model.Photo

/**
 * Groups the library by source folder (MediaStore bucket), like a gallery app:
 * Camera, WhatsApp Images, Download, Instagram, Movies, Screenshots…
 *
 * Folders with the same name are merged: e.g. WhatsApp keeps media both in
 * the legacy `/WhatsApp/Media/WhatsApp Images` and the newer
 * `/Android/media/com.whatsapp/...` location, which Android reports as two
 * buckets. Users think of them as one "WhatsApp Images" folder.
 */
object FolderBuilder {

    /** Name used when the system doesn't report a folder. */
    const val UNKNOWN_FOLDER = "Other"

    private const val PREVIEW_COUNT = 4

    /** Stable key for an item's folder (case-insensitive folder name). */
    fun folderKey(item: Photo): String = item.folderName.ifBlank { UNKNOWN_FOLDER }.lowercase()

    /**
     * @param items library, newest first (as the repository provides it).
     * @return folders ordered by their most recent item, newest first.
     */
    fun build(items: List<Photo>): List<MediaFolder> {
        val groups = LinkedHashMap<String, MutableList<Photo>>()
        for (item in items) {
            groups.getOrPut(folderKey(item)) { mutableListOf() } += item
        }
        // Items are newest-first, so insertion order already = most recent folder first.
        return groups.map { (id, list) ->
            MediaFolder(
                id = id,
                name = list.first().folderName.ifBlank { UNKNOWN_FOLDER },
                count = list.size,
                videoCount = list.count { it.isVideo },
                cover = list.first(),
                previews = list.take(PREVIEW_COUNT),
                isHiddenOnDevice = list.first().isFromHiddenFolder,
            )
        }
    }
}
