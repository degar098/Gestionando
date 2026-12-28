package dev.edgardeleonortega.gestionando.ui.lists

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.edgardeleonortega.gestionando.GestionandoApp
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.data.files.FileCategory
import dev.edgardeleonortega.gestionando.data.files.FileItem
import dev.edgardeleonortega.gestionando.data.files.FileSearch
import dev.edgardeleonortega.gestionando.data.files.StorageAccess
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.ui.common.CenteredText
import dev.edgardeleonortega.gestionando.ui.files.FileActionDialogs
import dev.edgardeleonortega.gestionando.ui.files.FileCollection
import dev.edgardeleonortega.gestionando.ui.files.SelectionTopBar
import dev.edgardeleonortega.gestionando.ui.files.rememberFileActions
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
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
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon

data class SearchState(
    val query: String = "",
    val category: FileCategory? = null,
    /** Only inside the folder the search was opened from. */
    val onlyFolder: Boolean = false,
    val searching: Boolean = false,
    /** null = nothing searched yet. */
    val results: List<FileItem>? = null,
    val selection: Set<String> = emptySet(),
) {
    val selectedItems: List<FileItem> get() = results.orEmpty().filter { it.path in selection }
}

class SearchViewModel(application: Application, private val folder: File?) : AndroidViewModel(application) {
    private val container = (application as GestionandoApp).container

    private val _state = MutableStateFlow(SearchState(onlyFolder = folder != null))
    val state: StateFlow<SearchState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        viewModelScope.launch {
            container.changes.collectLatest {
                delay(TYPING_PAUSE_MS)
                search()
            }
        }
    }

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
        search()
    }

    fun setCategory(category: FileCategory?) {
        _state.update { it.copy(category = category) }
        search()
    }

    fun setOnlyFolder(only: Boolean) {
        _state.update { it.copy(onlyFolder = only) }
        search()
    }

    private fun search() {
        job?.cancel()
        val s = _state.value
        if (s.query.isBlank()) {
            _state.update { it.copy(searching = false, results = null, selection = emptySet()) }
            return
        }
        job = viewModelScope.launch {
            delay(TYPING_PAUSE_MS)
            _state.update { it.copy(searching = true) }
            val found = withContext(Dispatchers.IO) {
                FileSearch.search(
                    roots = if (s.onlyFolder && folder != null) listOf(folder) else StorageAccess.volumeRoots(getApplication()),
                    query = s.query,
                    category = s.category,
                    showHidden = container.settings.showHidden.value,
                    exclude = container.fileOperations.trash.trashDirs(),
                    onResults = { partial -> show(s, partial, searching = true) },
                )
            }
            show(s, found, searching = false)
        }
    }

    /** Ignored if the search changed meanwhile. */
    private fun show(asked: SearchState, results: List<FileItem>, searching: Boolean) = _state.update { now ->
        if (now.query != asked.query || now.category != asked.category || now.onlyFolder != asked.onlyFolder) return@update now
        val paths = results.mapTo(HashSet()) { it.path }
        // While results are still coming, a selected file may just not have been found again yet.
        val selection = if (searching) now.selection else now.selection.filterTo(HashSet()) { it in paths }
        now.copy(results = results, searching = searching, selection = selection)
    }

    fun toggle(item: FileItem) = _state.update {
        it.copy(selection = if (item.path in it.selection) it.selection - item.path else it.selection + item.path)
    }

    fun selectAll() = _state.update { it.copy(selection = it.results.orEmpty().map { item -> item.path }.toSet()) }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    companion object {
        private const val TYPING_PAUSE_MS = 300L

        fun factory(folder: File?) = viewModelFactory {
            initializer { SearchViewModel(this[APPLICATION_KEY] as Application, folder) }
        }
    }
}

/** [folder] null = the whole phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    folder: File?,
    onBack: () -> Unit,
    onOpenFolder: (File) -> Unit,
    onShowInFolder: (FileItem) -> Unit,
    viewModel: SearchViewModel = viewModel(factory = SearchViewModel.factory(folder)),
) {
    val actions = rememberFileActions()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    // Only when it opens; not again after coming back from a file.
    var focused by rememberSaveable { mutableStateOf(false) }
    val selecting = state.selection.isNotEmpty()

    LaunchedEffect(Unit) {
        if (!focused) {
            focused = true
            focus.requestFocus()
        }
    }
    BackHandler(enabled = selecting) { viewModel.clearSelection() }

    Scaffold(
        topBar = {
            if (selecting) {
                SelectionTopBar(state.selectedItems, actions, viewModel::clearSelection, viewModel::selectAll, onShowInFolder)
            } else {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = onBack) { Icon(PixelIcons.Back, contentDescription = tr(R.string.back)) } },
                    title = {
                        TextField(
                            value = state.query,
                            onValueChange = viewModel::setQuery,
                            placeholder = { Text(tr(R.string.search_files), maxLines = 1) },
                            singleLine = true,
                            trailingIcon = {
                                if (state.query.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.setQuery("") }) {
                                        Icon(PixelIcons.Close, contentDescription = tr(R.string.clear_search))
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (folder != null) {
                    FilterChip(
                        selected = state.onlyFolder,
                        onClick = { viewModel.setOnlyFolder(!state.onlyFolder) },
                        label = { Text(tr(R.string.search_only_in, folder.name)) },
                    )
                }
                FileCategory.entries.filter { it != FileCategory.OTHER }.forEach { category ->
                    FilterChip(
                        selected = state.category == category,
                        // Tapping the active one removes the filter.
                        onClick = { viewModel.setCategory(if (state.category == category) null else category) },
                        label = { Text(category.label) },
                    )
                }
            }
            if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp)) else HorizontalDivider(thickness = 2.dp)

            val results = state.results
            when {
                results == null && !state.searching -> CenteredText(tr(R.string.search_files_hint))
                !results.isNullOrEmpty() -> {
                    if (results.size >= FileSearch.MAX_RESULTS) {
                        Text(
                            tr(R.string.search_first_results, FileSearch.MAX_RESULTS),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    FileCollection(
                        items = results,
                        selection = state.selection,
                        grid = false,
                        onClick = { item ->
                            keyboard?.hide()
                            when {
                                selecting -> viewModel.toggle(item)
                                item.isDirectory -> onOpenFolder(item.file)
                                else -> actions.open(item)
                            }
                        },
                        onLongClick = {
                            keyboard?.hide()
                            viewModel.toggle(it)
                        },
                        showLocation = true,
                    )
                }
                !state.searching -> CenteredText(tr(R.string.search_no_results, state.query.trim()))
            }
        }
    }

    FileActionDialogs(actions, onDone = { viewModel.clearSelection() })
}
