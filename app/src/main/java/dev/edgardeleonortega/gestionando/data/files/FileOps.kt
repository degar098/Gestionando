package dev.edgardeleonortega.gestionando.data.files

import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.i18n.tr
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** File operations on top of java.io. Errors are thrown as [FileOperationException]. */
object FileOps {

    private const val BUFFER = 256 * 1024
    /** The limit is 255, this leaves room for " (1)". */
    private const val MAX_SAFE_NAME_BYTES = 240
    private const val TEMP_PREFIX = ".gestionando-tmp-"
    private val INVALID_CHARS = Regex("""[/\\:*?"<>|\u0000]""")

    fun list(dir: File, showHidden: Boolean, sort: SortOrder, exclude: Set<String> = emptySet()): List<FileItem> {
        val files = dir.listFiles() ?: throw FileOperationException(tr(R.string.err_cannot_open_folder))
        return files.asSequence()
            .filter { showHidden || !it.name.startsWith(".") }
            .filter { it.absolutePath !in exclude }
            .map(FileItem::of)
            .sortedWith(sort.comparator())
            .toList()
    }

    /** Returns the error, or null if the name is fine. */
    fun validateName(name: String): String? = when {
        name.isBlank() -> tr(R.string.err_name_empty)
        name == "." || name == ".." -> tr(R.string.err_name_not_allowed)
        INVALID_CHARS.containsMatchIn(name) -> tr(R.string.err_name_chars)
        name.toByteArray().size > 255 -> tr(R.string.err_name_too_long)
        else -> null
    }

    /** photo.jpg -> photo (1).jpg */
    fun uniqueName(dir: File, name: String): String {
        if (!File(dir, name).exists()) return name
        val dot = name.lastIndexOf('.')
        val hasExt = dot > 0 && !File(dir, name).isDirectory
        val base = if (hasExt) name.substring(0, dot) else name
        val ext = if (hasExt) name.substring(dot) else ""
        // More than 6 digits is probably a date, not a copy number.
        val numbered = Regex("""^(.*) \((\d{1,6})\)$""").matchEntire(base)
        val stem = numbered?.groupValues?.get(1) ?: base
        var n = numbered?.groupValues?.get(2)?.toInt()?.plus(1) ?: 1
        while (true) {
            val candidate = "$stem ($n)$ext"
            if (!File(dir, candidate).exists()) return candidate
            n++
        }
    }

    fun safeName(name: String, fallback: String): String {
        val clean = name.map { if (it.isISOControl()) '_' else it }.joinToString("")
            .replace(INVALID_CHARS, "_").trim().trimStart('.').trim()
        if (clean.isEmpty()) return fallback
        if (clean.toByteArray().size <= MAX_SAFE_NAME_BYTES) return clean
        val ext = clean.substringAfterLast('.', "").takeIf { it.length in 1..10 }?.let { ".$it" }.orEmpty()
        var base = clean.removeSuffix(ext)
        while ((base + ext).toByteArray().size > MAX_SAFE_NAME_BYTES) base = base.dropLast(1)
        // don't cut an emoji in half
        if (base.last().isHighSurrogate()) base = base.dropLast(1)
        return base + ext
    }

    fun createFolder(parent: File, name: String): File {
        validateName(name)?.let { throw FileOperationException(it) }
        val folder = File(parent, name.trim())
        if (folder.exists()) throw FileOperationException(tr(R.string.err_already_exists, folder.name))
        if (!folder.mkdir()) throw FileOperationException(tr(R.string.err_create_folder))
        return folder
    }

    fun rename(file: File, newName: String): File {
        val name = newName.trim()
        validateName(name)?.let { throw FileOperationException(it) }
        if (name == file.name) return file
        val target = File(file.parentFile, name)
        // "photo" -> "Photo" counts as the same file on some storages
        if (target.exists() && !name.equals(file.name, ignoreCase = true)) {
            throw FileOperationException(tr(R.string.err_already_exists, name))
        }
        if (!file.renameTo(target)) {
            if (name.equals(file.name, ignoreCase = true)) {
                val temp = File(file.parentFile, uniqueName(file.parentFile!!, "$name.tmp"))
                if (file.renameTo(temp) && temp.renameTo(target)) return target
            }
            throw FileOperationException(tr(R.string.err_rename))
        }
        return target
    }

    fun conflicts(sources: List<File>, destination: File): List<File> =
        sources.filter { File(destination, it.name).exists() && it.parentFile?.canonicalPath != destination.canonicalPath }

    fun checkTransfer(sources: List<File>, destination: File) {
        val dest = destination.canonicalPath + File.separator
        for (source in sources) {
            if (!source.exists()) throw FileOperationException(tr(R.string.err_no_longer_exists, source.name))
            if (source.isDirectory && dest.startsWith(source.canonicalPath + File.separator)) {
                throw FileOperationException(tr(R.string.err_folder_into_itself, source.name))
            }
        }
        if (!destination.isDirectory) throw FileOperationException(tr(R.string.err_destination_missing))
        if (!destination.canWrite()) throw FileOperationException(tr(R.string.err_destination_readonly))
    }

    /** Total bytes and number of files. */
    suspend fun measure(sources: List<File>): Pair<Long, Int> {
        var bytes = 0L
        var count = 0
        for (source in sources) {
            walk(source) { f ->
                if (f.isFile) {
                    bytes += f.length()
                    count++
                }
            }
        }
        return bytes to count
    }

    /** Copies or moves [sources] and returns the resulting files. */
    suspend fun transfer(
        sources: List<File>,
        destination: File,
        move: Boolean,
        policy: ConflictPolicy,
        onProgress: ProgressListener,
    ): List<File> {
        checkTransfer(sources, destination)
        val (totalBytes, totalItems) = measure(sources)
        // A move in the same volume doesn't need extra space.
        if (!move && policy != ConflictPolicy.SKIP && destination.usableSpace < totalBytes) throw FileOperationException(tr(R.string.err_no_space))
        val tracker = Tracker(totalBytes, totalItems, onProgress)
        val results = mutableListOf<File>()
        for (source in sources) {
            currentCoroutineContext().ensureActive()
            // Pasting in the same folder makes a copy.
            val sameFolder = source.parentFile?.canonicalPath == destination.canonicalPath
            if (sameFolder && move) continue
            val effectivePolicy = if (sameFolder) ConflictPolicy.KEEP_BOTH else policy
            transferOne(source, destination, move, effectivePolicy, tracker)?.let { results += it }
        }
        tracker.done()
        return results
    }

    private suspend fun transferOne(source: File, destDir: File, move: Boolean, policy: ConflictPolicy, tracker: Tracker): File? {
        var target = File(destDir, source.name)
        if (target.exists()) {
            when (policy) {
                ConflictPolicy.SKIP -> {
                    tracker.skip(source)
                    return null
                }
                ConflictPolicy.KEEP_BOTH -> target = File(destDir, uniqueName(destDir, source.name))
                ConflictPolicy.REPLACE -> if (source.isDirectory && target.isDirectory) {
                    // Two folders with the same name get merged.
                    val children = source.listFiles() ?: throw FileOperationException(tr(R.string.err_read_named, source.name))
                    for (child in children) {
                        currentCoroutineContext().ensureActive()
                        transferOne(child, target, move, policy, tracker)
                    }
                    if (move) source.delete() // fails if something was skipped, that's fine
                    return target
                }
            }
        }
        place(source, target, move, tracker)
        return target
    }

    /**
     * Writes to a temp name and renames at the end. That way, if the copy fails or gets cancelled,
     * the file being replaced is still there.
     */
    private suspend fun place(source: File, target: File, move: Boolean, tracker: Tracker) {
        if (target.exists() && source.canonicalPath.startsWith(target.canonicalPath + File.separator)) {
            // The source is inside the folder we'd be replacing.
            throw FileOperationException(tr(R.string.err_replace, target.name))
        }
        if (move && !target.exists() && source.renameTo(target)) {
            tracker.addMoved(target)
            return
        }
        val temp = tempFile(target.parentFile ?: throw FileOperationException(tr(R.string.err_destination_missing)))
        val renamed = move && source.renameTo(temp)
        try {
            if (!renamed) copyTree(source, temp, tracker)
            if (target.exists() && !deleteRecursively(target)) throw FileOperationException(tr(R.string.err_replace, target.name))
            if (!temp.renameTo(target)) throw FileOperationException(tr(R.string.err_create_named, target.name))
        } catch (e: Throwable) {
            if (renamed) temp.renameTo(source) else deleteRecursively(temp)
            throw e
        }
        if (renamed) {
            tracker.addMoved(target)
        } else if (move && !deleteRecursively(source)) {
            throw FileOperationException(tr(R.string.err_copied_not_deleted, source.name))
        }
    }

    private suspend fun copyTree(source: File, target: File, tracker: Tracker) {
        currentCoroutineContext().ensureActive()
        if (source.isDirectory) {
            if (!target.mkdirs()) throw FileOperationException(tr(R.string.err_create_named, source.name))
            val children = source.listFiles() ?: throw FileOperationException(tr(R.string.err_read_named, source.name))
            for (child in children) copyTree(child, File(target, child.name), tracker)
            target.setLastModified(source.lastModified())
        } else {
            copyFile(source, target, tracker)
        }
    }

    fun tempFile(dir: File): File {
        while (true) {
            val candidate = File(dir, "$TEMP_PREFIX${System.nanoTime()}")
            if (!candidate.exists()) return candidate
        }
    }

    private suspend fun copyFile(source: File, target: File, tracker: Tracker) {
        tracker.start(source.name)
        try {
            BufferedInputStream(FileInputStream(source), BUFFER).use { input ->
                BufferedOutputStream(FileOutputStream(target), BUFFER).use { output ->
                    val buffer = ByteArray(BUFFER)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        tracker.addBytes(read.toLong())
                    }
                }
            }
        } catch (e: Throwable) {
            target.delete()
            if (e is IOException) throw FileOperationException(spaceMessage(e) ?: tr(R.string.err_copy_named, source.name), e)
            throw e
        }
        target.setLastModified(source.lastModified())
        tracker.finishFile()
    }

    /** Saves files shared by other apps. Never overwrites, repeated names get a number. */
    suspend fun save(items: List<IncomingFile>, destination: File, onProgress: ProgressListener, onSaved: (File) -> Unit) {
        checkTransfer(emptyList(), destination)
        // If any size is unknown the total is useless.
        val totalBytes = if (items.all { it.size >= 0 }) items.sumOf { it.size } else 0L
        if (destination.usableSpace < totalBytes) throw FileOperationException(tr(R.string.err_no_space))
        val tracker = Tracker(totalBytes, items.size, onProgress)
        for (item in items) {
            currentCoroutineContext().ensureActive()
            tracker.start(item.name)
            val temp = tempFile(destination)
            try {
                val input = try {
                    item.open()
                } catch (e: Exception) { // it's another app's provider, anything can happen
                    throw FileOperationException(tr(R.string.err_read_named, item.name), e)
                } ?: throw FileOperationException(tr(R.string.err_read_named, item.name))
                input.use {
                    BufferedOutputStream(FileOutputStream(temp), BUFFER).use { output ->
                        val buffer = ByteArray(BUFFER)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            tracker.addBytes(read.toLong())
                        }
                    }
                }
                val target = File(destination, uniqueName(destination, item.name))
                if (!temp.renameTo(target)) throw FileOperationException(tr(R.string.err_create_named, target.name))
                onSaved(target)
            } catch (e: Throwable) {
                temp.delete()
                if (e is IOException) throw FileOperationException(spaceMessage(e) ?: tr(R.string.err_copy_named, item.name), e)
                throw e
            }
            tracker.finishFile()
        }
        tracker.done()
    }

    private fun spaceMessage(e: IOException): String? =
        if (e.message?.contains("ENOSPC") == true || e.message?.contains("No space", ignoreCase = true) == true) {
            tr(R.string.err_no_space)
        } else {
            null
        }

    fun deleteRecursively(file: File): Boolean {
        if (file.isDirectory && !isSymlink(file)) file.listFiles()?.forEach { deleteRecursively(it) }
        return file.delete() || !file.exists()
    }

    suspend fun deletePermanently(files: List<File>, onProgress: ProgressListener) {
        val (_, totalItems) = measure(files)
        val tracker = Tracker(0, totalItems, onProgress)
        for (f in files) {
            walkBottomUp(f) { child ->
                currentCoroutineContext().ensureActive()
                if (child.isFile) tracker.start(child.name)
                if (!child.delete() && child.exists()) throw FileOperationException(tr(R.string.err_delete_named, child.name))
                if (child.isFile || !child.exists()) tracker.finishFile()
            }
        }
        tracker.done()
    }

    suspend fun zip(sources: List<File>, destination: File, zipName: String, onProgress: ProgressListener): File {
        if (sources.isEmpty()) throw FileOperationException(tr(R.string.err_nothing_to_compress))
        val name = if (zipName.endsWith(".zip", ignoreCase = true)) zipName else "$zipName.zip"
        validateName(name)?.let { throw FileOperationException(it) }
        val target = File(destination, uniqueName(destination, name))
        val (totalBytes, totalItems) = measure(sources)
        val tracker = Tracker(totalBytes, totalItems, onProgress)
        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(target), BUFFER)).use { zip ->
                for (source in sources) addToZip(zip, source, source.name, tracker)
            }
            tracker.done()
        } catch (e: Throwable) {
            target.delete()
            if (e is IOException) throw FileOperationException(spaceMessage(e) ?: tr(R.string.err_compress, e.message.orEmpty()), e)
            throw e
        }
        return target
    }

    private suspend fun addToZip(zip: ZipOutputStream, file: File, entryName: String, tracker: Tracker) {
        currentCoroutineContext().ensureActive()
        if (file.isDirectory) {
            zip.putNextEntry(ZipEntry("$entryName/").apply { time = file.lastModified() })
            zip.closeEntry()
            file.listFiles()?.forEach { addToZip(zip, it, "$entryName/${it.name}", tracker) }
            return
        }
        tracker.start(file.name)
        zip.putNextEntry(ZipEntry(entryName).apply { time = file.lastModified() })
        BufferedInputStream(FileInputStream(file), BUFFER).use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                zip.write(buffer, 0, read)
                tracker.addBytes(read.toLong())
            }
        }
        zip.closeEntry()
        tracker.finishFile()
    }

    /** java.util.zip can't open encrypted zips, [ArchiveExtractor] handles those. */
    private fun isEncryptedError(e: Throwable): Boolean =
        e is ZipException && e.message?.contains("encrypt", ignoreCase = true) == true

    /** Tries UTF-8 names first and then CP437 (old Windows zips). Checks for zip slip. */
    suspend fun unzip(archive: File, destination: File, onProgress: ProgressListener) {
        val zip = openZip(archive)
        zip.use {
            val entries = it.entries().toList()
            val totalBytes = entries.sumOf { e -> e.size.coerceAtLeast(0) }
            val tracker = Tracker(totalBytes, entries.count { e -> !e.isDirectory }, onProgress)
            val base = destination.canonicalPath
            for (entry in entries) {
                currentCoroutineContext().ensureActive()
                val out = File(destination, entry.name)
                val path = out.canonicalPath
                if (path != base && !path.startsWith(base + File.separator)) {
                    throw FileOperationException(tr(R.string.err_archive_bad_paths))
                }
                if (entry.isDirectory) {
                    out.mkdirs()
                    continue
                }
                out.parentFile?.mkdirs()
                tracker.start(out.name)
                try {
                    it.getInputStream(entry).use { input ->
                        BufferedOutputStream(FileOutputStream(out), BUFFER).use { output ->
                            val buffer = ByteArray(BUFFER)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                tracker.addBytes(read.toLong())
                            }
                        }
                    }
                } catch (e: Throwable) {
                    out.delete()
                    if (isEncryptedError(e)) throw PasswordRequiredException(wrong = false)
                    if (e is IOException) throw FileOperationException(spaceMessage(e) ?: tr(R.string.err_extract_named, entry.name), e)
                    throw e
                }
                if (entry.time > 0) out.setLastModified(entry.time)
                tracker.finishFile()
            }
            tracker.done()
        }
    }

    private fun openZip(archive: File): ZipFile {
        for (charset in listOf(Charsets.UTF_8, Charset.forName("IBM437"))) {
            val zip = try {
                ZipFile(archive, charset)
            } catch (e: Exception) {
                // some Android versions fail here already
                if (isEncryptedError(e)) throw PasswordRequiredException(wrong = false)
                continue
            }
            try {
                zip.entries().toList()
                return zip
            } catch (e: Exception) {
                zip.close()
            }
        }
        throw FileOperationException(tr(R.string.err_zip_damaged))
    }

    /** Photos.zip -> Photos */
    fun extractionFolderFor(archive: File): File {
        val parent = archive.parentFile ?: throw FileOperationException(tr(R.string.err_archive_folder_missing))
        val base = archive.name.removeSuffix(".gz").removeSuffix(".bz2").removeSuffix(".xz")
            .let { if (it.endsWith(".tar", ignoreCase = true)) it.dropLast(4) else it.substringBeforeLast('.') }
            .ifBlank { tr(R.string.extracted_default_name) }
        return File(parent, uniqueName(parent, base))
    }

    /** Visits [root] and everything inside. Return false in [enter] to skip a folder. */
    suspend fun walk(root: File, enter: (File) -> Boolean = { true }, visit: suspend (File) -> Unit) {
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val f = stack.removeLast()
            visit(f)
            if (f.isDirectory && !isSymlink(f) && enter(f)) f.listFiles()?.forEach { stack.addLast(it) }
        }
    }

    /** Children first, needed to delete folders. */
    private suspend fun walkBottomUp(root: File, visit: suspend (File) -> Unit) {
        if (root.isDirectory && !isSymlink(root)) root.listFiles()?.forEach { walkBottomUp(it, visit) }
        visit(root)
    }

    fun isSymlink(file: File): Boolean = try {
        java.nio.file.Files.isSymbolicLink(file.toPath())
    } catch (e: Exception) {
        false
    }

    /** Reports at most 10 times per second. */
    private class Tracker(val totalBytes: Long, val totalItems: Int, val listener: ProgressListener) {
        private var bytes = 0L
        private var items = 0
        private var current = ""
        private var lastReport = 0L

        fun start(name: String) {
            current = name
            report(force = true)
        }

        fun addBytes(n: Long) {
            bytes += n
            report(force = false)
        }

        fun finishFile() {
            items++
            report(force = false)
        }

        /** A rename moves everything at once, so count it all here. */
        fun addMoved(file: File) {
            current = file.name
            if (file.isDirectory) {
                file.walkTopDown().forEach { if (it.isFile) { bytes += it.length(); items++ } }
            } else {
                bytes += file.length()
                items++
            }
            report(force = true)
        }

        fun skip(file: File) = addMoved(file)

        fun done() {
            current = ""
            report(force = true)
        }

        private fun report(force: Boolean) {
            val now = System.currentTimeMillis()
            if (!force && now - lastReport < 100) return
            lastReport = now
            listener(Progress(bytes, totalBytes, items, totalItems, current))
        }
    }
}
