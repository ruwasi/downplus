# DownPlus
Android app: paste a video link, download the file. Engine: yt-dlp via youtubedl-android (arm64-v8a).
Licence: GPLv3 (see LICENSE). Bundles youtubedl-android (GPLv3), yt-dlp (Unlicense), Python, QuickJS.
Build: `gradle assembleFullRelease assembleLiteRelease -PDP_STORE=/path/key.jks -PDP_PASS=... -PDP_ALIAS=...` (JDK 17, Android SDK 34, Gradle 8.7).
Use only for content you have the right to download. No DRM circumvention.
Editions: full (FFmpeg merge, 720p+ on YouTube, audio extraction) and lite (no FFmpeg, single-file streams).
Font: the repo stores Cairo as text (`app/fonts/Cairo.ttf.b64`); Gradle decodes it into the assets at build time, so no binary is needed in git.
