package com.padesco.downloader

data class QualityRow(
    val height: Int,
    val fps: Double?,
    val codec: String?,
    val bitrate: Double?,
    val size: Long?,
    val width: Int = 0
)

data class Entry(val title: String, val url: String)

data class Media(
    val type: String,
    val title: String,
    val platform: String = "",
    val thumbnail: String? = null,
    val duration: Double? = null,
    val qualities: List<Int> = emptyList(),
    val rows: List<QualityRow> = emptyList(),
    val hasAudio: Boolean = false,
    val audioCodec: String? = null,
    val audioBitrate: Double? = null,
    val audioSize: Long? = null,
    val mime: String = "",
    val size: Long? = null,
    val entries: List<Entry> = emptyList(),
    val preview: String? = null,
    val previewHeaders: Map<String, String> = emptyMap()
)

data class Choice(
    val kind: String = "video",
    val quality: Int? = null,
    val format: String = "original",
    val bitrate: String = "192"
)

data class JobRequest(
    val url: String,
    val media: Media,
    val choice: Choice,
    val urls: List<String>? = null
)

data class DownloadStatus(
    val state: String = "idle",
    val percent: Float = 0f,
    val message: String = "",
    val received: Long = 0L,
    val total: Long = 0L,
    val speed: Long = 0L,
    val quiet: Int = 0,
    val parts: List<Float> = emptyList()
)
