package dev.edgardeleonortega.gestionando.data.files

import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.i18n.tr
import java.io.File

data class FileItem(
    val file: File,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    /** Folders only; -1 if it couldn't be read. */
    val childCount: Int,
    val hidden: Boolean,
) {
    val extension: String get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()
    val category: FileCategory get() = if (isDirectory) FileCategory.FOLDER else FileCategory.of(name)
    val path: String get() = file.absolutePath

    companion object {
        fun of(file: File): FileItem {
            val dir = file.isDirectory
            return FileItem(
                file = file,
                name = file.name.ifEmpty { file.absolutePath },
                isDirectory = dir,
                size = if (dir) 0L else file.length(),
                lastModified = file.lastModified(),
                childCount = if (dir) file.list()?.size ?: -1 else 0,
                hidden = file.name.startsWith("."),
            )
        }
    }
}

enum class SortField { NAME, DATE, SIZE, TYPE }

data class SortOrder(val field: SortField = SortField.NAME, val ascending: Boolean = true, val foldersFirst: Boolean = true) {
    fun comparator(): Comparator<FileItem> {
        val byName = compareBy<FileItem, String>(NaturalOrder) { it.name }
        val base: Comparator<FileItem> = when (field) {
            SortField.NAME -> byName
            SortField.DATE -> compareBy<FileItem> { it.lastModified }.then(byName)
            SortField.SIZE -> compareBy<FileItem> { if (it.isDirectory) it.childCount.toLong() else it.size }.then(byName)
            SortField.TYPE -> compareBy<FileItem> { it.extension }.then(byName)
        }
        val ordered = if (ascending) base else base.reversed()
        return if (foldersFirst) compareBy<FileItem> { !it.isDirectory }.then(ordered) else ordered
    }
}

/** "Vol 2" before "Vol 10", ignoring case and accents. */
object NaturalOrder : Comparator<String> {
    private val collator = java.text.Collator.getInstance().apply { strength = java.text.Collator.PRIMARY }

    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val si = i
                val sj = j
                while (i < a.length && a[i].isDigit()) i++
                while (j < b.length && b[j].isDigit()) j++
                val na = a.substring(si, i).trimStart('0')
                val nb = b.substring(sj, j).trimStart('0')
                if (na.length != nb.length) return na.length - nb.length
                val c = na.compareTo(nb)
                if (c != 0) return c
            } else {
                val si = i
                val sj = j
                while (i < a.length && !a[i].isDigit()) i++
                while (j < b.length && !b[j].isDigit()) j++
                val c = collator.compare(a.substring(si, i), b.substring(sj, j))
                if (c != 0) return c
            }
        }
        return (a.length - i) - (b.length - j)
    }
}

enum class FileCategory(private val labelRes: Int) {
    FOLDER(R.string.cat_folders),
    IMAGE(R.string.cat_images),
    VIDEO(R.string.cat_videos),
    AUDIO(R.string.cat_audio),
    DOCUMENT(R.string.cat_documents),
    APK(R.string.cat_apks),
    ARCHIVE(R.string.cat_archives),
    OTHER(R.string.cat_other);

    val label: String get() = tr(labelRes)

    companion object {
        private val byExtension: Map<String, FileCategory> = buildMap {
            listOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "dng", "svg", "avif", "tif", "tiff")
                .forEach { put(it, IMAGE) }
            listOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v", "ts", "flv", "wmv", "mpg", "mpeg")
                .forEach { put(it, VIDEO) }
            listOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma", "amr", "mid", "midi", "m4b")
                .forEach { put(it, AUDIO) }
            listOf("pdf", "epub", "fb2", "txt", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp",
                "rtf", "csv", "md", "cbr", "cbz", "mobi", "azw3", "djvu", "html", "htm")
                .forEach { put(it, DOCUMENT) }
            listOf("apk", "apks", "xapk", "apkm").forEach { put(it, APK) }
            listOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "lz4", "cab", "iso")
                .forEach { put(it, ARCHIVE) }
        }

        fun extensionsOf(category: FileCategory): Set<String> = byExtension.filterValues { it == category }.keys

        fun of(name: String): FileCategory = byExtension[name.substringAfterLast('.', "").lowercase()] ?: OTHER
    }
}

/** What to do when the destination already has an item with the same name. */
enum class ConflictPolicy { REPLACE, SKIP, KEEP_BOTH }

data class Progress(
    val doneBytes: Long,
    val totalBytes: Long,
    val doneItems: Int,
    val totalItems: Int,
    val currentName: String,
) {
    val fraction: Float?
        get() = when {
            totalBytes > 0 -> (doneBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f)
            totalItems > 0 -> (doneItems.toFloat() / totalItems).coerceIn(0f, 1f)
            else -> null
        }
}

typealias ProgressListener = (Progress) -> Unit

/** The message is ready to show to the user. */
open class FileOperationException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The archive needs a password, or the one given was [wrong]. */
class PasswordRequiredException(val wrong: Boolean) :
    FileOperationException(tr(if (wrong) R.string.err_wrong_password else R.string.err_zip_password))
