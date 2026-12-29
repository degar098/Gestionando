package dev.edgardeleonortega.gestionando.data.files

import android.os.ParcelFileDescriptor
import me.zhanghai.android.libarchive.Archive
import java.io.File

/**
 * Reads the data of the current libarchive entry.
 *
 * Don't switch this to Archive.readData: it fails with "Unsupported block header size" on some
 * solid RAR5 files (a 170 MB CBR that WinRAR opens fine). archive_read_data_into_fd works.
 */
object ArchiveData {

    fun writeTo(archive: Long, file: File) {
        try {
            ParcelFileDescriptor.open(
                file,
                ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE,
            ).use { Archive.readDataIntoFd(archive, it.fd) }
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
    }

    fun readBytes(archive: Long, scratchDir: File): ByteArray {
        val temp = File.createTempFile("entry", null, scratchDir)
        try {
            writeTo(archive, temp)
            return temp.readBytes()
        } finally {
            temp.delete()
        }
    }
}
