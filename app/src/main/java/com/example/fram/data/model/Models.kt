package com.example.fram.data.model

import android.net.Uri

/**
 * A single photo OR video on the device, enriched with its tags.
 * (Named `Photo` for history; check [kind] for the media type.)
 *
 * @property id         MediaStore `_ID` – stable identifier used across the app.
 * @property uri        Content URI used to load / play the item.
 * @property name       Display file name.
 * @property dateTaken  Epoch millis (falls back to date added when unknown).
 * @property tags       All tags (AI generated + user added), lowercase, de-duplicated.
 * @property aiState    Whether the on-device model has processed this item.
 * @property durationMs Video length (0 for images).
 * @property folderName Folder the file comes from (WhatsApp, Download, Camera…).
 */
data class Photo(
    val id: Long,
    val uri: Uri,
    val name: String,
    val dateTaken: Long,
    val width: Int,
    val height: Int,
    val tags: List<String>,
    val aiState: AiState,
    val kind: MediaKind = MediaKind.IMAGE,
    val durationMs: Long = 0,
    /** Source folder ("bucket") id and name, e.g. "WhatsApp Images", "Download". */
    val folderId: String = "",
    val folderName: String = "",
) {
    val aiTagged: Boolean get() = aiState == AiState.TAGGED
    val isVideo: Boolean get() = kind == MediaKind.VIDEO

    /** True for files found in hidden (.nomedia / dot) folders: a `file://` URI, not MediaStore. */
    val isFromHiddenFolder: Boolean get() = uri.scheme == "file"
}

/**
 * A source folder on the device (MediaStore "bucket"): Camera, WhatsApp Images,
 * Download, Instagram, Movies… Built from the library, see FolderBuilder.
 */
data class MediaFolder(
    /** Merge key: lower-cased folder name (see FolderBuilder.folderKey). */
    val id: String,
    val name: String,
    val count: Int,
    val videoCount: Int,
    val cover: Photo,
    val previews: List<Photo>,
    /** Folder is hidden on the device itself (.nomedia / dot folder). */
    val isHiddenOnDevice: Boolean = false,
    /** Hidden by the user inside FRAM (only listed when "show hidden" is on). */
    val isHidden: Boolean = false,
)

/** Image or video. [code] is the value stored in the DB. */
enum class MediaKind(val code: Int) {
    IMAGE(0), VIDEO(1);

    companion object {
        fun fromCode(code: Int) = entries.firstOrNull { it.code == code } ?: IMAGE
    }
}

/**
 * AI processing state, persisted per item so tagging resumes where it stopped
 * after an app restart. FAILED items are skipped by automatic runs (so a
 * broken file isn't retried on every launch) but can be re-tagged by hand.
 */
enum class AiState(val code: Int) {
    PENDING(0), TAGGED(1), FAILED(2);

    companion object {
        fun fromCode(code: Int) = entries.firstOrNull { it.code == code } ?: PENDING
    }
}

/** Filter for the Photos screen and the media-type collections. */
enum class MediaFilter { ALL, IMAGES, VIDEOS;

    fun matches(p: Photo) = when (this) {
        ALL -> true
        IMAGES -> !p.isVideo
        VIDEOS -> p.isVideo
    }
}

/** What kind of smart collection (see SmartCollections). */
enum class CollectionKind { CATEGORY, EVENT, TOPIC }

/**
 * A smart collection: a theme (category), a time-clustered event, or a top
 * topic. Built automatically by [com.example.fram.domain.SmartCollections].
 *
 * @property key   Stable id, e.g. "cat:food", "event:<from>-<to>", "topic:dog".
 *                 Also used to hide the collection and to open it.
 */
data class PhotoCollection(
    val key: String,
    val title: String,
    val kind: CollectionKind,
    val photoCount: Int,
    val cover: Photo,
    val previews: List<Photo>,
    /** Hidden by the user in FRAM (only listed when "show hidden" is on). */
    val isHidden: Boolean = false,
)

/** Where a tag came from – lets us treat user edits differently from AI output. */
enum class TagSource { AI, USER }

/** App theme choice (Settings). */
enum class ThemeMode { SYSTEM, DARK, LIGHT }

/** How photo / collection lists are rendered. */
enum class ViewMode { GRID, LIST }

/** User-chosen layout, shared by every screen that shows a list of items. */
data class LayoutPrefs(
    val viewMode: ViewMode = ViewMode.GRID,
    val gridColumns: Int = 3,
) {
    companion object {
        /** Grid column options exposed in the UI. */
        val COLUMN_OPTIONS = listOf(1, 2, 3)
    }
}
