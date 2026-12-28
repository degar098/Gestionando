package dev.edgardeleonortega.gestionando.ui.cleanup

import android.app.Application
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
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
import dev.edgardeleonortega.gestionando.data.files.DuplicateFinder
import dev.edgardeleonortega.gestionando.data.files.DuplicateGroup
import dev.edgardeleonortega.gestionando.data.files.DuplicateProgress
import dev.edgardeleonortega.gestionando.data.files.FileItem
import dev.edgardeleonortega.gestionando.data.files.StorageAccess
import dev.edgardeleonortega.gestionando.data.files.Trash
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.ui.common.CenteredText
import dev.edgardeleonortega.gestionando.ui.common.SectionTitle
import dev.edgardeleonortega.gestionando.ui.common.countLabel
import dev.edgardeleonortega.gestionando.ui.common.formatDate
import dev.edgardeleonortega.gestionando.ui.files.ConfirmDialog
import dev.edgardeleonortega.gestionando.ui.files.FileThumbnail
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon

data class DuplicatesState(
    val scanning: Boolean = true,
    val progress: DuplicateProgress = DuplicateProgress(0, 0),
    val groups: List<DuplicateGroup> = emptyList(),
    val selection: Set<String> = emptySet(),
) {
    val selectedItems: List<FileItem> get() = groups.flatMap { it.files }.filter { it.path in selection }
}

class DuplicatesViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as GestionandoApp).container

    private val _state = MutableStateFlow(DuplicatesState())
    val state: StateFlow<DuplicatesState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        scan()
        // Files trashed from here (or elsewhere) leave the list without reading everything again.
        viewModelScope.launch { container.changes.collectLatest { dropMissing() } }
    }

    fun scan() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = DuplicatesState()
            val groups = withContext(Dispatchers.IO) {
                DuplicateFinder.find(StorageAccess.volumeRoots(getApplication())) { p -> _state.update { it.copy(progress = p) } }
            }
            _state.update { it.copy(scanning = false, groups = groups) }
        }
    }

    private suspend fun dropMissing() {
        val before = _state.value.groups
        val groups = withContext(Dispatchers.IO) {
            before.map { group -> group.copy(files = group.files.filter { it.file.exists() }) }.filter { it.files.size > 1 }
        }
        val paths = groups.flatMapTo(HashSet()) { group -> group.files.map { it.path } }
        _state.update { now ->
            // A new scan may have replaced the list meanwhile.
            if (now.groups !== before) now else now.copy(groups = groups, selection = now.selection.filterTo(HashSet()) { it in paths })
        }
    }

    /** One copy of each file always stays: the last one can't be selected. */
    fun toggle(group: DuplicateGroup, item: FileItem) {
        val selection = _state.value.selection
        if (item.path !in selection && group.files.count { it.path !in selection } == 1) {
            container.message(tr(R.string.duplicates_keep_one))
            return
        }
        _state.update { it.copy(selection = if (item.path in selection) selection - item.path else selection + item.path) }
    }

    /** All but the first of each group: WhatsApp's copies before the user's own files, and newer before older. */
    fun selectCopies() = _state.update { s ->
        s.copy(selection = s.groups.flatMapTo(HashSet()) { group -> group.files.drop(1).map { it.path } })
    }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    fun trashSelected() {
        val files = _state.value.selectedItems.map { it.file }
        if (files.isNotEmpty()) container.fileOperations.moveToTrash(files)
    }

    companion object {
        val Factory = viewModelFactory { initializer { DuplicatesViewModel(this[APPLICATION_KEY] as Application) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesScreen(onBack: () -> Unit, viewModel: DuplicatesViewModel = viewModel(factory = DuplicatesViewModel.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    val selected = remember(state.groups, state.selection) { state.selectedItems }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr(R.string.duplicates)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(PixelIcons.Back, contentDescription = tr(R.string.back)) } },
                actions = {
                    IconButton(onClick = viewModel::scan, enabled = !state.scanning) {
                        Icon(PixelIcons.Refresh, contentDescription = tr(R.string.reanalyze))
                    }
                },
            )
        },
        bottomBar = {
            if (state.groups.isNotEmpty()) {
                BottomAppBar {
                    if (selected.isEmpty()) {
                        Spacer(Modifier.weight(1f))
                        Button(onClick = viewModel::selectCopies, modifier = Modifier.padding(end = 8.dp)) {
                            Text(tr(R.string.duplicates_select_copies))
                        }
                    } else {
                        Text(
                            "${countLabel(selected.size)} · ${Formatter.formatShortFileSize(context, selected.sumOf { it.size })}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        )
                        TextButton(onClick = viewModel::clearSelection) { Text(tr(R.string.cancel)) }
                        Button(onClick = { confirm = true }, modifier = Modifier.padding(end = 8.dp)) { Text(tr(R.string.delete)) }
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            when {
                state.scanning -> Scanning(state.progress)
                state.groups.isEmpty() -> CenteredText(tr(R.string.duplicates_none))
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    item(key = "summary") {
                        Text(
                            tr(R.string.duplicates_summary, Formatter.formatShortFileSize(context, state.groups.sumOf { it.wasted })),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                    state.groups.forEach { group ->
                        item(key = "group:" + group.files.first().path) {
                            SectionTitle("${group.files.size} × ${Formatter.formatShortFileSize(context, group.size)}")
                        }
                        group.files.forEach { item ->
                            item(key = item.path) {
                                ListItem(
                                    modifier = Modifier.clickable { viewModel.toggle(group, item) },
                                    leadingContent = { FileThumbnail(item) },
                                    headlineContent = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = {
                                        Text("${item.file.parent.orEmpty()}\n${formatDate(item.lastModified)}", maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    },
                                    trailingContent = { Checkbox(checked = item.path in state.selection, onCheckedChange = null) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirm) {
        ConfirmDialog(
            title = tr(R.string.trash_confirm_title),
            body = tr(R.string.trash_confirm_body, countLabel(selected.size), Trash.RETENTION_DAYS),
            confirm = tr(R.string.send),
            onDismiss = { confirm = false },
            onConfirm = {
                confirm = false
                viewModel.trashSelected()
            },
        )
    }
}

@Composable
private fun Scanning(progress: DuplicateProgress) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (progress.total == 0) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(tr(R.string.scanning_files, progress.done))
        } else {
            LinearProgressIndicator(progress = { progress.done.toFloat() / progress.total }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            Text(tr(R.string.duplicates_comparing, progress.done, progress.total))
        }
    }
}
