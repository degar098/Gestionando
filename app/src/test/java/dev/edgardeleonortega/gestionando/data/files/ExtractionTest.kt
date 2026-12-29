package dev.edgardeleonortega.gestionando.data.files

import dev.edgardeleonortega.gestionando.FakeStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExtractionTest {
    @get:Rule val temp = TemporaryFolder()
    @get:Rule val strings = FakeStrings()

    private lateinit var root: File
    private lateinit var manager: FileOperationsManager

    @Before
    fun setUp() {
        root = temp.newFolder("storage")
        manager = FileOperationsManager(
            scope = CoroutineScope(Dispatchers.IO),
            trash = Trash { listOf(root) },
            // libarchive is native code, so here it only pretends to fail after writing something.
            archiveExtractor = { _, destination, _, _ ->
                destination.file("half.txt")
                throw PasswordRequiredException(wrong = true)
            },
        )
    }

    @Test
    fun `never overwrites files`() = runBlocking {
        val zip = zipOf("a.txt" to "from the zip")
        root.file("a.txt", "mine")
        assertTrue(extract(zip, here = true).success)
        assertEquals("mine", File(root, "a.txt").readText())
        assertEquals("from the zip", File(root, "a (1).txt").readText())
    }

    @Test
    fun `folder isn't nested twice`() = runBlocking {
        val zip = zipOf("Photos/1.jpg" to "x", name = "Photos")
        assertTrue(extract(zip, here = false).success)
        assertEquals(listOf("1.jpg"), File(root, "Photos").names())
    }

    @Test
    fun `wrong password leaves nothing behind`() = runBlocking {
        val rar = root.file("secret.rar")
        val result = extract(rar, here = true)
        assertFalse(result.success)
        assertEquals(PasswordRequest(rar, here = true, wrong = true), result.passwordRequest)
        assertEquals(listOf("secret.rar"), root.names())
    }

    private suspend fun extract(archive: File, here: Boolean): OperationResult = runAndWait { manager.extract(archive, here) }

    /** Starts listening before [start], results aren't replayed. */
    private suspend fun runAndWait(start: () -> Unit): OperationResult = coroutineScope {
        val result = async(start = CoroutineStart.UNDISPATCHED) { manager.results.first() }
        start()
        result.await()
    }

    private suspend fun zipOf(vararg files: Pair<String, String>, name: String = "test"): File {
        val source = temp.newFolder()
        files.forEach { (path, content) -> source.file(path, content) }
        return FileOps.zip(source.listFiles().orEmpty().toList(), root, name) {}
    }
}
