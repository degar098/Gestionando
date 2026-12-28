package dev.edgardeleonortega.gestionando.data.files

import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.i18n.trPlural
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class OperationState(val title: String, val progress: Progress?)

/** Emitted when an operation ends, to refresh the folder and show a message. */
data class OperationResult(
    val message: String,
    val success: Boolean,
    val changed: List<File>,
    /** Set when an extraction stopped because the archive needs a password. */
    val passwordRequest: PasswordRequest? = null,
)

/** [wrong]: a password was already tried and didn't work. */
data class PasswordRequest(val archive: File, val here: Boolean, val wrong: Boolean)

/**
 * Runs long operations (copy, move, trash, compress, extract...) one at a time outside the
 * screens, so they keep going when you switch tabs. The current one can be cancelled.
 */
class FileOperationsManager(
    private val scope: CoroutineScope,
    val trash: Trash,
    /** Non-zip formats (RAR, 7z, TAR...) and zips with a password. */
    private val archiveExtractor: suspend (archive: File, destination: File, password: String?, onProgress: ProgressListener) -> Unit,
    /** Tells Android about new or deleted files so the gallery updates. */
    private val onFilesChanged: (List<File>) -> Unit = {},
) {
    private val _state = MutableStateFlow<OperationState?>(null)
    val state: StateFlow<OperationState?> = _state.asStateFlow()

    private val _results = MutableSharedFlow<OperationResult>(extraBufferCapacity = 8)
    val results: SharedFlow<OperationResult> = _results.asSharedFlow()

    private var job: Job? = null

    val isBusy: Boolean get() = job?.isActive == true

    fun cancel() {
        job?.cancel()
    }

    fun copy(sources: List<File>, destination: File, policy: ConflictPolicy) =
        transfer(sources, destination, move = false, policy)

    fun move(sources: List<File>, destination: File, policy: ConflictPolicy) =
        transfer(sources, destination, move = true, policy)

    private fun transfer(sources: List<File>, destination: File, move: Boolean, policy: ConflictPolicy) = run(
        title = if (move) tr(R.string.op_moving, count(sources)) else tr(R.string.op_copying, count(sources)),
        changed = sources.map { File(destination, it.name) } + if (move) sources else emptyList(),
    ) { progress ->
        val results = FileOps.transfer(sources, destination, move, policy, progress)
        when {
            results.isEmpty() -> tr(if (move) R.string.result_nothing_moved else R.string.result_nothing_copied)
            move -> trPlural(R.plurals.result_moved, results.size)
            else -> trPlural(R.plurals.result_copied, results.size)
        }
    }

    /** Files shared from another app. */
    fun save(items: List<IncomingFile>, destination: File) =
        run(tr(R.string.op_saving, count(items.size)), changed = emptyList()) { progress ->
            val saved = mutableListOf<File>()
            try {
                FileOps.save(items, destination, progress) { saved += it }
            } finally {
                // With their final names, and also the ones completed before an error.
                onFilesChanged(saved)
            }
            trPlural(R.plurals.result_saved, saved.size)
        }

    fun moveToTrash(files: List<File>) = run(tr(R.string.op_trashing), changed = files) { progress ->
        trash.moveToTrash(files, progress)
        trPlural(R.plurals.result_trashed, files.size)
    }

    fun deletePermanently(files: List<File>) = run(tr(R.string.op_deleting, count(files)), changed = files) { progress ->
        FileOps.deletePermanently(files, progress)
        trPlural(R.plurals.result_deleted, files.size)
    }

    fun compress(files: List<File>, destination: File, zipName: String) =
        run(tr(R.string.op_compressing, count(files)), changed = listOf(destination)) { progress ->
            val zip = FileOps.zip(files, destination, zipName, progress)
            tr(R.string.result_zip_created, zip.name)
        }

    /**
     * [here] = into the archive's own folder, otherwise into a new folder named after it.
     *
     * Everything is extracted into a hidden folder first and then moved into place: a failure
     * leaves nothing behind, and existing files are never overwritten (they get a number).
     */
    fun extract(archive: File, here: Boolean, password: String? = null): Boolean {
        val parent = archive.parentFile ?: return false
        return run(
            title = tr(R.string.op_extracting, archive.name),
            changed = listOf(parent),
            onPassword = { wrong -> PasswordRequest(archive, here, wrong) },
        ) { progress ->
            val staging = FileOps.tempFile(parent)
            if (!staging.mkdirs()) throw FileOperationException(tr(R.string.err_create_destination))
            try {
                if (archive.extension.equals("zip", ignoreCase = true) && password == null) {
                    FileOps.unzip(archive, staging, progress)
                } else {
                    archiveExtractor(archive, staging, password, progress)
                }
                if (here) {
                    FileOps.transfer(staging.listFiles().orEmpty().toList(), parent, move = true, ConflictPolicy.KEEP_BOTH) {}
                    tr(R.string.result_extracted, parent.name)
                } else {
                    val target = FileOps.extractionFolderFor(archive)
                    // "Photos.zip" that only holds a "Photos" folder: don't nest it twice.
                    val only = staging.listFiles()?.singleOrNull()?.takeIf { it.isDirectory && it.name == target.name }
                    if (!(only ?: staging).renameTo(target)) {
                        throw FileOperationException(tr(R.string.err_create_named, target.name))
                    }
                    tr(R.string.result_extracted, target.name)
                }
            } finally {
                FileOps.deleteRecursively(staging)
            }
        }
    }

    fun restore(items: List<TrashItem>) = run(
        tr(R.string.op_restoring, count(items.size)),
        changed = items.map { File(it.originalPath) },
    ) { progress ->
        trash.restore(items, progress)
        trPlural(R.plurals.result_restored, items.size)
    }

    fun deleteFromTrash(items: List<TrashItem>) = run(tr(R.string.op_deleting_forever), changed = emptyList()) { progress ->
        trash.delete(items, progress)
        trPlural(R.plurals.result_deleted_forever, items.size)
    }

    fun emptyTrash() = run(tr(R.string.op_emptying_trash), changed = emptyList()) { progress ->
        trash.empty(progress)
        tr(R.string.result_trash_emptied)
    }

    /** Runs at app start. */
    fun purgeOldTrash() {
        scope.launch { runCatching { trash.purgeOlderThan(Trash.RETENTION_DAYS) } }
    }

    private fun run(
        title: String,
        changed: List<File>,
        onPassword: ((wrong: Boolean) -> PasswordRequest)? = null,
        block: suspend (ProgressListener) -> String,
    ): Boolean {
        if (isBusy) {
            _results.tryEmit(OperationResult(tr(R.string.op_busy), false, emptyList()))
            return false
        }
        _state.value = OperationState(title, null)
        job = scope.launch {
            val result = try {
                val message = block { p -> _state.value = OperationState(title, p) }
                OperationResult(message, true, changed)
            } catch (e: CancellationException) {
                OperationResult(tr(R.string.op_cancelled), false, changed)
            } catch (e: PasswordRequiredException) {
                OperationResult(e.message.orEmpty(), false, emptyList(), onPassword?.invoke(e.wrong))
            } catch (e: FileOperationException) {
                OperationResult(e.message ?: tr(R.string.op_failed), false, changed)
            } catch (e: Exception) {
                OperationResult(tr(R.string.op_error, e.localizedMessage ?: e.javaClass.simpleName), false, changed)
            }
            _state.value = null
            runCatching { onFilesChanged(changed) }
            // tryEmit: after cancellation emit() can't suspend anymore and the result would be
            // lost.
            _results.tryEmit(result)
        }
        return true
    }

    companion object {
        fun count(files: List<File>) = count(files.size)
        fun count(n: Int) = trPlural(R.plurals.items, n)
    }
}
