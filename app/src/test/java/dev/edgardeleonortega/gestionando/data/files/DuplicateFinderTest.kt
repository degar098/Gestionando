package dev.edgardeleonortega.gestionando.data.files

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DuplicateFinderTest {
    @get:Rule val temp = TemporaryFolder()

    private fun find() = runBlocking { DuplicateFinder.find(listOf(temp.root)) {} }

    @Test
    fun `finds renamed copies`() {
        temp.root.file("a.txt", "same")
        temp.root.file("folder/b.txt", "same")
        temp.root.file("c.txt", "diff") // same size
        val group = find().single()
        assertEquals(setOf("a.txt", "b.txt"), group.files.map { it.name }.toSet())
        assertEquals(4, group.wasted)
    }

    @Test
    fun `compares the whole file`() {
        // Longer than the first 64 KB that get compared.
        val content = ByteArray(200_000)
        File(temp.root, "a.bin").writeBytes(content)
        content[content.size - 1] = 1
        File(temp.root, "b.bin").writeBytes(content)
        assertTrue(find().isEmpty())
    }

    @Test
    fun `skips empty files and hidden folders`() {
        temp.root.file("empty 1.txt")
        temp.root.file("empty 2.txt")
        temp.root.file("a.txt", "same")
        temp.root.file(".thumbnails/a.txt", "same")
        assertTrue(find().isEmpty())
    }

    @Test
    fun `biggest waste goes first`() {
        listOf("s1", "s2").forEach { temp.root.file(it, "x") }
        listOf("b1", "b2").forEach { temp.root.file(it, "x".repeat(100)) }
        assertEquals(listOf(100L, 1L), find().map { it.size })
    }

    @Test
    fun `keeps the user's copy over WhatsApp's`() {
        val media = "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images"
        val sent = item("$media/Sent/a.jpg", date = 1)
        val received = item("$media/a.jpg", date = 2)
        val newer = item("/storage/emulated/0/Pictures/a.jpg", date = 4)
        val older = item("/storage/emulated/0/DCIM/a.jpg", date = 3)
        assertEquals(
            listOf(older, newer, received, sent),
            listOf(sent, newer, received, older).sortedWith(DuplicateFinder.keepOrder),
        )
    }

    private fun item(path: String, date: Long) =
        FileItem(AndroidFile(path), "a.jpg", isDirectory = false, size = 1, lastModified = date, childCount = 0, hidden = false)

    /** On Windows, File would turn the path into C:\storage\... */
    private class AndroidFile(private val androidPath: String) : File(androidPath) {
        override fun getAbsolutePath(): String = androidPath
    }
}
