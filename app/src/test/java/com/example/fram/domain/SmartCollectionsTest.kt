package com.example.fram.domain

import android.net.TestUri
import com.example.fram.data.model.AiState
import com.example.fram.data.model.CollectionKind
import com.example.fram.data.model.Photo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Smart collections: categories, events and topics instead of one per tag. */
class SmartCollectionsTest {

    private var nextId = 1L
    private val hour = 60 * 60 * 1000L

    private fun photo(vararg tags: String, folder: String = "Camera", time: Long = 0) = Photo(
        id = nextId++,
        uri = TestUri(),
        name = "p$nextId.jpg",
        dateTaken = time,
        width = 0,
        height = 0,
        tags = tags.toList(),
        aiState = AiState.TAGGED,
        folderName = folder,
    )

    @Test
    fun `canonical merges plurals and synonyms`() {
        assertEquals("dog", SmartCollections.canonical("Dogs"))
        assertEquals("dog", SmartCollections.canonical("puppy"))
        assertEquals("golden retriever", SmartCollections.canonical("Golden Retrievers"))
        assertEquals("berry", SmartCollections.canonical("berries"))
        assertEquals("glass", SmartCollections.canonical("glass"))
        assertEquals("bus", SmartCollections.canonical("bus"))
    }

    @Test
    fun `tags map to broad categories, including multi-word tags`() {
        assertEquals(setOf("pets"), SmartCollections.categoriesOf(photo("golden retriever")))
        assertEquals(setOf("food"), SmartCollections.categoriesOf(photo("Pizzas")))
        assertTrue("nature" in SmartCollections.categoriesOf(photo("sunset", "beach")))
        assertEquals(emptySet<String>(), SmartCollections.categoriesOf(photo("blue")))
    }

    @Test
    fun `screenshots folder counts as documents even without tags`() {
        assertEquals(setOf("documents"), SmartCollections.categoriesOf(photo(folder = "Screenshots")))
    }

    @Test
    fun `thousands of distinct tags give a bounded number of collections`() {
        // 3000 photos, each with a unique tag plus a few shared ones.
        val items = (1..3000).map { i -> photo("uniquetag$i", if (i % 2 == 0) "dog" else "pizza", "blue") }
        val all = SmartCollections.build(items)
        val topics = all.filter { it.kind == CollectionKind.TOPIC }
        assertTrue("topics capped", topics.size <= SmartCollections.MAX_TOPICS)
        // Unique tags (1 photo each) never become collections; colours are too generic.
        assertFalse(all.any { it.key.startsWith("topic:uniquetag") })
        assertFalse(all.any { it.key == "topic:blue" })
        assertTrue(all.size < 50)
    }

    @Test
    fun `tags on most photos are too generic to be topics`() {
        val items = (1..100).map { photo("table", if (it <= 10) "cake" else "plain$it") }
        val keys = SmartCollections.topics(items).map { it.key }
        assertTrue("topic:cake" in keys)
        assertFalse("topic:table" in keys) // on 100% of tagged items
    }

    @Test
    fun `camera photos close in time form events named by their top tag`() {
        val day1 = 1_700_000_000_000L
        val outing = (0 until 15).map { photo("beach", "sea", time = day1 + it * 10 * 60 * 1000L) }
        val later = (0 until 15).map { photo("cake", time = day1 + 48 * hour + it * 60_000L) }
        val tooSmall = (0 until 3).map { photo(time = day1 + 100 * hour + it * 60_000L) }
        val screenshots = (0 until 20).map { photo(folder = "Screenshots", time = day1 + it * 60_000L) }

        val events = SmartCollections.events(outing + later + tooSmall + screenshots)
        assertEquals(2, events.size)
        assertTrue(events[0].title.startsWith("Cake")) // most recent first
        assertTrue(events[1].title.startsWith("Beach"))
        assertEquals(15, events[1].photoCount) // screenshots excluded
    }

    @Test
    fun `resolve re-derives a collection's items`() {
        val items = listOf(photo("dog"), photo("puppies"), photo("pizza"))
        assertEquals(2, SmartCollections.resolve("cat:pets", items)!!.size)
        assertEquals(2, SmartCollections.resolve("topic:dog", items)!!.size)
    }
}
