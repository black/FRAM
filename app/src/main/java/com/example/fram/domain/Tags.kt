package com.example.fram.domain

/**
 * Pure tag helpers (no Android dependencies -> unit testable).
 */
object Tags {

    /** Max tags kept from a single AI response. */
    const val MAX_AI_TAGS = 8

    private const val MAX_TAG_LENGTH = 24
    private const val MAX_WORDS_PER_TAG = 3

    /** Filler words that models like to emit but make poor tags. */
    private val STOP_WORDS = setOf(
        "a", "an", "the", "and", "or", "of", "image", "photo", "picture", "photograph",
        "tags", "tag", "keywords", "none", "unknown", "etc",
    )

    /**
     * Normalises a single user/AI tag: lowercase, trims punctuation, collapses spaces.
     * Returns null if the result is not a usable tag.
     */
    fun normalize(raw: String): String? {
        val cleaned = raw
            .lowercase()
            .trim()
            .replace(Regex("^\\d+[.)]\\s*"), "")             // "1." / "2)" numbering
            .replace(Regex("^[-*•#:\"'`\\s]+"), "")          // bullets, quotes, '#'
            .replace(Regex("[\"'`.!?:;]+$"), "")             // trailing punctuation
            .replace(Regex("[^\\p{L}\\p{N} &-]"), " ")       // keep letters, digits, space, & -
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty() || cleaned.length > MAX_TAG_LENGTH) return null
        if (cleaned.split(' ').size > MAX_WORDS_PER_TAG) return null
        if (cleaned in STOP_WORDS) return null
        return cleaned
    }

    /**
     * Parses free text (AI output or user input) into a clean, de-duplicated
     * tag list. Accepts commas, semicolons, newlines and bullet lists.
     */
    fun parse(text: String, limit: Int = Int.MAX_VALUE): List<String> {
        // Some models prefix with "Tags:" – keep only what follows.
        val body = text.replace(Regex("(?i)^[^\\n]*?tags\\s*:"), "")
        return body
            .split(',', ';', '\n', '|', '/')
            .mapNotNull(::normalize)
            .distinct()
            .take(limit)
    }

    /** Pretty label for UI ("golden retriever" -> "Golden retriever"). */
    fun display(tag: String): String = tag.replaceFirstChar { it.uppercase() }
}
