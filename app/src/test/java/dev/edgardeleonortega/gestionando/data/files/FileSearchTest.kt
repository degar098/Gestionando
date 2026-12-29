package dev.edgardeleonortega.gestionando.data.files

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileSearchTest {
    @get:Rule val temp = TemporaryFolder()

    private fun matches(name: String, query: String) = FileSearch.matches(name, FileSearch.words(query))

    @Test
    fun `ignores accents, case and word order`() {
        val name = "Crónica de una Muerte Anunciada.epub"
        assertTrue(matches(name, "cronica"))
        assertTrue(matches(name, "MUERTE crónica"))
        assertTrue(matches("Año nuevo.jpg", "ano"))
        assertFalse(matches(name, "cronica marciana"))
    }

    @Test
    fun `filters by category`() {
        temp.root.file("Viaje/playa.jpg")
        temp.root.file("playa.pdf")
        File(temp.root, "Playas").mkdir()
        assertEquals(setOf("playa.jpg", "playa.pdf", "Playas"), search("playa"))
        assertEquals(setOf("playa.jpg"), search("playa", category = FileCategory.IMAGE))
        assertEquals(setOf("Playas"), search("playa", category = FileCategory.FOLDER))
    }

    @Test
    fun `hidden files are optional`() {
        temp.root.file(".config/notes.txt")
        assertTrue(search("notes").isEmpty())
        assertEquals(setOf("notes.txt"), search("notes", showHidden = true))
    }

    private fun search(query: String, category: FileCategory? = null, showHidden: Boolean = false): Set<String> = runBlocking {
        FileSearch.search(listOf(temp.root), query, category, showHidden, exclude = emptySet()) {}.map { it.name }.toSet()
    }
}
