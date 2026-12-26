# PlexBook

**PlexBook** is a lightweight, native non-DRM audiobook player built with Kotlin Multiplatform and Jetpack Compose that streams directly from your Plex Media Server or plays local audio files on your device. This is a third-party client and has no direct association with Plex Media Server or the official Plex clients. It was created because while Plex supports M4B playback, it treats them as a single file—PlexBook gives you full chapter control, progress tracking, offline downloads, and audiobook-focused ergonomics.

NOTE: PlexBook can not play or handle any items encoded with DRM such as those from Audible. I **do not** support piracy and encourage everyone to keep paying authors for their work so they can continue providing us with entertainment.

---

## 📥 How to Download

Download the latest pre-compiled Android APK (`PlexBook-v<version>.apk` or `PlexBook-debug.apk`) directly from our official GitHub Releases:

👉 **[Download Latest PlexBook Release](https://github.com/cclark31415/plexbook/releases/latest)**

*Every release includes the ready-to-install APK files under the **Assets** section.*

---

## 📱 How to Install on My Android Phone

To install (sideload) the `.apk` file directly on your Android phone or tablet:

1. **Download the APK:** Open the download link above in Chrome or your preferred mobile browser on your Android device and download `PlexBook-v2.4.0.apk` (or `PlexBook-debug.apk`).
2. **Allow Installation from Unknown Sources:**
   - When you tap the downloaded `.apk` file, Android will prompt you to allow installing apps from your browser or file manager.
   - Follow the prompt to toggle **"Allow from this source"** for your browser/file manager.
3. **Complete Installation:** Tap **Install** when prompted by Android, then tap **Open** to launch PlexBook!

For official step-by-step guidance from Google on managing permissions and sideloading apps on Android:
- 📖 [Google Android Help: Allow app installs from unknown sources](https://support.google.com/android/answer/9079244)
- 📖 [Google Safety Center: App Security & Google Play Protect](https://safety.google/intl/en_us/android/play-protect/)

---

## 🎧 Features & Usage

* **Stream from Plex:** Connect seamlessly to your Plex Media Server using Plex OAuth PIN authentication and select one or more audiobook or music libraries.
* **Music, Audiobooks & Podcasts:** Browse audiobooks, Plex music libraries/playlists, and RSS podcasts with a Home page showing 4-thumbnail **Podcasts** and **Music** Now Playing collage tiles and full view persistence across restarts.
* **Podcasts & Now Playing Queue:** Subscribe by RSS URL (with optional HTTP Basic username/password) or OPML import, auto-download 1–5 episodes with a max-3 download queue, batch-select to archive and delete downloads, sort feeds by most recently downloaded with `NEW` indicators, and reorder your automatic **Now Playing** podcast playlist by dragging.
* **Play Local Files & Folders:** Add individual local audio files (`.m4b`, `.mp4`, `.m4a`, `.mp3`, `.flac`, `.aac`, `.ogg`) or entire folders directly to your library with persistent access across restarts.
* **Unified Alphabetical Library:** Automatically combines Plex server streams and local files into a clean library sorted alphabetically (smart-ignoring leading articles like *"The"*, *"A"*, and *"An"*).
* **Smart Progress & Chapter Tracking:**
  * Auto-saves playback position every 10 seconds and on pause/exit.
  * Parses both Plex chapter metadata and embedded MP4/M4B chapters (`chpl` & QuickTime `chap` tracks).
  * In-app **Chapter Selection Modal** with chapter start times and instant `✕` Close button.
  * Toggle progress bar scope between **Current Chapter** and **Full Book** (or tap the left timestamp in the player).
  * Toggle time display between **Total Time** and **Remaining Time** with leading minus sign `-H:MM:SS` (or tap the right timestamp in the player).
  * Playback speed controls from `0.25x` to `3.0x` in `0.25x` increments.
* **Real-Time Audio Spectrum Visualizer:** Built-in hardware PCM 32-band speech equalizer visualizer inside ExoPlayer's audio pipeline with power-curve dynamic scaling and peak-decay animation (tap album art to toggle).
* **Android Auto & Background Controls:** Native Jetpack Media3 `MediaLibraryService` with lock-screen and notification shade `-30s` / `+30s` buttons, Android Auto browse tree, live chapter metadata projection, and cold-start playback resumption.
* **Offline Downloads & Offline Mode:**
  * Download Plex audiobooks (audio tracks, chapters, and cover art) in the background via WorkManager for offline playback.
  * Sticky offline mode banner, local-only library filtering, debounced connectivity transition notifications (*"Connection lost"* / *"Connection established"*), and automatic Plex resync upon reconnecting.
  * Tap the **"DOWNLOADED • PLAYING LOCALLY"** badge in the player to permanently remove downloaded files while keeping your playback progress.
* **Adaptive & Foldable UI:** Responsive Compose layouts supporting phones, tablets, and foldables (cover screen, dual-pane unfolded layout, tabletop/flex posture, and book posture).
* **Plex-Inspired Themes:** Warm charcoal dark theme, warm parchment light theme, and system default with Plex gold accents and synchronized system bars.

---

## 🛠️ Tech Stack & Releases

* **Architecture:** Kotlin Multiplatform (`:shared` + `:app`), Compose Multiplatform (Material 3), Koin DI.
* **Storage & Networking:** Room KMP (SQLite), DataStore Preferences, Ktor, Coil 3.
* **Android Platform:** Jetpack Media3 (`ExoPlayer` + `MediaLibraryService`), WorkManager, WindowManager (`FoldingFeature`).
* **Automated Releases:** Bump `VERSION_NAME` in `version.properties` and push to `main` to automatically run unit tests, build the versioned Android APK, tag `v<VERSION_NAME>`, and publish a GitHub Release.

---

## ☕ Support the Developer

Enjoying PlexBook? Consider buying me a Diet Pepsi!

* 💙 [Buy me a Diet Pepsi on PayPal](https://www.paypal.com/cgi-bin/webscr?cmd=_xclick&business=paypal@chrisclark.net&item_name=Buy+me+a+Diet+Pepsi&currency_code=USD)
* 💚 [Buy me a Diet Pepsi on Venmo](https://venmo.com/Christopher-Clark-1140)
