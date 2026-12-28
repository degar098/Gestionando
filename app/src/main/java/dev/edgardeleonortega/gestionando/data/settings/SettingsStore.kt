package dev.edgardeleonortega.gestionando.data.settings

import android.content.Context
import androidx.core.content.edit
import dev.edgardeleonortega.gestionando.data.files.SortField
import dev.edgardeleonortega.gestionando.data.files.SortOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** App settings in SharedPreferences, to avoid another dependency. */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _fileSort = MutableStateFlow(
        SortOrder(
            field = SortField.entries.firstOrNull { it.name == prefs.getString(KEY_SORT, null) } ?: SortField.NAME,
            ascending = prefs.getBoolean(KEY_SORT_ASC, true),
        ),
    )
    val fileSort: StateFlow<SortOrder> = _fileSort.asStateFlow()

    fun setFileSort(sort: SortOrder) {
        prefs.edit {
            putString(KEY_SORT, sort.field.name)
            putBoolean(KEY_SORT_ASC, sort.ascending)
        }
        _fileSort.value = sort
    }

    private val _showHidden = MutableStateFlow(prefs.getBoolean(KEY_SHOW_HIDDEN, false))

    /** Dot files and folders. */
    val showHidden: StateFlow<Boolean> = _showHidden.asStateFlow()

    fun setShowHidden(show: Boolean) {
        prefs.edit { putBoolean(KEY_SHOW_HIDDEN, show) }
        _showHidden.value = show
    }

    private val _gridView = MutableStateFlow(prefs.getBoolean(KEY_GRID, false))

    /** true = grid with big previews, false = list. */
    val gridView: StateFlow<Boolean> = _gridView.asStateFlow()

    fun setGridView(grid: Boolean) {
        prefs.edit { putBoolean(KEY_GRID, grid) }
        _gridView.value = grid
    }

    private val _favorites = MutableStateFlow(
        prefs.getString(KEY_FAVORITES, null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty(),
    )

    /** Paths of the folders pinned to the home, in the order they were added. */
    val favorites: StateFlow<List<String>> = _favorites.asStateFlow()

    fun setFavorite(folder: File, favorite: Boolean) {
        val path = folder.absolutePath
        saveFavorites(if (favorite) (_favorites.value + path).distinct() else _favorites.value - path)
    }

    /** Keeps favorites working after renaming [old] or a folder above them. */
    fun onRenamed(old: File, new: File) {
        val from = old.absolutePath
        val updated = _favorites.value.map { path ->
            if (path == from || path.startsWith(from + File.separator)) new.absolutePath + path.removePrefix(from) else path
        }
        if (updated != _favorites.value) saveFavorites(updated)
    }

    private fun saveFavorites(paths: List<String>) {
        prefs.edit { putString(KEY_FAVORITES, paths.joinToString("\n")) }
        _favorites.value = paths
    }

    /** Android's notification permission is asked for once, with the first long operation. */
    var askedNotifications: Boolean
        get() = prefs.getBoolean(KEY_ASKED_NOTIFICATIONS, false)
        set(value) = prefs.edit { putBoolean(KEY_ASKED_NOTIFICATIONS, value) }

    private companion object {
        const val KEY_SORT = "files_sort"
        const val KEY_SORT_ASC = "files_sort_asc"
        const val KEY_SHOW_HIDDEN = "files_show_hidden"
        const val KEY_GRID = "files_grid"
        const val KEY_FAVORITES = "favorite_folders"
        const val KEY_ASKED_NOTIFICATIONS = "asked_notifications"
    }
}
