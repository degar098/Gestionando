package dev.edgardeleonortega.gestionando.data.files

import dev.edgardeleonortega.gestionando.FakeStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FileOpsTest {
    @get:Rule val temp = TemporaryFolder()
    @get:Rule val strings = FakeStrings()

    private lateinit var from: File
    private lateinit var to: File

    @Before
    fun setUp() {
        from = temp.newFolder("from")
        to = temp.newFolder("to")
    }

    // Names

    @Test
    fun `uniqueName keeps counting from the existing number`() {
        assertEquals("photo.jpg", FileOps.uniqueName(from, "photo.jpg"))
        from.file("photo.jpg")
        assertEquals("photo (1).jpg", FileOps.uniqueName(from, "photo.jpg"))
        from.file("photo (1).jpg")
        assertEquals("photo (2).jpg", FileOps.uniqueName(from, "photo (1).jpg"))
    }

    @Test
    fun `uniqueName doesn't take a date for a copy number`() {
        from.file("IMG (20261227123456).jpg")
        assertEquals("IMG (20261227123456) (1).jpg", FileOps.uniqueName(from, "IMG (20261227123456).jpg"))
    }

    @Test
    fun `uniqueName ignores the dot in folder names`() {
        File(from, "v1.0").mkdir()
        assertEquals("v1.0 (1)", FileOps.uniqueName(from, "v1.0"))
    }

    @Test
    fun `validateName rejects names Android can't use`() {
        assertNull(FileOps.validateName("Informe final.pdf"))
        listOf("", "  ", ".", "..", "a/b", "what?.txt", "a".repeat(256)).forEach {
            assertNotNull("should be rejected: '$it'", FileOps.validateName(it))
        }
    }

    @Test
    fun `safeName cleans up names from other apps`() {
        assertEquals("_.._secret.txt", FileOps.safeName("/../secret.txt", "file"))
        assertEquals("hidden", FileOps.safeName(".hidden", "file"))
        assertEquals("file", FileOps.safeName("...", "file"))
    }

    @Test
    fun `safeName shortens long names but keeps the extension`() {
        val name = FileOps.safeName("ñ".repeat(300) + ".pdf", "file")
        assertTrue(name.endsWith(".pdf"))
        assertTrue(name.toByteArray().size <= 240)
    }

    // Copy and move

    @Test
    fun `copy keeps the original and its date`() = runBlocking {
        val source = from.file("a.txt", "hello").apply { setLastModified(1_600_000_000_000) }
        transfer(source)
        assertEquals("hello", File(to, "a.txt").readText())
        assertEquals(1_600_000_000_000, File(to, "a.txt").lastModified())
        assertTrue(source.exists())
    }

    @Test
    fun `move takes folders with everything inside`() = runBlocking {
        from.file("album/disc 1/song.mp3", "la la")
        transfer(File(from, "album"), move = true)
        assertEquals("la la", File(to, "album/disc 1/song.mp3").readText())
        assertFalse(File(from, "album").exists())
    }

    @Test
    fun `each conflict policy does what it says`() = runBlocking {
        val source = from.file("a.txt", "new")
        val existing = to.file("a.txt", "old")

        assertTrue(transfer(source, policy = ConflictPolicy.SKIP).isEmpty())
        assertEquals("old", existing.readText())

        transfer(source, policy = ConflictPolicy.KEEP_BOTH)
        assertEquals("old", existing.readText())
        assertEquals("new", File(to, "a (1).txt").readText())

        transfer(source, policy = ConflictPolicy.REPLACE)
        assertEquals("new", existing.readText())
    }

    @Test
    fun `replacing a folder merges both`() = runBlocking {
        from.file("docs/a.txt", "new")
        to.file("docs/a.txt", "old")
        to.file("docs/b.txt", "only here")
        transfer(File(from, "docs"), policy = ConflictPolicy.REPLACE)
        assertEquals("new", File(to, "docs/a.txt").readText())
        assertEquals("only here", File(to, "docs/b.txt").readText())
    }

    @Test
    fun `cancelling a replace keeps the old file`() {
        val source = from.file("big.bin").apply { writeBytes(ByteArray(2_000_000)) }
        to.file("big.bin", "old")
        assertThrows(CancellationException::class.java) {
            runBlocking {
                FileOps.transfer(listOf(source), to, move = false, ConflictPolicy.REPLACE) { progress ->
                    if (progress.currentName == "big.bin") throw CancellationException()
                }
            }
        }
        assertEquals("old", File(to, "big.bin").readText())
        assertEquals(listOf("big.bin"), to.names())
    }

    @Test
    fun `a folder can't go inside itself`() {
        val inside = File(from, "docs/inside").apply { mkdirs() }
        assertThrows(FileOperationException::class.java) {
            runBlocking { FileOps.transfer(listOf(File(from, "docs")), inside, move = true, ConflictPolicy.REPLACE) {} }
        }
        assertTrue(inside.exists())
    }

    // Files shared by other apps

    @Test
    fun `save never overwrites`() = runBlocking {
        to.file("a.txt", "mine")
        val saved = mutableListOf<File>()
        FileOps.save(listOf(IncomingFile("a.txt", 5) { "yours".byteInputStream() }), to, {}) { saved += it }
        assertEquals("mine", File(to, "a.txt").readText())
        assertEquals("yours", File(to, "a (1).txt").readText())
        assertEquals(listOf("a (1).txt"), saved.map { it.name })
    }

    @Test
    fun `failed save leaves nothing behind`() {
        val broken = object : InputStream() {
            private var left = 1000
            override fun read(): Int = if (left-- > 0) 1 else throw IOException("connection lost")
        }
        assertThrows(FileOperationException::class.java) {
            runBlocking { FileOps.save(listOf(IncomingFile("a.txt", -1) { broken }), to, {}) {} }
        }
        assertTrue(to.names().isEmpty())
    }

    // Zip

    @Test
    fun `zip and unzip give back the same files`() = runBlocking {
        from.file("docs/año.txt", "ñandú")
        from.file("docs/sub/b.txt", "b")
        File(from, "docs/empty").mkdir()
        val zip = FileOps.zip(listOf(File(from, "docs")), from, "docs") {}
        assertEquals("docs.zip", zip.name)

        FileOps.unzip(zip, to) {}
        assertEquals("ñandú", File(to, "docs/año.txt").readText())
        assertEquals("b", File(to, "docs/sub/b.txt").readText())
        assertTrue(File(to, "docs/empty").isDirectory)
    }

    @Test
    fun `unzip rejects zip slip`() {
        val zip = File(from, "evil.zip")
        ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(ZipEntry("../evil.txt"))
            it.write(1)
        }
        assertThrows(FileOperationException::class.java) { runBlocking { FileOps.unzip(zip, to) {} } }
        assertFalse(File(temp.root, "evil.txt").exists())
    }

    @Test
    fun `unzip reads names from old Windows zips`() = runBlocking {
        val zip = File(from, "old.zip")
        ZipOutputStream(zip.outputStream(), Charset.forName("IBM437")).use {
            it.putNextEntry(ZipEntry("año.txt"))
            it.write(byteArrayOf(1, 2, 3))
        }
        FileOps.unzip(zip, to) {}
        assertArrayEquals(byteArrayOf(1, 2, 3), File(to, "año.txt").readBytes())
    }

    private suspend fun transfer(source: File, move: Boolean = false, policy: ConflictPolicy = ConflictPolicy.KEEP_BOTH) =
        FileOps.transfer(listOf(source), to, move, policy) {}
}
