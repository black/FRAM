package com.example.fram.domain

import com.example.fram.data.model.CollectionKind
import com.example.fram.data.model.Photo
import com.example.fram.data.model.PhotoCollection
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * "Intelligent" collections, built on-device from tags, folders and dates.
 *
 * One collection per tag would produce thousands of tiny, overlapping
 * collections. Instead there are three small, bounded groups:
 *
 *  1. **Categories** (~14): broad themes (People, Pets & Animals, Food & Drink,
 *     Nature…). Tags are mapped to a theme through keyword lists after
 *     merging plurals and synonyms ("dogs", "puppy" -> "dog").
 *  2. **Events**: bursts of camera photos taken close together in time
 *     (a day out, a party, a trip), named after their most telling tag.
 *  3. **Top topics** (max [MAX_TOPICS]): the most frequent meaningful tags.
 *     Too-generic tags (colours, "indoor", tags on most photos) and rare tags
 *     are left out.
 *
 * Every collection's [PhotoCollection.key] is a route-safe source string
 * ("cat:food", "event:<from>-<to>", "tag:dog"), so a screen can re-derive its
 * items live from the library with [resolve].
 *
 * Pure Kotlin (no Android APIs): see SmartCollectionsTest.
 */
object SmartCollections {

    // ------------------------------------------------------------------ tuning

    /** Minimum items for a category to be shown. */
    const val MIN_CATEGORY = 3
    /** Minimum photos in a time burst to count as an event. */
    const val MIN_EVENT = 12
    /** A gap longer than this between consecutive photos starts a new event. */
    const val EVENT_GAP_MS = 3L * 60 * 60 * 1000
    /** Most recent events shown. */
    const val MAX_EVENTS = 20
    /** Most topics shown. */
    const val MAX_TOPICS = 24
    /** A topic needs at least this many items… */
    const val MIN_TOPIC = 5
    /** …and must not cover more than this share of tagged items (too generic). */
    const val MAX_TOPIC_SHARE = 0.35

    private const val PREVIEWS = 4

    // -------------------------------------------------------------- categories

    data class Category(val id: String, val title: String, val keywords: Set<String>)

    /** Theme -> keywords (canonical, singular). Order = display order. */
    val CATEGORIES: List<Category> = listOf(
        Category("people", "People", setOf(
            "person", "people", "man", "woman", "boy", "girl", "child", "baby", "family", "friend",
            "group", "crowd", "face", "portrait", "selfie", "smile", "couple", "toddler",
        )),
        Category("pets", "Pets & Animals", setOf(
            "dog", "cat", "pet", "animal", "bird", "horse", "cow", "goat", "fish", "wildlife", "retriever",
            "parrot", "monkey", "elephant", "squirrel", "rabbit", "insect", "butterfly",
        )),
        Category("food", "Food & Drink", setOf(
            "food", "meal", "dish", "rice", "pizza", "burger", "cake", "dessert", "fruit", "vegetable",
            "drink", "coffee", "tea", "juice", "restaurant", "breakfast", "lunch", "dinner", "snack", "bread",
            "curry", "sweet", "chocolate", "cooking", "kitchen", "plate", "bowl", "noodle", "salad", "ice cream",
        )),
        Category("nature", "Nature", setOf(
            "nature", "tree", "forest", "flower", "plant", "garden", "mountain", "hill", "sky", "cloud",
            "sunset", "sunrise", "beach", "sea", "lake", "river", "water", "grass", "field", "landscape",
            "snow", "rain", "park", "leaf", "waterfall", "sand", "rock",
        )),
        Category("travel", "Travel & Places", setOf(
            "travel", "trip", "city", "street", "road", "temple", "church", "mosque", "monument", "tourist",
            "airport", "hotel", "landmark", "market", "village", "bridge", "station", "fort", "palace", "museum",
        )),
        Category("buildings", "Home & Buildings", setOf(
            "building", "architecture", "house", "home", "room", "interior", "office", "wall", "construction",
            "brick", "window", "door", "furniture", "bed", "sofa", "table", "chair", "ceiling", "floor",
        )),
        Category("vehicles", "Vehicles", setOf(
            "car", "bike", "bicycle", "motorcycle", "scooter", "bus", "train", "truck", "vehicle", "rickshaw",
            "kart", "plane", "airplane", "boat", "ship", "traffic", "wheel",
        )),
        Category("documents", "Documents & Screenshots", setOf(
            "document", "text", "screenshot", "screen", "receipt", "bill", "paper", "chart", "graph", "menu",
            "page", "note", "invoice", "ticket", "form", "message", "chat", "website", "code", "spreadsheet",
        )),
        Category("celebrations", "Celebrations", setOf(
            "party", "wedding", "birthday", "celebration", "festival", "decoration", "balloon", "concert",
            "ceremony", "diwali", "holi", "christmas", "fireworks", "gift",
        )),
        Category("sports", "Sports & Fitness", setOf(
            "sport", "football", "cricket", "gym", "fitness", "running", "ball", "yoga", "swimming",
            "playground", "badminton", "tennis", "cycling", "game",
        )),
        Category("art", "Art & Design", setOf(
            "art", "painting", "drawing", "design", "illustration", "poster", "logo", "graphic", "sketch",
            "pattern", "sculpture", "mural", "typography",
        )),
        Category("shopping", "Products & Shopping", setOf(
            "product", "shopping", "store", "shop", "clothes", "clothing", "shoe", "bag", "watch", "gadget",
            "device", "electronics", "bottle", "phone", "laptop", "box", "packaging",
        )),
        Category("night", "Night", setOf("night", "nightlife", "moon", "star", "neon")),
    )

    private val categoryById = CATEGORIES.associateBy { it.id }

    /** keyword -> category ids (a keyword can belong to several). */
    private val keywordIndex: Map<String, List<String>> =
        CATEGORIES.flatMap { c -> c.keywords.map { it to c.id } }
            .groupBy({ it.first }, { it.second })

    /** Synonyms folded into one canonical word. */
    private val SYNONYMS = mapOf(
        "puppy" to "dog", "doggy" to "dog", "kitten" to "cat", "kitty" to "cat",
        "kid" to "child", "children" to "child", "infant" to "baby",
        "ocean" to "sea", "seaside" to "beach", "automobile" to "car", "motorbike" to "motorcycle",
        "cycle" to "bicycle", "auto" to "rickshaw", "aeroplane" to "airplane", "flowers" to "flower",
        "men" to "man", "women" to "woman", "persons" to "person", "selfies" to "selfie",
        "photograph" to "photo", "pic" to "photo",
    )

    /** Too generic to be a topic (they describe almost any photo). */
    private val GENERIC = setOf(
        "photo", "image", "picture", "indoor", "indoors", "outdoor", "outdoors", "day", "daytime", "light",
        "background", "object", "close up", "closeup", "view", "scene", "colorful", "colourful",
        "white", "black", "red", "blue", "green", "yellow", "orange", "pink", "purple", "brown", "grey", "gray",
        "dark", "bright", "small", "large", "big", "old", "new", "blur", "blurry", "other",
    )

    /** Folders whose items belong to a category regardless of tags. */
    private val FOLDER_CATEGORIES = mapOf("screenshot" to "documents", "screen record" to "documents")

    /** Lower-case, singular, synonym-folded form of a tag ("Golden Retrievers" -> "golden retriever"). */
    fun canonical(tag: String): String =
        tag.lowercase().trim().split(' ').filter { it.isNotEmpty() }.joinToString(" ") { word ->
            SYNONYMS[word] ?: SYNONYMS[singular(word)] ?: singular(word)
        }

    private fun singular(word: String): String = when {
        word.length <= 3 -> word
        word.endsWith("ies") -> word.dropLast(3) + "y"
        word.endsWith("ches") || word.endsWith("shes") || word.endsWith("xes") || word.endsWith("sses") -> word.dropLast(2)
        word.endsWith("ss") || word.endsWith("us") || word.endsWith("is") -> word
        word.endsWith("s") -> word.dropLast(1)
        else -> word
    }

    /** Category ids an item belongs to (from its tags and its folder). */
    fun categoriesOf(item: Photo): Set<String> {
        val result = HashSet<String>()
        for (tag in item.tags) {
            val canon = canonical(tag)
            keywordIndex[canon]?.let(result::addAll)
            // Multi-word tags: any word can match ("golden retriever" -> retriever -> pets).
            if (' ' in canon) canon.split(' ').forEach { w -> keywordIndex[w]?.let(result::addAll) }
        }
        val folder = item.folderName.lowercase()
        FOLDER_CATEGORIES.forEach { (needle, id) -> if (needle in folder) result += id }
        return result
    }

    // ------------------------------------------------------------------ build

    /**
     * Builds all smart collections.
     * @param items visible library, newest first.
     */
    fun build(items: List<Photo>): List<PhotoCollection> =
        categories(items) + events(items) + topics(items)

    fun categories(items: List<Photo>): List<PhotoCollection> {
        val byCategory = LinkedHashMap<String, MutableList<Photo>>()
        for (item in items) {
            for (id in categoriesOf(item)) byCategory.getOrPut(id) { mutableListOf() } += item
        }
        return CATEGORIES.mapNotNull { cat ->
            val list = byCategory[cat.id] ?: return@mapNotNull null
            if (list.size < MIN_CATEGORY) return@mapNotNull null
            collection("cat:${cat.id}", cat.title, CollectionKind.CATEGORY, list)
        }
    }

    /**
     * Time-clustered camera photos. Screenshots, downloads and chat media are
     * excluded: only "camera" folders describe moments you were there for.
     */
    fun events(items: List<Photo>, maxEvents: Int = MAX_EVENTS): List<PhotoCollection> {
        val camera = items.filter { "camera" in it.folderName.lowercase() && it.dateTaken > 0 }
            .sortedBy { it.dateTaken }
        if (camera.isEmpty()) return emptyList()

        val clusters = mutableListOf<MutableList<Photo>>()
        var current = mutableListOf(camera.first())
        for (i in 1 until camera.size) {
            if (camera[i].dateTaken - camera[i - 1].dateTaken > EVENT_GAP_MS) {
                clusters += current
                current = mutableListOf()
            }
            current += camera[i]
        }
        clusters += current

        return clusters
            .filter { it.size >= MIN_EVENT }
            .sortedByDescending { it.last().dateTaken } // most recent first
            .take(maxEvents)
            .map { cluster ->
                val from = cluster.first().dateTaken
                val to = cluster.last().dateTaken
                val newestFirst = cluster.asReversed()
                val name = eventName(cluster)
                val dates = dateRange(from, to)
                collection(
                    key = "event:$from-$to",
                    title = name?.let { "${Tags.display(it)} · $dates" } ?: dates,
                    kind = CollectionKind.EVENT,
                    list = newestFirst,
                )
            }
    }

    /** Most common meaningful tag in an event (null when its photos aren't tagged yet). */
    private fun eventName(cluster: List<Photo>): String? =
        cluster.flatMap { p -> p.tags.map(::canonical).distinct() }
            .filter { it !in GENERIC }
            .groupingBy { it }.eachCount()
            .filterValues { it >= 2 }
            .maxByOrNull { it.value }?.key

    fun topics(items: List<Photo>, maxTopics: Int = MAX_TOPICS): List<PhotoCollection> {
        val tagged = items.count { it.tags.isNotEmpty() }
        if (tagged == 0) return emptyList()
        val maxCount = (tagged * MAX_TOPIC_SHARE).toInt().coerceAtLeast(MIN_TOPIC)

        // canonical tag -> items (each item counted once per canonical tag)
        val byTopic = HashMap<String, MutableList<Photo>>()
        for (item in items) {
            item.tags.map(::canonical).distinct().forEach { t ->
                if (t !in GENERIC) byTopic.getOrPut(t) { mutableListOf() } += item
            }
        }
        return byTopic.entries
            .filter { it.value.size in MIN_TOPIC..maxCount }
            .sortedWith(compareByDescending<Map.Entry<String, MutableList<Photo>>> { it.value.size }.thenBy { it.key })
            .take(maxTopics)
            .map { (topic, list) -> collection("topic:$topic", Tags.display(topic), CollectionKind.TOPIC, list) }
    }

    // ---------------------------------------------------------------- resolve

    /**
     * Items of the collection with [key], computed from [items] (so a
     * collection screen stays live as tags change). Null if [key] isn't a
     * smart-collection key.
     */
    fun resolve(key: String, items: List<Photo>): List<Photo>? = when {
        key.startsWith("cat:") -> {
            val id = key.removePrefix("cat:")
            items.filter { id in categoriesOf(it) }
        }
        key.startsWith("event:") -> {
            val (from, to) = key.removePrefix("event:").split('-').map { it.toLong() }
            items.filter { "camera" in it.folderName.lowercase() && it.dateTaken in from..to }
        }
        key.startsWith("topic:") -> {
            val topic = key.removePrefix("topic:")
            items.filter { p -> p.tags.any { canonical(it) == topic } }
        }
        else -> null
    }

    /** Display title for a key (used when opening a collection directly). */
    fun titleFor(key: String, items: List<Photo>): String = when {
        key.startsWith("cat:") -> categoryById[key.removePrefix("cat:")]?.title ?: key
        key.startsWith("topic:") -> Tags.display(key.removePrefix("topic:"))
        key.startsWith("event:") -> {
            val (from, to) = key.removePrefix("event:").split('-').map { it.toLong() }
            dateRange(from, to)
        }
        else -> key
    }

    // ---------------------------------------------------------------- helpers

    private fun collection(key: String, title: String, kind: CollectionKind, list: List<Photo>) =
        PhotoCollection(
            key = key,
            title = title,
            kind = kind,
            photoCount = list.size,
            cover = list.first(),
            previews = list.take(PREVIEWS),
        )

    /** "12 Aug 2025" or "12 – 14 Aug 2025". */
    fun dateRange(from: Long, to: Long): String {
        val day = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
        val a = Calendar.getInstance().apply { timeInMillis = from }
        val b = Calendar.getInstance().apply { timeInMillis = to }
        val sameDay = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        return if (sameDay) day.format(Date(from))
        else "${SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(from))} – ${day.format(Date(to))}"
    }
}
