package dev.edgardeleonortega.gestionando.data.files

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.util.PriorityQueue

data class StorageReport(
    val root: File,
    val totalBytes: Long,
    val freeBytes: Long,
    /** Only files we could read, by category. */
    val byCategory: Map<FileCategory, Long>,
    val countByCategory: Map<FileCategory, Int>,
    val largestFiles: List<FileItem>,
    /** Top-level folders, largest first. */
    val largestFolders: List<Pair<File, Long>>,
    val trashBytes: Long,
    val scannedFiles: Int,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
    val scannedBytes: Long get() = byCategory.values.sum() + trashBytes

    /** Space used outside visible files: system, apps and their private data. */
    val systemBytes: Long get() = (usedBytes - scannedBytes).coerceAtLeast(0)
}

object StorageAnalyzer {

    private const val TOP_FILES = 40

    suspend fun analyze(
        root: File,
        totalBytes: Long,
        freeBytes: Long,
        onProgress: (scannedFiles: Int, current: String) -> Unit,
    ): StorageReport {
        val byCategory = HashMap<FileCategory, Long>()
        val countByCategory = HashMap<FileCategory, Int>()
        val largest = PriorityQueue<FileItem>(compareBy { it.size })
        val folderSizes = LinkedHashMap<File, Long>()
        var trashBytes = 0L
        var scanned = 0
        var lastReport = 0L

        val trashDir = File(root, Trash.DIR_NAME)
        val trashFiles = File(trashDir, Trash.FILES_DIR).absolutePath + File.separator
        val children = root.listFiles().orEmpty()
        for (top in children) {
            currentCoroutineContext().ensureActive()
            var topSize = 0L
            FileOps.walk(top) { f ->
                if (!f.isFile) return@walk
                val size = f.length()
                topSize += size
                scanned++
                if (top == trashDir) {
                    // Only trashed content; the trash's own .info files don't count.
                    if (f.absolutePath.startsWith(trashFiles)) trashBytes += size
                } else {
                    val category = FileCategory.of(f.name)
                    byCategory[category] = (byCategory[category] ?: 0L) + size
                    countByCategory[category] = (countByCategory[category] ?: 0) + 1
                    if (largest.size < TOP_FILES || size > (largest.peek()?.size ?: 0L)) {
                        largest.add(FileItem.of(f))
                        if (largest.size > TOP_FILES) largest.poll()
                    }
                }
                val now = System.currentTimeMillis()
                if (now - lastReport > 150) {
                    lastReport = now
                    onProgress(scanned, top.name)
                }
            }
            if (top.isDirectory && top != trashDir) folderSizes[top] = topSize
        }
        onProgress(scanned, "")
        return StorageReport(
            root = root,
            totalBytes = totalBytes,
            freeBytes = freeBytes,
            byCategory = byCategory,
            countByCategory = countByCategory,
            largestFiles = largest.sortedByDescending { it.size },
            largestFolders = folderSizes.entries.sortedByDescending { it.value }.map { it.key to it.value },
            trashBytes = trashBytes,
            scannedFiles = scanned,
        )
    }
}
