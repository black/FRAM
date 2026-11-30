package com.example.fram.domain

import com.example.fram.data.model.Photo
import com.example.fram.data.model.PhotoCollection

/**
 * Builds "smart" collections automatically from tags.
 *
 * Every tag used by at least [minPhotos] photos becomes a collection.
 * Collections are re-computed whenever photos/tags change, so they are
 * always in sync – nothing has to be created by hand.
 */
object CollectionBuilder {

    /** Minimum number of photos a tag needs before it is shown as a collection. */
    const val DEFAULT_MIN_PHOTOS = 2

    /** Number of thumbnails kept for the collection mosaic preview. */
    private const val PREVIEW_COUNT = 4

    fun build(photos: List<Photo>, minPhotos: Int = DEFAULT_MIN_PHOTOS): List<PhotoCollection> {
        // photos are already sorted newest-first, so group order keeps that.
        val byTag = LinkedHashMap<String, MutableList<Photo>>()
        for (photo in photos) {
            for (tag in photo.tags) byTag.getOrPut(tag) { mutableListOf() } += photo
        }
        return byTag
            .filterValues { it.size >= minPhotos }
            .map { (tag, list) ->
                PhotoCollection(
                    tag = tag,
                    photoCount = list.size,
                    cover = list.first(),
                    previews = list.take(PREVIEW_COUNT),
                )
            }
            .sortedWith(compareByDescending<PhotoCollection> { it.photoCount }.thenBy { it.tag })
    }
}
