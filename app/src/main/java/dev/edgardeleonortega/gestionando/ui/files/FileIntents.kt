package dev.edgardeleonortega.gestionando.ui.files

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.ReceiveActivity
import dev.edgardeleonortega.gestionando.i18n.tr
import java.io.File

object FileIntents {

    /** Android doesn't know these extensions. */
    private val EXTRA_TYPES = mapOf(
        "cbr" to "application/vnd.comicbook-rar",
        "cbz" to "application/vnd.comicbook+zip",
        "epub" to "application/epub+zip",
        "fb2" to "application/x-fictionbook+xml",
        "md" to "text/plain",
        "log" to "text/plain",
        "ini" to "text/plain",
        "conf" to "text/plain",
        "srt" to "text/plain",
        "apk" to "application/vnd.android.package-archive",
    )

    private fun contentUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    fun mimeType(file: File): String {
        val extension = file.extension.lowercase()
        return EXTRA_TYPES[extension] ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "*/*"
    }

    /** Returns false if there's no app for this file. */
    fun open(context: Context, file: File, choose: Boolean = false): Boolean = try {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(contentUri(context, file), mimeType(file))
            // write access so editors can save changes
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val target = if (choose) Intent.createChooser(intent, tr(R.string.open_with)) else intent
        context.startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: IllegalArgumentException) {
        false // path not covered by file_paths.xml
    } catch (e: SecurityException) {
        false // some default apps aren't exported
    }

    fun share(context: Context, files: List<File>): Boolean {
        val shareable = files.filter { it.isFile }
        if (shareable.isEmpty()) return false
        val uris = try {
            shareable.map { contentUri(context, it) }
        } catch (e: IllegalArgumentException) {
            return false
        }
        val types = shareable.map(::mimeType).distinct()
        val type = when {
            types.size == 1 -> types.first()
            types.all { it.startsWith("image/") } -> "image/*"
            types.all { it.startsWith("video/") } -> "video/*"
            types.all { it.startsWith("audio/") } -> "audio/*"
            else -> "*/*"
        }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // ClipData is what gives the other app read permission for every file.
        intent.clipData = ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        return try {
            val chooser = Intent.createChooser(intent, tr(R.string.share))
                // hide ourselves from the share menu
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, ReceiveActivity::class.java)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }
}
