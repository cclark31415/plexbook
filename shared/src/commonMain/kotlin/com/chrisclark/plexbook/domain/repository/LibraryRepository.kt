package com.chrisclark.plexbook.domain.repository

import com.chrisclark.plexbook.data.local.BookDao
import com.chrisclark.plexbook.data.local.BookEntity
import com.chrisclark.plexbook.data.local.ChapterDao
import com.chrisclark.plexbook.data.local.ChapterEntity
import com.chrisclark.plexbook.data.local.PlaybackPositionDao
import com.chrisclark.plexbook.data.local.PodcastNowPlayingDao
import com.chrisclark.plexbook.data.local.TrackDao
import com.chrisclark.plexbook.data.local.TrackEntity
import com.chrisclark.plexbook.data.local.toDomain
import com.chrisclark.plexbook.data.parser.Mp4ChapterParser
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.data.remote.PlexApiClient
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.BookWithProgress
import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.PLEX_PLAYLIST_SECTION_KEY
import com.chrisclark.plexbook.domain.model.PLAYLIST_ALBUM_ID_PREFIX
import com.chrisclark.plexbook.domain.model.PODCAST_NOW_PLAYING_BOOK_ID
import com.chrisclark.plexbook.domain.model.PlaybackPosition
import com.chrisclark.plexbook.domain.model.PodcastNowPlayingItem
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.model.isAudiobookSectionTitle
import com.chrisclark.plexbook.domain.util.PlaylistAlbumResolver
import com.chrisclark.plexbook.domain.util.PlexTrackDeduplication
import com.chrisclark.plexbook.domain.util.SortKey
import com.chrisclark.plexbook.platform.LocalFileByteReader
import com.chrisclark.plexbook.platform.NetworkMonitor
import com.chrisclark.plexbook.platform.findDownloadedTrackFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class LoadedBookDetails(
    val book: Book,
    val tracks: List<Track>,
    val chapters: List<Chapter>,
    val position: PlaybackPosition?
)

class LibraryRepository(
    private val bookDao: BookDao,
    private val trackDao: TrackDao,
    private val chapterDao: ChapterDao,
    private val positionDao: PlaybackPositionDao,
    private val podcastNowPlayingDao: PodcastNowPlayingDao,
    private val plexApiClient: PlexApiClient,
    private val preferencesRepository: PreferencesRepository,
    private val networkMonitor: NetworkMonitor,
    private val localFileByteReader: LocalFileByteReader
) {
    fun observeAllBooks(): Flow<List<BookWithProgress>> =
        bookDao.observeAllBooksWithProgress().map { rows ->
            rows.map { it.toDomain() }
        }

    fun observeBook(bookId: String): Flow<BookWithProgress?> =
        bookDao.observeBookWithProgress(bookId).map { it?.toDomain() }

    fun observeTracksForBook(bookId: String): Flow<List<Track>> =
        trackDao.observeTracksForBook(bookId).map { rows ->
            rows.map { it.toDomain() }
        }

    fun observePodcastNowPlayingItems(): Flow<List<PodcastNowPlayingItem>> =
        podcastNowPlayingDao.observeNowPlayingItems().map { rows ->
            rows.map { it.toDomain() }
        }

    fun observeDownloadedPlaylistTracks(): Flow<List<Track>> =
        trackDao.observeDownloadedPlaylistTracks().map { rows ->
            rows.map { it.toDomain() }
        }

    suspend fun getBookById(bookId: String): Book? {
        if (bookId == PODCAST_NOW_PLAYING_BOOK_ID) {
            return loadPodcastNowPlayingDetails()?.book
        }
        if (bookId.startsWith(PLAYLIST_ALBUM_ID_PREFIX)) {
            return loadVirtualPlaylistAlbumDetails(bookId)?.book
        }
        return bookDao.getBookById(bookId)?.toDomain()
    }

    suspend fun getContinueListeningBooks(): List<Book> =
        bookDao.getContinueListeningBooks().map { it.toDomain() }

    suspend fun getDownloadedBooks(): List<Book> =
        bookDao.getDownloadedBooks().map { it.toDomain() }

    suspend fun getAllBooks(): List<Book> =
        bookDao.getAllBooks().map { it.toDomain() }

    suspend fun getLocallyAvailableBooks(): List<Book> =
        bookDao.getLocallyAvailableBooks().map { it.toDomain() }

    /**
     * Syncs all selected Plex audiobook sections into Room, preserving local download metadata.
     * Silently skips network calls if offline.
     */
    suspend fun syncPlexLibrary(): Result<Int> {
        if (!networkMonitor.isOnline.value) {
            return Result.success(0)
        }
        val prefs = preferencesRepository.preferences.first()
        val token = prefs.plexToken
        val serverUrl = prefs.plexServerUrl
        val sectionKeys = prefs.selectedLibraryKeys
        if (token.isNullOrBlank() || serverUrl.isNullOrBlank() || sectionKeys.isEmpty()) {
            return Result.success(0)
        }

        return runCatching {
            val existingById = bookDao.getBooksBySource(BookSource.PLEX.name).associateBy { it.id }
            val sectionTitlesByKey = runCatching {
                plexApiClient.getMusicLibraries(serverUrl, token)
                    .associate { it.key to it.title }
            }.getOrDefault(emptyMap())
            val fetchedBooks = mutableListOf<BookEntity>()

            for (sectionKey in sectionKeys) {
                val sectionTitle = sectionTitlesByKey[sectionKey]
                val albums = plexApiClient.getAudiobooks(serverUrl, sectionKey, token)
                for (album in albums) {
                    if (album.ratingKey.isBlank()) continue
                    val id = "plex-${album.ratingKey}"
                    val existing = existingById[id]
                    val title = album.title.ifBlank { "Untitled Audiobook" }
                    val author = album.parentTitle?.takeIf { it.isNotBlank() }
                        ?: album.originalTitle?.takeIf { it.isNotBlank() }
                        ?: "Unknown Author"
                    val thumbUrl = plexApiClient.getThumbUrl(serverUrl, album.thumb, token)

                    fetchedBooks.add(
                        BookEntity(
                            id = id,
                            source = BookSource.PLEX.name,
                            title = title,
                            sortTitle = SortKey.compute(title),
                            author = author,
                            thumbUrl = thumbUrl,
                            cachedThumbPath = existing?.cachedThumbPath,
                            ratingKey = album.ratingKey,
                            totalDurationMs = album.duration.takeIf { it > 0L }
                                ?: existing?.totalDurationMs
                                ?: 0L,
                            isDownloaded = existing?.isDownloaded ?: false,
                            downloadFolderPath = existing?.downloadFolderPath,
                            addedAt = album.addedAt * 1000L,
                            librarySectionKey = sectionKey,
                            librarySectionTitle = sectionTitle ?: existing?.librarySectionTitle
                        )
                    )
                }
            }

            val hasMusicSection = sectionKeys.any { key ->
                val title = sectionTitlesByKey[key]
                !title.isNullOrBlank() && !isAudiobookSectionTitle(title)
            }
            if (hasMusicSection) {
                val playlists = runCatching {
                    plexApiClient.getAudioPlaylists(serverUrl, token)
                }.getOrDefault(emptyList())
                for (playlist in playlists) {
                    if (playlist.ratingKey.isBlank()) continue
                    val id = "plex-playlist-${playlist.ratingKey}"
                    val existing = existingById[id]
                    val title = playlist.title.ifBlank { "Untitled Playlist" }
                    val trackCountLabel = when (playlist.leafCount) {
                        0 -> "Playlist"
                        1 -> "1 track"
                        else -> "${playlist.leafCount} tracks"
                    }
                    val thumbUrl = plexApiClient.getThumbUrl(
                        serverUrl,
                        playlist.composite?.takeIf { it.isNotBlank() } ?: playlist.thumb,
                        token
                    )
                    fetchedBooks.add(
                        BookEntity(
                            id = id,
                            source = BookSource.PLEX.name,
                            title = title,
                            sortTitle = SortKey.compute(title),
                            author = trackCountLabel,
                            thumbUrl = thumbUrl,
                            cachedThumbPath = existing?.cachedThumbPath,
                            ratingKey = playlist.ratingKey,
                            totalDurationMs = playlist.duration.takeIf { it > 0L }
                                ?: existing?.totalDurationMs
                                ?: 0L,
                            isDownloaded = existing?.isDownloaded ?: false,
                            downloadFolderPath = existing?.downloadFolderPath,
                            addedAt = playlist.addedAt * 1000L,
                            librarySectionKey = PLEX_PLAYLIST_SECTION_KEY,
                            librarySectionTitle = "Playlists"
                        )
                    )
                }
            }

            if (fetchedBooks.isNotEmpty()) {
                val unique = fetchedBooks.associateBy { it.id }.values.toList()
                bookDao.upsertBooks(unique)
                bookDao.deleteStaleNonDownloadedPlexBooks(unique.map { it.id })
                backfillDownloadedPlaylistMetadata()
                unique.size
            } else {
                bookDao.deleteNonDownloadedPlexBooks()
                0
            }
        }
    }

    /**
     * Populates source album/artist metadata on tracks of already-downloaded playlists
     * that were downloaded before album metadata columns existed, preserving all local URIs.
     */
    private suspend fun backfillDownloadedPlaylistMetadata() {
        val downloadedPlaylists = bookDao.getDownloadedBooks()
            .map { it.toDomain() }
            .filter { it.isPlaylistItem }
        for (playlist in downloadedPlaylists) {
            val tracks = trackDao.getTracksForBook(playlist.id)
            val missingAlbumMeta = tracks.isEmpty() ||
                tracks.any { !it.localUri.isNullOrBlank() && it.albumRatingKey.isNullOrBlank() && it.albumTitle.isNullOrBlank() }
            if (missingAlbumMeta) {
                runCatching { loadBookDetails(playlist.id, forceRefreshTracks = true) }
            }
        }
    }

    /**
     * Loads full track & chapter details for a book, fetching from Plex or parsing MP4/M4B atoms if needed.
     */
    suspend fun loadBookDetails(
        bookId: String,
        forceRefreshTracks: Boolean = false,
        localOnly: Boolean = false
    ): LoadedBookDetails? {
        if (bookId == PODCAST_NOW_PLAYING_BOOK_ID) {
            return loadPodcastNowPlayingDetails()
        }
        if (bookId.startsWith(PLAYLIST_ALBUM_ID_PREFIX)) {
            return loadVirtualPlaylistAlbumDetails(bookId)
        }
        val bookEntity = bookDao.getBookById(bookId) ?: return null
        var book = bookEntity.toDomain()
        var tracks = trackDao.getTracksForBook(bookId).map { it.toDomain() }
        var chapters = chapterDao.getChaptersForBook(bookId).map { it.toDomain() }
        val position = positionDao.getPosition(bookId)?.toDomain()

        val needsPlaylistTrackMetadata = book.isPlaylistItem &&
            tracks.isNotEmpty() &&
            tracks.all { it.thumbUrl.isNullOrBlank() || (it.albumRatingKey.isNullOrBlank() && it.albumTitle.isNullOrBlank()) }

        if (book.source == BookSource.PLEX && (tracks.isEmpty() || forceRefreshTracks || needsPlaylistTrackMetadata) && networkMonitor.isOnline.value) {
            val prefs = preferencesRepository.preferences.first()
            val token = prefs.plexToken
            val serverUrl = prefs.plexServerUrl
            val ratingKey = book.ratingKey
            if (!token.isNullOrBlank() && !serverUrl.isNullOrBlank() && !ratingKey.isNullOrBlank()) {
                runCatching {
                    val existingTracksById = tracks.associateBy { it.id }
                    val existingTracksByCanonicalKey = tracks
                        .mapNotNull { existing ->
                            val key = PlexTrackDeduplication.canonicalKey(
                                bookId = book.id,
                                trackId = existing.id,
                                streamUrl = existing.streamUrl
                            )
                            if (key != null && !existing.localUri.isNullOrBlank()) key to existing else null
                        }
                        .toMap()
                    val plexTracks = if (book.isPlaylistItem) {
                        plexApiClient.getPlaylistItems(serverUrl, ratingKey, token)
                    } else {
                        plexApiClient.getAlbumTracks(serverUrl, ratingKey, token)
                    }
                    val newTrackEntities = mutableListOf<TrackEntity>()
                    val newChapterEntities = mutableListOf<ChapterEntity>()
                    plexTracks.forEachIndexed { idx, trackDto ->
                        val media = trackDto.media.firstOrNull()
                        val part = media?.parts?.firstOrNull()
                        val partKey = part?.key ?: return@forEachIndexed
                        val trackId = "${book.id}-track-${trackDto.ratingKey.ifBlank { idx.toString() }}-$idx"
                        val streamUrl = plexApiClient.getStreamUrl(serverUrl, partKey, token)
                        val canonicalKey = PlexTrackDeduplication.canonicalKey(
                            bookId = book.id,
                            trackId = trackId,
                            streamUrl = streamUrl
                        )
                        val durationMs = part.duration.takeIf { it > 0L }
                            ?: media.duration.takeIf { it > 0L }
                            ?: trackDto.duration.coerceAtLeast(0L)
                        val rawContainer = part.container ?: media.container
                        val partFileExt = part.file
                            ?.substringAfterLast('/')
                            ?.substringAfterLast('\\')
                            ?.substringAfterLast('.', "")
                            ?.trim()
                            ?.lowercase()
                            ?.takeIf { it.isNotBlank() }
                        val container = if (rawContainer.equals("mp4", ignoreCase = true) &&
                            partFileExt in setOf("m4b", "m4a")
                        ) {
                            partFileExt
                        } else {
                            rawContainer ?: partFileExt
                        }
                        val trackDisplayTitle = if (book.isPlaylistItem) {
                            val artist = trackDto.grandparentTitle?.takeIf { it.isNotBlank() }
                                ?: trackDto.originalTitle?.takeIf { it.isNotBlank() }
                            val baseTitle = trackDto.title.ifBlank { "Track ${idx + 1}" }
                            if (artist != null) "$baseTitle — $artist" else baseTitle
                        } else {
                            trackDto.title.ifBlank { "Track ${idx + 1}" }
                        }

                        val trackThumbUrl = plexApiClient.getThumbUrl(
                            serverUrl,
                            trackDto.thumb?.takeIf { it.isNotBlank() } ?: trackDto.parentThumb,
                            token
                        )
                        val trackAlbumRatingKey = trackDto.parentRatingKey?.takeIf { it.isNotBlank() }
                            ?: if (!book.isPlaylistItem) book.ratingKey else null
                        val trackAlbumTitle = trackDto.parentTitle?.takeIf { it.isNotBlank() }
                            ?: if (!book.isPlaylistItem && book.isMusicLibraryItem) book.title else null
                        val trackArtistName = trackDto.grandparentTitle?.takeIf { it.isNotBlank() }
                            ?: trackDto.originalTitle?.takeIf { it.isNotBlank() }
                            ?: if (!book.isPlaylistItem && book.isMusicLibraryItem) book.author else null

                        newTrackEntities.add(
                            TrackEntity(
                                id = trackId,
                                bookId = book.id,
                                trackIndex = idx,
                                title = trackDisplayTitle,
                                durationMs = durationMs,
                                streamUrl = streamUrl,
                                localUri = existingTracksById[trackId]?.localUri
                                    ?: existingTracksById["${book.id}-track-${trackDto.ratingKey.ifBlank { idx.toString() }}"]?.localUri
                                    ?: canonicalKey?.let { existingTracksByCanonicalKey[it]?.localUri },
                                container = container,
                                thumbUrl = trackThumbUrl ?: existingTracksById[trackId]?.thumbUrl,
                                albumRatingKey = trackAlbumRatingKey ?: existingTracksById[trackId]?.albumRatingKey,
                                albumTitle = trackAlbumTitle ?: existingTracksById[trackId]?.albumTitle,
                                artistName = trackArtistName ?: existingTracksById[trackId]?.artistName
                            )
                        )

                        if (trackDto.chapters.isNotEmpty()) {
                            trackDto.chapters.forEachIndexed { cIdx, ch ->
                                newChapterEntities.add(
                                    ChapterEntity(
                                        id = "${book.id}-ch-$idx-$cIdx",
                                        bookId = book.id,
                                        trackIndex = idx,
                                        chapterIndex = cIdx,
                                        title = ch.tag?.takeIf { it.isNotBlank() } ?: "Chapter ${cIdx + 1}",
                                        startOffsetMs = ch.startTimeOffset.coerceAtLeast(0L),
                                        endOffsetMs = ch.endTimeOffset
                                    )
                                )
                            }
                        }
                    }

                    // Fallback: parse M4B/MP4 chapters via HTTP Range if Plex returned none
                    if (newChapterEntities.isEmpty() && newTrackEntities.size == 1) {
                        val singleTrack = newTrackEntities.first()
                        val isMp4Like = singleTrack.container?.lowercase() in setOf("mp4", "m4b", "m4a", "mov") ||
                            singleTrack.streamUrl?.contains(".m4b", ignoreCase = true) == true ||
                            singleTrack.streamUrl?.contains(".m4a", ignoreCase = true) == true
                        if (isMp4Like && !singleTrack.streamUrl.isNullOrBlank()) {
                            val parsed = Mp4ChapterParser.parseFromRemoteUrl(singleTrack.streamUrl, plexApiClient)
                            parsed.forEachIndexed { cIdx, ch ->
                                newChapterEntities.add(
                                    ChapterEntity(
                                        id = "${book.id}-mp4ch-0-$cIdx",
                                        bookId = book.id,
                                        trackIndex = 0,
                                        chapterIndex = cIdx,
                                        title = ch.title,
                                        startOffsetMs = ch.startTimeMs,
                                        endOffsetMs = parsed.getOrNull(cIdx + 1)?.startTimeMs
                                    )
                                )
                            }
                        }
                    }

                    // Multi-track (or playlist) fallback: treat each track as a chapter if still no chapters
                    if (newChapterEntities.isEmpty() && (newTrackEntities.size > 1 || (book.isPlaylistItem && newTrackEntities.isNotEmpty()))) {
                        newTrackEntities.forEachIndexed { idx, t ->
                            newChapterEntities.add(
                                ChapterEntity(
                                    id = "${book.id}-trch-$idx",
                                    bookId = book.id,
                                    trackIndex = idx,
                                    chapterIndex = idx,
                                    title = t.title,
                                    startOffsetMs = 0L,
                                    endOffsetMs = t.durationMs.takeIf { it > 0L }
                                )
                            )
                        }
                    }

                    if (newTrackEntities.isNotEmpty()) {
                        trackDao.deleteTracksForBook(book.id)
                        trackDao.upsertTracks(newTrackEntities)
                        val totalDur = newTrackEntities.sumOf { it.durationMs }
                        if (totalDur > 0L && totalDur != book.totalDurationMs) {
                            bookDao.updateTotalDuration(book.id, totalDur)
                            book = book.copy(totalDurationMs = totalDur)
                        }
                        tracks = newTrackEntities.map { it.toDomain() }
                    }

                    if (newChapterEntities.isNotEmpty()) {
                        chapterDao.deleteChaptersForBook(book.id)
                        chapterDao.upsertChapters(newChapterEntities)
                        chapters = newChapterEntities.map { it.toDomain() }
                    }
                }
            }
        }

        // Reconcile localUri with downloaded files on disk (self-heals books whose tracks
        // were re-fetched after a sync while the files already exist in downloadFolderPath).
        if (book.source == BookSource.PLEX && tracks.isNotEmpty()) {
            val folderPath = book.downloadFolderPath?.takeIf { it.isNotBlank() }
            if (folderPath != null) {
                tracks = tracks.map { track ->
                    if (!track.localUri.isNullOrBlank()) {
                        track
                    } else {
                        val canonicalKey = PlexTrackDeduplication.canonicalKey(
                            bookId = book.id,
                            trackId = track.id,
                            streamUrl = track.streamUrl
                        )
                        val recovered = findDownloadedTrackFile(
                            folderPath = folderPath,
                            trackIndex = track.trackIndex,
                            container = track.container,
                            canonicalKey = canonicalKey
                        )
                        if (recovered != null) {
                            trackDao.updateLocalUri(track.id, recovered)
                            track.copy(localUri = recovered)
                        } else {
                            track
                        }
                    }
                }
            }
            val anyLocalTrack = tracks.any { !it.localUri.isNullOrBlank() }
            if (book.isDownloaded && !anyLocalTrack) {
                bookDao.updateDownloadState(book.id, false, null, null)
                book = book.copy(isDownloaded = false, downloadFolderPath = null)
            } else if (!book.isDownloaded && anyLocalTrack) {
                bookDao.updateDownloadState(book.id, true, book.downloadFolderPath, book.cachedThumbPath)
                book = book.copy(isDownloaded = true)
            }
        }

        // Attach locally downloaded files from playlists onto matching album tracks (in-memory,
        // without altering direct album download state or file reference counts).
        var matchedPlaylistAlbumTracks: List<Track> = emptyList()
        if (book.isMusicLibraryItem) {
            val downloadedPlaylistTracks = trackDao.getDownloadedPlaylistTracks().map { it.toDomain() }
            if (downloadedPlaylistTracks.isNotEmpty()) {
                val localUriByCanonicalKey = LinkedHashMap<String, String>()
                for (pt in downloadedPlaylistTracks) {
                    val uri = pt.localUri?.takeIf { it.isNotBlank() } ?: continue
                    val key = PlexTrackDeduplication.canonicalKey(pt.bookId, pt.id, pt.streamUrl) ?: continue
                    if (key !in localUriByCanonicalKey) {
                        localUriByCanonicalKey[key] = uri
                    }
                }
                if (tracks.isNotEmpty() && localUriByCanonicalKey.isNotEmpty()) {
                    tracks = tracks.map { track ->
                        if (!track.localUri.isNullOrBlank()) {
                            track
                        } else {
                            val key = PlexTrackDeduplication.canonicalKey(book.id, track.id, track.streamUrl)
                            val sharedUri = key?.let { localUriByCanonicalKey[it] }
                            if (sharedUri != null) track.copy(localUri = sharedUri) else track
                        }
                    }
                }
                matchedPlaylistAlbumTracks = PlaylistAlbumResolver.resolvePlaylistDerivedAlbums(
                    allBooks = listOf(BookWithProgress(book, position)),
                    downloadedPlaylistTracks = downloadedPlaylistTracks
                ).firstOrNull { it.bookWithProgress.book.id == book.id }?.tracks.orEmpty()

                if (tracks.isEmpty() && matchedPlaylistAlbumTracks.isNotEmpty()) {
                    val built = PlaylistAlbumResolver.buildPlayableAlbumTracks(book.id, matchedPlaylistAlbumTracks)
                    tracks = built.first
                    chapters = built.second
                }
            }
        }

        // Local MP4/M4B chapter parse fallback if chapters weren't extracted yet
        if (chapters.isEmpty() && tracks.isNotEmpty()) {
            val parsedLocal = parseLocalMp4ChaptersIfNeeded(book.id, tracks)
            if (parsedLocal.isNotEmpty()) {
                chapterDao.upsertChapters(parsedLocal)
                chapters = parsedLocal.map { it.toDomain() }
            }
        }

        val restrictToLocalTracks = book.source == BookSource.PLEX &&
            (localOnly || !networkMonitor.isOnline.value)
        var (effectiveTracks, effectiveChapters) = if (restrictToLocalTracks) {
            filterTracksForOfflinePlayback(tracks, chapters)
        } else {
            tracks to chapters
        }
        if (restrictToLocalTracks && effectiveTracks.isEmpty() && matchedPlaylistAlbumTracks.isNotEmpty()) {
            val built = PlaylistAlbumResolver.buildPlayableAlbumTracks(book.id, matchedPlaylistAlbumTracks)
            effectiveTracks = built.first
            effectiveChapters = built.second
        }

        return LoadedBookDetails(
            book = book,
            tracks = effectiveTracks,
            chapters = effectiveChapters,
            position = position
        )
    }

    private suspend fun loadVirtualPlaylistAlbumDetails(bookId: String): LoadedBookDetails? {
        val allBooks = bookDao.getAllBooks().map { BookWithProgress(it.toDomain()) }
        val downloadedPlaylistTracks = trackDao.getDownloadedPlaylistTracks().map { it.toDomain() }
        val resolved = PlaylistAlbumResolver.resolvePlaylistDerivedAlbums(
            allBooks = allBooks,
            downloadedPlaylistTracks = downloadedPlaylistTracks
        ).firstOrNull { it.bookWithProgress.book.id == bookId } ?: return null
        val (tracks, chapters) = PlaylistAlbumResolver.buildPlayableAlbumTracks(bookId, resolved.tracks)
        if (tracks.isEmpty()) return null
        return LoadedBookDetails(
            book = resolved.bookWithProgress.book,
            tracks = tracks,
            chapters = chapters,
            position = null
        )
    }

    private suspend fun parseLocalMp4ChaptersIfNeeded(
        bookId: String,
        tracks: List<Track>
    ): List<ChapterEntity> {
        val result = mutableListOf<ChapterEntity>()
        tracks.forEachIndexed { idx, track ->
            val localUri = track.localUri ?: return@forEachIndexed
            val isMp4 = track.container?.lowercase() in setOf("mp4", "m4b", "m4a", "mov") ||
                localUri.contains(".m4b", ignoreCase = true) ||
                localUri.contains(".m4a", ignoreCase = true)
            if (!isMp4) return@forEachIndexed

            val head = localFileByteReader.readHeaderBytes(localUri, 4 * 1024 * 1024)
            var parsed = if (head != null) Mp4ChapterParser.parseFromBytes(head, 0L) else emptyList()
            if (parsed.isEmpty()) {
                val tailPair = localFileByteReader.readTailBytes(localUri, 4 * 1024 * 1024)
                if (tailPair != null) {
                    val (tailBytes, tailStartOffset) = tailPair
                    val moovOffset = Mp4ChapterParser.findMoovOffset(tailBytes)
                    if (moovOffset >= 0) {
                        val slice = tailBytes.copyOfRange(moovOffset, tailBytes.size)
                        parsed = Mp4ChapterParser.parseFromBytes(slice, tailStartOffset + moovOffset)
                    }
                }
            }

            parsed.forEachIndexed { cIdx, ch ->
                result.add(
                    ChapterEntity(
                        id = "$bookId-lmp4-$idx-$cIdx",
                        bookId = bookId,
                        trackIndex = idx,
                        chapterIndex = cIdx,
                        title = ch.title,
                        startOffsetMs = ch.startTimeMs,
                        endOffsetMs = parsed.getOrNull(cIdx + 1)?.startTimeMs
                    )
                )
            }
        }
        if (result.isEmpty() && tracks.size > 1) {
            tracks.forEachIndexed { idx, t ->
                result.add(
                    ChapterEntity(
                        id = "$bookId-ltr-$idx",
                        bookId = bookId,
                        trackIndex = idx,
                        chapterIndex = idx,
                        title = t.title,
                        startOffsetMs = 0L,
                        endOffsetMs = t.durationMs.takeIf { it > 0L }
                    )
                )
            }
        }
        return result
    }

    private suspend fun loadPodcastNowPlayingDetails(): LoadedBookDetails? {
        val items = podcastNowPlayingDao.getNowPlayingItems().map { it.toDomain() }
        if (items.isEmpty()) return null

        val playableItems = if (networkMonitor.isOnline.value) {
            items
        } else {
            items.filter { it.isDownloaded }
        }
        if (playableItems.isEmpty()) return null

        val tracks = playableItems.mapIndexed { queueIndex, item ->
            Track(
                id = item.trackId,
                bookId = item.bookId,
                trackIndex = queueIndex,
                title = item.episodeTitle,
                durationMs = item.durationMs,
                streamUrl = item.streamUrl,
                localUri = item.localUri,
                container = item.container,
                publishedAt = item.publishedAt,
                description = item.description,
                isArchived = false,
                isFinished = false,
                positionMs = item.positionMs
            )
        }
        val chapters = mutableListOf<Chapter>()
        playableItems.forEachIndexed { queueIndex, item ->
            val trackChapters = chapterDao.getChaptersForTrack(item.bookId, item.trackIndex)
            if (PodcastRepository.isIntraEpisodePodcastChapters(trackChapters)) {
                trackChapters.forEachIndexed { cIdx, ch ->
                    chapters.add(
                        Chapter(
                            id = "$PODCAST_NOW_PLAYING_BOOK_ID-${ch.id}",
                            bookId = PODCAST_NOW_PLAYING_BOOK_ID,
                            trackIndex = queueIndex,
                            chapterIndex = cIdx,
                            title = ch.title,
                            startOffsetMs = ch.startOffsetMs,
                            endOffsetMs = ch.endOffsetMs
                        )
                    )
                }
            } else {
                chapters.add(
                    Chapter(
                        id = "$PODCAST_NOW_PLAYING_BOOK_ID-ch-$queueIndex",
                        bookId = PODCAST_NOW_PLAYING_BOOK_ID,
                        trackIndex = queueIndex,
                        chapterIndex = 0,
                        title = if (item.podcastTitle.isNotBlank()) {
                            "${item.episodeTitle} \u2014 ${item.podcastTitle}"
                        } else {
                            item.episodeTitle
                        },
                        startOffsetMs = 0L,
                        endOffsetMs = item.durationMs.takeIf { it > 0L }
                    )
                )
            }
        }
        val first = playableItems.first()
        val totalDurationMs = tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
        val virtualBook = Book(
            id = PODCAST_NOW_PLAYING_BOOK_ID,
            source = BookSource.PODCAST,
            title = "Now Playing",
            sortTitle = "now playing",
            author = first.podcastTitle,
            thumbUrl = first.podcastThumbUrl,
            cachedThumbPath = first.podcastCachedThumbPath,
            totalDurationMs = totalDurationMs,
            isDownloaded = playableItems.all { it.isDownloaded },
            librarySectionTitle = "Podcasts"
        )
        return LoadedBookDetails(
            book = virtualBook,
            tracks = tracks,
            chapters = chapters,
            position = null
        )
    }

    suspend fun disconnectPlex() {
        preferencesRepository.clearPlexConnection()
        bookDao.deleteNonDownloadedPlexBooks()
    }

    suspend fun deleteLocalBook(bookId: String) {
        bookDao.deleteBookById(bookId)
    }
}

internal fun filterTracksForOfflinePlayback(
    tracks: List<Track>,
    chapters: List<Chapter>
): Pair<List<Track>, List<Chapter>> {
    val localTracks = tracks.filter { !it.localUri.isNullOrBlank() }
    if (localTracks.size == tracks.size) {
        return tracks to chapters
    }
    val indexMap = localTracks.mapIndexed { newIdx, track -> track.trackIndex to newIdx }.toMap()
    val remappedTracks = localTracks.mapIndexed { newIdx, track -> track.copy(trackIndex = newIdx) }
    val remappedChapters = chapters
        .filter { it.trackIndex in indexMap }
        .mapIndexed { newChIdx, chapter ->
            chapter.copy(
                trackIndex = indexMap.getValue(chapter.trackIndex),
                chapterIndex = newChIdx
            )
        }
    return remappedTracks to remappedChapters
}
