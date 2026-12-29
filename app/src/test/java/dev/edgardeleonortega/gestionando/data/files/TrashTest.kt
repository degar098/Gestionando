package dev.edgardeleonortega.gestionando.data.files

import dev.edgardeleonortega.gestionando.FakeStrings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class TrashTest {
    @get:Rule val temp = TemporaryFolder()
    @get:Rule val strings = FakeStrings()

    private lateinit var phone: File
    private lateinit var sdCard: File
    private lateinit var trash: Trash

    @Before
    fun setUp() {
        phone = temp.newFolder("phone")
        sdCard = temp.newFolder("sd")
        trash = Trash { listOf(phone, sdCard) }
    }

    private fun delete(vararg files: File) = runBlocking { trash.moveToTrash(files.toList()) {} }
    private fun restoreAll() = runBlocking { trash.restore(trash.list()) {} }

    @Test
    fun `restores a file even if its folder is gone`() {
        val file = phone.file("docs/a.txt", "hello")
        delete(file)
        assertFalse(file.exists())
        file.parentFile!!.delete()

        assertEquals(listOf(file), restoreAll())
        assertEquals("hello", file.readText())
        assertTrue(trash.list().isEmpty())
    }

    @Test
    fun `restoring doesn't overwrite a newer file`() {
        val file = phone.file("a.txt", "old")
        delete(file)
        file.writeText("new")
        restoreAll()
        assertEquals("new", file.readText())
        assertEquals("old", File(phone, "a (1).txt").readText())
    }

    @Test
    fun `each volume uses its own trash`() {
        delete(phone.file("a.txt"), sdCard.file("b.txt"))
        assertEquals(setOf(phone, sdCard), trash.list().map { it.volumeRoot }.toSet())
        assertEquals(trash.trashDirs(), setOf(phone, sdCard).map { File(it, Trash.DIR_NAME).absolutePath }.toSet())
    }

    @Test
    fun `won't restore outside the volume`() {
        delete(phone.file("a.txt"))
        val outside = File(temp.root, "elsewhere/a.txt")
        val item = trash.list().single().copy(originalPath = outside.absolutePath)
        assertThrows(FileOperationException::class.java) { runBlocking { trash.restore(listOf(item)) {} } }
        assertFalse(outside.exists())
        assertEquals(1, trash.list().size)
    }

    @Test
    fun `only purges old items`() {
        delete(phone.file("a.txt"))
        val now = System.currentTimeMillis()
        assertEquals(0, trash.purgeOlderThan(30, now + TimeUnit.DAYS.toMillis(29)))
        assertEquals(1, trash.purgeOlderThan(30, now + TimeUnit.DAYS.toMillis(31)))
        assertTrue(trash.list().isEmpty())
    }
}
