# YouTube 1080p CLI Downloader

Lightweight command-line tool to download YouTube single videos and selected playlist videos in **1080p MP4** using `yt-dlp` and `ffmpeg`.

## Usage (CMD or PowerShell)

### 1. Interactive mode
```cmd
cd D:\1.me\youtube-downloader
ytdl
```
Paste any YouTube video or playlist URL when prompted.

### 2. Pass URL directly
**Single video:**
```cmd
ytdl "https://www.youtube.com/watch?v=VIDEO_ID"
```

**Playlist (interactive selection):**
```cmd
ytdl "https://youtube.com/playlist?list=PLF672jnXMIqxrfaGiV5B2iT28mKaT7xAk&si=3-OhdIU3DwblEqn5"
```
When the numbered list appears, enter:
- `all` — download all videos
- `1,3,5-8` — download specific videos or ranges
- `q` — quit without downloading

**Playlist (non-interactive):**
```cmd
ytdl "PLAYLIST_URL" --select "1,3-5"
```

### Options
- `-o, --out <folder>` — custom download directory (default: `D:\1.me\youtube-downloader\downloads\`)
- `-s, --select <spec>` — pre-select playlist items (`all` or `1,3,5-8`)
- `-q, --quiet` — minimal terminal output
