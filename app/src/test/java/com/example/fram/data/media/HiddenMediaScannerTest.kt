package com.example.fram.data.media

import com.example.fram.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Rules for finding media in hidden (.nomedia / dot) folders. */
class HiddenMediaScannerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun file(path: String, bytes: Int = 10): File =
        File(tmp.root, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(bytes)) }

    private fun found(): Set<String> =
        HiddenMediaScanner.findHiddenMedia(tmp.root)
            .map { it.file.relativeTo(tmp.root).invariantSeparatorsPath }
            .toSet()

    @Test
    fun `finds media in nomedia folders and their subfolders`() {
        file("WhatsApp Images/Sent/.nomedia", 0)
        file("WhatsApp Images/Sent/a.jpg")
        file("WhatsApp Images/Sent/2024/b.mp4")
        assertEquals(setOf("WhatsApp Images/Sent/a.jpg", "WhatsApp Images/Sent/2024/b.mp4"), found())
    }

    @Test
    fun `finds media in dot folders`() {
        file("WhatsApp/Media/.Statuses/s1.jpg")
        file("WhatsApp/.Shared/x.webp")
        assertEquals(setOf("WhatsApp/Media/.Statuses/s1.jpg", "WhatsApp/.Shared/x.webp"), found())
    }

    @Test
    fun `ignores normal folders - those come from MediaStore`() {
        file("DCIM/Camera/IMG_1.jpg")
        file("Download/clip.mp4")
        assertEquals(emptySet<String>(), found())
    }

    @Test
    fun `skips thumbnail caches, trash, pending, private app data and non-media`() {
        file("Pictures/.thumbnails/1.jpg")
        file("DCIM/Camera/.trashed-1700000000-IMG_2.jpg")
        file("DCIM/Camera/.pending-1700000000-IMG_3.jpg")
        file("Android/data/com.app/.hidden/p.jpg")
        file("Secret/.nomedia", 0)
        file("Secret/notes.txt")
        file("Secret/empty.jpg", bytes = 0)
        assertEquals(emptySet<String>(), found())
    }

    @Test
    fun `classifies images and videos`() {
        file(".vault/a.HEIC")
        file(".vault/b.mkv")
        val kinds = HiddenMediaScanner.findHiddenMedia(tmp.root).associate { it.file.name to it.kind }
        assertEquals(mapOf("a.HEIC" to MediaKind.IMAGE, "b.mkv" to MediaKind.VIDEO), kinds)
    }

    @Test
    fun `ids are stable, negative and distinct`() {
        val a = File(tmp.root, "x/a.jpg")
        val b = File(tmp.root, "x/b.jpg")
        assertEquals(HiddenMediaScanner.idFor(a), HiddenMediaScanner.idFor(a))
        assert(HiddenMediaScanner.idFor(a) < 0)
        assert(HiddenMediaScanner.idFor(a) != HiddenMediaScanner.idFor(b))
    }
}
