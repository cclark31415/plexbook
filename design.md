1.  This will primarily be a non-drm audiobook player that streams from a Plex server
2.  Local playback is also supported.
3.  Plex authentication with JWT will be implemented as it is the newest authentication type
4.  For local playback, either individual files or a folder can be selected to add to a library.
5.  Multiple sources can be used and the local library will mix them together
6.  The local library will show book titles by default in Alphabetical order
7.  Definite or indefinite articles like "The" and "A" will not be used in sorting.
8.  For example "The Hunchback of Notre Dame" will be in the "H" books
9.  During playback, The current position will be recorded every 10 seconds.
10. Playback position will be recorded for each title that is either not started or not finished.
11. Chapter selection will be available in the playback UI
12. Playback speed will be selectable in the playback UI
13. Playback speed values will be from 0.25x to 3x in 0.25 increments
14. Album art will be default in the playback UI
15. If possible, have an optional audio spectrum analyzer in place of the album art.
16. This should work as a web application and as an android application with possible iOS development in the future.
17. The web application will run in Azure
18. The code will be hosted in GitHub
19. A build pipeline will be created so pushes to GitHub will build and push into Azure
20. Optimize the web app for search engines
21. Add "Buy me a diet pepsi" for venmo and PayPal buttons to the bottom of the web page
22. For the mobile app, limit the number of hours that the app can be used for unless the user buys the app after the first month.
23. Native Jetpack Media3 Android Integration (`com.chrisclark.plexbook`):
    - `PlaybackService.java`: `MediaSessionService` hosting `ExoPlayer` & `MediaSession`.
    - Notification shade and lock screen card controls featuring `-30s` rewind and `+30s` fast-forward custom buttons (`ACTION_REWIND_30`, `ACTION_FORWARD_30`).
    - Persistent foreground service (`FOREGROUND_SERVICE_MEDIA_PLAYBACK`) maintaining background playback when minimized, swiped away, or screen locked.
24. Capacitor Native Bridge (`MediaSessionPlugin.java`):
    - Bridges JavaScript player state with native `MediaController` (`loadMedia`, `play`, `pause`, `seek`, `seekBack`, `seekForward`, `setSpeed`, `setStatusBarStyle`).
    - Emits real-time native events (`onPlaybackStateChanged`, `onTrackChanged`, `onPositionChanged`, `onDurationChanged`).
    - Handles automatic track transitions (`onMediaItemTransition`) updating current track index, saved position, and chapter dropdown.
    - Prevents transient zero-position resets during preparation/seek triggers via protected requested position state (`lastRequestedPositionMs`).
25. Real-Time Hardware PCM Audio Spectrum Visualizer (`CustomAudioProcessor`):
    - Implements an in-process Media3 `BaseAudioProcessor` inside ExoPlayer's `DefaultAudioSink` audio pipeline.
    - Intercepts 16-bit PCM audio samples directly from ExoPlayer's decoder across 32 frequency bands, bypassing Android OS dangerous runtime permission restrictions (`RECORD_AUDIO`).
    - Exposes real-time PCM amplitudes via `getFrequencyData` to Web canvas.
    - Applies power-curve dynamic scaling (`Math.pow(rawAmp * 1.8, 0.7)`) and exponential peak-decay (`0.82`) for smooth, non-clipping, vocal-reactive speech visualization.
26. Progress Bar Time Display Modes ("Total Time" vs. "Remaining Time"):
    - Preferences option (`plexbook_time_display`) allowing users to choose between Total Time and Remaining Time display on the right side of the seek bar.
    - Interactive shortcut: Tapping directly on the right time label (`#totalTime`) in the player view toggles between Total Time (e.g. `1:45:00`) and Remaining Time (e.g. `-1:32:26`) with a toast notification.
27. Pre-Launch Theme Synchronization & Zero Flash Launch:
    - Pre-launch window styling in `MainActivity.java` and native XML theme files (`styles.xml`, `values-night/styles.xml`) matching app colors (#1a1410 dark, #f4f0eb light) to prevent white screen launch flashes.
    - Dynamic window status bar and navigation bar icon color sync (`WindowInsetsControllerCompat`).
28. Startup Position & Chapter Restoration:
    - Automatically restores last played audiobook on startup (`restoreLastPlayedBook()`).
    - Pre-calculates seek bar max duration (`seekBar.max = trackDuration`) before assigning startup seek position (`seekBar.value = startTime`) to prevent HTML5 range input clamping.
29. Compact Responsive Player Sizing:
    - Responsive album art / visualizer sizing (`min(250px, 60vw, 30vh)` artwork scaling) so artwork/spectrum, title, seekbar, play controls, speed selector, and chapter selector all fit on screen without vertical clipping.
30. Pixel 11 Pro Fold (codename: `yogi`) Screen Specifications & Responsive Adaptation:
     - **Closed Screen (Cover Display)**:
       - Physical Resolution: 1080 × 2424 px
       - Aspect Ratio: 20:9
       - Density: ~420 dpi (~2.625x scale factor)
       - Viewport Dimensions: ~412 × 924 dp
       - UI Behavior: Standard compact smartphone layout (`@media (max-width: 600px)`). Collapsed search and filter toolbar, compact 2-column book grid (`minmax(130px, 1fr)`), single-column player with centered album art (`min(250px, 60vw, 30vh)`) and stacked controls.
     - **Open Screen (Inner Main Display)**:
       - Physical Resolution: 2076 × 2152 px
       - Aspect Ratio: ~1:1.04 (near-square 8.0" display)
       - Density: 390 dpi (~2.4375x scale factor)
       - Viewport Dimensions: ~852 × 883 dp in portrait/default orientation (~883 × 852 dp in landscape)
       - UI Behavior: Tablet/Foldable dual-pane layout (`@media (min-width: 700px)`).
         - Player View: Expands to a side-by-side 2-column grid (`grid-template-columns: minmax(280px, 380px) minmax(320px, 1fr)`). Left column hosts full-resolution album art or audio spectrum visualizer (up to 380px square); right column organizes book title/author, seekbar and timing, playback buttons, and speed/chapter controls.
         - Library View: 4–5 column adaptive grid (`minmax(170px, 1fr)`) with inline search and source filter toolbar.
         - Modals: Scaled modal dialogs with `max-width: 580px` for optimal viewing on square viewports.
     - **Tabletop / Flex Posture**:
       - Posture: Half-open device resting on a flat surface (hinge angle ~75° to 135°).
       - Detection: `@media (screen-posture: table-top)`, `(vertical-viewport-segments: 2)`, `(screen-spanning: single-fold-horizontal)`.
       - UI Behavior: Media viewer (album art or spectrum visualizer) constrained to upper display area (`max-height: 38vh`), while lower flat half presents playback scrubbers, controls, and selectors.
     - **Book / Vertical Hinge Posture**:
       - Posture: Unfolded book posture with vertical hinge.
       - Detection: `@media (horizontal-viewport-segments: 2)`, `(screen-spanning: single-fold-vertical)`.
       - UI Behavior: Dual-column grid respecting the physical fold hinge via `env(viewport-segment-*)`.
     - **Edge-to-Edge & Safe Area Insets**:
       - Viewport configured with `viewport-fit=cover`.
       - All views and fixed bars apply `env(safe-area-inset-top)`, `env(safe-area-inset-bottom)`, `env(safe-area-inset-left)`, and `env(safe-area-inset-right)` to prevent obstruction by camera punch holes and navigation bars.
     - **Dynamic Folding State Preservation**:
       - Android configuration changes (`orientation|keyboardHidden|keyboard|screenSize|locale|smallestScreenSize|screenLayout|uiMode|navigation|density`) handled dynamically so opening and closing the device causes zero audio stutter, uninterrupted playback, and instant responsive CSS transition.
31. Progress Bar Scope Settings ("Current Chapter" vs. "Full Book"):
    - Preferences option (`plexbook_progress_scope`) allowing users to toggle the seek bar, timing labels, and scrubbing behavior between "Current Chapter" and "Total Book".
    - Current Chapter mode (`"chapter"`): Progress bar, elapsed time, total/remaining time, and slider scrubbing operate relative to the current active chapter boundary.
    - Total Book mode (`"book"`): Progress bar, elapsed time, total/remaining time, and slider scrubbing operate across the entire book duration and all audio tracks/files.
    - Interactive shortcut: Tapping directly on the left time label (`#currentTime`) in the player view toggles between Current Chapter progress and Total Book progress with a toast notification.
32. Native Android Auto Integration & Resilient Offline Opening:
    - `PlaybackService.java` extends Media3 `MediaLibraryService` and registers `<action android:name="androidx.media3.session.MediaLibraryService" />` & `<action android:name="android.media.browse.MediaBrowserService" />` intent filters.
    - Android Auto dashboard car display streams current playing audiobook, artwork, metadata, timeline scrubber, play/pause controls, and custom `-30s` / `+30s` rewind/forward buttons.
    - Offline Track & Chapter Fallback: If opening a Plex book while offline, `openBook()` gracefully falls back to cached track metadata in `localStorage` (`plexbook_last_played_book_data`) and downloaded files, ensuring the book opens and restores the exact saved chapter and timestamp without failing.
33. Custom Chapter Selection Modal Window (`#chapterModal`):
    - Replaced native OS dropdown picker with a custom Chapter Selection Modal window overlay.
    - Displays chapter titles, chapter indices, and exact start times, highlighting the active chapter.
    - Features a prominent `✕` Close button at the top right of the modal window header, allowing instant dismissal without requiring a system back-swipe gesture.
34. Automated GitHub Actions CI/CD Pipeline (`.github/workflows/build-apk.yml`):
    - Automatically builds Android APK (`PlexBook-debug.apk`) on every push to `main` branch or manual trigger (`workflow_dispatch`).
    - Uploads the compiled APK as a downloadable workflow artifact on GitHub.
    - Automatically publishes an official GitHub Release with `PlexBook-debug.apk` attached whenever a version tag (e.g. `v1.0.0`) is pushed.
35. Updated Stable Dependencies:
    - `@capacitor/core`, `@capacitor/android`, `@capacitor/cli` upgraded to `8.6.3`.
    - `@capacitor/filesystem` upgraded to `8.1.6`.
    - `androidx.media3` (`media3-session`, `media3-exoplayer`) upgraded to stable `1.11.1`.
    - `androidx.webkit` upgraded to stable `1.18.0`.
36. Feedback & GitHub Issues Link:
    - Preferences modal feature providing a direct link button (`💬 GitHub Issues Page`) to the project's official GitHub Issues page (`https://github.com/cclark31415/plexbook/issues`), allowing users to submit feedback, report bugs, and request features directly.
37. Auto-Resync Native Playback State on App Resume / Car Reconnection (`syncNativePlaybackState()`):
    - Added `getCurrentState()` method to `MediaSessionPlugin.java` allowing JavaScript to query live native `ExoPlayer` state (`isPlaying`, `position`, `duration`, `mediaItemIndex`).
    - Added `syncNativePlaybackState()` in `app.js` triggered on app startup, `visibilitychange`, `focus`, and 5-second periodic interval.
    - Ensures that when returning to the car or reopening/waking the app, the seek bar, progress bar, chapter selector, and elapsed/remaining time labels instantly resync to the exact active audio position playing in background `PlaybackService`.
38. Hardware Audio PCM Spectrum Visualizer (`v1.1.2`):
    - Configured `MediaSessionPlugin.java` to emit real 100% hardware audio PCM frequency spectrum magnitudes directly from ExoPlayer's decoder.
    - Removed synthetic wave modulation for 100% mathematical fidelity to narrator voice volume and pitch frequencies.
39. Add functionality to delete downloaded content by clicking on the "Downloaded - playing locally" banner.  A acknowledgement prompt should let the user know that it is permanent and cannot be undone.  Once acknowledged, the file is deleted and the state of it in the library no longer reflects its "local" status.
40. Android Auto Resumption & Automotive App Descriptor (`v1.3.1`):
    - Added `automotive_app_desc.xml` and registered `<meta-data android:name="com.google.android.gms.car.application" ... />` in `AndroidManifest.xml` so Android Auto natively lists PlexBook on car screens and remembers recent playback state.
    - Implemented `onPlaybackResumption` in `PlaybackService.java` returning `MediaItemsWithStartPosition` so Android Auto seamlessly resumes playback upon car reconnection.
41. Android Auto Chapter Metadata Integration (`v1.4.0`):
    - Added `chapter` metadata parameter to native `MediaSessionPlugin` (`loadMedia` and `updateMetadata`).
    - Sets `MediaMetadata.subtitle`, `MediaMetadata.albumTitle`, and `MediaMetadata.displayTitle` ("Book Title • Chapter Name").
    - Dynamically updates the active MediaMetadata in real-time as playback transitions between chapters, projecting the current chapter title directly onto the Android Auto car dashboard widget.
42. Chapter Attribution & Download Race Fix (`v1.4.1`):
    - Snapshots book metadata, tracks, and chapters in `downloadCurrentBook()` before async downloads so switching books mid-download cannot save another book's chapters under the downloaded book.
    - Added `openBookRequestId` cancellation guard and local track loading in `openBook()` to prevent concurrent book opens from cross-contaminating tracks or chapters.
    - Preserves authoritative Plex chapters when opening downloaded books and tags cached download chapters with `chaptersBookId`, automatically self-healing legacy misattributed chapter entries both online and offline.
43. Android Auto Browse Tree, Widget & Cold-Start Resumption Fix (`v1.4.2`):
    - Migrated `PlaybackService` from deprecated `onConnect` (which returned `SessionCommands.EMPTY` in Media3 `1.11.1`) to `onConnectAsync` with `DEFAULT_SESSION_AND_LIBRARY_COMMANDS`.
    - Implemented `onGetItem`, `onGetChildren`, `onAddMediaItems`, `onSetMediaItems`, and 3-arg `onPlaybackResumption`, and guaranteed valid `mediaId`, `isBrowsable`, and `isPlayable` metadata across `MediaSessionPlugin` and `PlaybackService`.
    - Registered `androidx.media3.session.MediaButtonReceiver` in `AndroidManifest.xml`, persisted last playback state in `SharedPreferences` for cold-start Android Auto widget population, and switched `updateMetadata` to `replaceMediaItem` for seamless chapter updates.
44. Native Android Auto Live Chapter Metadata Sync (`v1.4.3`):
    - Added native chapter marker tracking and `SharedPreferences` JSON persistence directly inside `PlaybackService` so Android Auto automatically updates chapter text on playback boundary crossings, `-30s`/`+30s` seeks, and cold starts even when the phone screen is locked or the WebView is suspended.
    - Updated `MediaSessionPlugin` (`loadMedia`, `updateMetadata`, `setChapters`) to pass track chapter lists and apply `MediaMetadata` updates directly on `PlaybackService`'s `ExoPlayer` via `replaceMediaItem`, preserving `localConfiguration` and populating `displayTitle`, `subtitle`, `albumTitle`, and `description`.
    - Fixed `selectChapter()` in `app.js` to push updated chapter metadata immediately when jumping between chapters in the same audio track.
