# PlexBook — Kotlin Multiplatform (KMP) Rewrite Design Document

> **Project**: PlexBook (Mobile-First Audiobook Player — Android + Android Auto, with iOS/CarPlay readiness)
> **Legacy Reference Repo**: `plexbook_capacitor` (Capacitor 8 + Jetpack Media3 v1.5.1)
> **Target Package / Application ID**: `com.chrisclark.plexbook` (optionally use `applicationIdSuffix = ".dev"` during development to run side-by-side with `plexbook_capacitor`)

---

## 1. Product Requirements & Core Features

### Library & Sources
1. Non-DRM audiobook player supporting **Plex Media Server** streaming and **local device files/folders**, merged into a single unified library.
2. **Plex Authentication**: Modern Plex PIN / JWT auth flow (`POST https://plex.tv/api/v2/pins?strong=true`, browser sign-in via Android Custom Tabs / iOS `ASWebAuthenticationSession`, polling `/api/v2/pins/{id}`).
3. **Plex Server & Library Selection**: Discover servers via `/api/v2/resources?includeHttps=1&includeRelay=1` (preferring reachable local connection with HTTPS/relay fallback), list music/audiobook sections (`type == "artist"`), and allow multi-library selection.
4. **Local File & Folder Import**: Import individual audio files or an entire folder (each folder becomes one audiobook). On Android, use Storage Access Framework (`ACTION_OPEN_DOCUMENT` / `ACTION_OPEN_DOCUMENT_TREE`) with persisted URI permissions so local files survive app restarts.
5. **Alphabetical Sorting Ignoring Articles**: Sort titles alphabetically ignoring leading `"The "`, `"A "`, and `"An "` (e.g., *"The Hunchback of Notre Dame"* sorts under **H**).
6. **Search & Source Filtering**: Live search by title/author and source filter (`All Sources`, `Plex`, `Local`). Selecting **Local** displays both manually imported local books and downloaded Plex audiobooks (`source == LOCAL || isDownloaded`).

### Playback & Chapters
7. **Position Persistence**: Record playback position every **10 seconds** (and on pause, seek, track change, and backgrounding) for every started/unfinished book, restoring exact track, chapter, and timestamp on resume or cold launch.
8. **Playback Speed**: Selectable from **0.25x to 3.0x** in **0.25x** increments.
9. **Chapter Support**:
   - Read chapters from Plex (`includeChapters=1` on album children and individual tracks).
   - Fallback pure-Kotlin **MP4/M4B chapter parser** supporting Nero (`chpl`) and QuickTime (`chap` text track) atoms for local files and HTTP Range streams.
   - Custom **Chapter Selection modal/sheet** displaying chapter index, title, start timestamp, active chapter highlight, and a prominent close button.
10. **Album Art & Hardware Audio Spectrum Visualizer**:
    - Album art displayed by default in the player view.
    - Optional real-time **32-band hardware PCM spectrum visualizer** toggled in Preferences or by tapping the artwork/visualizer area.
    - Intercepts 16-bit PCM directly in the native decoder pipeline (`BaseAudioProcessor` on Android, `AVAudioEngine` tap on iOS — no dangerous `RECORD_AUDIO` permission required) with power-curve scaling (`pow(amp * 1.8, 0.7)`) and exponential peak decay (`0.82`).
11. **Flexible Progress Bar & Timing Displays**:
    - **Progress Scope** (`Current Chapter` vs `Total Book`): Controls seek bar bounds, elapsed time, and scrubbing; also toggleable by tapping the left time label (`currentTime`) with a brief confirmation message.
    - **Time Display Mode** (`Total Time` vs `Remaining Time`, e.g. `-1:32:26`): Toggleable in Preferences or by tapping the right time label (`totalTime`).

### Offline Mode & Downloads
12. **Background Audiobook Downloads**:
    - Download Plex audiobooks for offline playback with progress indication, surviving app backgrounding/kills (`WorkManager` on Android, background `URLSession` on iOS).
    - Pre-cache cover art locally (via Coil 3 disk cache) so artwork still renders while offline.
    - Allow deleting downloaded files from the player's *"Downloaded • Playing Locally"* badge with a permanent-deletion confirmation prompt, cleanly removing files and updating library status.
13. **Offline Detection & UX**:
    - Native connectivity monitoring (`ConnectivityManager.NetworkCallback` on Android, `NWPathMonitor` on iOS).
    - When offline, display a subtle sticky banner pinned directly below the top bar: *"Offline mode — showing locally stored books"*.
    - Automatically filter the library grid to locally stored books only (`LOCAL` + downloaded Plex books) and skip network requests silently.
    - Show transient disappearing messages (Snackbar/Toast) on actual connectivity changes (suppressed on initial cold startup):
      - Online → Offline: **`"Connection lost"`**
      - Offline → Online: **`"Connection established"`** (and automatically refresh the Plex library).

### Android Auto & Car Integration
14. **Full Android Auto Support** (`MediaLibraryService` + `automotive_app_desc.xml`):
    - Browse tree backed directly by the local **Room** database: **Continue Listening**, **Downloaded Books**, and **All Books**.
    - Dashboard card with book title, author, artwork, live **current chapter** metadata (`displayTitle = "Book Title • Chapter Name"`, `subtitle`, `albumTitle`, `description`), timeline scrubber, play/pause, and custom **`-30s` rewind** / **`+30s` fast-forward** buttons.
    - Live native chapter tracking in `PlaybackService` so chapter metadata updates on chapter boundaries and seeks even when the screen is locked or UI is closed.
    - Cold-start playback resumption via `onPlaybackResumption` and `MediaButtonReceiver`.

### Theming, Adaptive Foldables & Maintenance
15. **Light & Dark Themes with Zero-Flash Launch**: Warm light (`#f4f0eb`) and dark (`#1a1410`) Material 3 color schemes, edge-to-edge system bars with matching icon contrast, and Android `SplashScreen` theme sync to eliminate white launch flashes.
16. **Pixel Fold / Adaptive Form-Factor Support** (e.g., Pixel 11 Pro Fold `yogi`):
    - **Closed Cover Display (~412 × 924 dp, 20:9)**: Compact 2-column library grid, stacked single-column player.
    - **Open Inner Display (~852 × 883 dp, near-square 8.0")**: 4–5 column library grid, side-by-side 2-pane player (artwork/visualizer left, controls right).
    - **Tabletop / Flex Posture** (horizontal hinge): Media art/visualizer on upper half, playback controls and scrubber on lower half.
    - **Book Posture** (vertical hinge): Hinge-aware dual-column layout.
    - Smooth uninterrupted audio playback across folding/unfolding and rotation.
17. **Settings Extras & CI/CD**:
    - Direct link to GitHub Issues (`https://github.com/cclark31415/plexbook/issues`) and optional GitHub Releases update check (skipped when offline).
    - Automated GitHub Actions workflow building debug/release APKs on `main` pushes and publishing GitHub Releases on `v*` tags.

---

## 2. Target Architecture: KMP + Compose Multiplatform

Use **Compose Multiplatform** for shared UI across Android and iOS, keeping platform-specific audio playback, car integration, background downloads, file pickers, and network monitoring behind clean Kotlin interfaces.

### Module Structure

> **Note on current scaffold**: `D:\dev\source\repo\plexbook` was initialized as a single-module Android project (`:app`, AGP `9.5.3`, Gradle `9.6.0`, `namespace = "com.example.plexbook"`, `minSdk = 37`). In Phase 1, add the `:shared` KMP module (`org.jetbrains.kotlin.multiplatform` + `com.android.kotlin.multiplatform.library`), wire `:app` to depend on `:shared`, update `namespace`/`applicationId` to `com.chrisclark.plexbook`, and lower `minSdk` (recommended: `26` or `29`) to support Android devices and Android Auto.

```text
plexbook/
├── app/                                      # Android application entry point (existing :app module)
│   └── src/main/
│       ├── AndroidManifest.xml               # FOREGROUND_SERVICE_MEDIA_PLAYBACK, ACCESS_NETWORK_STATE, Android Auto
│       ├── res/xml/automotive_app_desc.xml
│       └── kotlin/com/chrisclark/plexbook/
│           ├── PlexBookApplication.kt        # Koin init + WorkManager setup
│           └── MainActivity.kt               # Edge-to-edge + SplashScreen + Compose host
├── shared/                                   # KMP shared module (UI + Domain + Data + Platform adapters)
│   └── src/
│       ├── commonMain/kotlin/com/chrisclark/plexbook/
│       │   ├── data/
│       │   │   ├── remote/                   # Ktor PlexApiClient + Plex DTOs
│       │   │   ├── local/                    # Room KMP Database, Entities, DAOs
│       │   │   ├── prefs/                    # DataStore Preferences KMP
│       │   │   └── parser/                   # Pure-Kotlin MP4/M4B ChapterParser (chpl + QuickTime chap)
│       │   ├── domain/
│       │   │   ├── model/                    # Book, Track, Chapter, PlaybackState, DownloadProgress
│       │   │   ├── repository/               # LibraryRepository, PlaybackRepository, DownloadRepository
│       │   │   └── util/                     # SortKey (article stripping), ChapterTimeCalculator
│       │   ├── platform/                     # Platform interfaces / expect declarations:
│       │   │                                 #   AudioPlayerController, DownloadController,
│       │   │                                 #   NetworkMonitor, LocalFileImporter, ExternalAuthLauncher
│       │   └── ui/
│       │       ├── theme/                    # Warm PlexBook Material 3 Light/Dark theme
│       │       ├── components/               # OfflineBanner, SpectrumCanvas, ChapterSheet, BookCard
│       │       ├── library/                  # LibraryScreen + LibraryViewModel
│       │       ├── player/                   # Adaptive PlayerScreen + PlayerViewModel
│       │       └── settings/                 # PreferencesScreen, PlexLibraryPickerDialog
│       ├── androidMain/kotlin/com/chrisclark/plexbook/
│       │   ├── playback/                     # Media3 PlaybackService (MediaLibraryService) + CustomAudioProcessor
│       │   ├── download/                     # WorkManager DownloadWorker + progress notifications
│       │   ├── connectivity/                 # ConnectivityManager NetworkCallback
│       │   └── files/                        # SAF document/folder importer
│       └── iosMain/kotlin/com/chrisclark/plexbook/
│           ├── playback/                     # AVPlayer + AVAudioEngine PCM tap + MPNowPlayingInfoCenter
│           ├── download/                     # Background URLSession downloader
│           ├── connectivity/                 # NWPathMonitor
│           └── files/                        # UIDocumentPicker + security-scoped bookmarks
└── iosApp/                                   # Xcode project wrapper + CarPlay delegate (Phase 7)
```

---

## 3. Recommended Tech Stack

| Layer | Libraries | Rationale |
| :--- | :--- | :--- |
| **UI & Foldables** | Compose Multiplatform + Material 3 + `material3-adaptive` (`WindowSizeClass`, `Posture`) | Shared mobile UI with first-class Pixel Fold cover/inner/tabletop adaptation. |
| **Networking** | Ktor Client 3 (`ktor-client-core`, `ktor-client-okhttp`, `ktor-client-darwin`, `kotlinx-serialization-json`) | Typed Plex API + HTTP `Range` requests for remote M4B chapter parsing. |
| **Local Database** | **Room KMP** (`androidx.room:room-runtime`, `androidx.sqlite:sqlite-bundled`) + KSP | Single SQLite source of truth shared by Compose UI and Android Auto `PlaybackService`. |
| **Preferences** | **DataStore Preferences KMP** (`androidx.datastore:datastore-preferences-core`) | Reactive `Flow`-based settings replacing `localStorage`. |
| **Image Loading** | **Coil 3** (`coil-compose`, `coil-network-ktor3`) | Automatic disk caching for offline cover art. |
| **DI** | **Koin** | Works cleanly across `commonMain`, Android `PlaybackService`/`WorkManager`, and `iosMain`. |
| **Android Audio & Auto** | Jetpack Media3 (`media3-exoplayer`, `media3-session`, `media3-datasource-okhttp`) | Native foreground playback, lock screen, Android Auto browse/resumption, and PCM `BaseAudioProcessor`. |
| **Android Downloads** | **WorkManager** (`androidx.work:work-runtime-ktx`) | Reliable background downloads for large audiobooks with system progress notifications. |

---

## 4. Room Database Schema

```text
books
  id                 TEXT PRIMARY KEY    -- "plex-<ratingKey>" or "local-<uuid>"
  source             TEXT NOT NULL       -- "PLEX" | "LOCAL"
  title              TEXT NOT NULL
  sortTitle          TEXT NOT NULL       -- article-stripped lowercase sort key
  author             TEXT NOT NULL
  thumbUrl           TEXT
  cachedThumbPath    TEXT
  ratingKey          TEXT
  totalDurationMs    INTEGER NOT NULL
  isDownloaded       INTEGER NOT NULL    -- 0 or 1
  downloadFolderPath TEXT
  addedAt            INTEGER NOT NULL

tracks
  id                 TEXT PRIMARY KEY
  bookId             TEXT NOT NULL (FK -> books.id ON DELETE CASCADE)
  trackIndex         INTEGER NOT NULL
  title              TEXT NOT NULL
  durationMs         INTEGER NOT NULL
  streamUrl          TEXT
  localUri           TEXT
  container          TEXT

chapters
  id                 TEXT PRIMARY KEY
  bookId             TEXT NOT NULL (FK -> books.id ON DELETE CASCADE)
  trackIndex         INTEGER NOT NULL
  chapterIndex       INTEGER NOT NULL
  title              TEXT NOT NULL
  startOffsetMs      INTEGER NOT NULL
  endOffsetMs        INTEGER

playback_positions
  bookId             TEXT PRIMARY KEY (FK -> books.id ON DELETE CASCADE)
  trackIndex         INTEGER NOT NULL
  positionMs         INTEGER NOT NULL
  percent            REAL NOT NULL
  finished           INTEGER NOT NULL
  updatedAt          INTEGER NOT NULL
```

---

## 5. Key Improvements Over `plexbook_capacitor`

- **No JS ↔ Native Bridge Drift**: Compose UI directly observes `MediaController` / `StateFlow<PlaybackState>` and Room `Flow`s, eliminating WebView suspension issues, `0 ms` position resets, and polling hacks.
- **Full Android Auto Browsing**: `PlaybackService` reads directly from Room so Android Auto can browse *Continue Listening*, *Downloaded*, and *All Books* natively — even on an offline cold start.
- **Zero-Copy 60fps PCM Visualizer**: Compose `Canvas` reads the 32-band `FloatArray` directly from `CustomAudioProcessor` in memory instead of serializing JSON arrays over a bridge.
- **Resilient Background Downloads**: `WorkManager` handles multi-GB downloads with progress notifications and clean cancellation/deletion without `@capacitor/filesystem` workarounds.
- **Automatic Offline Artwork**: Coil 3 caches Plex thumbnails on disk automatically.
- **Persistent Local Folders**: Android SAF persisted URI permissions eliminate lost browser `File`/`Blob` handles.

---

## 6. Direct Logic Carryover from `plexbook_capacitor`

| Legacy File (`plexbook_capacitor`) | KMP Target |
| :--- | :--- |
| `www/plex.js` | `shared/commonMain/.../data/remote/PlexApiClient.kt` |
| `www/chapters.js` | `shared/commonMain/.../data/parser/Mp4ChapterParser.kt` |
| `android/.../PlaybackService.java` (`CustomAudioProcessor`, Media3 `MediaLibraryService`, `-30s`/`+30s`, `ChapterMarker`, `onPlaybackResumption`) | `shared/androidMain/.../playback/PlaybackService.kt` & `CustomAudioProcessor.kt` |
| `android/app/src/main/res/xml/automotive_app_desc.xml` | `app/src/main/res/xml/automotive_app_desc.xml` |

---

## 7. Phased Implementation Roadmap

### Phase 1 — KMP Scaffolding & Foundations
- Update `:app` (`namespace`/`applicationId` → `com.chrisclark.plexbook`, lower `minSdk` to `26`/`29`, add Compose & SplashScreen).
- Add `:shared` KMP module (`commonMain`, `androidMain`, `iosMain`) using `com.android.kotlin.multiplatform.library` (AGP 9 compatible).
- Configure `libs.versions.toml`, Koin, Room KMP + KSP, DataStore KMP, Ktor 3, Coil 3.
- Add `.github/workflows/build-apk.yml` to build APKs on `main` and publish GitHub Releases on `v*` tags.

### Phase 2 — Plex Auth, Library Sync & Local File Import
- Implement `PlexApiClient` (PIN auth, server connection probing, library sections, audiobooks, tracks & chapters).
- Implement Custom Tabs auth launcher + PIN polling and library picker dialog.
- Implement `LibraryRepository` syncing Plex albums into Room with article-stripped `sortTitle`.
- Implement Android SAF file & folder importer (`OpenDocument` / `OpenDocumentTree` with persisted permissions).

### Phase 3 — Native Android Media3 Playback Engine & Chapters
- Port `PlaybackService` (`MediaLibraryService`) and `CustomAudioProcessor` (32-band FFT + peak decay) to Kotlin in `androidMain`.
- Port pure-Kotlin `Mp4ChapterParser` (`chpl` + QuickTime `chap`) into `commonMain`.
- Implement `AudioPlayerController` exposing `StateFlow<PlaybackState>` and `StateFlow<FloatArray>` spectrum data, with 10-second automatic Room position persistence and `0.25x–3.0x` playback speed.

### Phase 4 — Adaptive Compose Multiplatform UI
- Implement warm light/dark Material 3 theme and edge-to-edge SplashScreen styling.
- Build **LibraryScreen** (search bar, `All / Plex / Local` filter, progress bars, downloaded badges, empty states).
- Build adaptive **PlayerScreen** (phone stacked, Pixel Fold 2-pane, tabletop split), tap-to-toggle `Current Chapter` / `Total Book` progress scope, tap-to-toggle `Total` / `Remaining` time, custom Chapter Modal Sheet, and 32-band `SpectrumCanvas`.
- Build **PreferencesScreen** (theme, spectrum default, progress scope, time display, Plex connection/libraries, GitHub Issues link, GitHub release update check).

### Phase 5 — Background Downloads & Offline Mode
- Implement `WorkManager` `DownloadWorker` (downloads book tracks + caches cover art, updates Room `isDownloaded`, displays download progress notifications, supports permanent delete with confirmation dialog).
- Implement Android `ConnectivityManager` `NetworkMonitor`.
- Wire sticky offline banner (`Offline mode — showing locally stored books`), local-only library filtering while offline, and transient `"Connection lost"` / `"Connection established"` snackbars (suppressing startup noise).

### Phase 6 — Full Android Auto Integration
- Expose Room-backed Media3 browse tree in `PlaybackService` (**Continue Listening**, **Downloaded**, **All Books**).
- Wire live native chapter metadata projection, `-30s`/`+30s` custom actions, `MediaButtonReceiver`, and cold-start `onPlaybackResumption`.

### Phase 7 — iOS Native Implementation (`iosMain` & `iosApp`)
- Add `iosApp` Xcode target hosting the shared Compose Multiplatform UI.
- Implement `iosMain` adapters: `AVPlayer` + `AVAudioEngine` PCM tap, `MPNowPlayingInfoCenter` / `MPRemoteCommandCenter`, `NWPathMonitor`, background `URLSession` downloads, `ASWebAuthenticationSession` for Plex login, `UIDocumentPicker`, and optional CarPlay templates.
