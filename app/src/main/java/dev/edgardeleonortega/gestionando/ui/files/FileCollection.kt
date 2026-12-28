package dev.edgardeleonortega.gestionando.ui.files

import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.data.files.FileItem
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.ui.common.SectionTitle
import dev.edgardeleonortega.gestionando.ui.common.countLabel
import dev.edgardeleonortega.gestionando.ui.common.formatDate
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon

/** The files of any screen, as a list or a grid. */
@Composable
fun FileCollection(
    items: List<FileItem>,
    selection: Set<String>,
    grid: Boolean,
    onClick: (FileItem) -> Unit,
    onLongClick: (FileItem) -> Unit,
    modifier: Modifier = Modifier,
    favorites: List<String> = emptyList(),
    /** Shows each file's folder, for lists that mix several. */
    showLocation: Boolean = false,
    /** Starts a new section when it changes from one file to the next. */
    section: ((FileItem) -> String)? = null,
    listState: LazyListState = rememberLazyListState(),
    gridState: LazyGridState = rememberLazyGridState(),
) {
    // Index of the first file of each section.
    val headers = remember(items, section) {
        if (section == null) emptyMap() else buildMap {
            var last: String? = null
            items.forEachIndexed { index, item ->
                val title = section(item)
                if (title != last) put(index, title)
                last = title
            }
        }
    }
    if (grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            state = gridState,
            modifier = modifier,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items.forEachIndexed { index, item ->
                headers[index]?.let { title ->
                    item(key = "section:$index", span = { GridItemSpan(maxLineSpan) }) { SectionTitle(title) }
                }
                item(key = item.path, contentType = "file") {
                    FileCell(item, item.path in selection, item.path in favorites, { onClick(item) }, { onLongClick(item) })
                }
            }
        }
    } else {
        LazyColumn(state = listState, modifier = modifier, contentPadding = PaddingValues(bottom = 96.dp)) {
            items.forEachIndexed { index, item ->
                headers[index]?.let { title -> item(key = "section:$index") { SectionTitle(title) } }
                item(key = item.path, contentType = "file") {
                    FileRow(item, item.path in selection, item.path in favorites, showLocation, { onClick(item) }, { onLongClick(item) })
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    item: FileItem,
    selected: Boolean,
    favorite: Boolean,
    showLocation: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { this.selected = selected }
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            FileThumbnail(item)
            if (selected) SelectedMark(Modifier.align(Alignment.BottomEnd))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (item.hidden) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "${detail(item)} · ${formatDate(item.lastModified)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (showLocation) {
                Text(
                    item.file.parentFile?.name.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (favorite) FavoriteMark(Modifier.padding(start = 8.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileCell(item: FileItem, selected: Boolean, favorite: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .semantics { this.selected = selected }
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            FileThumbnail(item, Modifier.fillMaxWidth().aspectRatio(1f), iconSize = 48.dp)
            if (selected) SelectedMark(Modifier.align(Alignment.BottomEnd).padding(4.dp))
            if (favorite) FavoriteMark(Modifier.align(Alignment.TopEnd).padding(4.dp))
        }
        Text(
            item.name,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            detail(item),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun detail(item: FileItem): String = when {
    !item.isDirectory -> Formatter.formatShortFileSize(LocalContext.current, item.size)
    item.childCount < 0 -> tr(R.string.no_access)
    else -> countLabel(item.childCount)
}

@Composable
private fun SelectedMark(modifier: Modifier) {
    Icon(
        PixelIcons.CheckCircle,
        contentDescription = tr(R.string.selected),
        modifier = modifier.size(20.dp).background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.extraLarge),
    )
}

@Composable
private fun FavoriteMark(modifier: Modifier) {
    Icon(PixelIcons.Star, contentDescription = tr(R.string.section_favorites), modifier = modifier.size(20.dp))
}
