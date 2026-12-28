package dev.edgardeleonortega.gestionando.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.i18n.AppLanguage
import dev.edgardeleonortega.gestionando.i18n.AppLocale
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.ui.common.SectionTitle
import dev.edgardeleonortega.gestionando.ui.common.appContainer
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
import dev.edgardeleonortega.gestionando.ui.theme.UiFont
import dev.edgardeleonortega.gestionando.ui.theme.UiFontPrefs
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val settings = remember { context.appContainer().settings }
    val showHidden by settings.showHidden.collectAsStateWithLifecycle()
    val grid by settings.gridView.collectAsStateWithLifecycle()
    val language = remember { AppLocale.current(context) }
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    var showLanguages by remember { mutableStateOf(false) }
    var showFonts by remember { mutableStateOf(false) }

    Scaffold(topBar = { TopAppBar(title = { Text(tr(R.string.tab_settings)) }) }) { padding ->
        LazyColumn(Modifier.padding(padding)) {
            item { SectionTitle(tr(R.string.settings_general)) }
            item {
                ListItem(
                    modifier = Modifier.clickable { showLanguages = true },
                    leadingContent = { Icon(PixelIcons.Language, contentDescription = null) },
                    headlineContent = { Text(tr(R.string.settings_language)) },
                    supportingContent = { Text(language.displayName()) },
                )
            }
            item {
                ListItem(
                    modifier = Modifier.clickable { showFonts = true },
                    leadingContent = { Icon(PixelIcons.FormatSize, contentDescription = null) },
                    headlineContent = { Text(tr(R.string.settings_ui_font)) },
                    supportingContent = { Text(UiFontPrefs.current.label()) },
                )
            }
            item { SectionTitle(tr(R.string.tab_files)) }
            item {
                ListItem(
                    modifier = Modifier.clickable { settings.setGridView(!grid) },
                    leadingContent = { Icon(PixelIcons.GridView, contentDescription = null) },
                    headlineContent = { Text(tr(R.string.view_grid)) },
                    trailingContent = { Switch(checked = grid, onCheckedChange = settings::setGridView) },
                )
            }
            item {
                ListItem(
                    modifier = Modifier.clickable { settings.setShowHidden(!showHidden) },
                    leadingContent = { Icon(PixelIcons.File, contentDescription = null) },
                    headlineContent = { Text(tr(R.string.show_hidden)) },
                    trailingContent = { Switch(checked = showHidden, onCheckedChange = settings::setShowHidden) },
                )
            }
            item { SectionTitle(tr(R.string.settings_about)) }
            item {
                ListItem(
                    leadingContent = { Icon(PixelIcons.Info, contentDescription = null) },
                    headlineContent = { Text("${tr(R.string.app_name)} $version") },
                    supportingContent = { Text(tr(R.string.settings_about_body)) },
                )
            }
        }
    }

    if (showFonts) {
        FontDialog(
            current = UiFontPrefs.current,
            onDismiss = { showFonts = false },
            onSelect = { selected ->
                showFonts = false
                UiFontPrefs.set(context, selected)
            },
        )
    }

    if (showLanguages) {
        LanguageDialog(
            current = language,
            onDismiss = { showLanguages = false },
            onSelect = { selected ->
                showLanguages = false
                if (selected != language) context.findActivity()?.let { AppLocale.change(it, selected) }
            },
        )
    }
}

@Composable
private fun FontDialog(current: UiFont, onDismiss: () -> Unit, onSelect: (UiFont) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.settings_ui_font)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                UiFont.entries.forEach { font ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = font == current, role = Role.RadioButton) { onSelect(font) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = font == current, onClick = null)
                        // Each option is rendered in its own font as a preview.
                        Text(
                            font.label(),
                            modifier = Modifier.padding(start = 12.dp),
                            fontFamily = font.family,
                            fontSize = 18.sp * font.scale,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}

private fun UiFont.label(): String = displayName ?: tr(R.string.ui_font_system)

@Composable
private fun LanguageDialog(current: AppLanguage, onDismiss: () -> Unit, onSelect: (AppLanguage) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.settings_language)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                AppLanguage.entries.forEach { language ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = language == current, role = Role.RadioButton) { onSelect(language) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = language == current, onClick = null)
                        Text(language.displayName(), modifier = Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}

/** Each language in its own name; the system option says which one it is. */
private fun AppLanguage.displayName(): String =
    if (this == AppLanguage.SYSTEM) {
        val system = AppLocale.systemLocale()
        tr(R.string.language_system, system.getDisplayLanguage(system).replaceFirstChar { it.uppercase(system) })
    } else {
        nativeName
    }

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
