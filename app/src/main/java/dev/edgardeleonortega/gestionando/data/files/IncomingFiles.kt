package dev.edgardeleonortega.gestionando.data.files

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.IntentCompat
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.i18n.tr
import java.io.InputStream

/** [size] is -1 if the other app doesn't say. */
class IncomingFile(val name: String, val size: Long, val open: () -> InputStream?)

/** Gets the files out of a share intent. Don't trust anything in it. */
object IncomingFiles {

    /** Queries the other app, so call it off the main thread. */
    fun from(context: Context, intent: Intent): List<IncomingFile> {
        val files = uris(intent).distinct().filter { isForeign(context, it) }.map { describe(context, it) }
        return files.ifEmpty { listOfNotNull(text(intent)) }
    }

    private fun uris(intent: Intent): List<Uri> = try {
        when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.filterNotNull().orEmpty()
            else -> emptyList()
        }
    } catch (e: RuntimeException) {
        emptyList() // broken extras
    }

    /** Rejects file:// and our own provider, they could be used to read private files. */
    private fun isForeign(context: Context, uri: Uri): Boolean =
        uri.scheme == ContentResolver.SCHEME_CONTENT &&
            uri.authority.orEmpty().substringAfterLast('@') != "${context.packageName}.files"

    private fun describe(context: Context, uri: Uri): IncomingFile {
        val resolver = context.applicationContext.contentResolver
        var name: String? = null
        var size = -1L
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameColumn >= 0) name = cursor.getString(nameColumn)
                    if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn).coerceAtLeast(-1)
                }
            }
        } catch (e: Exception) {
            // Not a problem, we have defaults for both.
        }
        val type = try {
            resolver.getType(uri)
        } catch (e: Exception) {
            null
        }
        var safe = FileOps.safeName(name ?: uri.lastPathSegment.orEmpty().substringAfterLast('/'), tr(R.string.receive_unnamed))
        if (!safe.contains('.')) {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(type)?.let { safe += ".$it" }
        }
        return IncomingFile(safe, size) { resolver.openInputStream(uri) }
    }

    /** Shared text or links become a .txt. */
    private fun text(intent: Intent): IncomingFile? {
        if (intent.action != Intent.ACTION_SEND) return null
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() } ?: return null
        val title = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty().take(80)
        val bytes = text.toByteArray()
        return IncomingFile(FileOps.safeName(title, tr(R.string.receive_text_name)) + ".txt", bytes.size.toLong()) { bytes.inputStream() }
    }
}
