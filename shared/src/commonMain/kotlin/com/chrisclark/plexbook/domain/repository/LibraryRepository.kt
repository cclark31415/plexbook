package com.chrisclark.plexbook.domain.repository

import com.chrisclark.plexbook.data.local.BookDao
import com.chrisclark.plexbook.data.local.BookEntity
import com.chrisclark.plexbook.data.local.ChapterDao
import com.chrisclark.plexbook.data.local.ChapterEntity
import com.chrisclark.plexbook.data.local.PlaybackPositionDao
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
import com.chrisclark.plexbook.domain.model.PlaybackPosition
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.util.SortKey
import com.chrisclark.plexbook.platform.LocalFileByteReader
import com.chrisclark.plexbook.platform.NetworkMonitor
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

    suspend fun getBookById(bookId: String): Book? =
        bookDao.getBookById(bookId)?.toDomain()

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

            if (fetchedBooks.isNotEmpty()) {
                val unique = fetchedBooks.associateBy { it.id }.values.toList()
                bookDao.upsertBooks(unique)
                bookDao.deleteStaleNonDownloadedPlexBooks(unique.map { it.id })
                unique.size
            } else {
                bookDao.deleteNonDownloadedPlexBooks()
                0
            }
        }
    }

    /**
     * Loads full track & chapter details for a book, fetching from Plex or parsing MP4/M4B atoms if needed.
     */
    suspend fun loadBookDetails(bookId: String, forceRefreshTracks: Boolean = false): LoadedBookDetails? {
        val bookEntity = bookDao.getBookById(bookId) ?: return null
        var book = bookEntity.toDomain()
        var tracks = trackDao.getTracksForBook(bookId).map { it.toDomain() }
        var chapters = chapterDao.getChaptersForBook(bookId).map { it.toDomain() }
        val position = positionDao.getPosition(bookId)?.toDomain()

        if (book.source == BookSource.PLEX && (tracks.isEmpty() || forceRefreshTracks) && networkMonitor.isOnline.value) {
            val prefs = preferencesRepository.preferences.first()
            val token = prefs.plexToken
            val serverUrl = prefs.plexServerUrl
            val ratingKey = book.ratingKey
            if (!token.isNullOrBlank() && !serverUrl.isNullOrBlank() && !ratingKey.isNullOrBlank()) {
                runCatching {
                    val existingTracksById = tracks.associateBy { it.id }
                    val plexTracks = plexApiClient.getAlbumTracks(serverUrl, ratingKey, token)
                    val newTrackEntities = mutableListOf<TrackEntity>()
                    val newChapterEntities = mutableListOf<ChapterEntity>()

                    plexTracks.forEachIndexed { idx, trackDto ->
                        val media = trackDto.media.firstOrNull()
                        val part = media?.parts?.firstOrNull()
                        val partKey = part?.key ?: return@forEachIndexed
                        val trackId = "${book.id}-track-${trackDto.ratingKey.ifBlank { idx.toString() }}"
                        val streamUrl = plexApiClient.getStreamUrl(serverUrl, partKey, token)
                        val durationMs = part.duration.takeIf { it > 0L }
                            ?: media.duration.takeIf { it > 0L }
                            ?: trackDto.duration.coerceAtLeast(0L)
                        val container = part.container ?: media.container

                        newTrackEntities.add(
                            TrackEntity(
                                id = trackId,
                                bookId = book.id,
                                trackIndex = idx,
                                title = trackDto.title.ifBlank { "Track ${idx + 1}" },
                                durationMs = durationMs,
                                streamUrl = streamUrl,
                                localUri = existingTracksById[trackId]?.localUri,
                                container = container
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

                    // Multi-track fallback: treat each track as a chapter if still no chapters
                    if (newChapterEntities.isEmpty() && newTrackEntities.size > 1) {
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

        // Local MP4/M4B chapter parse fallback if chapters weren't extracted yet
        if (chapters.isEmpty() && tracks.isNotEmpty()) {
            val parsedLocal = parseLocalMp4ChaptersIfNeeded(book.id, tracks)
            if (parsedLocal.isNotEmpty()) {
                chapterDao.upsertChapters(parsedLocal)
                chapters = parsedLocal.map { it.toDomain() }
            }
        }

        return LoadedBookDetails(
            book = book,
            tracks = tracks,
            chapters = chapters,
            position = position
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

    suspend fun disconnectPlex() {
        preferencesRepository.clearPlexConnection()
        bookDao.deleteNonDownloadedPlexBooks()
    }

    suspend fun deleteLocalBook(bookId: String) {
        bookDao.deleteBookById(bookId)
    }
}
