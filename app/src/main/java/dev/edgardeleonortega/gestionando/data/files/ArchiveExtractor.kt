package dev.edgardeleonortega.gestionando.data.files

import android.os.ParcelFileDescriptor
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.i18n.tr
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.File

data class ArchiveItem(val path: String, val isDirectory: Boolean, val size: Long, val encrypted: Boolean)

data class ArchiveListing(val items: List<ArchiveItem>, val truncated: Boolean)

/** Everything libarchive can read, plus zips with a password. Normal zips use [FileOps.unzip]. */
object ArchiveExtractor {

    private const val BUFFER_SIZE = 256 * 1024
    private const val MAX_LISTED = 2000

    private fun isZip(archive: File) = archive.extension.equals("zip", ignoreCase = true)

    /** Headers only, nothing gets extracted. */
    suspend fun list(archive: File): ArchiveListing {
        val items = mutableListOf<ArchiveItem>()
        var truncated = false
        read(archive, password = null) { handle ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = Archive.readNextHeader(handle)
                if (entry == 0L) break
                if (items.size >= MAX_LISTED) {
                    truncated = true
                    break
                }
                items += ArchiveItem(
                    path = nameOf(entry)?.trimEnd('/') ?: continue,
                    isDirectory = ArchiveEntry.filetype(entry) == ArchiveEntry.AE_IFDIR,
                    size = if (ArchiveEntry.sizeIsSet(entry)) ArchiveEntry.size(entry) else 0L,
                    encrypted = ArchiveEntry.isEncrypted(entry),
                )
            }
        }
        return ArchiveListing(items.sortedWith(compareBy(NaturalOrder) { it.path }), truncated)
    }

    suspend fun extract(archive: File, destination: File, password: String?, onProgress: ProgressListener) {
        val totalBytes = archive.length() // not exact, but good enough for the progress bar
        val base = destination.canonicalPath
        var items = 0
        var written = 0L
        read(archive, password) { handle ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = Archive.readNextHeader(handle)
                if (entry == 0L) break
                val name = nameOf(entry) ?: continue
                val out = File(destination, name)
                val path = out.canonicalPath
                if (path != base && !path.startsWith(base + File.separator)) {
                    throw FileOperationException(tr(R.string.err_archive_bad_paths))
                }
                // libarchive can't decrypt RAR or 7z
                if (ArchiveEntry.isEncrypted(entry)) {
                    if (!isZip(archive)) throw FileOperationException(tr(R.string.err_archive_password))
                    if (password.isNullOrEmpty()) throw PasswordRequiredException(wrong = false)
                }
                when (ArchiveEntry.filetype(entry)) {
                    ArchiveEntry.AE_IFDIR -> out.mkdirs()
                    ArchiveEntry.AE_IFREG -> {
                        out.parentFile?.mkdirs()
                        onProgress(Progress(written.coerceAtMost(totalBytes), totalBytes, items, 0, out.name))
                        // Progress only moves per entry, readDataIntoFd is a single call.
                        ArchiveData.writeTo(handle, out)
                        written += out.length()
                        val mtime = ArchiveEntry.mtime(entry)
                        if (mtime > 0) out.setLastModified(mtime * 1000)
                        items++
                    }
                    else -> Unit // symlinks and so on
                }
            }
        }
        onProgress(Progress(totalBytes, totalBytes, items, items, ""))
    }

    private fun nameOf(entry: Long): String? =
        ArchiveEntry.pathnameUtf8(entry) ?: ArchiveEntry.pathname(entry)?.toString(Charsets.UTF_8)

    private suspend fun read(archive: File, password: String?, block: suspend (handle: Long) -> Unit) {
        ParcelFileDescriptor.open(archive, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            val handle = Archive.readNew()
            try {
                Archive.setCharset(handle, "UTF-8".toByteArray())
                Archive.readSupportFilterAll(handle)
                Archive.readSupportFormatAll(handle)
                if (!password.isNullOrEmpty()) Archive.readAddPassphrase(handle, password.toByteArray())
                Archive.readOpenFd(handle, pfd.fd, BUFFER_SIZE.toLong())
                block(handle)
            } catch (e: ArchiveException) {
                val message = e.message.orEmpty()
                throw when {
                    message.contains("passphrase", ignoreCase = true) && isZip(archive) ->
                        PasswordRequiredException(wrong = !password.isNullOrEmpty())
                    message.contains("passphrase", ignoreCase = true) || message.contains("encrypt", ignoreCase = true) ->
                        FileOperationException(tr(R.string.err_archive_password), e)
                    message.contains("Unrecognized archive format", ignoreCase = true) ->
                        FileOperationException(tr(R.string.err_archive_unsupported), e)
                    message.contains("No space", ignoreCase = true) -> FileOperationException(tr(R.string.err_no_space), e)
                    else -> FileOperationException(tr(R.string.err_archive_extract, message), e)
                }
            } finally {
                Archive.free(handle)
            }
        }
    }
}
