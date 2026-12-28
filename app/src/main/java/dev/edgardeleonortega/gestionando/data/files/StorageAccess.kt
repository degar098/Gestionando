package dev.edgardeleonortega.gestionando.data.files

import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.i18n.tr
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.io.File

data class StorageVolumeInfo(
    val name: String,
    val root: File,
    val totalBytes: Long,
    val freeBytes: Long,
    val removable: Boolean,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
}

object StorageAccess {

    /** Android 11+: "All files access". Android 8-10: the regular storage permission. */
    fun hasAllFilesAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    /** Android 11+ grants it in Settings; older versions use the normal dialog. */
    val usesSettingsScreen: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun settingsIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val specific = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                .setData(Uri.parse("package:${context.packageName}"))
            if (specific.resolveActivity(context.packageManager) != null) return specific
            return Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        }
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:${context.packageName}"))
    }

    const val LEGACY_PERMISSION = Manifest.permission.WRITE_EXTERNAL_STORAGE

    /** Internal storage plus mounted SD cards. */
    fun volumes(context: Context): List<StorageVolumeInfo> {
        val storageManager = context.getSystemService(StorageManager::class.java)
        val primary = Environment.getExternalStorageDirectory()
        // getExternalFilesDirs returns one dir per volume (.../Android/data/<app>/files);
        // the root is everything before "/Android/".
        val roots = context.getExternalFilesDirs(null).filterNotNull()
            .mapNotNull { dir -> dir.absolutePath.substringBefore("/Android/").takeIf { it.isNotEmpty() }?.let(::File) }
            .ifEmpty { listOf(primary) }
            .distinctBy { it.absolutePath }
        return roots.mapNotNull { root ->
            val stat = runCatching { StatFs(root.absolutePath) }.getOrNull() ?: return@mapNotNull null
            val isPrimary = root.absolutePath == primary.absolutePath
            val description = storageManager?.getStorageVolume(root)?.getDescription(context)
            StorageVolumeInfo(
                name = if (isPrimary) tr(R.string.vol_internal) else description ?: tr(R.string.vol_sd),
                root = root,
                totalBytes = stat.totalBytes,
                freeBytes = stat.availableBytes,
                removable = !isPrimary,
            )
        }
    }

    fun volumeRoots(context: Context): List<File> = volumes(context).map { it.root }

    /** Common internal folders for the quick-access tiles. */
    fun shortcuts(): List<Pair<String, File>> {
        val root = Environment.getExternalStorageDirectory()
        return listOf(
            tr(R.string.dir_downloads) to Environment.DIRECTORY_DOWNLOADS,
            tr(R.string.dir_documents) to Environment.DIRECTORY_DOCUMENTS,
            tr(R.string.dir_camera) to Environment.DIRECTORY_DCIM,
            tr(R.string.dir_pictures) to Environment.DIRECTORY_PICTURES,
            tr(R.string.dir_music) to Environment.DIRECTORY_MUSIC,
            tr(R.string.dir_movies) to Environment.DIRECTORY_MOVIES,
        ).map { (label, dir) -> label to File(root, dir) }.filter { it.second.isDirectory }
    }
}
