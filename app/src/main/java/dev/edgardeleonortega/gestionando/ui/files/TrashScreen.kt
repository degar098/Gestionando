package dev.edgardeleonortega.gestionando.ui.files

import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.i18n.trPlural
import dev.edgardeleonortega.gestionando.ui.common.countLabel
import dev.edgardeleonortega.gestionando.ui.common.formatDate
import android.app.Application
import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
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
import dev.edgardeleonortega.gestionando.data.files.FileItem
import dev.edgardeleonortega.gestionando.data.files.StorageAccess
import dev.edgardeleonortega.gestionando.data.files.TrashItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

data class TrashUiState(
    val loading: Boolean = true,
    val items: List<TrashItem> = emptyList(),
    val selection: Set<String> = emptySet(),
) {
    val selected: List<TrashItem> get() = items.filter { it.id in selection }
}

class TrashViewModel(application: Application) : AndroidViewModel(application) {
    private val operations = (application as GestionandoApp).container.fileOperations

    private val _state = MutableStateFlow(TrashUiState())
    val state: StateFlow<TrashUiState> = _state.asStateFlow()

    init {
        load()
        viewModelScope.launch { operations.results.collect { load() } }
    }

    fun load() = viewModelScope.launch {
        val items = withContext(Dispatchers.IO) { runCatching { operations.trash.list() }.getOrDefault(emptyList()) }
        _state.update { s -> s.copy(loading = false, items = items, selection = s.selection.filter { id -> items.any { it.id == id } }.toSet()) }
    }

    fun toggle(item: TrashItem) = _state.update {
        it.copy(selection = if (item.id in it.selection) it.selection - item.id else it.selection + item.id)
    }

    fun selectAll() = _state.update { it.copy(selection = it.items.map { item -> item.id }.toSet()) }
    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    fun restore(items: List<TrashItem>) {
        if (operations.restore(items)) clearSelection()
    }

    fun deleteForever(items: List<TrashItem>) {
        if (operations.deleteFromTrash(items)) clearSelection()
    }

    fun empty() {
        operations.emptyTrash()
    }

    companion object {
        val Factory = viewModelFactory { initializer { TrashViewModel(this[APPLICATION_KEY] as Application) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TrashScreen(onBack: () -> Unit, viewModel: TrashViewModel = viewModel(factory = TrashViewModel.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf<List<TrashItem>?>(null) }
    var confirmRestore by remember { mutableStateOf<List<TrashItem>?>(null) }
    var confirmEmpty by remember { mutableStateOf(false) }
    val selecting = state.selection.isNotEmpty()

    androidx.activity.compose.BackHandler(enabled = selecting) { viewModel.clearSelection() }

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    navigationIcon = { IconButton(onClick = viewModel::clearSelection) { Icon(PixelIcons.Close, tr(R.string.cancel_selection)) } },
                    title = { Text("${state.selection.size}") },
                    actions = {
                        IconButton(onClick = viewModel::selectAll) { Icon(PixelIcons.SelectAll, tr(R.string.select_all)) }
                        IconButton(onClick = { confirmRestore = state.selected }) { Icon(PixelIcons.Restore, tr(R.string.restore)) }
                        IconButton(onClick = { confirmDelete = state.selected }) { Icon(PixelIcons.DeleteForever, tr(R.string.delete_forever)) }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text(tr(R.string.trash)) },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(PixelIcons.Back, tr(R.string.back)) } },
                    actions = {
                        if (state.items.isNotEmpty()) {
                            IconButton(onClick = { confirmEmpty = true }) { Icon(PixelIcons.DeleteForever, tr(R.string.empty_trash)) }
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Text(
                    trPlural(R.plurals.trash_note, dev.edgardeleonortega.gestionando.data.files.Trash.RETENTION_DAYS),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.items.isEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(tr(R.string.trash_is_empty), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(state.items, key = { it.volumeRoot.absolutePath + it.id }) { item ->
                        val selected = item.id in state.selection
                        val daysLeft = (dev.edgardeleonortega.gestionando.data.files.Trash.RETENTION_DAYS -
                            TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - item.deletedAt)).coerceAtLeast(0)
                        ListItem(
                            modifier = Modifier
                                .combinedClickable(
                                    onClick = { viewModel.toggle(item) },
                                    onLongClick = { viewModel.toggle(item) },
                                ),
                            colors = ListItemDefaults.colors(
                                containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                            ),
                            leadingContent = { FileThumbnail(FileItem.of(item.stored).copy(name = item.name)) },
                            headlineContent = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                Text(
                                    "${File(item.originalPath).parent.orEmpty()}\n" +
                                        "${Formatter.formatShortFileSize(context, item.size)} · ${tr(R.string.trash_deleted_on, formatDate(item.deletedAt))} · " +
                                        trPlural(R.plurals.trash_days_left, daysLeft.toInt()),
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingContent = if (!selecting) {
                                { IconButton(onClick = { confirmRestore = listOf(item) }) { Icon(PixelIcons.Restore, tr(R.string.restore)) } }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }

    confirmRestore?.let { items ->
        val body = remember(items) {
            if (items.size == 1) {
                tr(R.string.restore_body_one, items[0].name, restoreLocation(context, items[0]))
            } else {
                tr(R.string.restore_body_many, countLabel(items.size))
            }
        }
        AlertDialog(
            onDismissRequest = { confirmRestore = null },
            title = { Text(tr(R.string.restore_title)) },
            text = { Text(body) },
            confirmButton = { TextButton(onClick = { viewModel.restore(items); confirmRestore = null }) { Text(tr(R.string.restore)) } },
            dismissButton = { TextButton(onClick = { confirmRestore = null }) { Text(tr(R.string.cancel)) } },
        )
    }
    confirmDelete?.let { items ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(tr(R.string.delete_forever_title)) },
            text = { Text(tr(R.string.delete_definitive_body, countLabel(items.size))) },
            confirmButton = { TextButton(onClick = { viewModel.deleteForever(items); confirmDelete = null }) { Text(tr(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(tr(R.string.cancel)) } },
        )
    }
    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text(tr(R.string.empty_trash_title)) },
            text = { Text(tr(R.string.empty_trash_body)) },
            confirmButton = { TextButton(onClick = { viewModel.empty(); confirmEmpty = false }) { Text(tr(R.string.empty)) } },
            dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text(tr(R.string.cancel)) } },
        )
    }
}

/** Where a trashed item goes back to, e.g. "Internal storage › Manga › Berserk". */
private fun restoreLocation(context: Context, item: TrashItem): String {
    val volume = StorageAccess.volumes(context).firstOrNull { it.root == item.volumeRoot }?.name ?: item.volumeRoot.name
    val folders = File(item.originalPath).parentFile?.relativeToOrNull(item.volumeRoot)?.invariantSeparatorsPath.orEmpty()
    return (listOf(volume) + folders.split('/').filter { it.isNotEmpty() }).joinToString(" › ")
}
