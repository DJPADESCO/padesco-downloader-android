import json
import os

import yt_dlp


def analyze(url):
    options = {
        "quiet": True,
        "no_warnings": True,
        "skip_download": True,
        "noplaylist": True,
        "cachedir": False,
        "socket_timeout": 20,
    }
    with yt_dlp.YoutubeDL(options) as downloader:
        info = downloader.extract_info(url, download=False)
    formats = info.get("formats") or []
    heights = sorted(
        {f["height"] for f in formats if f.get("height") and f.get("vcodec") != "none"},
        reverse=True,
    )
    return json.dumps({
        "title": info.get("title") or "Sans titre",
        "platform": info.get("extractor_key"),
        "duration": info.get("duration"),
        "qualities": heights,
    })


def download_audio(url, folder, callback):
    def on_progress(data):
        if data["status"] != "downloading":
            return
        total = data.get("total_bytes") or data.get("total_bytes_estimate")
        if total:
            callback.onProgress(round(data.get("downloaded_bytes", 0) * 100 / total, 1))

    options = {
        "quiet": True,
        "no_warnings": True,
        "noprogress": True,
        "noplaylist": True,
        "windowsfilenames": True,
        "cachedir": False,
        "socket_timeout": 20,
        "format": "bestaudio[ext=m4a]/bestaudio/best",
        "outtmpl": os.path.join(folder, "%(title).80B [%(id)s].%(ext)s"),
        "progress_hooks": [on_progress],
    }
    with yt_dlp.YoutubeDL(options) as downloader:
        info = downloader.extract_info(url, download=True)
    done = info.get("requested_downloads") or [{}]
    path = done[0].get("filepath")
    if not path or not os.path.isfile(path):
        raise RuntimeError("fichier final introuvable")
    return path
