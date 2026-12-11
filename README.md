# YouTube 1080p Downloader (Android APK)

An ad-free Android app built with **Kotlin**, **youtubedl-android** (`yt-dlp` + `ffmpeg` + `aria2c`), and **Media3 ExoPlayer** to download single YouTube videos, 6h+ livestreams, and selected playlist items directly to your phone's `Downloads/YouTubeDownloader/` folder.

![YouTube 1080p Downloader UI Showcase](docs/ui-showcase.jpg)

## Features

### Tab 1: `Download`
- **1-Tap `Paste` Button:** Paste links from your clipboard with one tap.
- **Single Video & Playlist Selection:** Load any video or playlist with **`Fetch Info`**, then check/uncheck individual videos or use **`Select All` / `Clear All`**.
- **Quality Selector:** Choose **`1080p`**, **`720p`**, **`2K (1440p)`**, or **`Best`** (merged cleanly into `.mp4` via `ffmpeg`).
- **8-Connection Turbo Speed (`aria2c`):** Multi-connection downloading + 4 concurrent fragments + automatic retries for fast downloads.
- **Background Downloads (Screen-Off Safe):** Runs in a Foreground Service with a live notification so long livestreams and playlists keep downloading when your screen is locked.
- **1-Tap `Update` Button:** Updates the built-in `yt-dlp` engine inside the app if YouTube changes its API.

### Tab 2: `My Folders`
- **Folder & Video Browser:** Browse downloaded playlist folders and `.mp4` files with video counts and file sizes.
- **Delete Manager:** Remove finished videos or whole folders directly from the app.

### Built-in YouTube-Style Player
- **Hold anywhere -> `2x Speed >>`** (release to return to `1x`).
- **Double-tap left / right -> `<< -10s` / `+10s >>`**.
- **Swipe left up/down -> Brightness %**; **Swipe right up/down -> Volume %**.
- **Fullscreen (`[ ]`) button:** Rotates to landscape big-screen mode and hides system bars.
- **Auto-Hide Controls:** Hides all buttons after 3 seconds of inactivity.
- **Resume Position & `Next >>`:** Remembers where you left off and automatically plays the next episode in the folder.

## How to Get the `.apk`
1. Open the **[Actions](../../actions)** tab on GitHub.
2. Click the latest green **Build Android APK** run.
3. Scroll to **Artifacts** and download **`youtube-downloader-apk`** (contains `app-debug.apk`).
4. Install `app-debug.apk` on your Android phone (designed and tested for **OPPO Find X6** / Android 7.0–14).
