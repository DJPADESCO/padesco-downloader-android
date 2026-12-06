package com.padesco.downloader

import android.content.Context
import java.io.File

object Maintenance {
    private fun size(file: File): Long =
        if (file.isFile) file.length() else file.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private fun format(bytes: Long): String = when {
        bytes >= 1048576L -> "%.1f Mo".format(bytes / 1048576.0)
        bytes >= 1024L -> (bytes / 1024L).toString() + " Ko"
        else -> bytes.toString() + " o"
    }

    // Vide le cache de l'application (fichiers temporaires). Ne touche pas aux téléchargements ni aux réglages.
    fun clearCache(context: Context): String {
        var total = 0L
        listOfNotNull(context.cacheDir, context.externalCacheDir).forEach { dir ->
            dir.listFiles()?.forEach { file ->
                total += size(file)
                file.deleteRecursively()
            }
        }
        return format(total)
    }
}
