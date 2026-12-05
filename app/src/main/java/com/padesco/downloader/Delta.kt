package com.padesco.downloader

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

object Delta {
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(262144)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun apply(old: File, patch: File, result: File) {
        val digest = MessageDigest.getInstance("SHA-256")
        DataInputStream(BufferedInputStream(GZIPInputStream(patch.inputStream()), 262144)).use { input ->
            val magic = ByteArray(5)
            input.readFully(magic)
            if (String(magic) != "PDLD1") throw IOException("correctif inconnu")
            val size = input.readLong()
            val expected = ByteArray(32)
            input.readFully(expected)
            if (size <= 0 || size > 600L * 1024 * 1024) throw IOException("correctif invalide")
            var written = 0L
            val buffer = ByteArray(262144)
            RandomAccessFile(old, "r").use { source ->
                FileOutputStream(result).use { output ->
                    while (true) {
                        val operation = input.readByte().toInt()
                        if (operation == 0) break
                        val offset = if (operation == 1) input.readLong() else 0L
                        var left = input.readInt()
                        if (left < 0 || written + left > size) throw IOException("correctif invalide")
                        if (operation == 1) source.seek(offset) else if (operation != 2) throw IOException("correctif invalide")
                        while (left > 0) {
                            val count = minOf(left, buffer.size)
                            if (operation == 1) source.readFully(buffer, 0, count) else input.readFully(buffer, 0, count)
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            left -= count
                            written += count
                        }
                    }
                }
            }
            if (written != size || !digest.digest().contentEquals(expected)) {
                result.delete()
                throw IOException("fichier reconstruit différent")
            }
        }
    }
}
