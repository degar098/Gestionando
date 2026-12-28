package dev.edgardeleonortega.gestionando.ui.files

import android.os.Environment
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.edgardeleonortega.gestionando.FileClipboard
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.data.files.FileCategory
import dev.edgardeleonortega.gestionando.data.files.FileItem
import dev.edgardeleonortega.gestionando.data.files.SortField
import dev.edgardeleonortega.gestionando.data.files.SortOrder
import dev.edgardeleonortega.gestionando.data.files.StorageVolumeInfo
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.ui.common.CenteredText
import dev.edgardeleonortega.gestionando.ui.common.MenuEntry
import dev.edgardeleonortega.gestionando.ui.common.NameDialog
import dev.edgardeleonortega.gestionando.ui.common.PixelCard
import dev.edgardeleonortega.gestionando.ui.common.countLabel
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
import dev.edgardeleonortega.gestionando.ui.theme.Berry
import dev.edgardeleonortega.gestionando.ui.theme.Ink
import dev.edgardeleonortega.gestionando.ui.theme.Leaf
import dev.edgardeleonortega.gestionando.ui.theme.Yellow
import java.io.File
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon

@Composable
fun FilesScreen(
    onOpenCategory: (FileCategory) -> Unit,
    /** null = everywhere. */
    onSearch: (File?) -> Unit,
    viewModel: FilesViewModel = viewModel(factory = FilesViewModel.Factory),
) {
    val actions = rememberFileActions()
    val settings = actions.container.settings
    val state by viewModel.state.collectAsStateWithLifecycle()
    val grid by settings.gridView.collectAsStateWithLifecycle()
    val favorites by settings.favorites.collectAsStateWithLifecycle()
    val clipboard by actions.container.clipboard.collectAsStateWithLifecycle()
    var newFolder by remember { mutableStateOf(false) }
    val dir = state.currentDir

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    BackHandler(enabled = state.selecting || dir != null) {
        if (state.selecting) viewModel.clearSelection() else viewModel.goUp()
    }

    Scaffold(
        topBar = {
            if (state.selecting) {
                SelectionTopBar(state.selectedItems, actions, onClear = viewModel::clearSelection, onSelectAll = viewModel::selectAll)
            } else {
                BrowserTopBar(
                    state = state,
                    grid = grid,
                    favorite = dir?.absolutePath in favorites,
                    onSearch = { onSearch(dir) },
                    onSort = viewModel::setSort,
                    onToggleGrid = { settings.setGridView(!grid) },
                    onToggleHidden = { settings.setShowHidden(!state.showHidden) },
                    onToggleFavorite = { dir?.let { settings.setFavorite(it, it.absolutePath !in favorites) } },
                    onRefresh = viewModel::refresh,
                )
            }
        },
        floatingActionButton = {
            if (dir != null && !state.selecting && clipboard == null) {
                FloatingActionButton(onClick = { newFolder = true }) {
                    Icon(PixelIcons.NewFolder, contentDescription = tr(R.string.new_folder))
                }
            }
        },
        bottomBar = {
            clipboard?.let { clip ->
                PasteBar(
                    clip = clip,
                    canPaste = dir != null,
                    onPaste = { dir?.let { actions.transfer(clip.files, it, clip.cut) } },
                    onCancel = { actions.container.clipboard.value = null },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (dir == null) {
                HomeContent(state, favorites, onOpen = viewModel::open, onOpenCategory = onOpenCategory)
            } else {
                Column(Modifier.fillMaxSize()) {
                    PathBar(state, onGoTo = viewModel::open, onHome = viewModel::goHome)
                    HorizontalDivider()
                    when {
                        state.error != null -> CenteredText(state.error.orEmpty())
                        state.items.isNotEmpty() -> key(dir) {
                            DirectoryContent(
                                dir = dir,
                                state = state,
                                grid = grid,
                                favorites = favorites,
                                scrollPositions = viewModel.scrollPositions,
                                onClick = { item ->
                                    when {
                                        state.selecting -> viewModel.toggleSelection(item)
                                        item.isDirectory -> viewModel.open(item.file)
                                        else -> actions.open(item)
                                    }
                                },
                                onLongClick = { viewModel.toggleSelection(it) },
                            )
                        }
                        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        else -> CenteredText(tr(R.string.folder_empty))
                    }
                }
            }
        }
    }

    FileActionDialogs(actions, onDone = { viewModel.clearSelection() })
    if (newFolder && dir != null) {
        NameDialog(
            title = tr(R.string.new_folder),
            initial = "",
            confirm = tr(R.string.create),
            onDismiss = { newFolder = false },
            onConfirm = { name -> actions.createFolder(dir, name).also { if (it == null) newFolder = false } },
        )
    }
}

/** Remembers the scroll position of each folder, so going back lands where you were. */
@Composable
private fun DirectoryContent(
    dir: File,
    state: FilesUiState,
    grid: Boolean,
    favorites: List<String>,
    scrollPositions: MutableMap<String, Pair<Int, Int>>,
    onClick: (FileItem) -> Unit,
    onLongClick: (FileItem) -> Unit,
) {
    val path = dir.absolutePath
    key(grid) {
        val (index, offset) = remember { scrollPositions[path] ?: (0 to 0) }
        val listState = remember { LazyListState(index, offset) }
        val gridState = remember { LazyGridState(index, offset) }
        DisposableEffect(Unit) {
            onDispose {
                scrollPositions[path] = if (grid) {
                    gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
                } else {
                    listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                }
            }
        }
        FileCollection(
            items = state.items,
            selection = state.selection,
            grid = grid,
            favorites = favorites,
            onClick = onClick,
            onLongClick = onLongClick,
            listState = listState,
            gridState = gridState,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowserTopBar(
    state: FilesUiState,
    grid: Boolean,
    favorite: Boolean,
    onSearch: () -> Unit,
    onSort: (SortOrder) -> Unit,
    onToggleGrid: () -> Unit,
    onToggleHidden: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRefresh: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val dir = state.currentDir
    val title = when {
        dir == null -> tr(R.string.app_name)
        dir == state.currentVolume?.root -> state.currentVolume?.name.orEmpty()
        else -> dir.name
    }
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = {
            IconButton(onClick = onSearch) { Icon(PixelIcons.Search, contentDescription = tr(R.string.search)) }
            if (dir != null) SortButton(state.sort, onSort)
            Box {
                IconButton(onClick = { menu = true }) { Icon(PixelIcons.More, contentDescription = tr(R.string.more_options)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (dir != null) {
                        MenuEntry(if (grid) PixelIcons.ListView else PixelIcons.GridView, tr(if (grid) R.string.view_list else R.string.view_grid)) {
                            menu = false
                            onToggleGrid()
                        }
                        MenuEntry(PixelIcons.Star, tr(if (favorite) R.string.favorite_remove else R.string.favorite_add)) {
                            menu = false
                            onToggleFavorite()
                        }
                    }
                    DropdownMenuItem(
                        text = { Text(tr(R.string.show_hidden)) },
                        leadingIcon = { Checkbox(checked = state.showHidden, onCheckedChange = null) },
                        onClick = { menu = false; onToggleHidden() },
                    )
                    MenuEntry(PixelIcons.Refresh, tr(R.string.refresh)) {
                        menu = false
                        onRefresh()
                    }
                }
            }
        },
    )
}

@Composable
fun SortButton(sort: SortOrder, onSort: (SortOrder) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) { Icon(PixelIcons.Sort, contentDescription = tr(R.string.sort)) }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            listOf(
                SortField.NAME to R.string.sort_name,
                SortField.DATE to R.string.sort_date,
                SortField.SIZE to R.string.sort_size,
                SortField.TYPE to R.string.sort_type,
            ).forEach { (field, label) ->
                DropdownMenuItem(
                    text = { Text(tr(label)) },
                    leadingIcon = { RadioButton(selected = sort.field == field, onClick = null) },
                    onClick = { menu = false; onSort(sort.copy(field = field)) },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(tr(R.string.sort_descending)) },
                leadingIcon = { Checkbox(checked = !sort.ascending, onCheckedChange = null) },
                onClick = { menu = false; onSort(sort.copy(ascending = !sort.ascending)) },
            )
        }
    }
}

@Composable
private fun PasteBar(clip: FileClipboard, canPaste: Boolean, onPaste: () -> Unit, onCancel: () -> Unit) {
    BottomAppBar {
        Icon(PixelIcons.Paste, contentDescription = null, modifier = Modifier.padding(start = 12.dp))
        Text(
            tr(if (clip.cut) R.string.paste_bar_move else R.string.paste_bar_copy, countLabel(clip.files.size)),
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = onCancel) { Text(tr(R.string.cancel)) }
        Button(onClick = onPaste, enabled = canPaste, modifier = Modifier.padding(end = 8.dp)) { Text(tr(R.string.paste_here)) }
    }
}

private const val HOME_COLUMNS = 6
private val HOME_CATEGORIES = listOf(
    FileCategory.IMAGE, FileCategory.VIDEO, FileCategory.AUDIO, FileCategory.DOCUMENT, FileCategory.ARCHIVE, FileCategory.APK,
)

@Composable
private fun HomeContent(
    state: FilesUiState,
    favorites: List<String>,
    onOpen: (File) -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
) {
    val fullWidth: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    // Favorites on an SD card that isn't in stay saved, just not shown.
    val folders = remember(favorites, state.volumes) { favorites.map(::File).filter { it.isDirectory } }
    LazyVerticalGrid(
        columns = GridCells.Fixed(HOME_COLUMNS),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // One card per volume (internal, plus the SD card if present).
        items(state.volumes, key = { "volume:" + it.root.absolutePath }, span = { GridItemSpan(maxLineSpan) }) { volume ->
            StorageCard(volume, onClick = { onOpen(volume.root) })
        }
        item(key = "categories", span = fullWidth) { HomeSectionTitle(tr(R.string.section_categories)) }
        items(HOME_CATEGORIES, key = { "category:" + it.name }, span = { GridItemSpan(2) }) { category ->
            HomeTile(category.icon(), category.shortLabel(), onClick = { onOpenCategory(category) })
        }
        if (folders.isNotEmpty()) {
            item(key = "favorites", span = fullWidth) { HomeSectionTitle(tr(R.string.section_favorites)) }
            items(folders, key = { "favorite:" + it.absolutePath }, span = { GridItemSpan(3) }) { folder ->
                HomeTile(PixelIcons.Star, folder.name, onClick = { onOpen(folder) })
            }
        }
        if (state.shortcuts.isNotEmpty()) {
            item(key = "shortcuts", span = fullWidth) { HomeSectionTitle(tr(R.string.section_shortcuts)) }
            items(state.shortcuts, key = { "shortcut:" + it.second.absolutePath }, span = { GridItemSpan(3) }) { (label, dir) ->
                HomeTile(shortcutIcon(dir), label, onClick = { onOpen(dir) })
            }
        }
    }
}

/** The full name of APKs doesn't fit in a third of the screen. */
private fun FileCategory.shortLabel(): String = if (this == FileCategory.APK) "APK" else label

@Composable
private fun StorageCard(volume: StorageVolumeInfo, onClick: () -> Unit) {
    val context = LocalContext.current
    PixelCard(onClick, Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (volume.removable) PixelIcons.SdCard else PixelIcons.Phone,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(volume.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                BlockBar(
                    fraction = if (volume.totalBytes > 0) volume.usedBytes.toFloat() / volume.totalBytes else 0f,
                    modifier = Modifier.fillMaxWidth().height(16.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    tr(
                        R.string.volume_free_of,
                        Formatter.formatShortFileSize(context, volume.freeBytes),
                        Formatter.formatShortFileSize(context, volume.totalBytes),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Block storage bar, like a game health bar: green, yellow past 75%, red past 90%. */
@Composable
private fun BlockBar(fraction: Float, modifier: Modifier = Modifier, blocks: Int = 16) {
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val fill = when {
        fraction >= 0.9f -> Berry
        fraction >= 0.75f -> Yellow
        else -> Leaf
    }
    val filled = if (fraction <= 0f) 0 else (fraction * blocks).toInt().coerceIn(1, blocks)
    Canvas(modifier) {
        val border = 2.dp.toPx()
        val gap = 2.dp.toPx()
        drawRect(Ink)
        val blockWidth = (size.width - border * 2 - gap * (blocks + 1)) / blocks
        for (i in 0 until blocks) {
            drawRect(
                color = if (i < filled) fill else empty,
                topLeft = Offset(border + gap + i * (blockWidth + gap), border + gap),
                size = Size(blockWidth, size.height - border * 2 - gap * 2),
            )
        }
    }
}

@Composable
private fun HomeTile(icon: ImageVector, title: String, onClick: () -> Unit) {
    PixelCard(onClick, Modifier.fillMaxWidth().heightIn(min = 100.dp)) {
        Column(
            Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HomeSectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** Keyed on the system folder name, not the translated label. */
private fun shortcutIcon(dir: File): ImageVector = when (dir.name) {
    Environment.DIRECTORY_DOWNLOADS -> PixelIcons.Download
    Environment.DIRECTORY_DOCUMENTS -> PixelIcons.Document
    Environment.DIRECTORY_DCIM -> PixelIcons.Camera
    Environment.DIRECTORY_PICTURES -> PixelIcons.Image
    Environment.DIRECTORY_MUSIC -> PixelIcons.Music
    Environment.DIRECTORY_MOVIES -> PixelIcons.Movie
    else -> PixelIcons.Folder
}

@Composable
private fun PathBar(state: FilesUiState, onGoTo: (File) -> Unit, onHome: () -> Unit) {
    val dir = state.currentDir ?: return
    val volume = state.currentVolume
    // Path segments from the volume root.
    val parts = remember(dir, volume) {
        generateSequence(dir) { it.parentFile }
            .takeWhile { volume == null || it.absolutePath.length >= volume.root.absolutePath.length }
            .toList().reversed()
            .mapIndexed { i, f -> (if (i == 0 && volume != null) volume.name else f.name) to f }
    }
    val scroll = rememberScrollState()
    LaunchedEffect(parts, scroll.maxValue) { scroll.animateScrollTo(scroll.maxValue) }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onHome) { Text(tr(R.string.home)) }
        parts.forEachIndexed { index, (label, file) ->
            Icon(PixelIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
            TextButton(onClick = { onGoTo(file) }, enabled = index != parts.lastIndex) {
                Text(label, fontWeight = if (index == parts.lastIndex) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}
