package com.example.fram.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.example.fram.data.model.AiState
import com.example.fram.data.model.MediaKind
import com.example.fram.data.model.TagSource

/**
 * Lightweight SQLite storage for media metadata (photos AND videos) and tags.
 *
 * Plain [SQLiteOpenHelper] is used on purpose (no annotation processing),
 * keeping the build simple. All methods are blocking – call them from
 * `Dispatchers.IO` (the repository does this).
 *
 * Schema (v3)
 *  - photos(id PK, uri, name, date_taken, width, height, ai_tagged, media_type, duration_ms,
 *           folder_id, folder_name)
 *      folder_*: the source folder ("bucket") the file lives in, e.g. WhatsApp Images, Download
 *      ai_tagged: [AiState.code] – 0 pending, 1 tagged, 2 failed (not retried automatically)
 *      media_type: [MediaKind.code] – 0 image, 1 video
 *  - photo_tags(photo_id FK -> photos.id, tag, source)  PK(photo_id, tag)
 *
 * (Table names keep the historic "photos" name; rows can be videos too.)
 */
class PhotoDatabase(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    /** Raw row read from the `photos` table. */
    data class PhotoRow(
        val id: Long,
        val uri: String,
        val name: String,
        val dateTaken: Long,
        val width: Int,
        val height: Int,
        val kind: MediaKind = MediaKind.IMAGE,
        val durationMs: Long = 0,
        val folderId: String = "",
        val folderName: String = "",
        /** Owned by the DB: ignored when syncing from MediaStore. */
        val aiState: AiState = AiState.PENDING,
    )

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE photos (
                id INTEGER PRIMARY KEY,
                uri TEXT NOT NULL,
                name TEXT NOT NULL,
                date_taken INTEGER NOT NULL,
                width INTEGER NOT NULL DEFAULT 0,
                height INTEGER NOT NULL DEFAULT 0,
                ai_tagged INTEGER NOT NULL DEFAULT 0,
                media_type INTEGER NOT NULL DEFAULT 0,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                folder_id TEXT NOT NULL DEFAULT '',
                folder_name TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE photo_tags (
                photo_id INTEGER NOT NULL REFERENCES photos(id) ON DELETE CASCADE,
                tag TEXT NOT NULL,
                source TEXT NOT NULL,
                PRIMARY KEY (photo_id, tag)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_tags_tag ON photo_tags(tag)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v2: videos. Existing rows are images; existing tags are kept.
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE photos ADD COLUMN media_type INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE photos ADD COLUMN duration_ms INTEGER NOT NULL DEFAULT 0")
        }
        // v3: source folders. Filled in by the next library scan.
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE photos ADD COLUMN folder_id TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE photos ADD COLUMN folder_name TEXT NOT NULL DEFAULT ''")
        }
    }

    // ----------------------------------------------------------------- media

    /**
     * Mirrors the MediaStore snapshot into the DB: inserts new items,
     * updates changed metadata and removes items that no longer exist
     * (their tags are removed via ON DELETE CASCADE).
     *
     * Only rows that actually differ are written, so a re-scan of an
     * unchanged library is a single read. AI state is never touched here,
     * which is what lets tagging resume where it stopped.
     *
     * @return true if anything changed.
     */
    fun syncPhotos(rows: List<PhotoRow>): Boolean {
        val existing = getAllPhotos().associateBy { it.id }
        val db = writableDatabase
        var changed = false
        db.beginTransaction()
        try {
            val keepIds = HashSet<Long>(rows.size)
            for (row in rows) {
                keepIds += row.id
                val old = existing[row.id]
                // Compare metadata only (ai state belongs to the DB).
                if (old != null && old.copy(aiState = row.aiState) == row) continue
                val values = ContentValues().apply {
                    put("id", row.id)
                    put("uri", row.uri)
                    put("name", row.name)
                    put("date_taken", row.dateTaken)
                    put("width", row.width)
                    put("height", row.height)
                    put("media_type", row.kind.code)
                    put("duration_ms", row.durationMs)
                    put("folder_id", row.folderId)
                    put("folder_name", row.folderName)
                }
                if (old == null) db.insert("photos", null, values)
                else db.update("photos", values, "id = ?", arrayOf(row.id.toString()))
                changed = true
            }
            // Delete items removed from the device.
            for (id in existing.keys) {
                if (id !in keepIds) {
                    db.delete("photos", "id = ?", arrayOf(id.toString()))
                    changed = true
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return changed
    }

    fun getAllPhotos(): List<PhotoRow> =
        readableDatabase.rawQuery(
            "SELECT id, uri, name, date_taken, width, height, ai_tagged, media_type, duration_ms, " +
                "folder_id, folder_name " +
                "FROM photos ORDER BY date_taken DESC",
            null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        PhotoRow(
                            id = c.getLong(0),
                            uri = c.getString(1),
                            name = c.getString(2),
                            dateTaken = c.getLong(3),
                            width = c.getInt(4),
                            height = c.getInt(5),
                            aiState = AiState.fromCode(c.getInt(6)),
                            kind = MediaKind.fromCode(c.getInt(7)),
                            durationMs = c.getLong(8),
                            folderId = c.getString(9),
                            folderName = c.getString(10),
                        )
                    )
                }
            }
        }

    fun setAiState(photoId: Long, state: AiState) {
        writableDatabase.update(
            "photos",
            ContentValues().apply { put("ai_tagged", state.code) },
            "id = ?",
            arrayOf(photoId.toString())
        )
    }

    /** Deletes every tag matching [isJunk] (any source). @return how many rows. */
    fun deleteTagsWhere(isJunk: (String) -> Boolean): Int {
        val junk = readableDatabase.rawQuery("SELECT DISTINCT tag FROM photo_tags", null)
            .use { c -> buildList { while (c.moveToNext()) c.getString(0).takeIf(isJunk)?.let(::add) } }
        return junk.sumOf { tag -> writableDatabase.delete("photo_tags", "tag = ?", arrayOf(tag)) }
    }

    /** Puts every FAILED item back in the queue. @return how many. */
    fun resetFailed(): Int = writableDatabase.update(
        "photos",
        ContentValues().apply { put("ai_tagged", AiState.PENDING.code) },
        "ai_tagged = ?",
        arrayOf(AiState.FAILED.code.toString()),
    )

    fun getAiState(photoId: Long): AiState =
        readableDatabase.rawQuery("SELECT ai_tagged FROM photos WHERE id = ?", arrayOf(photoId.toString()))
            .use { c -> if (c.moveToFirst()) AiState.fromCode(c.getInt(0)) else AiState.PENDING }

    // ------------------------------------------------------------------ tags

    /** Returns a map photoId -> tags (sorted alphabetically). */
    fun getAllTags(): Map<Long, List<String>> =
        readableDatabase.rawQuery("SELECT photo_id, tag FROM photo_tags ORDER BY tag", null).use { c ->
            val map = HashMap<Long, MutableList<String>>()
            while (c.moveToNext()) {
                map.getOrPut(c.getLong(0)) { mutableListOf() } += c.getString(1)
            }
            map
        }

    /** Adds tags to an item; existing tags are kept (no duplicates). */
    fun addTags(photoId: Long, tags: Collection<String>, source: TagSource) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (tag in tags) {
                db.insertWithOnConflict(
                    "photo_tags",
                    null,
                    ContentValues().apply {
                        put("photo_id", photoId)
                        put("tag", tag)
                        put("source", source.name)
                    },
                    SQLiteDatabase.CONFLICT_IGNORE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Tags of one item, sorted. Uses the (photo_id, tag) primary key index. */
    fun getTags(photoId: Long): List<String> =
        readableDatabase.rawQuery(
            "SELECT tag FROM photo_tags WHERE photo_id = ? ORDER BY tag", arrayOf(photoId.toString())
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    /** Atomically swaps an item's AI tags (user tags kept) and marks it tagged. */
    fun replaceAiTags(photoId: Long, tags: Collection<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            clearAiTags(photoId)
            addTags(photoId, tags, TagSource.AI)
            setAiState(photoId, AiState.TAGGED)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Removes AI tags of an item (used before re-tagging); user tags are kept. */
    fun clearAiTags(photoId: Long) {
        writableDatabase.delete(
            "photo_tags",
            "photo_id = ? AND source = ?",
            arrayOf(photoId.toString(), TagSource.AI.name)
        )
    }

    /**
     * Copies tags and AI state from [fromId] to [toId] (used when a moved file
     * gets a new id). Does nothing if [toId] isn't in the table yet.
     */
    fun carryOver(fromId: Long, toId: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL(
                "INSERT OR IGNORE INTO photo_tags (photo_id, tag, source) " +
                    "SELECT ?, tag, source FROM photo_tags WHERE photo_id = ? " +
                    "AND EXISTS (SELECT 1 FROM photos WHERE id = ?)",
                arrayOf(toId, fromId, toId)
            )
            db.execSQL(
                "UPDATE photos SET ai_tagged = (SELECT ai_tagged FROM photos WHERE id = ?) " +
                    "WHERE id = ? AND EXISTS (SELECT 1 FROM photos WHERE id = ?)",
                arrayOf(fromId, toId, fromId)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun removeTag(photoId: Long, tag: String) {
        writableDatabase.delete("photo_tags", "photo_id = ? AND tag = ?", arrayOf(photoId.toString(), tag))
    }

    companion object {
        private const val DB_NAME = "fram.db"
        private const val DB_VERSION = 3
    }
}
