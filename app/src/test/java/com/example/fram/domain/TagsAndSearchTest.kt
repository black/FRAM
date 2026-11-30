package com.example.fram.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the pure tag parsing and search scoring logic. */
class TagsAndSearchTest {

    @Test
    fun `parses comma separated model output`() {
        assertEquals(
            listOf("beach", "sunset", "ocean waves", "people"),
            Tags.parse("Beach, sunset, Ocean waves, people.")
        )
    }

    @Test
    fun `strips prefixes numbering bullets and duplicates`() {
        val raw = "Tags: 1. dog\n2. Golden Retriever\n- grass\n* dog\n#park"
        assertEquals(listOf("dog", "golden retriever", "grass", "park"), Tags.parse(raw))
    }

    @Test
    fun `drops stop words and overly long tags`() {
        assertNull(Tags.normalize("photo"))
        assertNull(Tags.normalize("a very long sentence that is not a tag"))
        assertEquals(listOf("cat"), Tags.parse("image, cat, none"))
    }

    @Test
    fun `drops leaked control tokens and prompt words`() {
        assertEquals(listOf("beach", "sea"), Tags.parse("beach, objects, scene, sea<|im_end|>"))
        assertEquals(listOf("dog"), Tags.parse("dog, im end, activity, mood"))
        assertTrue(Tags.isJunk("Im end"))
    }

    @Test
    fun `keeps numeric user tags`() {
        assertEquals(listOf("2024", "trip"), Tags.parse("2024, Trip"))
    }

    @Test
    fun `respects limit`() {
        assertEquals(3, Tags.parse("a1, b2, c3, d4, e5", limit = 3).size)
    }

    @Test
    fun `search requires every term to match`() {
        val tags = listOf("beach", "sunset", "golden retriever")
        assertTrue(PhotoSearch.score(tags, "IMG_1.jpg", PhotoSearch.terms("beach sun")) > 0)
        assertTrue(PhotoSearch.score(tags, "IMG_1.jpg", PhotoSearch.terms("retriever")) > 0)
        assertEquals(0, PhotoSearch.score(tags, "IMG_1.jpg", PhotoSearch.terms("beach snow")))
    }

    @Test
    fun `exact tag scores higher than substring`() {
        val exact = PhotoSearch.score(listOf("cat"), "x.jpg", listOf("cat"))
        val partial = PhotoSearch.score(listOf("wildcat"), "x.jpg", listOf("cat"))
        assertTrue(exact > partial)
    }

    @Test
    fun `file name matches when no tag does`() {
        assertTrue(PhotoSearch.score(emptyList(), "Screenshot_2024.png", listOf("screenshot")) > 0)
    }
}
