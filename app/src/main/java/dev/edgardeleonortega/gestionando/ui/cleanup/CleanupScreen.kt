package dev.edgardeleonortega.gestionando.ui.cleanup

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.ui.common.PixelCard
import dev.edgardeleonortega.gestionando.ui.common.appContainer
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon

/** Tools to free up space. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanupScreen(onOpenAnalysis: () -> Unit, onOpenDuplicates: () -> Unit, onOpenTrash: () -> Unit) {
    val context = LocalContext.current
    val trashSize by produceState<Long?>(null) {
        val container = context.appContainer()
        container.changes.onStart { emit(Unit) }.collect {
            value = withContext(Dispatchers.IO) { runCatching { container.fileOperations.trash.totalSize() }.getOrNull() }
        }
    }
    Scaffold(topBar = { TopAppBar(title = { Text(tr(R.string.tab_cleanup)) }) }) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ToolCard(PixelIcons.PieChart, tr(R.string.storage_analysis), tr(R.string.storage_analysis_subtitle), onOpenAnalysis)
            ToolCard(PixelIcons.Copy, tr(R.string.duplicates), tr(R.string.duplicates_subtitle), onOpenDuplicates)
            val trash = trashSize
            ToolCard(
                PixelIcons.Delete,
                tr(R.string.trash),
                when {
                    trash == null -> "…"
                    trash > 0 -> Formatter.formatShortFileSize(context, trash)
                    else -> tr(R.string.trash_empty_short)
                },
                onOpenTrash,
            )
        }
    }
}

@Composable
private fun ToolCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    PixelCard(onClick, Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
