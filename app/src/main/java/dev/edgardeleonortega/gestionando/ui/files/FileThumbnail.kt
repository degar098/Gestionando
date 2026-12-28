package dev.edgardeleonortega.gestionando.ui.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.media.ThumbnailUtils
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.edgardeleonortega.gestionando.data.files.FileCategory
import dev.edgardeleonortega.gestionando.data.files.FileItem
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import dev.edgardeleonortega.gestionando.ui.icons.PixelIcon as Icon

/** Preview when possible, otherwise a type icon. [modifier] sets the size; 44 dp by default. */
@Composable
fun FileThumbnail(item: FileItem, modifier: Modifier = Modifier.size(44.dp), iconSize: Dp = 26.dp) {
    val box = modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
    val image = if (Thumbnails.supports(item)) {
        val context = LocalContext.current
        val loaded by produceState(Thumbnails.cached(item), item.path, item.lastModified) {
            if (value == null) value = Thumbnails.load(context, item)
        }
        loaded
    } else {
        null
    }
    Box(box, contentAlignment = Alignment.Center) {
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(item.icon(), contentDescription = null, modifier = Modifier.size(iconSize))
        }
    }
}

/** By format when there's an icon for it (PDF, Word, comics...), otherwise by category. */
private fun FileItem.icon(): ImageVector = when (extension) {
    "pdf" -> PixelIcons.FormatPdf
    "epub", "mobi", "azw3" -> PixelIcons.FormatEpub
    "fb2" -> PixelIcons.FormatFb2
    "txt", "md" -> PixelIcons.FormatTxt
    "doc", "docx", "odt", "rtf" -> PixelIcons.FormatDoc
    "xls", "xlsx", "ods", "csv" -> PixelIcons.FormatXls
    "ppt", "pptx", "odp" -> PixelIcons.FormatPpt
    "cbr" -> PixelIcons.FormatCbr
    "cbz" -> PixelIcons.FormatCbz
    else -> category.icon()
}

fun FileCategory.icon(): ImageVector = when (this) {
    FileCategory.FOLDER -> PixelIcons.Folder
    FileCategory.IMAGE -> PixelIcons.Image
    FileCategory.VIDEO -> PixelIcons.Movie
    FileCategory.AUDIO -> PixelIcons.Music
    FileCategory.DOCUMENT -> PixelIcons.Document
    FileCategory.APK -> PixelIcons.Android
    FileCategory.ARCHIVE -> PixelIcons.Box
    FileCategory.OTHER -> PixelIcons.File
}

/** Photo, video, PDF and APK icon previews, cached in memory. */
private object Thumbnails {
    private const val SIZE_PX = 256
    private val cache = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    /** A few at a time, so scrolling fast through a big folder stays smooth. */
    private val loads = Semaphore(permits = 4)

    fun supports(item: FileItem): Boolean =
        item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO || item.category == FileCategory.APK || item.extension == "pdf"

    private fun key(item: FileItem) = "${item.path}@${item.lastModified}"

    fun cached(item: FileItem): ImageBitmap? = cache.get(key(item))

    /** Cancelled while waiting if the item scrolls away. */
    suspend fun load(context: Context, item: FileItem): ImageBitmap? = loads.withPermit {
        withContext(Dispatchers.IO) {
            val bitmap = try {
                when (item.category) {
                    FileCategory.IMAGE -> image(item.file)
                    FileCategory.VIDEO -> video(item.file)
                    FileCategory.APK -> apkIcon(context, item.file)
                    else -> pdf(item.file)
                }
            } catch (e: Exception) {
                null
            } catch (e: OutOfMemoryError) {
                null
            }
            bitmap?.asImageBitmap()?.also { cache.put(key(item), it) }
        }
    }

    /** First page, on white (PDF pages are transparent). */
    private fun pdf(file: File): Bitmap? =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                renderer.openPage(0).use { page ->
                    val height = (SIZE_PX.toLong() * page.height / page.width).coerceIn(1, SIZE_PX * 2L).toInt()
                    val bitmap = Bitmap.createBitmap(SIZE_PX, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }

    private fun image(file: File): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return ThumbnailUtils.createImageThumbnail(file, Size(SIZE_PX, SIZE_PX), null)
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= SIZE_PX && bounds.outHeight / (sample * 2) >= SIZE_PX) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    @Suppress("DEPRECATION")
    private fun video(file: File): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ThumbnailUtils.createVideoThumbnail(file, Size(SIZE_PX, SIZE_PX), null)
        } else {
            ThumbnailUtils.createVideoThumbnail(file.absolutePath, android.provider.MediaStore.Video.Thumbnails.MINI_KIND)
        }

    private fun apkIcon(context: Context, file: File): Bitmap? {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(file.absolutePath, 0) ?: return null
        val app = info.applicationInfo ?: return null
        app.sourceDir = file.absolutePath
        app.publicSourceDir = file.absolutePath
        return app.loadIcon(pm).toBitmap(SIZE_PX / 2, SIZE_PX / 2)
    }
}
