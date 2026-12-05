package com.padesco.downloader

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore

data class Item(val uri: Uri, val name: String, val mime: String, val size: Long, val kind: String, val own: Boolean = true)

object Library {
    fun load(context: Context, phone: Boolean = false): List<Item> {
        val base = MediaStore.Files.getContentUri("external")
        val columns = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATA
        )
        val list = ArrayList<Item>()
        context.contentResolver.query(
            base,
            columns,
            if (phone) {
                MediaStore.MediaColumns.MIME_TYPE + " LIKE ? OR " + MediaStore.MediaColumns.MIME_TYPE + " LIKE ?"
            } else {
                MediaStore.MediaColumns.DATA + " LIKE ?"
            },
            if (phone) arrayOf("video/%", "audio/%") else arrayOf("%/Download/PADESCO Downloader/%"),
            MediaStore.MediaColumns.DATE_ADDED + " DESC"
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val mime = cursor.getString(2) ?: continue
                val path = cursor.getString(4) ?: ""
                val own = path.contains("/Download/PADESCO Downloader/")
                val kind = when {
                    !own && mime.startsWith("audio/") -> "audio"
                    !own -> "video"
                    path.contains("/Videos/") -> "video"
                    path.contains("/Audios/") -> "audio"
                    path.contains("/Images/") -> "image"
                    else -> "file"
                }
                list.add(
                    Item(
                        ContentUris.withAppendedId(base, cursor.getLong(0)),
                        cursor.getString(1) ?: "fichier",
                        mime,
                        cursor.getLong(3),
                        kind,
                        own
                    )
                )
            }
        }
        return list
    }

    fun share(context: Context, item: Item): Boolean = open(
        context,
        Intent(Intent.ACTION_SEND)
            .setType(item.mime)
            .putExtra(Intent.EXTRA_STREAM, item.uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        "Envoyer"
    )

    fun edit(context: Context, item: Item): Boolean = open(
        context,
        Intent(Intent.ACTION_EDIT)
            .setDataAndType(item.uri, item.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION),
        "Modifier avec"
    )

    fun show(context: Context, item: Item): Boolean = open(
        context,
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(item.uri, item.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        "Ouvrir avec"
    )

    private fun open(context: Context, intent: Intent, title: String): Boolean = try {
        context.startActivity(Intent.createChooser(intent, title))
        true
    } catch (e: Exception) {
        false
    }

    fun rename(context: Context, item: Item, name: String): Boolean = try {
        val extension = item.name.substringAfterLast('.', "")
        val clean = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim(' ', '.')
        val full = if (extension.isEmpty()) clean else "$clean.$extension"
        val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, full) }
        clean.isNotEmpty() && context.contentResolver.update(item.uri, values, null, null) > 0
    } catch (e: Exception) {
        false
    }

    fun delete(context: Context, item: Item): Boolean = try {
        context.contentResolver.delete(item.uri, null, null) > 0
    } catch (e: Exception) {
        false
    }
}
