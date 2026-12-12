package com.padesco.downloader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.MimeTypeMap
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.CancellationException

object Worker {
    @Volatile
    private var current: String? = null

    fun cancelCurrent() {
        current?.let { YoutubeDL.getInstance().destroyProcessById(it) }
    }

    fun perform(context: Context, request: JobRequest, shouldStop: () -> Boolean, update: (Float, String) -> Unit): String {
        Engine.ensureInit(context)
        val media = request.media
        val choice = request.choice
        val urls = request.urls
        return when {
            media.type == "file" -> {
                val folder = if (choice.kind == "image") "Images" else "Documents"
                direct(context, request.url, media.title, media.mime, choice, folder, shouldStop, update)
            }
            choice.kind == "image" -> thumbnail(context, request, shouldStop, update)
            urls != null -> playlist(context, urls, choice, shouldStop, update)
            else -> single(context, request.url, choice, shouldStop, update)
        }
    }

    private fun single(context: Context, url: String, choice: Choice, shouldStop: () -> Boolean, update: (Float, String) -> Unit): String {
        val folder = tempFolder(context, tag(url, choice))
        val file = fetch(context, url, choice, folder, "", shouldStop, update)
        val shown = Saver.save(context, file, subfolder(choice.kind), file.name)
        folder.deleteRecursively()
        return shown
    }

    private fun playlist(context: Context, urls: List<String>, choice: Choice, shouldStop: () -> Boolean, update: (Float, String) -> Unit): String {
        var done = 0
        val failed = mutableListOf<Int>()
        val already = JobStore.doneUrls(context)
        urls.forEachIndexed { index, link ->
            if (shouldStop()) throw CancellationException("arrêté")
            if (link in already) {
                done += 1
                return@forEachIndexed
            }
            val folder = tempFolder(context, tag(link, choice))
            try {
                val file = fetch(context, link, choice, folder, " ${index + 1}/${urls.size}", shouldStop, update)
                Saver.save(context, file, subfolder(choice.kind), file.name)
                JobStore.markDone(context, link)
                folder.deleteRecursively()
                done += 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (shouldStop()) throw CancellationException("arrêté")
                failed.add(index + 1)
            }
        }
        if (done == 0) throw IllegalStateException("Aucun élément n'a pu être téléchargé.")
        if (failed.isNotEmpty()) throw IllegalStateException("$done sur ${urls.size} élément(s) téléchargé(s). Éléments en erreur : ${failed.joinToString(", ")}.")
        return "$done sur ${urls.size} élément(s)"
    }

    private fun fetch(context: Context, url: String, choice: Choice, folder: File, prefix: String, shouldStop: () -> Boolean, update: (Float, String) -> Unit): File {
        val id = "p" + System.nanoTime()
        current = id
        try {
            Meter.reset()
            Trace.mark("Telechargement : debut (parties : " + Engine.parts + ")")
            val quick = Fast.fetch(context, url, choice, folder, shouldStop) { value, text -> update(value, text + prefix) }
            if (quick != null) return quick
            if (Engine.parts) {
                try {
                    Engine.prefetch(url, choice, folder, shouldStop) { update(it, "Téléchargement$prefix") }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Trace.mark("Mode en parties echoue : " + e.javaClass.simpleName + " " + (e.message ?: "").take(80))
                    folder.listFiles()?.forEach { it.delete() }
                    Meter.reset()
                }
            }
            if (shouldStop()) throw CancellationException("arrêté")
            return Engine.downloadItem(url, choice, folder, id) { progress, label ->
                if (label.isNotEmpty()) {
                    update(100f, label + prefix)
                } else if (progress >= 0f) {
                    update(progress, "Téléchargement$prefix")
                }
            }
        } catch (e: Exception) {
            if (shouldStop()) throw CancellationException("arrêté")
            throw e
        } finally {
            current = null
        }
    }

    private fun direct(context: Context, source: String, title: String, mime: String, choice: Choice, subfolder: String, shouldStop: () -> Boolean, update: (Float, String) -> Unit): String {
        val fromName = title.substringAfterLast('.', "").lowercase()
        val fromMime = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
        val extension = "." + (fromName.ifEmpty { fromMime }).replace(Regex("[^a-z0-9]"), "").take(10).ifEmpty { "bin" }
        val stem = sanitize(if (title.contains('.')) title.substringBeforeLast('.') else title)
        return directFetch(context, source, stem, extension, choice, subfolder, shouldStop, update)
    }

    private fun thumbnail(context: Context, request: JobRequest, shouldStop: () -> Boolean, update: (Float, String) -> Unit): String {
        val source = request.media.thumbnail ?: throw IllegalStateException("Aucune image disponible pour ce lien.")
        val type = Direct.probe(source)?.mime ?: "image/jpeg"
        val extension = "." + (MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "jpg")
        val stem = sanitize(request.media.title.take(60))
        return directFetch(context, source, stem, extension, request.choice, "Images", shouldStop, update)
    }

    private fun directFetch(context: Context, source: String, stem: String, extension: String, choice: Choice, subfolder: String, shouldStop: () -> Boolean, update: (Float, String) -> Unit): String {
        val folder = tempFolder(context, tag(source, choice))
        val part = Direct.download(source, folder, stem + extension, shouldStop) { update(it, "Téléchargement") }
        val wanted = if (choice.format == "jpg" || choice.format == "png") "." + choice.format else extension
        val convert = wanted != extension && !(wanted == ".jpg" && extension == ".jpeg")
        val ready = File(folder, stem + wanted)
        if (convert) {
            update(100f, "Conversion de l'image...")
            val bitmap = BitmapFactory.decodeFile(part.absolutePath) ?: throw IOException("image illisible")
            FileOutputStream(ready).use { output ->
                val format = if (wanted == ".png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                bitmap.compress(format, 95, output)
            }
            bitmap.recycle()
            part.delete()
        } else {
            part.renameTo(ready)
        }
        val shown = Saver.save(context, ready, subfolder, ready.name)
        folder.deleteRecursively()
        return shown
    }

    private fun tag(url: String, choice: Choice): String =
        "t" + Integer.toHexString(url.hashCode()) + "_" + choice.kind + "_" + choice.format + "_" + (choice.quality ?: 0) + "_" + choice.bitrate

    private fun tempFolder(context: Context, tag: String): File {
        val root = File(context.getExternalFilesDir(null) ?: context.filesDir, "tmp")
        return File(root, tag).apply { mkdirs() }
    }

    private fun subfolder(kind: String): String = when (kind) {
        "video" -> "Videos"
        "audio" -> "Audios"
        "image" -> "Images"
        else -> "Documents"
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim(' ', '.').take(150).ifEmpty { "fichier" }
}
