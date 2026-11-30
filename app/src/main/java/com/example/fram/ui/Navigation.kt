package com.example.fram.ui

import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.example.fram.R
import com.example.fram.data.model.MediaFilter
import com.example.fram.data.model.Photo
import com.example.fram.domain.FolderBuilder
import com.example.fram.domain.PhotoSearch
import com.example.fram.domain.SmartCollections

/** All navigation routes in one place. */
object Routes {
    /** Root level: the tab host (bottom navigation + tabs). */
    const val MAIN = "main"

    // Tabs (inside the tab host)
    const val PHOTOS = "media"
    const val COLLECTIONS = "collections"
    const val SEARCH = "search"
    const val AI = "ai"

    // Full-screen destinations pushed above the tab host
    /** App settings (theme, accent, PIN) – opened from the ⋮ menu. */
    const val SETTINGS = "settings"

    const val ARG_SOURCE = "source"
    const val ARG_INDEX = "index"

    /** A list of media (a tag collection or the Images / Videos collections). */
    const val BROWSE = "browse/{$ARG_SOURCE}"
    fun browse(source: PhotoSource) = "browse/${Uri.encode(source.encode())}"
    fun collection(tag: String) = browse(PhotoSource.Tag(tag))
    fun smartCollection(key: String) = browse(PhotoSource.Smart(key))

    /** Full-screen viewer over the list described by the source. */
    const val VIEWER = "viewer/{$ARG_SOURCE}/{$ARG_INDEX}"
    fun viewer(source: PhotoSource, index: Int) = "viewer/${Uri.encode(source.encode())}/$index"
}

/** Bottom navigation destinations, in display order. Search comes first and is the start screen. */
enum class TopLevel(val route: String, @StringRes val label: Int, @DrawableRes val icon: Int) {
    Search(Routes.SEARCH, R.string.nav_search, R.drawable.ic_search),
    Photos(Routes.PHOTOS, R.string.nav_photos, R.drawable.ic_photos),
    Collections(Routes.COLLECTIONS, R.string.nav_collections, R.drawable.ic_collections),
    Ai(Routes.AI, R.string.nav_ai, R.drawable.ic_ai),
}

/** Screen shown when the app opens. */
val START_ROUTE = TopLevel.entries.first().route

/**
 * Describes a list of media. Passed in routes as a short string (not a list
 * of ids), so it is cheap and survives process death – screens re-derive the
 * list live from the repository.
 */
sealed interface PhotoSource {
    fun resolve(all: List<Photo>): List<Photo>
    fun encode(): String

    /** Whole library, optionally only images or only videos. */
    data class All(val filter: MediaFilter = MediaFilter.ALL) : PhotoSource {
        override fun resolve(all: List<Photo>) =
            if (filter == MediaFilter.ALL) all else all.filter(filter::matches)
        override fun encode() = "all:${filter.name}"
    }

    data class Tag(val tag: String) : PhotoSource {
        override fun resolve(all: List<Photo>) = all.filter { tag in it.tags }
        override fun encode() = "tag:$tag"
    }

    /** One source folder (WhatsApp Images, Download, Camera…), by [FolderBuilder.folderKey]. */
    data class Folder(val folderKey: String) : PhotoSource {
        override fun resolve(all: List<Photo>) = all.filter { FolderBuilder.folderKey(it) == folderKey }
        override fun encode() = "folder:$folderKey"
    }

    /** A smart collection (category / event / topic) by its key, see SmartCollections. */
    data class Smart(val key: String) : PhotoSource {
        override fun resolve(all: List<Photo>) = SmartCollections.resolve(key, all).orEmpty()
        override fun encode() = "smart:$key"
    }

    data class Search(val query: String) : PhotoSource {
        override fun resolve(all: List<Photo>) = PhotoSearch.search(all, query)
        override fun encode() = "q:$query"
    }

    companion object {
        fun decode(value: String): PhotoSource = when {
            value.startsWith("tag:") -> Tag(value.removePrefix("tag:"))
            value.startsWith("q:") -> Search(value.removePrefix("q:"))
            value.startsWith("folder:") -> Folder(value.removePrefix("folder:"))
            value.startsWith("smart:") -> Smart(value.removePrefix("smart:"))
            value.startsWith("all:") -> All(
                runCatching { MediaFilter.valueOf(value.removePrefix("all:")) }.getOrDefault(MediaFilter.ALL)
            )
            else -> All()
        }
    }
}
