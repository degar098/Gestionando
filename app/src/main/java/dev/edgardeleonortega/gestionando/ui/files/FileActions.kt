package dev.edgardeleonortega.gestionando.ui.files

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.edgardeleonortega.gestionando.AppContainer
import dev.edgardeleonortega.gestionando.FileClipboard
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.data.files.ArchiveExtractor
import dev.edgardeleonortega.gestionando.data.files.ArchiveListing
import dev.edgardeleonortega.gestionando.data.files.ConflictPolicy
import dev.edgardeleonortega.gestionando.data.files.FileCategory
import dev.edgardeleonortega.gestionando.data.files.FileItem
import dev.edgardeleonortega.gestionando.data.files.FileOperationException
import dev.edgardeleonortega.gestionando.data.files.FileOps
import dev.edgardeleonortega.gestionando.data.files.Trash
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.i18n.trPlural
import dev.edgardeleonortega.gestionando.ui.common.MenuEntry
import dev.edgardeleonortega.gestionando.ui.common.NameDialog
import dev.edgardeleonortega.gestionando.ui.common.OptionRow
import dev.edgardeleonortega.gestionando.ui.common.appContainer
import dev.edgardeleonortega.gestionando.ui.common.countLabel
import dev.edgardeleonortega.gestionando.ui.common.formatDate
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon

/** One at a time. */
sealed interface FileDialog {
    data class Rename(val item: FileItem) : FileDialog
    data class ConfirmTrash(val items: List<FileItem>) : FileDialog
    data class ConfirmDelete(val items: List<FileItem>) : FileDialog
    data class Compress(val items: List<FileItem>, val destination: File) : FileDialog
    data class ArchiveOptions(val item: FileItem) : FileDialog
    data class ArchiveContents(val item: FileItem) : FileDialog
    data class Details(val items: List<FileItem>) : FileDialog
    data class PickDestination(val files: List<File>, val cut: Boolean) : FileDialog
    data class Conflicts(val files: List<File>, val cut: Boolean, val destination: File, val count: Int) : FileDialog
}

/**
 * What can be done with files, the same in every list (folders, categories, recents, search).
 * Goes with [SelectionTopBar] and [FileActionDialogs].
 */
class FileActions(private val context: Context, val container: AppContainer) {
    var dialog by mutableStateOf<FileDialog?>(null)

    private val operations = container.fileOperations

    /** For files; each screen opens folders its own way. */
    fun open(item: FileItem) {
        if (item.category == FileCategory.ARCHIVE) dialog = FileDialog.ArchiveOptions(item) else openWith(item, choose = false)
    }

    fun openWith(item: FileItem, choose: Boolean = true) {
        if (!FileIntents.open(context, item.file, choose)) container.message(tr(R.string.no_app_to_open))
    }

    fun share(items: List<FileItem>) {
        if (!FileIntents.share(context, items.map { it.file })) container.message(tr(R.string.share_only_files))
    }

    fun toClipboard(items: List<FileItem>, cut: Boolean) {
        if (items.isEmpty()) return
        container.clipboard.value = FileClipboard(items.map { it.file }, cut)
        container.message(tr(R.string.paste_hint))
    }

    /** Asks first if something with the same name is already there. Returns true if it started. */
    fun transfer(files: List<File>, destination: File, cut: Boolean): Boolean {
        val conflicts = FileOps.conflicts(files, destination)
        if (conflicts.isEmpty()) return transfer(files, destination, cut, ConflictPolicy.KEEP_BOTH)
        dialog = FileDialog.Conflicts(files, cut, destination, conflicts.size)
        return false
    }

    fun transfer(files: List<File>, destination: File, cut: Boolean, policy: ConflictPolicy): Boolean {
        val started = if (cut) operations.move(files, destination, policy) else operations.copy(files, destination, policy)
        if (started && container.clipboard.value?.files == files) container.clipboard.value = null
        return started
    }

    fun trash(items: List<FileItem>) = operations.moveToTrash(items.map { it.file })

    fun delete(items: List<FileItem>) = operations.deletePermanently(items.map { it.file })

    fun compress(items: List<FileItem>, destination: File, name: String) =
        operations.compress(items.map { it.file }, destination, name)

    fun extract(item: FileItem, here: Boolean) = operations.extract(item.file, here)

    /** Returns the error, or null on success. */
    fun rename(item: FileItem, newName: String): String? = attempt {
        val renamed = FileOps.rename(item.file, newName)
        container.settings.onRenamed(item.file, renamed)
        container.notifyChanged(listOf(item.file, renamed))
    }

    /** Returns the error, or null on success. */
    fun createFolder(parent: File, name: String): String? = attempt {
        container.notifyChanged(listOf(FileOps.createFolder(parent, name)))
    }

    private inline fun attempt(block: () -> Unit): String? = try {
        block()
        null
    } catch (e: FileOperationException) {
        e.message
    } catch (e: Exception) {
        e.localizedMessage ?: tr(R.string.err_could_not_complete)
    }
}

@Composable
fun rememberFileActions(): FileActions {
    val context = LocalContext.current
    return remember(context) { FileActions(context, context.appContainer()) }
}

/** [onShowInFolder] only where the list isn't a folder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionTopBar(
    selected: List<FileItem>,
    actions: FileActions,
    onClear: () -> Unit,
    onSelectAll: () -> Unit,
    onShowInFolder: ((FileItem) -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    val single = selected.singleOrNull()
    fun choose(action: () -> Unit) {
        menu = false
        action()
    }
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        navigationIcon = { IconButton(onClick = onClear) { Icon(PixelIcons.Close, contentDescription = tr(R.string.cancel_selection)) } },
        title = { Text("${selected.size}") },
        actions = {
            IconButton(onClick = { actions.toClipboard(selected, cut = false); onClear() }) {
                Icon(PixelIcons.Copy, contentDescription = tr(R.string.copy))
            }
            IconButton(onClick = { actions.toClipboard(selected, cut = true); onClear() }) {
                Icon(PixelIcons.Cut, contentDescription = tr(R.string.move))
            }
            IconButton(onClick = { actions.dialog = FileDialog.ConfirmTrash(selected) }) {
                Icon(PixelIcons.Delete, contentDescription = tr(R.string.send_to_trash))
            }
            IconButton(onClick = { actions.share(selected) }) { Icon(PixelIcons.Share, contentDescription = tr(R.string.share)) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(PixelIcons.More, contentDescription = tr(R.string.more_actions)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    MenuEntry(PixelIcons.SelectAll, tr(R.string.select_all)) { choose(onSelectAll) }
                    if (single != null && onShowInFolder != null) {
                        MenuEntry(PixelIcons.FolderOpen, tr(R.string.show_in_folder)) { choose { onShowInFolder(single) } }
                    }
                    if (single != null && !single.isDirectory) {
                        MenuEntry(PixelIcons.OpenInNew, tr(R.string.open_with)) { choose { actions.openWith(single) } }
                    }
                    MenuEntry(PixelIcons.Move, tr(R.string.move_to)) {
                        choose { actions.dialog = FileDialog.PickDestination(selected.map { it.file }, cut = true) }
                    }
                    MenuEntry(PixelIcons.Copy, tr(R.string.copy_to)) {
                        choose { actions.dialog = FileDialog.PickDestination(selected.map { it.file }, cut = false) }
                    }
                    if (single != null) {
                        MenuEntry(PixelIcons.Rename, tr(R.string.rename)) { choose { actions.dialog = FileDialog.Rename(single) } }
                    }
                    if (single != null && single.isDirectory) {
                        val favorite = single.path in actions.container.settings.favorites.value
                        MenuEntry(PixelIcons.Star, tr(if (favorite) R.string.favorite_remove else R.string.favorite_add)) {
                            choose { actions.container.settings.setFavorite(single.file, !favorite); onClear() }
                        }
                    }
                    val folder = selected.firstOrNull()?.file?.parentFile
                    if (folder != null) {
                        MenuEntry(PixelIcons.Archive, tr(R.string.compress_zip)) {
                            choose { actions.dialog = FileDialog.Compress(selected, folder) }
                        }
                    }
                    if (single != null && single.category == FileCategory.ARCHIVE) {
                        MenuEntry(PixelIcons.Unarchive, tr(R.string.extract)) { choose { actions.dialog = FileDialog.ArchiveOptions(single) } }
                    }
                    MenuEntry(PixelIcons.Info, tr(R.string.details)) { choose { actions.dialog = FileDialog.Details(selected) } }
                    MenuEntry(PixelIcons.DeleteForever, tr(R.string.delete_forever)) {
                        choose { actions.dialog = FileDialog.ConfirmDelete(selected) }
                    }
                }
            }
        },
    )
}

/** [onDone]: something started or changed, so the selection no longer makes sense. */
@Composable
fun FileActionDialogs(actions: FileActions, onDone: () -> Unit) {
    fun close() {
        actions.dialog = null
    }
    fun finish(started: Boolean) {
        close()
        if (started) onDone()
    }
    when (val d = actions.dialog) {
        null -> Unit
        is FileDialog.Rename -> NameDialog(
            title = tr(R.string.rename),
            initial = d.item.name,
            confirm = tr(R.string.save),
            selectBaseName = !d.item.isDirectory,
            onDismiss = ::close,
            onConfirm = { name -> actions.rename(d.item, name).also { if (it == null) finish(true) } },
        )
        is FileDialog.Compress -> NameDialog(
            title = tr(R.string.compress_zip),
            initial = d.items.singleOrNull()?.let { if (it.isDirectory) it.name else it.file.nameWithoutExtension } ?: tr(R.string.zip_default_name),
            confirm = tr(R.string.compress),
            suffix = ".zip",
            onDismiss = ::close,
            onConfirm = { name ->
                // Checked without the suffix, so an empty name isn't accepted as ".zip".
                val error = FileOps.validateName(name) ?: FileOps.validateName("$name.zip")
                if (error == null) finish(actions.compress(d.items, d.destination, name))
                error
            },
        )
        is FileDialog.ConfirmTrash -> ConfirmDialog(
            title = tr(R.string.trash_confirm_title),
            body = tr(R.string.trash_confirm_body, countLabel(d.items.size), Trash.RETENTION_DAYS),
            confirm = tr(R.string.send),
            onDismiss = ::close,
            onConfirm = { finish(actions.trash(d.items)) },
        )
        is FileDialog.ConfirmDelete -> ConfirmDialog(
            title = tr(R.string.delete_forever_title),
            body = tr(R.string.delete_forever_body, countLabel(d.items.size)),
            confirm = tr(R.string.delete),
            onDismiss = ::close,
            onConfirm = { finish(actions.delete(d.items)) },
        )
        is FileDialog.ArchiveOptions -> AlertDialog(
            onDismissRequest = ::close,
            icon = { Icon(PixelIcons.Unarchive, contentDescription = null) },
            title = { Text(d.item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    OptionRow(PixelIcons.ListView, tr(R.string.archive_view)) { actions.dialog = FileDialog.ArchiveContents(d.item) }
                    OptionRow(PixelIcons.Folder, tr(R.string.extract_into, FileOps.extractionFolderFor(d.item.file).name)) {
                        finish(actions.extract(d.item, here = false))
                    }
                    OptionRow(PixelIcons.Unarchive, tr(R.string.extract_here)) { finish(actions.extract(d.item, here = true)) }
                    OptionRow(PixelIcons.OpenInNew, tr(R.string.open_with_other_app)) {
                        actions.openWith(d.item)
                        close()
                    }
                }
            },
            confirmButton = { TextButton(onClick = ::close) { Text(tr(R.string.cancel)) } },
        )
        is FileDialog.ArchiveContents -> ArchiveContentsDialog(
            item = d.item,
            onDismiss = ::close,
            onExtract = { finish(actions.extract(d.item, here = false)) },
        )
        is FileDialog.Details -> DetailsDialog(d.items, onDismiss = ::close)
        is FileDialog.PickDestination -> FolderPickerDialog(
            sources = d.files,
            cut = d.cut,
            start = null, // always start at the root
            showHidden = actions.container.settings.showHidden.value,
            onDismiss = ::close,
            onPick = { destination ->
                close() // before transfer(), which may open the conflicts dialog
                if (actions.transfer(d.files, destination, d.cut)) onDone()
            },
        )
        is FileDialog.Conflicts -> ConflictDialog(
            count = d.count,
            onDismiss = ::close,
            onChoose = { policy -> finish(actions.transfer(d.files, d.destination, d.cut, policy)) },
        )
    }
}

@Composable
internal fun ConfirmDialog(title: String, body: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
private fun ConflictDialog(count: Int, onDismiss: () -> Unit, onChoose: (ConflictPolicy) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.conflict_title)) },
        text = {
            Column {
                Text(trPlural(R.plurals.conflict_body, count))
                Spacer(Modifier.height(12.dp))
                OptionRow(PixelIcons.Copy, tr(R.string.conflict_keep_both)) { onChoose(ConflictPolicy.KEEP_BOTH) }
                OptionRow(PixelIcons.Refresh, tr(R.string.conflict_replace)) { onChoose(ConflictPolicy.REPLACE) }
                OptionRow(PixelIcons.Close, tr(R.string.conflict_skip)) { onChoose(ConflictPolicy.SKIP) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
private fun ArchiveContentsDialog(item: FileItem, onDismiss: () -> Unit, onExtract: () -> Unit) {
    val context = LocalContext.current
    // null while reading.
    val result by produceState<Result<ArchiveListing>?>(null, item.path) {
        value = withContext(Dispatchers.IO) { runCatching { ArchiveExtractor.list(item.file) } }
    }
    val listing = result?.getOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                when {
                    result == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    listing == null -> Text(result?.exceptionOrNull()?.message ?: tr(R.string.err_could_not_complete))
                    listing.items.isEmpty() -> Text(tr(R.string.folder_empty))
                    else -> LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        // Index keys: some archives repeat a path.
                        items(listing.items) { entry ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                val category = if (entry.isDirectory) FileCategory.FOLDER else FileCategory.of(entry.path)
                                Icon(if (entry.encrypted) PixelIcons.Lock else category.icon(), contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(entry.path, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                if (!entry.isDirectory) {
                                    Text(
                                        Formatter.formatShortFileSize(context, entry.size),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                }
                            }
                        }
                        if (listing.truncated) {
                            item { Text(tr(R.string.archive_truncated, listing.items.size), style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onExtract, enabled = listing != null) { Text(tr(R.string.extract)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.close)) } },
    )
}

@Composable
private fun DetailsDialog(items: List<FileItem>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    // Folders are walked in full.
    val totals by produceState<Pair<Long, Int>?>(null, items) {
        value = withContext(Dispatchers.IO) { runCatching { FileOps.measure(items.map { it.file }) }.getOrNull() }
    }
    val single = items.singleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(single?.name ?: countLabel(items.size), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (single != null) {
                    val type = if (single.isDirectory) tr(R.string.detail_folder) else single.extension.uppercase().ifEmpty { tr(R.string.detail_file) }
                    DetailLine(tr(R.string.detail_type), type)
                    DetailLine(tr(R.string.detail_location), single.file.parent.orEmpty())
                    DetailLine(tr(R.string.detail_modified), formatDate(single.lastModified))
                }
                val size = totals?.let { (bytes, files) ->
                    val count = if (single?.isDirectory != false) " · " + trPlural(R.plurals.files_count, files) else ""
                    Formatter.formatFileSize(context, bytes) + count
                }
                DetailLine(tr(R.string.detail_size), size ?: tr(R.string.calculating))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.close)) } },
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
