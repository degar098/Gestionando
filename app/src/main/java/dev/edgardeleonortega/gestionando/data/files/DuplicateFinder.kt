package dev.edgardeleonortega.gestionando.data.files

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Files with exactly the same content. The first one is the one to keep (see [DuplicateFinder.keepOrder]). */
data class DuplicateGroup(val size: Long, val files: List<FileItem>) {
    /** What deleting every copy but one would free. */
    val wasted: Long get() = size * (files.size - 1)
}

/** [total] 0 = still listing files. */
data class DuplicateProgress(val done: Int, val total: Int)

/**
 * Finds identical files without reading everything: same size first, then same first 64 KB, and
 * only then a SHA-256 of the whole content.
 */
object DuplicateFinder {

    private const val HEAD_BYTES = 64 * 1024
    private const val BUFFER = 256 * 1024

    /** WhatsApp and WhatsApp Business, in their current folder and the one before Android 11. */
    private val WHATSAPP = listOf("/Android/media/com.whatsapp", "/WhatsApp/Media/", "/WhatsApp Business/Media/")

    /**
     * Which copy is worth keeping, best first: the user's own folders, then what WhatsApp received,
     * then what WhatsApp kept of something sent. The oldest wins among equals.
     */
    val keepOrder: Comparator<FileItem> = compareBy<FileItem> { item ->
        when {
            WHATSAPP.none { item.path.contains(it, ignoreCase = true) } -> 0
            item.path.contains("/Sent/", ignoreCase = true) -> 2
            else -> 1
        }
    }.thenBy { it.lastModified }

    suspend fun find(roots: List<File>, onProgress: (DuplicateProgress) -> Unit): List<DuplicateGroup> {
        val bySize = HashMap<Long, MutableList<File>>()
        var listed = 0
        for (root in roots) {
            // Hidden folders and other apps' private data are left alone.
            FileOps.walk(root, enter = { it == root || !skip(it) }) { file ->
                if (!file.isFile || file.name.startsWith(".")) return@walk
                val size = file.length()
                if (size > 0) bySize.getOrPut(size) { mutableListOf() } += file
                if (++listed % 200 == 0) onProgress(DuplicateProgress(listed, 0))
            }
        }

        val candidates = bySize.filterValues { it.size > 1 }
        val total = candidates.values.sumOf { it.size }
        var done = 0
        val groups = mutableListOf<DuplicateGroup>()
        for ((size, sameSize) in candidates) {
            val sameHead = sameSize.groupBy { file ->
                currentCoroutineContext().ensureActive()
                onProgress(DuplicateProgress(++done, total))
                hash(file, HEAD_BYTES.toLong())
            }
            for ((head, files) in sameHead) {
                if (head == null || files.size < 2) continue
                val identical = if (size <= HEAD_BYTES) listOf(files) else files.groupBy { hash(it, Long.MAX_VALUE) }
                    .filterKeys { it != null }.values
                identical.filter { it.size > 1 }.forEach { same ->
                    groups += DuplicateGroup(size, same.map(FileItem::of).sortedWith(keepOrder))
                }
            }
        }
        return groups.sortedByDescending { it.wasted }
    }

    private fun skip(dir: File): Boolean =
        dir.name.startsWith(".") || FileCatalog.APP_DATA.any { dir.absolutePath.endsWith(it.trimEnd('/')) }

    /** Of the first [limit] bytes. Null if the file can't be read. */
    private suspend fun hash(file: File, limit: Long): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            file.inputStream().use { input ->
                val buffer = ByteArray(minOf(BUFFER.toLong(), limit).toInt())
                var left = limit
                while (left > 0) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    left -= read
                }
            }
        } catch (e: IOException) {
            return null
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
