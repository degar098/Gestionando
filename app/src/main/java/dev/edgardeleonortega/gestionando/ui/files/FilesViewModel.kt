package dev.edgardeleonortega.gestionando.ui.files

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.edgardeleonortega.gestionando.GestionandoApp
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.data.files.FileItem
import dev.edgardeleonortega.gestionando.data.files.FileOps
import dev.edgardeleonortega.gestionando.data.files.SortOrder
import dev.edgardeleonortega.gestionando.data.files.StorageAccess
import dev.edgardeleonortega.gestionando.data.files.StorageVolumeInfo
import dev.edgardeleonortega.gestionando.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class FilesUiState(
    /** null = home (volumes, categories, favorites). */
    val currentDir: File? = null,
    val items: List<FileItem> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val shortcuts: List<Pair<String, File>> = emptyList(),
    val selection: Set<String> = emptySet(),
    val sort: SortOrder = SortOrder(),
    val showHidden: Boolean = false,
) {
    val selecting: Boolean get() = selection.isNotEmpty()
    val selectedItems: List<FileItem> get() = items.filter { it.path in selection }

    val currentVolume: StorageVolumeInfo?
        get() = currentDir?.let { dir ->
            volumes.filter { dir.absolutePath == it.root.absolutePath || dir.absolutePath.startsWith(it.root.absolutePath + "/") }
                .maxByOrNull { it.root.absolutePath.length }
        }
}

class FilesViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as GestionandoApp).container
    private val settings = container.settings

    private val _state = MutableStateFlow(
        FilesUiState(sort = settings.fileSort.value, showHidden = settings.showHidden.value),
    )
    val state: StateFlow<FilesUiState> = _state.asStateFlow()

    /** Where each folder was scrolled to (first item, offset), to come back to the same spot. */
    val scrollPositions = HashMap<String, Pair<Int, Int>>()

    private var loadJob: Job? = null

    init {
        refresh()
        viewModelScope.launch {
            container.changes.collectLatest {
                delay(CHANGES_SETTLE_MS) // they come in bursts
                reload()
            }
        }
        viewModelScope.launch {
            settings.showHidden.collect { show ->
                if (show != _state.value.showHidden) {
                    _state.update { it.copy(showHidden = show) }
                    reload()
                }
            }
        }
        // Another screen (storage analysis, search...) asks to open a folder.
        viewModelScope.launch {
            container.fileBrowserRequests.collect { folder ->
                if (folder != null) {
                    container.fileBrowserRequests.value = null
                    open(folder)
                }
            }
        }
    }

    /** Called on resume: an SD card may have come or gone, or another app changed something. */
    fun refresh() {
        val context = getApplication<Application>()
        _state.update { it.copy(volumes = StorageAccess.volumes(context), shortcuts = StorageAccess.shortcuts()) }
        reload()
    }

    fun open(dir: File) {
        _state.update { it.copy(currentDir = dir, selection = emptySet(), items = emptyList(), loading = true, error = null) }
        reload()
    }

    fun goHome() {
        loadJob?.cancel()
        _state.update { it.copy(currentDir = null, items = emptyList(), selection = emptySet(), loading = false, error = null) }
    }

    /** Goes up one folder, or home from a volume root. */
    fun goUp() {
        val s = _state.value
        val dir = s.currentDir ?: return
        // Going up starts the folder left behind from the top next time.
        scrollPositions.remove(dir.absolutePath)
        val parent = dir.parentFile
        if (parent == null || dir.absolutePath == s.currentVolume?.root?.absolutePath || s.currentVolume == null) goHome() else open(parent)
    }

    fun reload() {
        val dir = _state.value.currentDir ?: run {
            // Home only needs the free space refreshed.
            val context = getApplication<Application>()
            _state.update { it.copy(volumes = StorageAccess.volumes(context)) }
            return
        }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val s = _state.value
            val result = withContext(Dispatchers.IO) {
                runCatching { FileOps.list(dir, s.showHidden, s.sort, exclude = container.fileOperations.trash.trashDirs()) }
            }
            _state.update { current ->
                if (current.currentDir != dir) return@update current
                result.fold(
                    onSuccess = { items ->
                        val paths = items.mapTo(HashSet()) { it.path }
                        current.copy(
                            items = items,
                            loading = false,
                            error = null,
                            // Drop selected items that no longer exist.
                            selection = current.selection.filterTo(HashSet()) { it in paths },
                        )
                    },
                    onFailure = { e -> current.copy(items = emptyList(), loading = false, error = e.message ?: tr(R.string.err_read_folder)) },
                )
            }
        }
    }

    fun setSort(sort: SortOrder) {
        settings.setFileSort(sort)
        _state.update { it.copy(sort = sort) }
        reload()
    }

    fun toggleSelection(item: FileItem) = _state.update {
        it.copy(selection = if (item.path in it.selection) it.selection - item.path else it.selection + item.path)
    }

    fun selectAll() = _state.update { it.copy(selection = it.items.map { item -> item.path }.toSet()) }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    companion object {
        private const val CHANGES_SETTLE_MS = 100L

        val Factory = viewModelFactory { initializer { FilesViewModel(this[APPLICATION_KEY] as Application) } }
    }
}
