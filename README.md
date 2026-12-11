# YouTube 1080p Downloader (Android APK)

Android app built with **Kotlin** + **youtubedl-android** (`yt-dlp` + `ffmpeg` bundled) to download single YouTube videos and selected playlist items in **1080p MP4** directly to `Downloads/YouTubeDownloader/` on your phone.

## How to Get the `.apk`
Because this Windows PC doesn't have Android Studio / Android SDK installed, you can build the `.apk` in **2 ways**:

1. **GitHub Actions (Easiest — no Android Studio needed):**
   - Push this folder (`D:\1.me\youtube-downloader-android`) to a GitHub repository.
   - Open the **Actions** tab on GitHub -> click **Build Android APK** -> download **`youtube-downloader-apk`** (`app-debug.apk`).
   - Transfer `app-debug.apk` to your phone and install it.

2. **Android Studio (Local):**
   - Open `D:\1.me\youtube-downloader-android` in Android Studio and click **Build -> Build APK(s)**.
