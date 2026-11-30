package com.example.fram.domain

import com.example.fram.data.model.Photo

/**
 * Offline, in-memory photo search.
 *
 * The query is split into terms; a photo matches when EVERY term matches
 * at least one of its tags (prefix / substring) or its file name.
 * Results are ranked so exact tag hits come first.
 */
object PhotoSearch {

    /** Implicit tag matched by every video. */
    const val VIDEO_TAG = "video"

    fun terms(query: String): List<String> =
        query.lowercase().split(Regex("[\\s,]+")).map { it.trim() }.filter { it.isNotEmpty() }

    /** Score a single photo; 0 means "no match". Pure function for easy testing. */
    fun score(tags: List<String>, fileName: String, terms: List<String>): Int {
        if (terms.isEmpty()) return 0
        val name = fileName.lowercase()
        var total = 0
        for (term in terms) {
            val termScore = when {
                tags.any { it == term } -> 3                                    // exact tag
                tags.any { tag -> tag.split(' ').any { it.startsWith(term) } } -> 2 // word prefix
                tags.any { it.contains(term) } -> 1                              // substring
                name.contains(term) -> 1                                         // file name
                else -> return 0 // AND semantics: one miss = no match
            }
            total += termScore
        }
        return total
    }

    fun search(photos: List<Photo>, query: String): List<Photo> {
        val terms = terms(query)
        if (terms.isEmpty()) return emptyList()
        return photos
            // Media type acts as an implicit tag, so "video" or "beach video" work.
            .map { it to score(if (it.isVideo) it.tags + VIDEO_TAG else it.tags, it.name, terms) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Photo, Int>> { it.second }.thenByDescending { it.first.dateTaken })
            .map { it.first }
    }

    /** Tag suggestions for the search box, most used first. */
    fun suggestions(photos: List<Photo>, query: String, limit: Int = 12): List<String> {
        val counts = HashMap<String, Int>()
        photos.forEach { p -> p.tags.forEach { counts[it] = (counts[it] ?: 0) + 1 } }
        val last = terms(query).lastOrNull()
        return counts.entries
            .filter { last == null || it.key.startsWith(last) || it.key.contains(last) }
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
    }
}
