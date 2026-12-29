package dev.edgardeleonortega.gestionando.data.files

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class SortOrderTest {

    @Test
    fun `numbers are sorted by value`() {
        assertEquals(
            listOf("Vol 1", "vol 2", "Vol 010", "Vol 11"),
            listOf("Vol 11", "Vol 010", "vol 2", "Vol 1").sortedWith(NaturalOrder),
        )
    }

    @Test
    fun `accents don't send names to the end`() {
        assertEquals(listOf("alba", "Árbol", "zorro"), listOf("zorro", "Árbol", "alba").sortedWith(NaturalOrder))
    }

    @Test
    fun `folders stay on top in both directions`() {
        val items = listOf(item("b.txt", size = 1), item("folder", folder = true), item("a.txt", size = 2))
        fun names(order: SortOrder) = items.sortedWith(order.comparator()).map { it.name }

        assertEquals(listOf("folder", "a.txt", "b.txt"), names(SortOrder(SortField.NAME)))
        assertEquals(listOf("folder", "b.txt", "a.txt"), names(SortOrder(SortField.NAME, ascending = false)))
        assertEquals(listOf("folder", "b.txt", "a.txt"), names(SortOrder(SortField.SIZE)))
    }

    private fun item(name: String, size: Long = 0, folder: Boolean = false) =
        FileItem(File(name), name, isDirectory = folder, size = size, lastModified = 0, childCount = 0, hidden = false)
}
