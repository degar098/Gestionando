package dev.edgardeleonortega.gestionando.ui.receive

import android.app.Application
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.edgardeleonortega.gestionando.GestionandoApp
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.data.files.IncomingFile
import dev.edgardeleonortega.gestionando.data.files.IncomingFiles
import dev.edgardeleonortega.gestionando.data.files.StorageAccess
import dev.edgardeleonortega.gestionando.i18n.tr
import dev.edgardeleonortega.gestionando.ui.common.countLabel
import dev.edgardeleonortega.gestionando.ui.files.FolderPickerDialog
import dev.edgardeleonortega.gestionando.ui.main.AccessRequest
import dev.edgardeleonortega.gestionando.ui.main.OperationBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface ReceiveState {
    data object Reading : ReceiveState
    data class Choosing(val files: List<IncomingFile>) : ReceiveState
    data object Saving : ReceiveState

    /** Show the message and close. */
    data class Finished(val message: String) : ReceiveState
}

/** Keeps the files and the state when the screen rotates. */
class ReceiveViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as GestionandoApp).container
    val operations = container.fileOperations
    val showHidden get() = container.settings.showHidden.value

    private val _state = MutableStateFlow<ReceiveState>(ReceiveState.Reading)
    val state: StateFlow<ReceiveState> = _state.asStateFlow()
    private var started = false

    init {
        viewModelScope.launch {
            operations.results.collect { result ->
                if (_state.value == ReceiveState.Saving) _state.value = ReceiveState.Finished(result.message)
            }
        }
    }

    fun read(intent: Intent) {
        if (started) return
        started = true
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) { IncomingFiles.from(getApplication(), intent) }
            _state.value = if (files.isEmpty()) ReceiveState.Finished(tr(R.string.receive_nothing)) else ReceiveState.Choosing(files)
        }
    }

    /** False if another operation is running; the folder can be chosen again when it ends. */
    fun save(files: List<IncomingFile>, folder: File): Boolean {
        if (!operations.save(files, folder)) return false
        _state.value = ReceiveState.Saving
        return true
    }
}

@Composable
fun ReceiveScreen(intent: Intent, onClose: () -> Unit, viewModel: ReceiveViewModel = viewModel()) {
    val context = LocalContext.current
    var hasAccess by remember { mutableStateOf(StorageAccess.hasAllFilesAccess(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hasAccess = StorageAccess.hasAllFilesAccess(context) }
    if (!hasAccess) {
        AccessRequest(onResult = { hasAccess = StorageAccess.hasAllFilesAccess(context) })
        return
    }

    val state by viewModel.state.collectAsStateWithLifecycle()
    val operation by viewModel.operations.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.read(intent) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.safeDrawingPadding().fillMaxSize(), contentAlignment = Alignment.Center) {
            when (val s = state) {
                ReceiveState.Reading -> CircularProgressIndicator()
                is ReceiveState.Choosing -> FolderPickerDialog(
                    sources = emptyList(),
                    cut = false,
                    start = null,
                    showHidden = viewModel.showHidden,
                    title = tr(R.string.receive_title),
                    subtitle = s.files.singleOrNull()?.name ?: countLabel(s.files.size),
                    confirm = tr(R.string.save_here),
                    onDismiss = onClose,
                    onPick = { folder ->
                        if (!viewModel.save(s.files, folder)) Toast.makeText(context, tr(R.string.op_busy), Toast.LENGTH_SHORT).show()
                    },
                )
                ReceiveState.Saving -> {
                    // Closing now would cut off the files; "Cancel" is the way out.
                    BackHandler {}
                    operation?.let { OperationBanner(it, onCancel = viewModel.operations::cancel, atBottomEdge = false) }
                }
                is ReceiveState.Finished -> LaunchedEffect(Unit) {
                    Toast.makeText(context.applicationContext, s.message, Toast.LENGTH_LONG).show()
                    onClose()
                }
            }
        }
    }
}
