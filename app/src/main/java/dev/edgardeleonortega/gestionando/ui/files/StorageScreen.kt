package dev.edgardeleonortega.gestionando.ui.files

import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.i18n.trPlural
import android.app.Application
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import dev.edgardeleonortega.gestionando.data.files.FileCategory
import dev.edgardeleonortega.gestionando.data.files.FileItem
import dev.edgardeleonortega.gestionando.data.files.StorageAccess
import dev.edgardeleonortega.gestionando.data.files.StorageAnalyzer
import dev.edgardeleonortega.gestionando.data.files.StorageReport
import dev.edgardeleonortega.gestionando.data.files.StorageVolumeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class StorageUiState(
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val selected: Int = 0,
    val scanning: Boolean = false,
    val scannedFiles: Int = 0,
    val scanningFolder: String = "",
    val report: StorageReport? = null,
    /** Trashed from this screen, hidden from the list. */
    val removed: Set<String> = emptySet(),
)

class StorageViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as GestionandoApp).container

    private val _state = MutableStateFlow(StorageUiState(volumes = StorageAccess.volumes(application)))
    val state: StateFlow<StorageUiState> = _state.asStateFlow()

    private val reports = HashMap<String, StorageReport>()
    private var job: Job? = null

    init {
        select(0)
    }

    fun select(index: Int, force: Boolean = false) {
        val volume = _state.value.volumes.getOrNull(index) ?: return
        _state.update { it.copy(selected = index, report = if (force) null else reports[volume.root.absolutePath]) }
        if (!force && reports.containsKey(volume.root.absolutePath)) return
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(scanning = true, scannedFiles = 0, report = null) }
            val report = withContext(Dispatchers.IO) {
                StorageAnalyzer.analyze(volume.root, volume.totalBytes, volume.freeBytes) { count, folder ->
                    _state.update { it.copy(scannedFiles = count, scanningFolder = folder) }
                }
            }
            reports[volume.root.absolutePath] = report
            _state.update { it.copy(scanning = false, report = report) }
        }
    }

    fun refresh() {
        val fresh = StorageAccess.volumes(getApplication())
        _state.update { it.copy(volumes = fresh, removed = emptySet()) }
        reports.clear()
        select(_state.value.selected.coerceIn(0, (fresh.size - 1).coerceAtLeast(0)), force = true)
    }

    fun trash(item: FileItem) {
        if (container.fileOperations.moveToTrash(listOf(item.file))) {
            _state.update { it.copy(removed = it.removed + item.path) }
        }
    }

    /** The Files tab picks the request up when it comes back. */
    fun openInFiles(folder: File) {
        container.fileBrowserRequests.value = folder
    }

    companion object {
        val Factory = viewModelFactory { initializer { StorageViewModel(this[APPLICATION_KEY] as Application) } }
    }
}

private val CATEGORY_COLORS = mapOf(
    // Same colors as the pixel icons.
    FileCategory.IMAGE to Color(0xFF3DB05C),
    FileCategory.VIDEO to Color(0xFFE5484D),
    FileCategory.AUDIO to Color(0xFFB077F2),
    FileCategory.DOCUMENT to Color(0xFF2FA4D6),
    FileCategory.APK to Color(0xFFEA8C2E),
    FileCategory.ARCHIVE to Color(0xFF8B5A2B),
    FileCategory.OTHER to Color(0xFF8ADAF2),
)
private val SYSTEM_COLOR = Color(0xFF62626B)
private val TRASH_COLOR = Color(0xFFA1A1AA)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageScreen(
    onBack: () -> Unit,
    onOpenFolder: () -> Unit,
    viewModel: StorageViewModel = viewModel(factory = StorageViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmTrash by remember { mutableStateOf<FileItem?>(null) }

    fun openFolder(folder: File) {
        viewModel.openInFiles(folder)
        onOpenFolder()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr(R.string.storage_analysis)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(PixelIcons.Back, tr(R.string.back)) } },
                actions = { IconButton(onClick = viewModel::refresh, enabled = !state.scanning) { Icon(PixelIcons.Refresh, tr(R.string.reanalyze)) } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.volumes.size > 1) {
                PrimaryTabRow(selectedTabIndex = state.selected) {
                    state.volumes.forEachIndexed { i, v ->
                        Tab(selected = i == state.selected, onClick = { viewModel.select(i) }, text = { Text(v.name, maxLines = 1) })
                    }
                }
            }
            val report = state.report
            if (state.scanning || report == null) {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text(tr(R.string.scanning_files, state.scannedFiles), style = MaterialTheme.typography.bodyLarge)
                    if (state.scanningFolder.isNotEmpty()) {
                        Text(state.scanningFolder, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                return@Column
            }

            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                item { UsageSummary(report) }
                item { Header(tr(R.string.largest_folders)) }
                items(report.largestFolders.take(10), key = { "d" + it.first.absolutePath }) { (folder, bytes) ->
                    ListItem(
                        modifier = Modifier.clickable { openFolder(folder) },
                        leadingContent = { Icon(PixelIcons.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingContent = { Text(Formatter.formatShortFileSize(context, bytes)) },
                    )
                }
                item { Header(tr(R.string.largest_files)) }
                items(report.largestFiles.filter { it.path !in state.removed }.take(30), key = { "f" + it.path }) { item ->
                    ListItem(
                        modifier = Modifier.clickable { item.file.parentFile?.let(::openFolder) },
                        leadingContent = { FileThumbnail(item) },
                        headlineContent = { Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Text(
                                "${Formatter.formatShortFileSize(context, item.size)} · ${item.file.parent.orEmpty().removePrefix(report.root.absolutePath)}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            IconButton(onClick = { confirmTrash = item }) { Icon(PixelIcons.Delete, tr(R.string.send_to_trash)) }
                        },
                    )
                }
            }
        }
    }

    confirmTrash?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmTrash = null },
            title = { Text(tr(R.string.trash_confirm_title)) },
            text = { Text(tr(R.string.trash_one_body, item.name, Formatter.formatShortFileSize(context, item.size))) },
            confirmButton = { TextButton(onClick = { viewModel.trash(item); confirmTrash = null }) { Text(tr(R.string.send)) } },
            dismissButton = { TextButton(onClick = { confirmTrash = null }) { Text(tr(R.string.cancel)) } },
        )
    }
}

@Composable
private fun UsageSummary(report: StorageReport) {
    val context = LocalContext.current
    val segments = buildList {
        FileCategory.entries.filter { it != FileCategory.FOLDER }.forEach { c ->
            val bytes = report.byCategory[c] ?: 0L
            if (bytes > 0) add(Triple(c.label, bytes, CATEGORY_COLORS[c] ?: SYSTEM_COLOR) to (report.countByCategory[c] ?: 0))
        }
        if (report.trashBytes > 0) add(Triple(tr(R.string.trash), report.trashBytes, TRASH_COLOR) to -1)
        if (report.systemBytes > 0) add(Triple(tr(R.string.system_and_apps), report.systemBytes, SYSTEM_COLOR) to -1)
    }.sortedByDescending { it.first.second }

    Column(Modifier.padding(16.dp)) {
        Text(
            tr(R.string.storage_used_of, Formatter.formatShortFileSize(context, report.usedBytes), Formatter.formatShortFileSize(context, report.totalBytes)),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            trPlural(R.plurals.storage_free_scanned, report.scannedFiles, report.scannedFiles, Formatter.formatShortFileSize(context, report.freeBytes)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        // Each category proportional to its size, free space at the end.
        Row(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(9.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            val total = report.totalBytes.coerceAtLeast(1)
            segments.forEach { (seg, _) ->
                val weight = seg.second.toFloat() / total
                if (weight > 0.002f) Box(Modifier.weight(weight).fillMaxSize().background(seg.third))
            }
            val freeWeight = report.freeBytes.toFloat() / total
            if (freeWeight > 0.002f) Spacer(Modifier.weight(freeWeight))
        }
        Spacer(Modifier.height(12.dp))
        segments.forEach { (seg, count) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(seg.third))
                Spacer(Modifier.width(12.dp))
                Text(seg.first, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (count >= 0) {
                    Text("$count  ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(Formatter.formatShortFileSize(context, seg.second), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (report.systemBytes > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                tr(R.string.system_and_apps_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}
