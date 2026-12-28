package dev.edgardeleonortega.gestionando.data.files

import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.i18n.tr
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.util.Properties
import java.util.concurrent.TimeUnit

data class TrashItem(
    val id: String,
    val name: String,
    val originalPath: String,
    val deletedAt: Long,
    val isDirectory: Boolean,
    val size: Long,
    /** Current location inside the trash. */
    val stored: File,
    val volumeRoot: File,
)

/**
 * App trash. Each volume (internal, SD card) has its own at its root, so trashing is a rename:
 * instant no matter the size.
 *
 * Layout: <root>/.GestionandoPapelera/files/<id> and .../info/<id>.info (original path, date).
 */
class Trash(private val volumeRoots: () -> List<File>) {

    /** So the file manager can hide them. */
    fun trashDirs(): Set<String> = volumeRoots().map { File(it, DIR_NAME).absolutePath }.toSet()

    /** Picks the longest matching root. */
    fun volumeOf(file: File): File? {
        val path = file.absolutePath
        return volumeRoots()
            .filter { path == it.absolutePath || path.startsWith(it.absolutePath + File.separator) }
            .maxByOrNull { it.absolutePath.length }
    }

    suspend fun moveToTrash(files: List<File>, onProgress: ProgressListener) {
        files.forEachIndexed { index, file ->
            currentCoroutineContext().ensureActive()
            onProgress(Progress(0, 0, index, files.size, file.name))
            moveOne(file)
        }
        onProgress(Progress(0, 0, files.size, files.size, ""))
    }

    private suspend fun moveOne(file: File) {
        if (!file.exists()) return
        val volume = volumeOf(file) ?: throw FileOperationException(tr(R.string.err_not_on_known_volume, file.name))
        if (file.absolutePath.startsWith(File(volume, DIR_NAME).absolutePath)) {
            throw FileOperationException(tr(R.string.err_already_in_trash))
        }
        val (filesDir, infoDir) = dirsFor(volume)
        val id = uniqueId(filesDir, file.name)
        val stored = File(filesDir, id)
        val size = if (file.isDirectory) file.walkTopDown().filter { it.isFile }.sumOf { it.length() } else file.length()

        // Info file first: if something fails halfway, the original path isn't lost.
        val info = File(infoDir, "$id$INFO_EXT")
        writeInfo(info, file.absolutePath, System.currentTimeMillis(), file.isDirectory, size)
        if (!file.renameTo(stored)) {
            // Different filesystem (rare on the same volume): copy and delete.
            try {
                FileOps.transfer(listOf(file), filesDir, move = true, policy = ConflictPolicy.KEEP_BOTH) {}
                val copied = File(filesDir, file.name)
                if (copied.absolutePath != stored.absolutePath && !copied.renameTo(stored)) {
                    throw FileOperationException(tr(R.string.err_move_to_trash, file.name))
                }
            } catch (e: Throwable) {
                info.delete()
                throw e
            }
        }
    }

    fun list(): List<TrashItem> = volumeRoots().flatMap { volume ->
        val infoDir = File(volume, "$DIR_NAME/$INFO_DIR")
        val filesDir = File(volume, "$DIR_NAME/$FILES_DIR")
        infoDir.listFiles { f -> f.name.endsWith(INFO_EXT) }.orEmpty().mapNotNull { infoFile ->
            val id = infoFile.name.removeSuffix(INFO_EXT)
            val stored = File(filesDir, id)
            if (!stored.exists()) {
                infoFile.delete() // orphaned info file
                return@mapNotNull null
            }
            val props = readInfo(infoFile) ?: return@mapNotNull null
            val original = props.getProperty("path") ?: return@mapNotNull null
            TrashItem(
                id = id,
                name = original.substringAfterLast('/'),
                originalPath = original,
                deletedAt = props.getProperty("deletedAt")?.toLongOrNull() ?: infoFile.lastModified(),
                isDirectory = stored.isDirectory,
                size = props.getProperty("size")?.toLongOrNull() ?: stored.length(),
                stored = stored,
                volumeRoot = volume,
            )
        }
    }.sortedByDescending { it.deletedAt }

    /** Returns where each item ended up (renamed if the spot is taken). */
    suspend fun restore(items: List<TrashItem>, onProgress: ProgressListener): List<File> {
        val restored = mutableListOf<File>()
        items.forEachIndexed { index, item ->
            currentCoroutineContext().ensureActive()
            onProgress(Progress(0, 0, index, items.size, item.name))
            val original = File(item.originalPath)
            val parent = original.parentFile ?: throw FileOperationException(tr(R.string.err_bad_original_path))
            // The .info file lives in shared storage, so any app with storage access can edit it.
            // Only restore back onto the volume the item came from, never outside it or into the trash.
            if (!isRestorableTo(parent, item.volumeRoot)) throw FileOperationException(tr(R.string.err_bad_original_path))
            if (!parent.exists() && !parent.mkdirs()) {
                throw FileOperationException(tr(R.string.err_recreate_folder, parent.name))
            }
            val target = File(parent, FileOps.uniqueName(parent, original.name))
            if (!item.stored.renameTo(target)) {
                val moved = FileOps.transfer(listOf(item.stored), parent, move = true, policy = ConflictPolicy.KEEP_BOTH) {}
                moved.firstOrNull()?.let { if (it.name != target.name) it.renameTo(target) }
            }
            infoFile(item).delete()
            restored += target
        }
        return restored
    }

    suspend fun delete(items: List<TrashItem>, onProgress: ProgressListener) {
        items.forEachIndexed { index, item ->
            currentCoroutineContext().ensureActive()
            onProgress(Progress(0, 0, index, items.size, item.name))
            if (!FileOps.deleteRecursively(item.stored)) throw FileOperationException(tr(R.string.err_delete_named, item.name))
            infoFile(item).delete()
        }
    }

    suspend fun empty(onProgress: ProgressListener) = delete(list(), onProgress)

    /** Returns how many items were deleted. */
    fun purgeOlderThan(days: Int, now: Long = System.currentTimeMillis()): Int {
        val limit = now - TimeUnit.DAYS.toMillis(days.toLong())
        var count = 0
        list().filter { it.deletedAt < limit }.forEach { item ->
            if (FileOps.deleteRecursively(item.stored)) {
                infoFile(item).delete()
                count++
            }
        }
        return count
    }

    fun totalSize(): Long = list().sumOf { it.size }

    private fun infoFile(item: TrashItem) = File(item.volumeRoot, "$DIR_NAME/$INFO_DIR/${item.id}$INFO_EXT")

    private fun dirsFor(volume: File): Pair<File, File> {
        val root = File(volume, DIR_NAME)
        val files = File(root, FILES_DIR)
        val info = File(root, INFO_DIR)
        if (!files.isDirectory && !files.mkdirs()) throw FileOperationException(tr(R.string.err_create_trash))
        if (!info.isDirectory && !info.mkdirs()) throw FileOperationException(tr(R.string.err_create_trash))
        // Keeps galleries and players from showing trashed files.
        File(root, ".nomedia").let { if (!it.exists()) runCatching { it.createNewFile() } }
        return files to info
    }

    private fun uniqueId(dir: File, name: String): String {
        val base = "${System.currentTimeMillis()}_$name".take(200)
        var id = base
        var n = 1
        while (File(dir, id).exists()) id = "${base}_${n++}"
        return id
    }

    private fun writeInfo(file: File, path: String, deletedAt: Long, directory: Boolean, size: Long) {
        val props = Properties().apply {
            setProperty("path", path)
            setProperty("deletedAt", deletedAt.toString())
            setProperty("directory", directory.toString())
            setProperty("size", size.toString())
        }
        try {
            file.outputStream().use { props.store(it, null) }
        } catch (e: IOException) {
            throw FileOperationException(tr(R.string.err_use_trash), e)
        }
    }

    private fun isRestorableTo(parent: File, volumeRoot: File): Boolean {
        val root = volumeRoot.canonicalPath
        val target = parent.canonicalPath
        val trash = File(volumeRoot, DIR_NAME).canonicalPath
        val inVolume = target == root || target.startsWith(root + File.separator)
        val inTrash = target == trash || target.startsWith(trash + File.separator)
        return inVolume && !inTrash
    }

    private fun readInfo(file: File): Properties? = try {
        Properties().apply { file.inputStream().use { load(it) } }
    } catch (e: IOException) {
        null
    }

    companion object {
        const val DIR_NAME = ".GestionandoPapelera"
        const val FILES_DIR = "files"
        private const val INFO_DIR = "info"
        private const val INFO_EXT = ".info"
        const val RETENTION_DAYS = 30
    }
}
