# PlexBook

**PlexBook** is a lightweight, non-DRM audiobook player that streams directly from your Plex media server or plays local audio files on your device.  This is a third-party client and has no direct association with Plex Media Server or the official Plex clients.  It was created because Plex does support M4B playback, it merely treats them as a single file.  I wanted to be able to have greater control over the audiobook, so I created PlexBook.

NOTE:  PlexBook can not play or handle any items encoded with DRM such as those from Audible.  I **do not** support piracy and encourage everyone to keep paying authors for their work so they can continue providing us with entertainment.

---

## 📥 How to Download

Download the latest pre-compiled Android APK (`PlexBook-debug.apk`) directly from our official GitHub Releases:

👉 **[Download Latest PlexBook Release](https://github.com/cclark31415/plexbook/releases/latest)**

*Every release includes the ready-to-install `PlexBook-debug.apk` file under the **Assets** section.*

---

## 📱 How to Install on My Android Phone

To install (sideload) the `.apk` file directly on your Android phone or tablet:

1. **Download the APK:** Open the download link above in Chrome or your preferred mobile browser on your Android device and download `PlexBook-debug.apk`.
2. **Allow Installation from Unknown Sources:**
   - When you tap the downloaded `.apk` file, Android will prompt you to allow installing apps from your browser or file manager.
   - Follow the prompt to toggle **"Allow from this source"** for your browser/file manager.
3. **Complete Installation:** Tap **Install** when prompted by Android, then tap **Open** to launch PlexBook!

For official step-by-step guidance from Google on managing permissions and sideloading apps on Android:
- 📖 [Google Android Help: Allow app installs from unknown sources](https://support.google.com/android/answer/9079244)
- 📖 [Google Safety Center: App Security & Google Play Protect](https://safety.google/intl/en_us/android/play-protect/)

---

## 🎧 Features & Usage

* **Stream from Plex:** Connect seamlessly to your Plex Media Server using JWT authentication and stream your audiobook libraries.
* **Play Local Files & Folders:** Add individual local audio files (`.m4b`, `.mp4`, `.mp3`, `.flac`, `.aac`) or entire folders directly to your library.
* **Unified Alphabetical Library:** Automatically combines Plex server streams and local files into a clean library sorted alphabetically (smart-ignoring articles like *"The"* and *"A"*).
* **Smart Progress & Chapter Tracking:**
  * Auto-saves playback position every 10 seconds.
  * In-app **Chapter Selection Window** with chapter start times and instant `✕` Close button.
  * Toggle progress bar scope between **Current Chapter** and **Full Book**.
  * Toggle time display between **Total Time** and **Remaining Time** (with leading minus sign `-H:MM:SS`).
* **Real-Time Audio Spectrum Visualizer:** Built-in hardware PCM speech equalizer visualizer with power-curve dynamic scaling and peak-decay animation.
* **Android Auto & Background Controls:** Native lock-screen controls, notification shade card with `-30s` / `+30s` rewind/forward buttons, and Android Auto dashboard car display support.
* **Offline Downloads:** Download Plex audiobooks directly to your device for offline playback.
* **Light & Dark Themes:** Synchronized status bar styling and smooth theme switching.

---

## ☕ Support the Developer

Enjoying PlexBook? Consider buying me a Diet Pepsi!

* 💙 [Buy me a Diet Pepsi on PayPal](https://www.paypal.com/cgi-bin/webscr?cmd=_xclick&business=paypal@chrisclark.net&item_name=Buy+me+a+Diet+Pepsi&currency_code=USD)
* 💚 [Buy me a Diet Pepsi on Venmo](https://venmo.com/Christopher-Clark-1140)
