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
        val video = choice.kind == "video" && (choice.format == "mp4" || choice.format == "mkv" || choice.format == "avi" || choice.format == "original")
        val audio = choice.kind == "audio" && (choice.format == "original" || choice.format == "m4a" || choice.format == "opus" || choice.format == "mp3" || choice.format == "wav" || choice.format == "flac")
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
                    val m4a = bestAudio(audios.filter { it.format == MediaFormat.M4A })
                    val chosenVideo: VideoStream
                    val container: String
                    if (choice.format == "original") {
                        val allowed = if (choice.quality != null) videos.filter { it.height <= choice.quality } else videos
                        chosenVideo = allowed.maxWithOrNull(
                            compareBy<VideoStream>({ it.height }, { if (it.codec.orEmpty().startsWith("avc")) 1 else 0 }, { it.bitrate })
                        ) ?: return null
                        container = if (chosenVideo.format == MediaFormat.MPEG_4 && m4a != null) "mp4" else "mkv"
                    } else if (choice.format == "mp4") {
                        val pool = videos.filter { it.format == MediaFormat.MPEG_4 }
                        val preferred = pool.filter { it.codec.orEmpty().startsWith("avc") }.ifEmpty { pool }
                        chosenVideo = bestVideo(preferred, choice.quality) ?: return null
                        container = "mp4"
                    } else if (choice.format == "avi") {
                        val pool = videos.filter { it.format == MediaFormat.MPEG_4 }
                        val preferred = pool.filter { it.codec.orEmpty().startsWith("avc") }.ifEmpty { pool }
                        chosenVideo = bestVideo(preferred.ifEmpty { videos }, choice.quality) ?: return null
                        container = "avi"
                    } else {
                        chosenVideo = bestVideo(videos, choice.quality) ?: return null
                        container = "mkv"
                    }
                    val mp4 = container == "mp4"
                    val chosenAudio = (if (mp4) m4a else bestAudio(audios)) ?: return null
                    Trace.mark("Voie rapide : image " + chosenVideo.height + "p, son " + chosenAudio.averageBitrate + " kbit/s")
                    val v = grab(chosenVideo.content, folder, "v." + (chosenVideo.format?.suffix ?: "mp4"), shouldStop, update)
                    Trace.mark("Voie rapide : image telechargee")
                    val a = grab(chosenAudio.content, folder, "a." + (chosenAudio.format?.suffix ?: "m4a"), shouldStop, update)
                    Trace.mark("Voie rapide : son telecharge")
                    if (shouldStop()) throw CancellationException("arrêté")
                    update(100f, "Traitement du fichier...")
                    val out = File(folder, title + " [" + id + "] " + chosenVideo.height + "p." + container)
                    val args = ArrayList<String>()
                    args.addAll(listOf("-y", "-nostdin", "-loglevel", "error", "-i", v.absolutePath, "-i", a.absolutePath, "-map", "0:v:0", "-map", "1:a:0"))
                    if (container == "avi") args.addAll(listOf("-c:v", "mpeg4", "-q:v", "3", "-c:a", "libmp3lame", "-b:a", "192k")) else args.addAll(listOf("-c", "copy"))
                    if (mp4) args.addAll(listOf("-movflags", "+faststart"))
                    args.addAll(tags)
                    args.add(out.absolutePath)
                    ffmpeg(context, args)
                    v.delete()
                    a.delete()
                    Trace.mark("Voie rapide : assemblage termine")
                    return out
                }
                val chosen = (if (choice.format == "m4a") bestAudio(audios.filter { it.format == MediaFormat.M4A }) else if (choice.format == "opus") bestAudio(audios.filter { it.format == MediaFormat.WEBMA_OPUS }) else bestAudio(audios)) ?: return null
                Trace.mark("Voie rapide : son " + chosen.averageBitrate + " kbit/s")
                val encoder = when (choice.format) {
                    "mp3" -> listOf("-c:a", "libmp3lame", "-b:a", choice.bitrate + "k")
                    "wav" -> listOf("-c:a", "pcm_s16le")
                    "flac" -> listOf("-c:a", "flac")
                    "opus" -> listOf("-c:a", "copy")
                    else -> null
                }
                val extension = when (choice.format) { "mp3" -> "mp3"; "wav" -> "wav"; "flac" -> "flac"; "opus" -> "opus"; else -> "" }
                if (encoder != null) {
                    val a = grab(chosen.content, folder, "a." + (chosen.format?.suffix ?: "m4a"), shouldStop, update)
                    update(100f, "Traitement du fichier...")
                    val out = File(folder, title + " [" + id + "]" + (if (choice.format == "mp3") " " + choice.bitrate + "k" else "") + "." + extension)
                    val args = ArrayList<String>()
                    args.addAll(listOf("-y", "-nostdin", "-loglevel", "error", "-i", a.absolutePath, "-vn"))
                    args.addAll(encoder)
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
