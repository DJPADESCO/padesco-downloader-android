package com.padesco.downloader

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException

object Saver {
    fun save(context: Context, source: File, subfolder: String, displayName: String): String {
        val extension = displayName.substringAfterLast('.', "").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
        val relative = "Download/PADESCO Downloader/$subfolder"
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("enregistrement impossible")
            try {
                val output = resolver.openOutputStream(uri) ?: throw IOException("écriture impossible")
                output.use { out ->
                    source.inputStream().use { input -> input.copyTo(out, 262144) }
                }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            val published = File(downloads, "PADESCO Downloader/$subfolder/$displayName")
            if (published.exists()) {
                MediaScannerConnection.scanFile(context, arrayOf(published.absolutePath), arrayOf(mime), null)
            }
        } else {
            val folder = File(downloads, "PADESCO Downloader/$subfolder")
            folder.mkdirs()
            val stem = displayName.substringBeforeLast('.', displayName)
            var target = File(folder, displayName)
            var counter = 1
            while (target.exists()) {
                target = File(folder, if (extension.isEmpty()) "$stem ($counter)" else "$stem ($counter).$extension")
                counter += 1
            }
            source.copyTo(target)
            MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf(mime), null)
        }
        Bonus.count(context, source.length())
        return "$relative/$displayName"
    }
}
