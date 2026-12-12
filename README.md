# 🎄 YouTube 1080p Downloader — Xmas Snow Edition

An ad-free Android app built with **Kotlin**, **youtubedl-android** (`yt-dlp` + `ffmpeg` + `aria2c`), and **Media3 ExoPlayer** to download single YouTube videos, 6h+ livestreams, and selected playlist items directly to your phone's `Downloads/YouTubeDownloader/` folder — now redesigned in a cozy **Xmas Snow Edition** with animated snowfall, twinkling fairy lights, a cute Santa-hat app icon, and real YouTube video thumbnail previews.

---

## ✨ Xmas Snow Edition Showcase

| Cute Logo & Palette | Download Screen | My Folders | Xmas Cinema Player |
| :---: | :---: | :---: | :---: |
| <img src="docs/images/xmas-logo.png" width="210" alt="Xmas Snow Logo & Palette" /> | <img src="docs/images/download-screen.png" width="200" alt="Download Screen" /> | <img src="docs/images/folders-screen.png" width="200" alt="My Folders Screen" /> | <img src="docs/images/player-screen.png" width="200" alt="Xmas Cinema Player" /> |

---

## Features

### ❄️ Festive UX/UI & Visuals
- **Animated Winter Wonderland:** 60fps falling snow, rotating crystal snowflakes, soft bokeh orbs, snow-dusted pine trees, snowy hills, and a twinkling fairy lights garland (`XmasSnowBackgroundView`).
- **Cute Xmas Snow App Icon:** Custom adaptive vector icon (`ic_xmas_logo`) with a winter-night squircle, melting snow cap, tilted Santa hat, holly leaves, and download badge.
- **Real Video Thumbnails:** Playlist items fetch live YouTube thumbnails, and downloaded folders/videos display real `.mp4` frame previews (`ThumbnailLoader`).

### Tab 1: `Download`
- **Share to App:** Share any YouTube video from the YouTube app (or tap a YouTube link) and the link drops straight into the download box with **`Fetch Info`** already running.
- **1-Tap `Paste` Button:** Paste links from your clipboard with one tap.
- **Single Video & Playlist Selection:** Load any video or playlist with **`Fetch Info`**, preview thumbnails & durations, and check/uncheck individual videos or use **`Select All` / `Clear`**.
- **Live Per-Video Status:** Every row shows `Queued`, live `%`, `Retrying…`, `✓ Done`, `Failed` (with a **Retry** button) or `Already downloaded`.
- **Quality Selector:** Choose **`1080p`**, **`720p`**, **`2K (1440p)`**, or **`Best`** (merged cleanly into `.mp4` via `ffmpeg`).
- **Turbo Playlist Speed:** Playlist downloads run **2 videos at a time** (each with `aria2c` multi-connection), with a native `yt-dlp` retry if YouTube blocks the fast path.
- **Multi-Connection Single Videos (`aria2c`):** Up to 16 parallel connections per file, 8 concurrent fragments for DASH/HLS, and automatic retries for fast, resilient downloads.
- **Smart Download History:** Each folder keeps an archive in the app's private storage, so re-fetching a playlist skips videos you already have instead of downloading them again.
- **Background Downloads (Screen-Off Safe):** Runs in a Foreground Service with a live notification so long livestreams and playlists keep downloading when your screen is locked.
- **1-Tap `Update` Button:** Updates the built-in `yt-dlp` engine inside the app if YouTube changes its API.

### Tab 2: `My Folders`
- **Folder & Video Browser:** Browse downloaded playlist folders and `.mp4` files with real video frame previews, video counts, and file sizes.
- **Delete Manager:** Remove finished videos or whole folders directly from the app.

### Tab 3: `Settings`
- **Wi-Fi only:** Blocks downloads on mobile data and asks before continuing.
- **Picture-in-Picture:** Keeps the video playing in a floating window when you press Home (Android 8+).
- **Battery saver:** Pauses the animated snow to save battery.
- **Download log:** Every run writes a compact log (device, yt-dlp version, per-video start/error/retry result) to `Download/YouTubeDownloader/download-log.txt`. Tap **View download log** to read it in the app, or **Save / share download log** to send the `.txt` file anywhere (no adb needed).
- **Clear download history:** Makes already-downloaded videos downloadable again without deleting any files.

### Built-in YouTube-Style Player (`Xmas Cinema Mode`)
- **Hold anywhere → `❄ 2x Speed >>`** (release to return to `1x`).
- **Double-tap left / right → `<< -10s` / `+10s >>`**.
- **Swipe left up/down → Brightness %**; **Swipe right up/down → Volume %**.
- **Picture-in-Picture:** A PiP button in the top bar plus automatic floating playback on Home (can be turned off in Settings).
- **Fullscreen (`[ ]`) button:** Rotates to landscape big-screen mode and hides system bars.
- **Auto-Hide Controls:** Hides all buttons after 3 seconds of inactivity.
- **Resume Position & `Next >>`:** Remembers where you left off and automatically plays the next episode in the folder.

---

## How to Get the `.apk`
1. Open the **[Actions](../../actions)** tab on GitHub.
2. Click the latest green **Build Android APK** run.
3. Scroll to **Artifacts** and download **`youtube-downloader-apk`** (contains `app-debug.apk`).
4. Install `app-debug.apk` on your Android phone (Android 7.0–14).
