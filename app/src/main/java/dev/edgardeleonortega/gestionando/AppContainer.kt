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

data class FileClipboard(val files: List<File>, val cut: Boolean)

/** Manual DI, no Hilt: everything shared lives here. */
class AppContainer(private val context: Context) {
    /** Not tied to any screen, so a copy keeps going if you leave. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settings = SettingsStore(context)
    val catalog = FileCatalog(context)

    val clipboard = MutableStateFlow<FileClipboard?>(null)

    /** Folder the Files tab should jump to (from search, storage analysis...). */
    val fileBrowserRequests = MutableStateFlow<File?>(null)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Snackbar texts, shown by AppRoot. */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun message(text: String) {
        _messages.tryEmit(text)
    }

    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Something changed on disk, lists should reload. */
    val changes: SharedFlow<Unit> = _changes.asSharedFlow()

    /** Also rescans the files so the gallery and MediaStore notice. */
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
