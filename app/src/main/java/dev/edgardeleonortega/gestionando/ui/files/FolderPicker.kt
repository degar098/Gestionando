package dev.edgardeleonortega.gestionando.ui.files

import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.data.files.FileOperationException
import dev.edgardeleonortega.gestionando.data.files.FileOps
import dev.edgardeleonortega.gestionando.data.files.NaturalOrder
import dev.edgardeleonortega.gestionando.data.files.StorageAccess
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.ui.common.NameDialog
import dev.edgardeleonortega.gestionando.ui.common.countLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Destination picker for "Move to...", "Copy to..." and files shared from other apps. Starts at [start], or at the root: straight
 * into internal storage if it's the only volume, otherwise the volume list.
 */
@Composable
internal fun FolderPickerDialog(
    sources: List<File>,
    cut: Boolean,
    start: File?,
    showHidden: Boolean,
    title: String = tr(if (cut) R.string.picker_title_move else R.string.picker_title_copy),
    subtitle: String = countLabel(sources.size),
    confirm: String = tr(if (cut) R.string.move_here else R.string.copy_here),
    onDismiss: () -> Unit,
    onPick: (File) -> Unit,
) {
    val context = LocalContext.current
    val volumes = remember { StorageAccess.volumes(context) }
    var dir by remember { mutableStateOf(start?.takeIf { it.isDirectory } ?: volumes.singleOrNull()?.root) }
    var folders by remember { mutableStateOf<List<File>>(emptyList()) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var newFolder by remember { mutableStateOf(false) }

    LaunchedEffect(dir, reloadKey) {
        val current = dir
        folders = if (current == null) emptyList() else withContext(Dispatchers.IO) {
            current.listFiles { f -> f.isDirectory && (showHidden || !f.name.startsWith(".")) }
                ?.sortedWith(compareBy(NaturalOrder) { it.name })
                .orEmpty()
        }
    }

    val current = dir
    // A folder can't go inside itself, and moving into the same folder is a no-op.
    val invalid = current != null && sources.any { src ->
        src.isDirectory && (current.canonicalPath + File.separator).startsWith(src.canonicalPath + File.separator)
    }
    val sameFolder = current != null && cut && sources.all { it.parentFile?.canonicalPath == current.canonicalPath }
    val volumeRoot = volumes.firstOrNull { it.root.absolutePath == current?.absolutePath }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(PixelIcons.Close, contentDescription = tr(R.string.cancel)) }
                    Column(Modifier.weight(1f)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            subtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (current != null) {
                        IconButton(onClick = { newFolder = true }) {
                            Icon(PixelIcons.NewFolder, contentDescription = tr(R.string.new_folder))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { dir = if (volumeRoot != null) null else current?.parentFile },
                        enabled = current != null,
                    ) { Icon(PixelIcons.Back, contentDescription = tr(R.string.folder_up)) }
                    Text(
                        when {
                            current == null -> tr(R.string.section_storage)
                            volumeRoot != null -> volumeRoot.name
                            else -> current.name
                        },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                HorizontalDivider()

                Box(Modifier.weight(1f)) {
                    if (current == null) {
                        LazyColumn {
                            items(volumes, key = { it.root.absolutePath }) { volume ->
                                ListItem(
                                    modifier = Modifier.clickable { dir = volume.root },
                                    leadingContent = {
                                        Icon(if (volume.removable) PixelIcons.SdCard else PixelIcons.Phone, contentDescription = null)
                                    },
                                    headlineContent = { Text(volume.name) },
                                )
                            }
                        }
                    } else if (folders.isEmpty()) {
                        Text(
                            tr(R.string.picker_no_subfolders),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        )
                    } else {
                        LazyColumn {
                            items(folders, key = { it.absolutePath }) { folder ->
                                // Folders being moved can't be opened as a destination.
                                val isSource = sources.any { it.absolutePath == folder.absolutePath }
                                ListItem(
                                    modifier = if (isSource) Modifier else Modifier.clickable { dir = folder },
                                    leadingContent = {
                                        Icon(
                                            PixelIcons.Folder,
                                            contentDescription = null,
                                            tint = if (isSource) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
                                        )
                                    },
                                    headlineContent = {
                                        Text(
                                            folder.name,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            color = if (isSource) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    when {
                        current == null -> Text(tr(R.string.picker_choose_storage), style = MaterialTheme.typography.bodySmall)
                        invalid -> Text(
                            tr(R.string.picker_invalid_destination),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        sameFolder -> Text(
                            tr(R.string.picker_same_folder),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) }
                        Button(
                            onClick = { current?.let(onPick) },
                            enabled = current != null && !invalid && !sameFolder,
                            modifier = Modifier.padding(start = 8.dp),
                        ) { Text(confirm) }
                    }
                }
            }
        }
    }

    if (newFolder && current != null) {
        NameDialog(
            title = tr(R.string.new_folder),
            initial = "",
            confirm = tr(R.string.create),
            onDismiss = { newFolder = false },
            onConfirm = { name ->
                try {
                    // Open the new folder so things can be moved straight into it.
                    dir = FileOps.createFolder(current, name)
                    reloadKey++
                    newFolder = false
                    null
                } catch (e: FileOperationException) {
                    e.message
                }
            },
        )
    }
}
