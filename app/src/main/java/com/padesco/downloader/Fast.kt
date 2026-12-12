package com.padesco.downloader

import android.content.Context
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.VideoStream

object Fast {
    private fun clean(text: String): String =
        text.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim(' ', '.').take(80).ifEmpty { "video" }

    private fun bestVideo(list: List<VideoStream>, limit: Int?): VideoStream? {
        val allowed = if (limit != null) list.filter { it.height <= limit } else list
        return allowed.maxWithOrNull(compareBy<VideoStream>({ it.height }, { it.bitrate }))
    }

    private fun bestAudio(list: List<AudioStream>): AudioStream? = list.maxByOrNull { it.averageBitrate }

    private fun ffmpeg(context: Context, args: List<String>) {
        val binary = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        val packages = File(context.noBackupFilesDir, "youtubedl-android/packages")
        val libs = listOf("python", "ffmpeg", "aria2c").joinToString(":") { File(packages, "$it/usr/lib").absolutePath }
        val builder = ProcessBuilder(listOf(binary.absolutePath) + args)
        builder.redirectErrorStream(true)
        builder.environment()["LD_LIBRARY_PATH"] = libs
        val process = builder.start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        val code = process.waitFor()
        if (code != 0) throw IOException("ffmpeg " + code + " " + output.takeLast(200))
    }

    private fun grab(source: String, folder: File, name: String, shouldStop: () -> Boolean, update: (Float, String) -> Unit): File {
        val part = Direct.download(source, folder, name, shouldStop, emptyMap()) { value -> update(value, "Téléchargement") }
        val target = File(folder, name)
        if (!part.renameTo(target)) throw IOException("fichier illisible")
        return target
    }

    fun fetch(context: Context, url: String, choice: Choice, folder: File, shouldStop: () -> Boolean, update: (Float, String) -> Unit): File? {
        val id = youtubeId(url) ?: return null
        val video = choice.kind == "video" && (choice.format == "mp4" || choice.format == "mkv")
        val audio = choice.kind == "audio" && (choice.format == "original" || choice.format == "m4a" || choice.format == "mp3")
        if (!video && !audio) return null
        Trace.mark("Voie rapide : debut")
        try {
            Tube.prepare()
            val info = StreamInfo.getInfo("https://www.youtube.com/watch?v=$id")
            Trace.mark("Voie rapide : liens obtenus")
            val audios = info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.startsWith("http") }
            val videos = info.videoOnlyStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.startsWith("http") }
            val title = clean(info.name)
            val tags = listOf("-metadata", "title=" + info.name, "-metadata", "artist=" + (info.uploaderName ?: ""))
            Direct.forceSplit = true
            try {
                if (video) {
                    val mp4 = choice.format == "mp4"
                    val pool = if (mp4) videos.filter { it.format == MediaFormat.MPEG_4 } else videos
                    val preferred = if (mp4) pool.filter { it.codec.orEmpty().startsWith("avc") }.ifEmpty { pool } else pool
                    val chosenVideo = bestVideo(preferred, choice.quality) ?: return null
                    val chosenAudio = (if (mp4) bestAudio(audios.filter { it.format == MediaFormat.M4A }) else bestAudio(audios)) ?: return null
                    Trace.mark("Voie rapide : image " + chosenVideo.height + "p, son " + chosenAudio.averageBitrate + " kbit/s")
                    val v = grab(chosenVideo.content, folder, "v." + (chosenVideo.format?.suffix ?: "mp4"), shouldStop, update)
                    Trace.mark("Voie rapide : image telechargee")
                    val a = grab(chosenAudio.content, folder, "a." + (chosenAudio.format?.suffix ?: "m4a"), shouldStop, update)
                    Trace.mark("Voie rapide : son telecharge")
                    if (shouldStop()) throw CancellationException("arrêté")
                    update(100f, "Traitement du fichier...")
                    val out = File(folder, title + " [" + id + "] " + chosenVideo.height + "p." + choice.format)
                    val args = ArrayList<String>()
                    args.addAll(listOf("-y", "-nostdin", "-loglevel", "error", "-i", v.absolutePath, "-i", a.absolutePath, "-map", "0:v:0", "-map", "1:a:0", "-c", "copy"))
                    if (mp4) args.addAll(listOf("-movflags", "+faststart"))
                    args.addAll(tags)
                    args.add(out.absolutePath)
                    ffmpeg(context, args)
                    v.delete()
                    a.delete()
                    Trace.mark("Voie rapide : assemblage termine")
                    return out
                }
                val chosen = (if (choice.format == "m4a") bestAudio(audios.filter { it.format == MediaFormat.M4A }) else bestAudio(audios)) ?: return null
                Trace.mark("Voie rapide : son " + chosen.averageBitrate + " kbit/s")
                if (choice.format == "mp3") {
                    val a = grab(chosen.content, folder, "a." + (chosen.format?.suffix ?: "m4a"), shouldStop, update)
                    update(100f, "Traitement du fichier...")
                    val out = File(folder, title + " [" + id + "] " + choice.bitrate + "k.mp3")
                    val args = ArrayList<String>()
                    args.addAll(listOf("-y", "-nostdin", "-loglevel", "error", "-i", a.absolutePath, "-vn", "-c:a", "libmp3lame", "-b:a", choice.bitrate + "k"))
                    args.addAll(tags)
                    args.add(out.absolutePath)
                    ffmpeg(context, args)
                    a.delete()
                    Trace.mark("Voie rapide : conversion terminee")
                    return out
                }
                val suffix = chosen.format?.suffix ?: "m4a"
                val file = grab(chosen.content, folder, "a.$suffix", shouldStop, update)
                val out = File(folder, title + " [" + id + "]." + suffix)
                if (!file.renameTo(out)) throw IOException("fichier illisible")
                Trace.mark("Voie rapide : son termine")
                return out
            } finally {
                Direct.forceSplit = false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Trace.mark("Voie rapide : echec " + e.javaClass.simpleName + " " + (e.message ?: "").take(120))
        } catch (e: LinkageError) {
            Trace.mark("Voie rapide : echec " + e.javaClass.simpleName)
        }
        folder.listFiles()?.forEach { it.delete() }
        Meter.reset()
        return null
    }
}
