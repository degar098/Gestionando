package dev.edgardeleonortega.gestionando.ui.main

import android.Manifest
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.data.files.FileCategory
import dev.edgardeleonortega.gestionando.data.files.OperationState
import dev.edgardeleonortega.gestionando.data.files.PasswordRequest
import dev.edgardeleonortega.gestionando.data.files.StorageAccess
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.ui.cleanup.CleanupScreen
import dev.edgardeleonortega.gestionando.ui.cleanup.DuplicatesScreen
import dev.edgardeleonortega.gestionando.ui.common.appContainer
import dev.edgardeleonortega.gestionando.ui.files.FilesScreen
import dev.edgardeleonortega.gestionando.ui.files.StorageScreen
import dev.edgardeleonortega.gestionando.ui.files.TrashScreen
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
import dev.edgardeleonortega.gestionando.ui.lists.FileListScreen
import dev.edgardeleonortega.gestionando.ui.lists.SearchScreen
import dev.edgardeleonortega.gestionando.ui.settings.SettingsScreen
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon

private enum class MainTab(private val labelRes: Int, val icon: ImageVector) {
    FILES(R.string.tab_files, PixelIcons.Folder),
    RECENT(R.string.tab_recent, PixelIcons.History),
    CLEANUP(R.string.tab_cleanup, PixelIcons.Broom),
    SETTINGS(R.string.tab_settings, PixelIcons.Settings);

    val label: String get() = tr(labelRes)
}

private object Routes {
    const val MAIN = "main"
    const val TRASH = "trash"
    const val STORAGE = "storage"
    const val DUPLICATES = "duplicates"
    const val ARG_CATEGORY = "category"
    const val CATEGORY = "category/{$ARG_CATEGORY}"
    const val ARG_FOLDER = "folder"
    const val SEARCH = "search?$ARG_FOLDER={$ARG_FOLDER}"

    fun category(category: FileCategory) = "category/${category.name}"
    fun search(folder: File?) = if (folder == null) "search" else "search?$ARG_FOLDER=${Uri.encode(folder.absolutePath)}"
}

/**
 * The whole app: asks for access first, then the screens. The running operation, its result and
 * the messages are shown here, so they're visible from any screen.
 */
@Composable
fun AppRoot() {
    val context = LocalContext.current
    val container = remember { context.appContainer() }
    var hasAccess by remember { mutableStateOf(StorageAccess.hasAllFilesAccess(context)) }
    // Coming back from Settings: check again.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hasAccess = StorageAccess.hasAllFilesAccess(context) }

    if (!hasAccess) {
        AccessRequest(onResult = { hasAccess = StorageAccess.hasAllFilesAccess(context) })
        return
    }

    LaunchedEffect(Unit) { container.fileOperations.purgeOldTrash() }

    val navController = rememberNavController()
    val route = navController.currentBackStackEntryAsState().value?.destination?.route
    var tab by rememberSaveable { mutableStateOf(MainTab.FILES) }
    val operation by container.fileOperations.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var passwordRequest by remember { mutableStateOf<PasswordRequest?>(null) }

    LaunchedEffect(Unit) {
        launch { container.messages.collect { launch { snackbar.showSnackbar(it) } } }
        container.fileOperations.results.collect { result ->
            if (result.passwordRequest != null) {
                passwordRequest = result.passwordRequest
            } else {
                launch { snackbar.showSnackbar(result.message) }
            }
        }
    }
    AskNotificationsOnce()

    /** The Files tab opens it. */
    fun showFolder(folder: File?) {
        container.fileBrowserRequests.value = folder ?: return
        tab = MainTab.FILES
        navController.popBackStack(Routes.MAIN, inclusive = false)
    }

    Scaffold(
        // Each screen has its own top bar and handles the status bar insets.
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column {
                val inMain = route == null || route == Routes.MAIN
                operation?.let {
                    OperationBanner(it, onCancel = container.fileOperations::cancel, atBottomEdge = !inMain)
                }
                if (inMain) {
                    NavigationBar {
                        MainTab.entries.forEach { item ->
                            NavigationBarItem(
                                selected = tab == item,
                                onClick = { tab = item },
                                icon = { Icon(item.icon, contentDescription = null) },
                                label = { Text(item.label, maxLines = 1) },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.MAIN,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize(),
        ) {
            composable(Routes.MAIN) {
                when (tab) {
                    MainTab.FILES -> FilesScreen(
                        onOpenCategory = { navController.navigate(Routes.category(it)) },
                        onSearch = { navController.navigate(Routes.search(it)) },
                    )
                    MainTab.RECENT -> FileListScreen(category = null, onBack = null, onShowInFolder = { showFolder(it.file.parentFile) })
                    MainTab.CLEANUP -> CleanupScreen(
                        onOpenAnalysis = { navController.navigate(Routes.STORAGE) },
                        onOpenDuplicates = { navController.navigate(Routes.DUPLICATES) },
                        onOpenTrash = { navController.navigate(Routes.TRASH) },
                    )
                    MainTab.SETTINGS -> SettingsScreen()
                }
            }
            composable(Routes.CATEGORY) { entry ->
                val category = FileCategory.entries.firstOrNull { it.name == entry.arguments?.getString(Routes.ARG_CATEGORY) }
                FileListScreen(
                    category = category ?: FileCategory.OTHER,
                    onBack = { navController.popBackStack() },
                    onShowInFolder = { showFolder(it.file.parentFile) },
                )
            }
            composable(
                Routes.SEARCH,
                arguments = listOf(navArgument(Routes.ARG_FOLDER) { type = NavType.StringType; nullable = true }),
            ) { entry ->
                SearchScreen(
                    folder = entry.arguments?.getString(Routes.ARG_FOLDER)?.let(::File),
                    onBack = { navController.popBackStack() },
                    onOpenFolder = { showFolder(it) },
                    onShowInFolder = { showFolder(it.file.parentFile) },
                )
            }
            composable(Routes.STORAGE) {
                // The screen has already asked for the folder; only the way back is missing.
                StorageScreen(
                    onBack = { navController.popBackStack() },
                    onOpenFolder = {
                        tab = MainTab.FILES
                        navController.popBackStack()
                    },
                )
            }
            composable(Routes.DUPLICATES) { DuplicatesScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.TRASH) { TrashScreen(onBack = { navController.popBackStack() }) }
        }
    }

    passwordRequest?.let { request ->
        PasswordDialog(
            request = request,
            onDismiss = { passwordRequest = null },
            onConfirm = { password ->
                passwordRequest = null
                container.fileOperations.extract(request.archive, request.here, password)
            },
        )
    }
}

@Composable
internal fun AccessRequest(onResult: () -> Unit) {
    val context = LocalContext.current
    val legacyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onResult() }
    Surface(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.safeDrawingPadding().fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(PixelIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(72.dp))
            Spacer(Modifier.height(16.dp))
            Text(tr(R.string.access_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                tr(if (StorageAccess.usesSettingsScreen) R.string.access_body_all_files else R.string.access_body_legacy),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    if (StorageAccess.usesSettingsScreen) {
                        context.startActivity(StorageAccess.settingsIntent(context))
                    } else {
                        legacyLauncher.launch(StorageAccess.LEGACY_PERMISSION)
                    }
                },
            ) { Text(tr(R.string.grant_access)) }
        }
    }
}

/** Android 13+: with the first operation, so the progress can show outside the app. Optional. */
@Composable
private fun AskNotificationsOnce() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        val container = context.appContainer()
        if (container.settings.askedNotifications) return@LaunchedEffect
        container.fileOperations.state.filterNotNull().first()
        container.settings.askedNotifications = true
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** Progress of the running operation (copy, move, compress...) with a cancel button. */
@Composable
internal fun OperationBanner(state: OperationState, onCancel: () -> Unit, atBottomEdge: Boolean) {
    val context = LocalContext.current
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(
            (if (atBottomEdge) Modifier.navigationBarsPadding() else Modifier)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(state.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val p = state.progress
                    val amount = when {
                        p == null -> tr(R.string.preparing)
                        p.totalBytes > 0 -> tr(
                            R.string.progress_of,
                            Formatter.formatShortFileSize(context, p.doneBytes),
                            Formatter.formatShortFileSize(context, p.totalBytes),
                        )
                        p.totalItems > 0 -> tr(R.string.progress_of, p.doneItems.toString(), p.totalItems.toString())
                        else -> ""
                    }
                    Text(
                        listOf(amount, p?.currentName.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(onClick = onCancel) { Text(tr(R.string.cancel)) }
            }
            val fraction = state.progress?.fraction
            if (fraction != null) {
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
        }
    }
}

/** For protected zips. The password is used once and never stored. */
@Composable
private fun PasswordDialog(request: PasswordRequest, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var password by remember(request) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(PixelIcons.Lock, contentDescription = null, modifier = Modifier.size(32.dp)) },
        title = { Text(tr(R.string.password_title)) },
        text = {
            Column {
                Text(request.archive.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    label = { Text(tr(R.string.password)) },
                    isError = request.wrong && password.isEmpty(),
                    supportingText = if (request.wrong && password.isEmpty()) {
                        { Text(tr(R.string.err_wrong_password)) }
                    } else {
                        null
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(password) }, enabled = password.isNotEmpty()) { Text(tr(R.string.extract)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}
