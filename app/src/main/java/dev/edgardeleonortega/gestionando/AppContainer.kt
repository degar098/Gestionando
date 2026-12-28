package dev.edgardeleonortega.gestionando

import android.content.Context
import android.media.MediaScannerConnection
import dev.edgardeleonortega.gestionando.data.files.ArchiveExtractor
import dev.edgardeleonortega.gestionando.data.files.FileCatalog
import dev.edgardeleonortega.gestionando.data.files.FileOperationsManager
import dev.edgardeleonortega.gestionando.data.files.StorageAccess
import dev.edgardeleonortega.gestionando.data.files.Trash
import dev.edgardeleonortega.gestionando.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.File

/** Copied or cut files waiting for "Paste here". */
data class FileClipboard(val files: List<File>, val cut: Boolean)

/** Manual DI: the shared objects are created here. */
class AppContainer(private val context: Context) {
    /** Outlives screens, so operations keep going when they close. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settings = SettingsStore(context)
    val catalog = FileCatalog(context)

    /** Shared, so files copied from a category or a search can be pasted in any folder. */
    val clipboard = MutableStateFlow<FileClipboard?>(null)

    /** Asks the Files tab to open a folder (from storage analysis, search, "Show in folder"...). */
    val fileBrowserRequests = MutableStateFlow<File?>(null)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Short notices, shown at the bottom of whichever screen is open. */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun message(text: String) {
        _messages.tryEmit(text)
    }

    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Something on disk changed: lists reload. */
    val changes: SharedFlow<Unit> = _changes.asSharedFlow()

    /** Also tells Android, so its file index and the gallery and music apps catch up. */
    fun notifyChanged(files: List<File>) {
        _changes.tryEmit(Unit)
        if (files.isEmpty()) return
        val paths = files.map { it.absolutePath }.toTypedArray()
        MediaScannerConnection.scanFile(context, paths, null) { _, _ -> _changes.tryEmit(Unit) }
    }

    val fileOperations = FileOperationsManager(
        scope = applicationScope,
        trash = Trash { StorageAccess.volumeRoots(context) },
        archiveExtractor = ArchiveExtractor::extract,
        onFilesChanged = ::notifyChanged,
    )
}
