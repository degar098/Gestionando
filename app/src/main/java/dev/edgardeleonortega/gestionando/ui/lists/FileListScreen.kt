package dev.edgardeleonortega.gestionando.ui.lists

import android.app.Application
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.edgardeleonortega.gestionando.GestionandoApp
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.data.files.FileCategory
import dev.edgardeleonortega.gestionando.data.files.FileItem
import dev.edgardeleonortega.gestionando.data.files.SortField
import dev.edgardeleonortega.gestionando.data.files.SortOrder
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.ui.common.CenteredText
import dev.edgardeleonortega.gestionando.ui.files.FileActionDialogs
import dev.edgardeleonortega.gestionando.ui.files.FileCollection
import dev.edgardeleonortega.gestionando.ui.files.SelectionTopBar
import dev.edgardeleonortega.gestionando.ui.files.SortButton
import dev.edgardeleonortega.gestionando.ui.files.rememberFileActions
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
import kotlinx.coroutines.CancellationException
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
import java.text.DateFormat
import java.util.Date
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon

data class FileListState(
    val loading: Boolean = true,
    val items: List<FileItem> = emptyList(),
    val selection: Set<String> = emptySet(),
    /** Newest first, the usual thing to look for in a category. */
    val sort: SortOrder = SortOrder(SortField.DATE, ascending = false),
) {
    val selectedItems: List<FileItem> get() = items.filter { it.path in selection }
}

/** [category] null = recent files. */
class FileListViewModel(application: Application, private val category: FileCategory?) : AndroidViewModel(application) {
    private val container = (application as GestionandoApp).container

    private val _state = MutableStateFlow(FileListState())
    val state: StateFlow<FileListState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        viewModelScope.launch {
            container.changes.collectLatest {
                delay(CHANGES_SETTLE_MS)
                load()
            }
        }
    }

    /** Called on resume too: other apps add files all the time. */
    fun load() {
        job?.cancel()
        job = viewModelScope.launch {
            val found = try {
                if (category == null) container.catalog.recent() else container.catalog.byCategory(category)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            val sort = _state.value.sort
            val items = if (category == null) found else withContext(Dispatchers.Default) { found.sortedWith(sort.comparator()) }
            val paths = items.mapTo(HashSet()) { it.path }
            _state.update { s -> s.copy(loading = false, items = items, selection = s.selection.filterTo(HashSet()) { it in paths }) }
        }
    }

    fun setSort(sort: SortOrder) {
        _state.update { it.copy(sort = sort) }
        load()
    }

    fun toggle(item: FileItem) = _state.update {
        it.copy(selection = if (item.path in it.selection) it.selection - item.path else it.selection + item.path)
    }

    fun selectAll() = _state.update { it.copy(selection = it.items.map { item -> item.path }.toSet()) }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    companion object {
        private const val CHANGES_SETTLE_MS = 300L

        fun factory(category: FileCategory?) = viewModelFactory {
            initializer { FileListViewModel(this[APPLICATION_KEY] as Application, category) }
        }
    }
}

/** All files of a [category], or the recent ones (null). [onBack] null = it's a tab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileListScreen(
    category: FileCategory?,
    onBack: (() -> Unit)?,
    onShowInFolder: (FileItem) -> Unit,
    viewModel: FileListViewModel = viewModel(key = "list:${category?.name}", factory = FileListViewModel.factory(category)),
) {
    val actions = rememberFileActions()
    val settings = actions.container.settings
    val state by viewModel.state.collectAsStateWithLifecycle()
    val grid by settings.gridView.collectAsStateWithLifecycle()
    val selecting = state.selection.isNotEmpty()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.load() }
    BackHandler(enabled = selecting) { viewModel.clearSelection() }

    Scaffold(
        topBar = {
            if (selecting) {
                SelectionTopBar(state.selectedItems, actions, viewModel::clearSelection, viewModel::selectAll, onShowInFolder)
            } else {
                TopAppBar(
                    title = { Text(category?.label ?: tr(R.string.tab_recent)) },
                    navigationIcon = {
                        if (onBack != null) IconButton(onClick = onBack) { Icon(PixelIcons.Back, contentDescription = tr(R.string.back)) }
                    },
                    actions = {
                        IconButton(onClick = { settings.setGridView(!grid) }) {
                            Icon(
                                if (grid) PixelIcons.ListView else PixelIcons.GridView,
                                contentDescription = tr(if (grid) R.string.view_list else R.string.view_grid),
                            )
                        }
                        if (category != null) SortButton(state.sort, viewModel::setSort)
                    },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                state.items.isNotEmpty() -> FileCollection(
                    items = state.items,
                    selection = state.selection,
                    grid = grid,
                    onClick = { item -> if (selecting) viewModel.toggle(item) else actions.open(item) },
                    onLongClick = { viewModel.toggle(it) },
                    showLocation = true,
                    section = if (category == null) ::dayOf else null,
                )
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                else -> CenteredText(tr(R.string.no_files))
            }
        }
    }

    FileActionDialogs(actions, onDone = { viewModel.clearSelection() })
}

private fun dayOf(item: FileItem): String = when {
    DateUtils.isToday(item.lastModified) -> tr(R.string.today)
    DateUtils.isToday(item.lastModified + DateUtils.DAY_IN_MILLIS) -> tr(R.string.yesterday)
    else -> DateFormat.getDateInstance(DateFormat.LONG).format(Date(item.lastModified))
}
