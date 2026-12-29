package dev.edgardeleonortega.gestionando.data.files

import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/** Categories and recents. Uses MediaStore because walking the whole storage takes too long. */
class FileCatalog(private val context: Context) {

    suspend fun byCategory(category: FileCategory): List<FileItem> {
        val extensions = FileCategory.extensionsOf(category).toList()
        if (extensions.isEmpty()) return emptyList()
        return query(
            selection = extensions.joinToString(" OR ") { "$PATH LIKE ?" },
            args = extensions.map { "%.$it" }.toTypedArray(),
            limit = Int.MAX_VALUE,
        )
    }

    suspend fun recent(limit: Int = MAX_RECENT): List<FileItem> =
        query(selection = null, args = null, limit = limit).sortedByDescending { it.lastModified }

    @Suppress("DEPRECATION") // we have all-files access, so paths are fine
    private suspend fun query(selection: String?, args: Array<String>?, limit: Int): List<FileItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<FileItem>()
        context.contentResolver.query(
            MediaStore.Files.getContentUri("external"),
            arrayOf(PATH),
            selection,
            args,
            "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC",
        )?.use { cursor ->
            while (items.size < limit && cursor.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val path = cursor.getString(0) ?: continue
                // Skips hidden files and anything inside a hidden folder, like the trash.
                if (path.contains("/.") || APP_DATA.any { path.contains(it) }) continue
                val file = File(path)
                // MediaStore also returns folders and files that are already gone.
                if (file.isFile) items += FileItem.of(file)
            }
        }
        items.distinctBy { it.path }
    }

    companion object {
        private const val PATH = "_data"
        const val MAX_RECENT = 200

        val APP_DATA = listOf("/Android/data/", "/Android/obb/")
    }
}
