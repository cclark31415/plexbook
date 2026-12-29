package com.chrisclark.plexbook.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.chrisclark.plexbook.data.local.PodcastFeedDao
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.data.remote.PodcastAuthHeader
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.model.resolveMusicTrackDisplayInfo
import com.chrisclark.plexbook.domain.repository.LibraryRepository
import com.chrisclark.plexbook.domain.repository.PlaybackRepository
import com.chrisclark.plexbook.domain.repository.PodcastRepository
import com.chrisclark.plexbook.domain.util.ChapterTimeCalculator
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File

object PlaybackStateHolder {
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    fun update(transform: (PlaybackState) -> PlaybackState) {
        _state.value = transform(_state.value)
    }

    fun set(newState: PlaybackState) {
        _state.value = newState
    }
}

object VideoPlayerRegistry {
    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    fun set(exoPlayer: ExoPlayer?) {
        _player.value = exoPlayer
    }
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService(), KoinComponent {

    companion object {
        const val ROOT_ID = "plexbook://root"
        const val CONTINUE_LISTENING_ID = "plexbook://continue"
        const val DOWNLOADED_ID = "plexbook://downloaded"
        const val ALL_BOOKS_ID = "plexbook://all"
        const val BOOK_PREFIX = "plexbook://book/"

        const val ACTION_REWIND_30 = "com.chrisclark.plexbook.ACTION_REWIND_30"
        const val ACTION_FORWARD_30 = "com.chrisclark.plexbook.ACTION_FORWARD_30"
        const val ACTION_LOAD_BOOK = "com.chrisclark.plexbook.ACTION_LOAD_BOOK"
        const val ACTION_SELECT_CHAPTER = "com.chrisclark.plexbook.ACTION_SELECT_CHAPTER"
        const val ACTION_NEXT_CHAPTER = "com.chrisclark.plexbook.ACTION_NEXT_CHAPTER"
        const val ACTION_PREV_CHAPTER = "com.chrisclark.plexbook.ACTION_PREV_CHAPTER"
        const val ACTION_PERSIST_NOW = "com.chrisclark.plexbook.ACTION_PERSIST_NOW"
        const val ACTION_CLEAR_PLAYBACK = "com.chrisclark.plexbook.ACTION_CLEAR_PLAYBACK"

        const val EXTRA_BOOK_ID = "book_id"
        const val EXTRA_TRACK_INDEX = "track_index"
        const val EXTRA_POSITION_MS = "position_ms"
        const val EXTRA_AUTO_PLAY = "auto_play"
        const val EXTRA_CHAPTER_INDEX = "chapter_index"
        const val EXTRA_LOCAL_ONLY = "local_only"

        private const val SEEK_INCREMENT_MS = 30_000L
        private const val POSITION_SAVE_INTERVAL_MS = 5_000L

        internal data class MediaButtonSpec(
            val action: String,
            val displayName: String,
            val icon: Int,
            val slot: Int
        )

        /**
         * Builds the ordered button specification for Android Auto's dashboard widget and
         * Now Playing interface:
         * - Audiobooks: -30s in [CommandButton.SLOT_BACK] and +30s in [CommandButton.SLOT_FORWARD],
         *   with Previous/Next Chapter in [CommandButton.SLOT_OVERFLOW] when multiple chapters exist.
         * - Music & playlists: empty list so standard Previous/Next track controls occupy the
         *   primary back/forward slots.
         */
        internal fun buildMediaButtonSpecs(
            isAudiobook: Boolean,
            hasMultipleChapters: Boolean
        ): List<MediaButtonSpec> {
            if (!isAudiobook) return emptyList()
            val specs = mutableListOf(
                MediaButtonSpec(
                    action = ACTION_REWIND_30,
                    displayName = "Rewind 30s",
                    icon = CommandButton.ICON_SKIP_BACK_30,
                    slot = CommandButton.SLOT_BACK
                ),
                MediaButtonSpec(
                    action = ACTION_FORWARD_30,
                    displayName = "Forward 30s",
                    icon = CommandButton.ICON_SKIP_FORWARD_30,
                    slot = CommandButton.SLOT_FORWARD
                )
            )
            if (hasMultipleChapters) {
                specs.add(
                    MediaButtonSpec(
                        action = ACTION_PREV_CHAPTER,
                        displayName = "Previous Chapter",
                        icon = CommandButton.ICON_PREVIOUS,
                        slot = CommandButton.SLOT_OVERFLOW
                    )
                )
                specs.add(
                    MediaButtonSpec(
                        action = ACTION_NEXT_CHAPTER,
                        displayName = "Next Chapter",
                        icon = CommandButton.ICON_NEXT,
                        slot = CommandButton.SLOT_OVERFLOW
                    )
                )
            }
            return specs
        }

        internal fun buildMediaButtonPreferences(
            isAudiobook: Boolean,
            hasMultipleChapters: Boolean
        ): ImmutableList<CommandButton> {
            val specs = buildMediaButtonSpecs(isAudiobook, hasMultipleChapters)
            if (specs.isEmpty()) return ImmutableList.of()
            val buttons = ImmutableList.builder<CommandButton>()
            for (spec in specs) {
                buttons.add(
                    CommandButton.Builder(spec.icon)
                        .setDisplayName(spec.displayName)
                        .setSessionCommand(SessionCommand(spec.action, Bundle.EMPTY))
                        .setSlots(spec.slot)
                        .build()
                )
            }
            return buttons.build()
        }
    }

    private val libraryRepository: LibraryRepository by inject()
    private val playbackRepository: PlaybackRepository by inject()
    private val preferencesRepository: PreferencesRepository by inject()
    private val podcastFeedDao: PodcastFeedDao by inject()
    private val podcastRepository: PodcastRepository by inject()

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var player: ExoPlayer? = null
    private var mediaLibrarySession: MediaLibrarySession? = null
    private var tickerJob: Job? = null
    private var podcastChapterResolveJob: Job? = null

    private var activeBook: Book? = null
    private var activeTracks: List<Track> = emptyList()
    private var activeChapters: List<Chapter> = emptyList()
    private var nowPlayingBooksById: Map<String, Book> = emptyMap()
    private var nowPlayingAuthByBookId: Map<String, String?> = emptyMap()
    private var lastChapterIndex: Int = -1
    private var lastSavedAtMs: Long = 0L
    private var activePodcastTrackIndex: Int = -1
    private var currentHasVideoTrack: Boolean = false
    private var currentTracksInspected: Boolean = false
    private var currentVideoAspectRatio: Float = 16f / 9f
    private val handledFinishedPodcastTrackIds = mutableSetOf<String>()
    private val archivedPodcastTrackIds = mutableSetOf<String>()
    private var suppressTransitionCallbacks: Boolean = false
    @Volatile
    private var activePodcastAuthHeader: String? = null

    private val rewindCommand = SessionCommand(ACTION_REWIND_30, Bundle.EMPTY)
    private val forwardCommand = SessionCommand(ACTION_FORWARD_30, Bundle.EMPTY)
    private val loadBookCommand = SessionCommand(ACTION_LOAD_BOOK, Bundle.EMPTY)
    private val selectChapterCommand = SessionCommand(ACTION_SELECT_CHAPTER, Bundle.EMPTY)
    private val nextChapterCommand = SessionCommand(ACTION_NEXT_CHAPTER, Bundle.EMPTY)
    private val prevChapterCommand = SessionCommand(ACTION_PREV_CHAPTER, Bundle.EMPTY)
    private val persistNowCommand = SessionCommand(ACTION_PERSIST_NOW, Bundle.EMPTY)
    private val clearPlaybackCommand = SessionCommand(ACTION_CLEAR_PLAYBACK, Bundle.EMPTY)

    override fun onCreate() {
        super.onCreate()
        val spectrumProcessor = SpectrumAudioProcessor()
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(spectrumProcessor))
                    .build()
            }
        }

        val okHttpClient = OkHttpClient.Builder()
            .followRedirects(true)
            .addInterceptor { chain ->
                val auth = activePodcastAuthHeader
                val original = chain.request()
                val req = if (!auth.isNullOrBlank() && original.header("Authorization").isNullOrBlank()) {
                    original.newBuilder().header("Authorization", auth).build()
                } else {
                    original
                }
                chain.proceed(req)
            }
            .build()
        val httpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()

        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
            .build()

        exoPlayer.addListener(playerListener)
        player = exoPlayer
        VideoPlayerRegistry.set(exoPlayer)

        val sessionPlayer = createSessionPlayer(exoPlayer)
        val initialButtonPrefs = buildMediaButtonPreferencesForCurrentBook()
        val sessionActivityIntent = packageManager.getLaunchIntentForPackage(packageName)?.let { launchIntent ->
            launchIntent.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            PendingIntent.getActivity(
                this,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val sessionBuilder = MediaLibrarySession.Builder(this, sessionPlayer, libraryCallback)
            .setMediaButtonPreferences(initialButtonPrefs)
        if (sessionActivityIntent != null) {
            sessionBuilder.setSessionActivity(sessionActivityIntent)
        }
        mediaLibrarySession = sessionBuilder.build()

        // Restore saved playback speed
        serviceScope.launch {
            val savedSpeed = preferencesRepository.preferences.first().playbackSpeed
            exoPlayer.playbackParameters = PlaybackParameters(savedSpeed)
            SpectrumDataBus.setPlaybackSpeed(savedSpeed)
            PlaybackStateHolder.update { it.copy(playbackSpeed = savedSpeed) }
        }

        // Keep active playback queue and position tracking in sync when episodes are archived
        serviceScope.launch {
            podcastRepository.archivedEpisodeIds.collect { ids ->
                handleArchivedEpisodes(ids)
            }
        }

        startTicker()
    }

    private fun isCurrentBookAudiobook(): Boolean {
        return activeBook?.isSpokenWord ?: true
    }

    private fun buildMediaButtonPreferencesForCurrentBook(): ImmutableList<CommandButton> {
        val hasMultipleChapters = activeChapters.size > 1 || activeTracks.size > 1
        return buildMediaButtonPreferences(
            isAudiobook = isCurrentBookAudiobook(),
            hasMultipleChapters = hasMultipleChapters
        )
    }

    private fun updateMediaButtonPreferencesForActiveBook() {
        mediaLibrarySession?.setMediaButtonPreferences(buildMediaButtonPreferencesForCurrentBook())
    }

    private fun createSessionPlayer(exoPlayer: ExoPlayer): Player {
        return object : ForwardingPlayer(exoPlayer) {
            override fun seekBack() {
                seekByDelta(-SEEK_INCREMENT_MS)
            }

            override fun seekForward() {
                seekByDelta(SEEK_INCREMENT_MS)
            }

            override fun seekToPrevious() {
                if (isCurrentBookAudiobook()) {
                    seekByDelta(-SEEK_INCREMENT_MS)
                } else {
                    super.seekToPrevious()
                }
            }

            override fun seekToPreviousMediaItem() {
                if (isCurrentBookAudiobook()) {
                    seekByDelta(-SEEK_INCREMENT_MS)
                } else {
                    super.seekToPreviousMediaItem()
                }
            }

            override fun seekToNext() {
                if (isCurrentBookAudiobook()) {
                    seekByDelta(SEEK_INCREMENT_MS)
                } else {
                    super.seekToNext()
                }
            }

            override fun seekToNextMediaItem() {
                if (isCurrentBookAudiobook()) {
                    seekByDelta(SEEK_INCREMENT_MS)
                } else {
                    super.seekToNextMediaItem()
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistPositionBlocking()
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        persistPositionBlocking()
        tickerJob?.cancel()
        podcastChapterResolveJob?.cancel()
        VideoPlayerRegistry.set(null)
        mediaLibrarySession?.run {
            player.release()
            release()
        }
        mediaLibrarySession = null
        player = null
        SpectrumDataBus.clear()
        serviceScope.cancel()
        super.onDestroy()
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            SpectrumDataBus.setPlaying(isPlaying)
            if (!isPlaying) {
                persistPosition(finished = false)
            }
            syncPlaybackState(updateChapterMetadata = true)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                val p = player
                p?.playWhenReady = false
                val book = activeBook
                val endedTrackIdx = p?.currentMediaItemIndex ?: activePodcastTrackIndex
                if (book?.isPodcastItem == true) {
                    val finishedTrack = activeTracks.getOrNull(endedTrackIdx)
                    finishAndStopPodcastEpisode(finishedTrack)
                    return
                }
                persistPosition(finished = true)
                SpectrumDataBus.clear()
            } else if (playbackState == Player.STATE_READY) {
                SpectrumDataBus.setPlaying(player?.isPlaying == true)
                syncPlaybackState(updateChapterMetadata = true)
            }
            syncPlaybackState(updateChapterMetadata = false)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (suppressTransitionCallbacks) return
            val previousTrackIndex = activePodcastTrackIndex
            var newTrackIndex = player?.currentMediaItemIndex ?: -1
            val book = activeBook
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                book?.isPodcastItem == true &&
                previousTrackIndex in activeTracks.indices
            ) {
                val finishedTrack = activeTracks[previousTrackIndex]
                val nextTrack = activeTracks.getOrNull(newTrackIndex)
                val shouldStopInsteadOfAutoAdvance = !book.isPodcastNowPlayingQueue &&
                    (nextTrack == null || nextTrack.isArchived || nextTrack.isFinished)
                if (shouldStopInsteadOfAutoAdvance) {
                    finishAndStopPodcastEpisode(finishedTrack)
                    return
                }
                triggerPodcastEpisodeFinished(finishedTrack.bookId, finishedTrack.id)
                if (previousTrackIndex < newTrackIndex) {
                    pruneCompletedPodcastTrack(previousTrackIndex)
                    newTrackIndex = player?.currentMediaItemIndex ?: activePodcastTrackIndex
                }
            }
            activePodcastTrackIndex = newTrackIndex
            currentHasVideoTrack = false
            currentTracksInspected = false
            currentVideoAspectRatio = 16f / 9f
            updateAuthHeaderForTrack(activeBook, activeTracks.getOrNull(newTrackIndex))
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                persistPosition(finished = false)
            }
            syncPlaybackState(updateChapterMetadata = true)
            ensurePodcastChaptersForTrack(activeBook, newTrackIndex)
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (tracks.groups.isEmpty()) return
            val hasPlayableVideo = tracks.groups.any { group ->
                if (group.type != C.TRACK_TYPE_VIDEO || !group.isSupported) return@any false
                (0 until group.length).any { idx ->
                    val mime = group.getTrackFormat(idx).sampleMimeType?.lowercase().orEmpty()
                    mime.startsWith("video/") && !mime.contains("mjpeg")
                }
            }
            if (hasPlayableVideo != currentHasVideoTrack || !currentTracksInspected) {
                currentTracksInspected = true
                currentHasVideoTrack = hasPlayableVideo
                syncPlaybackState(updateChapterMetadata = false)
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                val ratio = ((videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat())
                    .coerceIn(0.4f, 3.0f)
                currentTracksInspected = true
                currentHasVideoTrack = true
                if (kotlin.math.abs(ratio - currentVideoAspectRatio) > 0.01f) {
                    currentVideoAspectRatio = ratio
                }
                syncPlaybackState(updateChapterMetadata = false)
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
            ) {
                persistPosition(finished = false)
                syncPlaybackState(updateChapterMetadata = true)
            }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            val speed = playbackParameters.speed
            SpectrumDataBus.setPlaybackSpeed(speed)
            PlaybackStateHolder.update { it.copy(playbackSpeed = speed) }
            if (isCurrentBookAudiobook()) {
                serviceScope.launch { preferencesRepository.setPlaybackSpeed(speed) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            PlaybackStateHolder.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    error = error.localizedMessage ?: "Playback error"
                )
            }
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                val p = player
                if (p != null && activeBook != null) {
                    syncPlaybackState(updateChapterMetadata = true)
                    val now = System.currentTimeMillis()
                    if (p.isPlaying && now - lastSavedAtMs >= POSITION_SAVE_INTERVAL_MS) {
                        persistPosition(finished = false)
                    }
                }
                delay(500L)
            }
        }
    }

    private fun resolveShowBook(book: Book, track: Track?): Book {
        if (!book.isPodcastNowPlayingQueue || track == null) return book
        return nowPlayingBooksById[track.bookId] ?: book
    }

    private fun resolveDisplayBook(book: Book?, track: Track?): Book? {
        if (book == null || !book.isPodcastNowPlayingQueue || track == null) return book
        val show = nowPlayingBooksById[track.bookId] ?: return book
        return book.copy(
            title = show.title,
            author = show.author,
            thumbUrl = show.thumbUrl,
            cachedThumbPath = show.cachedThumbPath
        )
    }

    private fun updateAuthHeaderForTrack(book: Book?, track: Track?) {
        if (book == null || !book.isPodcastItem) {
            activePodcastAuthHeader = null
            return
        }
        if (book.isPodcastNowPlayingQueue) {
            activePodcastAuthHeader = track?.let { nowPlayingAuthByBookId[it.bookId] }
        }
    }

    private fun syncPlaybackState(updateChapterMetadata: Boolean) {
        val p = player ?: return
        val book = activeBook
        val trackIdx = p.currentMediaItemIndex.coerceAtLeast(0)
        val posMs = p.currentPosition.coerceAtLeast(0L)
        val currentTrack = activeTracks.getOrNull(trackIdx)
        val durMs = p.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: currentTrack?.durationMs
            ?: 0L

        val chapterIdx = ChapterTimeCalculator.findChapterIndex(activeChapters, trackIdx, posMs)
        val displayBook = resolveDisplayBook(book, currentTrack)

        PlaybackStateHolder.set(
            PlaybackState(
                book = displayBook,
                tracks = activeTracks,
                chapters = activeChapters,
                currentTrackIndex = trackIdx,
                currentPositionMs = posMs,
                currentTrackDurationMs = durMs,
                currentChapterIndex = chapterIdx,
                isPlaying = p.isPlaying,
                isBuffering = p.playbackState == Player.STATE_BUFFERING,
                playbackSpeed = p.playbackParameters.speed,
                error = null,
                hasVideoTrack = currentHasVideoTrack,
                tracksInspected = currentTracksInspected,
                videoAspectRatio = currentVideoAspectRatio
            )
        )

        if (updateChapterMetadata && book != null && chapterIdx != lastChapterIndex) {
            lastChapterIndex = chapterIdx
            projectChapterMetadataToMediaSession(book, trackIdx, chapterIdx)
        }
    }

    /**
     * Projects live track/chapter metadata to the active MediaSession so Android Auto,
     * lock screen, and notification cards show the song title + artist/album for music,
     * or "Book Title • Chapter Name" for audiobooks.
     */
    private fun projectChapterMetadataToMediaSession(book: Book, trackIndex: Int, chapterIndex: Int) {
        val p = player ?: return
        if (p.playbackState == Player.STATE_ENDED || p.playbackState == Player.STATE_IDLE) return
        if (trackIndex !in 0 until p.mediaItemCount) return
        val chapter = activeChapters.getOrNull(chapterIndex)
        val track = activeTracks.getOrNull(trackIndex)
        val currentItem = p.getMediaItemAt(trackIndex)
        val showBook = resolveShowBook(book, track)
        val artUri = resolveArtworkUri(showBook)
        val updatedMetadata = if (book.isMusicOrPlaylist) {
            val musicInfo = resolveMusicTrackDisplayInfo(
                book = book,
                track = track,
                chapter = chapter,
                trackIndex = trackIndex,
                totalTracks = activeTracks.size
            )
            currentItem.mediaMetadata.buildUpon()
                .setTitle(musicInfo.songTitle)
                .setDisplayTitle(musicInfo.songTitle)
                .setSubtitle(musicInfo.subtitle)
                .setArtist(musicInfo.artistName)
                .setAlbumTitle(musicInfo.collectionName)
                .setDescription(musicInfo.subtitle)
                .apply { if (artUri != null) setArtworkUri(artUri) }
                .build()
        } else if (book.isPodcastItem) {
            val epTitle = track?.title?.takeIf { it.isNotBlank() } ?: chapter?.title ?: showBook.title
            val hasIntraChapters = activeChapters.count { it.trackIndex == trackIndex } > 1
            val chapterSubtitle = if (hasIntraChapters && chapter != null && chapter.title.isNotBlank() && chapter.title != epTitle) {
                "${chapter.title} • ${showBook.title}"
            } else {
                showBook.title
            }
            currentItem.mediaMetadata.buildUpon()
                .setTitle(epTitle)
                .setDisplayTitle(epTitle)
                .setSubtitle(chapterSubtitle)
                .setArtist(showBook.author.ifBlank { showBook.title })
                .setAlbumTitle(showBook.title)
                .setDescription(chapter?.title ?: showBook.title)
                .apply { if (artUri != null) setArtworkUri(artUri) }
                .build()
        } else {
            val displayTitle = if (chapter != null) {
                "${book.title} • ${chapter.title}"
            } else {
                book.title
            }
            currentItem.mediaMetadata.buildUpon()
                .setTitle(displayTitle)
                .setDisplayTitle(displayTitle)
                .setSubtitle(book.author)
                .setArtist(book.author)
                .setAlbumTitle(book.title)
                .setDescription(chapter?.title ?: book.author)
                .apply { if (artUri != null) setArtworkUri(artUri) }
                .build()
        }

        val updatedItem = currentItem.buildUpon()
            .setMediaMetadata(updatedMetadata)
            .build()
        p.replaceMediaItem(trackIndex, updatedItem)
    }

    /**
     * Asynchronously resolves intra-episode chapters for a playing podcast episode
     * (Podcasting 2.0 JSON, embedded MP4/ID3v2, or show-notes fallback) and hot-swaps them
     * into [activeChapters] without interrupting playback.
     */
    private fun ensurePodcastChaptersForTrack(book: Book?, trackIndex: Int) {
        if (book == null || !book.isPodcastItem) return
        val track = activeTracks.getOrNull(trackIndex) ?: return
        val existingForTrack = activeChapters.filter { it.trackIndex == trackIndex }
        if (existingForTrack.any { PodcastRepository.isAuthoritativePodcastChapterId(it.id) }) {
            return
        }

        val targetBookId = book.id
        val targetTrackId = track.id
        podcastChapterResolveJob?.cancel()
        podcastChapterResolveJob = serviceScope.launch(Dispatchers.IO) {
            val resolved = runCatching {
                podcastRepository.resolveAndCacheEpisodeChapters(track.bookId, track.id)
            }.getOrDefault(emptyList())
            if (resolved.isEmpty()) return@launch
            val hasUsefulChapters = resolved.size > 1 ||
                resolved.any { PodcastRepository.isAuthoritativePodcastChapterId(it.id) }
            if (!hasUsefulChapters) return@launch

            withContext(Dispatchers.Main) {
                val currentBook = activeBook ?: return@withContext
                if (currentBook.id != targetBookId) return@withContext
                if (activeTracks.getOrNull(trackIndex)?.id != targetTrackId) return@withContext

                val remapped = resolved.mapIndexed { cIdx, ch ->
                    val mappedId = if (currentBook.isPodcastNowPlayingQueue) {
                        "${currentBook.id}-${ch.id}"
                    } else {
                        ch.id
                    }
                    ch.copy(
                        id = mappedId,
                        bookId = currentBook.id,
                        trackIndex = trackIndex,
                        chapterIndex = cIdx
                    )
                }
                val merged = (activeChapters.filterNot { it.trackIndex == trackIndex } + remapped)
                    .sortedWith(compareBy<Chapter>({ it.trackIndex }, { it.chapterIndex }))
                if (merged != activeChapters) {
                    activeChapters = merged
                    lastChapterIndex = -1
                    syncPlaybackState(updateChapterMetadata = true)
                }
            }
        }
    }

    private fun triggerPodcastEpisodeFinished(bookId: String, trackId: String) {
        if (!handledFinishedPodcastTrackIds.add(trackId)) return
        serviceScope.launch(Dispatchers.IO) {
            podcastRepository.handleEpisodeFinished(bookId, trackId)
        }
    }

    private fun finishAndStopPodcastEpisode(finishedTrack: Track?) {
        player?.playWhenReady = false
        SpectrumDataBus.clear()
        clearActivePlaybackState(persistFirst = false, clearedByPodcastFinish = true)
        if (finishedTrack != null) {
            triggerPodcastEpisodeFinished(finishedTrack.bookId, finishedTrack.id)
        }
    }

    private fun pruneCompletedPodcastTrack(completedIndex: Int) {
        val p = player ?: return
        if (completedIndex !in activeTracks.indices) return
        val currentIdx = p.currentMediaItemIndex
        if (completedIndex >= currentIdx || completedIndex !in 0 until p.mediaItemCount) return

        removeTracksFromQueue(listOf(completedIndex), (currentIdx - 1).coerceAtLeast(0))
    }

    private fun handleArchivedEpisodes(archivedIds: Set<String>) {
        if (archivedIds.isEmpty()) return
        archivedPodcastTrackIds.addAll(archivedIds)
        val book = activeBook ?: return
        if (!book.isPodcastItem) return
        val p = player ?: return

        val matchingIndices = activeTracks.indices.filter { activeTracks[it].id in archivedIds }
        if (matchingIndices.isEmpty()) return

        val currentIdx = p.currentMediaItemIndex.takeIf { it in activeTracks.indices }
            ?: activePodcastTrackIndex
        val isCurrentArchived = currentIdx in matchingIndices

        if (isCurrentArchived) {
            val wasPlaying = p.isPlaying || p.playWhenReady
            val remainingCount = activeTracks.size - matchingIndices.size
            if (remainingCount <= 0 || !book.isPodcastNowPlayingQueue) {
                SpectrumDataBus.clear()
                clearActivePlaybackState(persistFirst = false)
                return
            }

            val removedBeforeCurrent = matchingIndices.count { it < currentIdx }
            val targetIndex = (currentIdx - removedBeforeCurrent).coerceIn(0, remainingCount - 1)
            removeTracksFromQueue(matchingIndices, targetIndex)
            currentHasVideoTrack = false
            currentTracksInspected = false
            currentVideoAspectRatio = 16f / 9f
            val nextTrack = activeTracks.getOrNull(targetIndex)
            updateAuthHeaderForTrack(book, nextTrack)
            val resumePos = nextTrack?.positionMs?.coerceAtLeast(0L) ?: 0L
            if (targetIndex in 0 until p.mediaItemCount) {
                p.seekTo(targetIndex, resumePos)
                p.playWhenReady = wasPlaying
                if (p.playbackState == Player.STATE_IDLE) {
                    p.prepare()
                }
            }
            syncPlaybackState(updateChapterMetadata = true)
            updateMediaButtonPreferencesForActiveBook()
            ensurePodcastChaptersForTrack(book, targetIndex)
        } else if (book.isPodcastNowPlayingQueue) {
            val removedBeforeCurrent = matchingIndices.count { it < currentIdx }
            val adjustedCurrentIdx = (currentIdx - removedBeforeCurrent).coerceAtLeast(0)
            removeTracksFromQueue(matchingIndices, adjustedCurrentIdx)
            syncPlaybackState(updateChapterMetadata = true)
            updateMediaButtonPreferencesForActiveBook()
        } else {
            // Single-show podcast: keep ExoPlayer indices aligned with DB trackIndex,
            // just mark archived tracks so auto-advance will stop instead of playing them.
            activeTracks = activeTracks.map { track ->
                if (track.id in archivedIds) {
                    track.copy(isArchived = true, positionMs = 0L, localUri = null)
                } else {
                    track
                }
            }
            syncPlaybackState(updateChapterMetadata = false)
        }
    }

    private fun removeTracksFromQueue(indicesToRemove: List<Int>, targetCurrentIndex: Int) {
        val p = player ?: return
        val validIndices = indicesToRemove
            .distinct()
            .filter { it in activeTracks.indices }
            .sorted()
        if (validIndices.isEmpty()) return
        val removeSet = validIndices.toSet()

        activeTracks = activeTracks
            .filterIndexed { idx, _ -> idx !in removeSet }
            .mapIndexed { newIdx, track -> track.copy(trackIndex = newIdx) }
        activeChapters = activeChapters
            .filterNot { it.trackIndex in removeSet }
            .map { ch ->
                val shift = validIndices.count { it < ch.trackIndex }
                if (shift > 0) ch.copy(trackIndex = ch.trackIndex - shift) else ch
            }
        activePodcastTrackIndex = if (activeTracks.isEmpty()) {
            -1
        } else {
            targetCurrentIndex.coerceIn(0, activeTracks.lastIndex)
        }
        lastChapterIndex = -1

        suppressTransitionCallbacks = true
        try {
            for (idx in validIndices.asReversed()) {
                if (idx in 0 until p.mediaItemCount) {
                    p.removeMediaItem(idx)
                }
            }
        } finally {
            suppressTransitionCallbacks = false
        }
    }

    private fun clearActivePlaybackState(
        persistFirst: Boolean,
        clearedByPodcastFinish: Boolean = false
    ) {
        if (persistFirst) {
            persistPosition(finished = false)
        }
        podcastChapterResolveJob?.cancel()
        player?.playWhenReady = false
        player?.stop()
        player?.clearMediaItems()
        activeBook = null
        activeTracks = emptyList()
        activeChapters = emptyList()
        nowPlayingBooksById = emptyMap()
        nowPlayingAuthByBookId = emptyMap()
        activePodcastAuthHeader = null
        activePodcastTrackIndex = -1
        lastChapterIndex = -1
        currentHasVideoTrack = false
        currentTracksInspected = false
        currentVideoAspectRatio = 16f / 9f
        updateMediaButtonPreferencesForActiveBook()
        PlaybackStateHolder.set(PlaybackState(clearedByPodcastFinish = clearedByPodcastFinish))
    }

    private fun persistPosition(finished: Boolean) {
        val p = player ?: return
        val book = activeBook ?: return
        val trackIdx = p.currentMediaItemIndex.coerceAtLeast(0)
        val posMs = p.currentPosition.coerceAtLeast(0L)
        val fallbackDur = p.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: book.totalDurationMs
        val tracksSnapshot = activeTracks
        val currentTrack = tracksSnapshot.getOrNull(trackIdx)
        if (book.isPodcastItem && currentTrack != null && currentTrack.id in archivedPodcastTrackIds) {
            return
        }
        lastSavedAtMs = System.currentTimeMillis()
        serviceScope.launch(Dispatchers.IO) {
            if (book.isPodcastItem && currentTrack != null) {
                if (!finished) {
                    val saved = podcastRepository.saveEpisodePosition(currentTrack.id, posMs)
                    if (!saved) return@launch
                } else if (podcastRepository.isEpisodeArchived(currentTrack.id)) {
                    return@launch
                }
            }
            if (!book.isPodcastNowPlayingQueue && !book.isVirtualPlaylistAlbum) {
                playbackRepository.savePosition(
                    bookId = book.id,
                    trackIndex = trackIdx,
                    positionMs = posMs,
                    tracks = tracksSnapshot,
                    fallbackDurationMs = fallbackDur,
                    finished = finished
                )
            }
        }
    }

    private fun persistPositionBlocking() {
        val p = player ?: return
        val book = activeBook ?: return
        val trackIdx = p.currentMediaItemIndex.coerceAtLeast(0)
        val posMs = p.currentPosition.coerceAtLeast(0L)
        val fallbackDur = p.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: book.totalDurationMs
        val tracksSnapshot = activeTracks
        val currentTrack = tracksSnapshot.getOrNull(trackIdx)
        if (book.isPodcastItem && currentTrack != null && currentTrack.id in archivedPodcastTrackIds) {
            return
        }
        lastSavedAtMs = System.currentTimeMillis()
        runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(1_500L) {
                if (book.isPodcastItem && currentTrack != null) {
                    val saved = podcastRepository.saveEpisodePosition(currentTrack.id, posMs)
                    if (!saved) return@withTimeoutOrNull
                }
                if (!book.isPodcastNowPlayingQueue && !book.isVirtualPlaylistAlbum) {
                    playbackRepository.savePosition(
                        bookId = book.id,
                        trackIndex = trackIdx,
                        positionMs = posMs,
                        tracks = tracksSnapshot,
                        fallbackDurationMs = fallbackDur,
                        finished = false
                    )
                }
            }
        }
    }

    private suspend fun loadAndPrepareBook(
        bookId: String,
        requestedTrackIndex: Int?,
        requestedPositionMs: Long?,
        autoPlay: Boolean,
        localOnly: Boolean = false
    ): Boolean {
        val p = player ?: return false
        val details = libraryRepository.loadBookDetails(bookId, localOnly = localOnly) ?: return false
        if (details.tracks.isEmpty()) return false

        // Persist previous book before switching
        if (activeBook != null && activeBook?.id != details.book.id) {
            persistPosition(finished = false)
        }

        activeBook = details.book
        activeTracks = details.tracks
        activeChapters = details.chapters
        lastChapterIndex = -1
        podcastChapterResolveJob?.cancel()
        handledFinishedPodcastTrackIds.clear()
        archivedPodcastTrackIds.clear()
        if (details.book.isPodcastNowPlayingQueue) {
            val uniqueBookIds = details.tracks.map { it.bookId }.distinct()
            val booksMap = mutableMapOf<String, Book>()
            val authMap = mutableMapOf<String, String?>()
            for (showId in uniqueBookIds) {
                libraryRepository.getBookById(showId)?.let { booksMap[showId] = it }
                val feed = podcastFeedDao.getFeedByBookId(showId)
                authMap[showId] = PodcastAuthHeader.buildBasicHeader(feed?.username, feed?.password)
            }
            nowPlayingBooksById = booksMap
            nowPlayingAuthByBookId = authMap
        } else {
            nowPlayingBooksById = emptyMap()
            nowPlayingAuthByBookId = emptyMap()
            activePodcastAuthHeader = if (details.book.isPodcastItem) {
                val feed = podcastFeedDao.getFeedByBookId(details.book.id)
                PodcastAuthHeader.buildBasicHeader(feed?.username, feed?.password)
            } else {
                null
            }
        }
        updateMediaButtonPreferencesForActiveBook()

        val startTrack = (requestedTrackIndex ?: details.position?.trackIndex ?: 0)
            .coerceIn(0, details.tracks.lastIndex)
        activePodcastTrackIndex = startTrack
        currentHasVideoTrack = false
        currentTracksInspected = false
        currentVideoAspectRatio = 16f / 9f
        updateAuthHeaderForTrack(details.book, details.tracks.getOrNull(startTrack))
        val startPos = when {
            requestedPositionMs != null -> requestedPositionMs.coerceAtLeast(0L)
            details.book.isPodcastNowPlayingQueue ->
                details.tracks.getOrNull(startTrack)?.positionMs?.coerceAtLeast(0L) ?: 0L
            details.book.isPodcastItem && requestedTrackIndex != null ->
                details.tracks.getOrNull(startTrack)?.positionMs?.coerceAtLeast(0L) ?: 0L
            else -> (details.position?.positionMs ?: 0L).coerceAtLeast(0L)
        }

        val initialChapterIdx = ChapterTimeCalculator.findChapterIndex(activeChapters, startTrack, startPos)
        val mediaItems = buildMediaItemsForBook(details.book, details.tracks, activeChapters, initialChapterIdx)
        if (mediaItems.isEmpty()) return false

        val effectiveSpeed = if (details.book.isSpokenWord) {
            preferencesRepository.preferences.first().playbackSpeed
        } else {
            1.0f
        }
        p.playbackParameters = PlaybackParameters(effectiveSpeed)
        SpectrumDataBus.setPlaybackSpeed(effectiveSpeed)
        p.setMediaItems(mediaItems, startTrack, startPos)
        p.prepare()
        p.playWhenReady = autoPlay
        lastChapterIndex = initialChapterIdx
        syncPlaybackState(updateChapterMetadata = false)
        val fallbackDur = details.book.totalDurationMs.takeIf { it > 0L }
            ?: details.tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
        lastSavedAtMs = System.currentTimeMillis()
        val startTrackArchived = details.book.isPodcastItem &&
            details.tracks.getOrNull(startTrack)?.isArchived == true
        if (!details.book.isPodcastNowPlayingQueue &&
            !details.book.isVirtualPlaylistAlbum &&
            !startTrackArchived
        ) {
            serviceScope.launch(Dispatchers.IO) {
                playbackRepository.savePosition(
                    bookId = details.book.id,
                    trackIndex = startTrack,
                    positionMs = startPos,
                    tracks = details.tracks,
                    fallbackDurationMs = fallbackDur,
                    finished = false
                )
            }
        }
        ensurePodcastChaptersForTrack(details.book, startTrack)
        return true
    }

    private fun buildMediaItemsForBook(
        book: Book,
        tracks: List<Track>,
        chapters: List<Chapter>,
        activeChapterIndex: Int
    ): List<MediaItem> {
        val defaultArtUri = resolveArtworkUri(book)
        val initialChapter = chapters.getOrNull(activeChapterIndex)
        return tracks.mapIndexedNotNull { index, track ->
            val playable = track.playableUri ?: return@mapIndexedNotNull null
            val uri = if (playable.startsWith("/")) Uri.fromFile(File(playable)) else Uri.parse(playable)
            val showBook = resolveShowBook(book, track)
            val artUri = if (book.isPodcastNowPlayingQueue) resolveArtworkUri(showBook) else defaultArtUri
            val metadata = if (book.isMusicOrPlaylist) {
                val trackChapter = chapters.firstOrNull { it.trackIndex == index }
                val musicInfo = resolveMusicTrackDisplayInfo(
                    book = book,
                    track = track,
                    chapter = trackChapter,
                    trackIndex = index,
                    totalTracks = tracks.size
                )
                MediaMetadata.Builder()
                    .setTitle(musicInfo.songTitle)
                    .setDisplayTitle(musicInfo.songTitle)
                    .setSubtitle(musicInfo.subtitle)
                    .setArtist(musicInfo.artistName)
                    .setAlbumTitle(musicInfo.collectionName)
                    .setDescription(musicInfo.subtitle)
                    .setTrackNumber(index + 1)
                    .setTotalTrackCount(tracks.size)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .apply { if (artUri != null) setArtworkUri(artUri) }
                    .build()
            } else if (book.isPodcastItem) {
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setDisplayTitle(track.title)
                    .setSubtitle(showBook.title)
                    .setArtist(showBook.author.ifBlank { showBook.title })
                    .setAlbumTitle(showBook.title)
                    .setDescription(track.description ?: showBook.title)
                    .setTrackNumber(index + 1)
                    .setTotalTrackCount(tracks.size)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                    .apply { if (artUri != null) setArtworkUri(artUri) }
                    .build()
            } else {
                val displayTitle = if (initialChapter != null && initialChapter.trackIndex == index) {
                    "${book.title} • ${initialChapter.title}"
                } else {
                    book.title
                }
                MediaMetadata.Builder()
                    .setTitle(displayTitle)
                    .setDisplayTitle(displayTitle)
                    .setSubtitle(book.author)
                    .setArtist(book.author)
                    .setAlbumTitle(book.title)
                    .setDescription(initialChapter?.title ?: track.title)
                    .setTrackNumber(index + 1)
                    .setTotalTrackCount(tracks.size)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK_CHAPTER)
                    .apply { if (artUri != null) setArtworkUri(artUri) }
                    .build()
            }
            MediaItem.Builder()
                .setMediaId("$BOOK_PREFIX${book.id}#track=$index")
                .setUri(uri)
                .setMediaMetadata(metadata)
                .build()
        }
    }

    private fun resolveArtworkUri(book: Book): Uri? {
        val cached = book.cachedThumbPath?.takeIf { it.isNotBlank() }
        if (cached != null) {
            val file = File(cached)
            if (file.exists()) return Uri.fromFile(file)
        }
        return book.thumbUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
    }

    private fun seekByDelta(deltaMs: Long) {
        val p = player ?: return
        val currentIdx = p.currentMediaItemIndex
        val currentPos = p.currentPosition.coerceAtLeast(0L)
        val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
        val target = currentPos + deltaMs
        val book = activeBook
        when {
            target < 0L && currentIdx > 0 -> {
                val prevDur = activeTracks.getOrNull(currentIdx - 1)?.durationMs ?: 0L
                val prevPos = (prevDur + target).coerceAtLeast(0L)
                p.seekTo(currentIdx - 1, prevPos)
            }
            target >= dur && book?.isPodcastItem == true -> {
                val finishedTrack = activeTracks.getOrNull(currentIdx)
                val nextTrack = activeTracks.getOrNull(currentIdx + 1)
                val canAdvanceToNext = currentIdx < p.mediaItemCount - 1 &&
                    nextTrack != null &&
                    (book.isPodcastNowPlayingQueue || (!nextTrack.isArchived && !nextTrack.isFinished))
                if (canAdvanceToNext) {
                    if (finishedTrack != null) {
                        triggerPodcastEpisodeFinished(finishedTrack.bookId, finishedTrack.id)
                    }
                    p.seekTo(currentIdx + 1, 0L)
                    pruneCompletedPodcastTrack(currentIdx)
                } else {
                    finishAndStopPodcastEpisode(finishedTrack)
                    return
                }
            }
            target >= dur && currentIdx < p.mediaItemCount - 1 -> {
                p.seekTo(currentIdx + 1, (target - dur).coerceAtLeast(0L))
            }
            else -> {
                p.seekTo(target.coerceIn(0L, dur))
            }
        }
        persistPosition(finished = false)
        syncPlaybackState(updateChapterMetadata = true)
    }

    private fun jumpToChapter(chapterIndex: Int) {
        val p = player ?: return
        val chapter = activeChapters.getOrNull(chapterIndex) ?: return
        val trackIdx = chapter.trackIndex.coerceIn(0, (p.mediaItemCount - 1).coerceAtLeast(0))
        p.seekTo(trackIdx, chapter.startOffsetMs.coerceAtLeast(0L))
        persistPosition(finished = false)
        syncPlaybackState(updateChapterMetadata = true)
    }

    private fun skipChapter(delta: Int) {
        val p = player ?: return
        if (activeChapters.isEmpty()) {
            if (delta > 0 && p.hasNextMediaItem()) p.seekToNextMediaItem()
            else if (delta < 0 && p.hasPreviousMediaItem()) p.seekToPreviousMediaItem()
            return
        }
        val currentIdx = ChapterTimeCalculator.findChapterIndex(
            activeChapters,
            p.currentMediaItemIndex,
            p.currentPosition
        ).coerceAtLeast(0)

        if (delta < 0) {
            val currentChapter = activeChapters[currentIdx]
            // If more than 5 seconds into the chapter, restart current chapter; else go to previous
            if (p.currentMediaItemIndex == currentChapter.trackIndex &&
                p.currentPosition - currentChapter.startOffsetMs > 5_000L
            ) {
                jumpToChapter(currentIdx)
                return
            }
        }
        val target = (currentIdx + delta).coerceIn(0, activeChapters.lastIndex)
        jumpToChapter(target)
    }

    private fun buildFolderItem(id: String, title: String): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_AUDIO_BOOKS)
            .build()
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun buildPlayableBookBrowseItem(book: Book): MediaItem {
        val artUri = resolveArtworkUri(book)
        val metadata = MediaMetadata.Builder()
            .setTitle(book.title)
            .setSubtitle(book.author)
            .setArtist(book.author)
            .setAlbumTitle(book.title)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(
                when {
                    book.isPlaylistItem -> MediaMetadata.MEDIA_TYPE_PLAYLIST
                    book.isMusicLibraryItem -> MediaMetadata.MEDIA_TYPE_ALBUM
                    else -> MediaMetadata.MEDIA_TYPE_AUDIO_BOOK
                }
            )
            .apply { if (artUri != null) setArtworkUri(artUri) }
            .build()
        return MediaItem.Builder()
            .setMediaId("$BOOK_PREFIX${book.id}")
            .setMediaMetadata(metadata)
            .build()
    }

    private val libraryCallback = object : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(rewindCommand)
                .add(forwardCommand)
                .add(loadBookCommand)
                .add(selectChapterCommand)
                .add(nextChapterCommand)
                .add(prevChapterCommand)
                .add(persistNowCommand)
                .add(clearPlaybackCommand)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .setMediaButtonPreferences(buildMediaButtonPreferencesForCurrentBook())
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            return when (customCommand.customAction) {
                ACTION_REWIND_30 -> {
                    seekByDelta(-SEEK_INCREMENT_MS)
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                ACTION_FORWARD_30 -> {
                    seekByDelta(SEEK_INCREMENT_MS)
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                ACTION_SELECT_CHAPTER -> {
                    val idx = args.getInt(EXTRA_CHAPTER_INDEX, -1)
                    if (idx >= 0) jumpToChapter(idx)
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                ACTION_NEXT_CHAPTER -> {
                    skipChapter(1)
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                ACTION_PREV_CHAPTER -> {
                    skipChapter(-1)
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                ACTION_PERSIST_NOW -> {
                    persistPosition(finished = false)
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                ACTION_CLEAR_PLAYBACK -> {
                    clearActivePlaybackState(persistFirst = true)
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                ACTION_LOAD_BOOK -> {
                    val bookId = args.getString(EXTRA_BOOK_ID).orEmpty()
                    val trackIdx = if (args.containsKey(EXTRA_TRACK_INDEX)) args.getInt(EXTRA_TRACK_INDEX) else null
                    val posMs = if (args.containsKey(EXTRA_POSITION_MS)) args.getLong(EXTRA_POSITION_MS) else null
                    val autoPlay = args.getBoolean(EXTRA_AUTO_PLAY, true)
                    val localOnly = args.getBoolean(EXTRA_LOCAL_ONLY, false)
                    serviceScope.future {
                        val ok = loadAndPrepareBook(bookId, trackIdx, posMs, autoPlay, localOnly)
                        if (ok) {
                            SessionResult(SessionResult.RESULT_SUCCESS)
                        } else {
                            SessionResult(SessionError.ERROR_IO)
                        }
                    }
                }
                else -> super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = buildFolderItem(ROOT_ID, "PlexBook")
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            return serviceScope.future(Dispatchers.IO) {
                val items: List<MediaItem> = when (parentId) {
                    ROOT_ID -> listOf(
                        buildFolderItem(CONTINUE_LISTENING_ID, "Continue Listening"),
                        buildFolderItem(DOWNLOADED_ID, "Downloaded Books"),
                        buildFolderItem(ALL_BOOKS_ID, "All Books")
                    )
                    CONTINUE_LISTENING_ID -> {
                        libraryRepository.getContinueListeningBooks()
                            .map { buildPlayableBookBrowseItem(it) }
                    }
                    DOWNLOADED_ID -> {
                        libraryRepository.getLocallyAvailableBooks()
                            .map { buildPlayableBookBrowseItem(it) }
                    }
                    ALL_BOOKS_ID -> {
                        libraryRepository.getAllBooks()
                            .map { buildPlayableBookBrowseItem(it) }
                    }
                    else -> emptyList()
                }
                LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            return serviceScope.future(Dispatchers.IO) {
                if (mediaId.startsWith(BOOK_PREFIX)) {
                    val bookId = mediaId.removePrefix(BOOK_PREFIX).substringBefore("#")
                    val book = libraryRepository.getBookById(bookId)
                    if (book != null) {
                        return@future LibraryResult.ofItem(buildPlayableBookBrowseItem(book), null)
                    }
                }
                LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            }
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val firstId = mediaItems.firstOrNull()?.mediaId.orEmpty()
            if (!firstId.startsWith(BOOK_PREFIX)) {
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }
            val bookId = firstId.removePrefix(BOOK_PREFIX).substringBefore("#")
            return serviceScope.future {
                val details = libraryRepository.loadBookDetails(bookId)
                    ?: return@future MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)

                activeBook = details.book
                activeTracks = details.tracks
                activeChapters = details.chapters
                lastChapterIndex = -1
                updateMediaButtonPreferencesForActiveBook()

                val resumeTrack = (details.position?.trackIndex ?: 0)
                    .coerceIn(0, (details.tracks.lastIndex).coerceAtLeast(0))
                val resumePos = (details.position?.positionMs ?: 0L).coerceAtLeast(0L)
                val initialChapter = ChapterTimeCalculator.findChapterIndex(activeChapters, resumeTrack, resumePos)
                val resolvedItems = buildMediaItemsForBook(details.book, details.tracks, activeChapters, initialChapter)

                val effectiveSpeed = if (details.book.isAudiobookLibraryItem) {
                    preferencesRepository.preferences.first().playbackSpeed
                } else {
                    1.0f
                }
                player?.playbackParameters = PlaybackParameters(effectiveSpeed)
                SpectrumDataBus.setPlaybackSpeed(effectiveSpeed)
                lastChapterIndex = initialChapter
                ensurePodcastChaptersForTrack(details.book, resumeTrack)

                MediaSession.MediaItemsWithStartPosition(resolvedItems, resumeTrack, resumePos)
            }
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            return serviceScope.future {
                val recentBookId = playbackRepository.getMostRecentBookId()
                    ?: libraryRepository.getLocallyAvailableBooks().firstOrNull()?.id
                    ?: libraryRepository.getAllBooks().firstOrNull()?.id
                    ?: return@future MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)

                val details = libraryRepository.loadBookDetails(recentBookId)
                    ?: return@future MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)

                activeBook = details.book
                activeTracks = details.tracks
                activeChapters = details.chapters
                lastChapterIndex = -1
                updateMediaButtonPreferencesForActiveBook()

                val resumeTrack = (details.position?.trackIndex ?: 0)
                    .coerceIn(0, (details.tracks.lastIndex).coerceAtLeast(0))
                val resumePos = (details.position?.positionMs ?: 0L).coerceAtLeast(0L)
                val initialChapter = ChapterTimeCalculator.findChapterIndex(activeChapters, resumeTrack, resumePos)
                val resolvedItems = buildMediaItemsForBook(details.book, details.tracks, activeChapters, initialChapter)

                val effectiveSpeed = if (details.book.isAudiobookLibraryItem) {
                    preferencesRepository.preferences.first().playbackSpeed
                } else {
                    1.0f
                }
                player?.playbackParameters = PlaybackParameters(effectiveSpeed)
                SpectrumDataBus.setPlaybackSpeed(effectiveSpeed)
                lastChapterIndex = initialChapter
                ensurePodcastChaptersForTrack(details.book, resumeTrack)

                MediaSession.MediaItemsWithStartPosition(resolvedItems, resumeTrack, resumePos)
            }
        }
    }
}
