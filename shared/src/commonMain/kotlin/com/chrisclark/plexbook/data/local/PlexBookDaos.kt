package com.chrisclark.plexbook.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Transaction
    @Query("SELECT * FROM books ORDER BY sortTitle ASC")
    fun observeAllBooksWithProgress(): Flow<List<BookWithProgressEntity>>

    @Transaction
    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    fun observeBookWithProgress(bookId: String): Flow<BookWithProgressEntity?>

    @Query("SELECT * FROM books ORDER BY sortTitle ASC")
    suspend fun getAllBooks(): List<BookEntity>

    @Query("SELECT * FROM books WHERE source = 'LOCAL' OR isDownloaded = 1 ORDER BY sortTitle ASC")
    suspend fun getLocallyAvailableBooks(): List<BookEntity>

    @Query("SELECT * FROM books WHERE isDownloaded = 1 ORDER BY sortTitle ASC")
    suspend fun getDownloadedBooks(): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBookById(bookId: String): BookEntity?

    @Query("SELECT * FROM books WHERE source = :source")
    suspend fun getBooksBySource(source: String): List<BookEntity>

    @Upsert
    suspend fun upsertBook(book: BookEntity)

    @Upsert
    suspend fun upsertBooks(books: List<BookEntity>)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteBookById(bookId: String)

    @Query("DELETE FROM books WHERE source = 'PLEX' AND isDownloaded = 0")
    suspend fun deleteNonDownloadedPlexBooks()

    @Query("DELETE FROM books WHERE source = 'PLEX' AND isDownloaded = 0 AND id NOT IN (:keepIds)")
    suspend fun deleteStaleNonDownloadedPlexBooks(keepIds: List<String>)

    @Query("UPDATE books SET isDownloaded = :isDownloaded, downloadFolderPath = :folderPath, cachedThumbPath = :cachedThumbPath WHERE id = :bookId")
    suspend fun updateDownloadState(
        bookId: String,
        isDownloaded: Boolean,
        folderPath: String?,
        cachedThumbPath: String?
    )

    @Query("UPDATE books SET totalDurationMs = :totalDurationMs WHERE id = :bookId")
    suspend fun updateTotalDuration(bookId: String, totalDurationMs: Long)

    @Query(
        """
        SELECT b.* FROM books b
        INNER JOIN playback_positions p ON b.id = p.bookId
        WHERE p.finished = 0 AND (p.positionMs > 0 OR p.trackIndex > 0)
        ORDER BY p.updatedAt DESC
        """
    )
    suspend fun getContinueListeningBooks(): List<BookEntity>
}

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks WHERE bookId = :bookId ORDER BY trackIndex ASC")
    suspend fun getTracksForBook(bookId: String): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE bookId = :bookId ORDER BY trackIndex ASC")
    fun observeTracksForBook(bookId: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id = :trackId LIMIT 1")
    suspend fun getTrackById(trackId: String): TrackEntity?

    @Upsert
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Query("DELETE FROM tracks WHERE bookId = :bookId")
    suspend fun deleteTracksForBook(bookId: String)

    @Query("UPDATE tracks SET localUri = :localUri WHERE id = :trackId")
    suspend fun updateLocalUri(trackId: String, localUri: String?)

    @Query("UPDATE tracks SET localUri = NULL WHERE bookId = :bookId")
    suspend fun clearLocalUrisForBook(bookId: String)

    @Query("UPDATE tracks SET isArchived = :archived WHERE id = :trackId")
    suspend fun updateEpisodeArchived(trackId: String, archived: Boolean)

    @Query("UPDATE tracks SET isArchived = :archived WHERE id IN (:trackIds)")
    suspend fun updateEpisodesArchived(trackIds: List<String>, archived: Boolean)

    @Query("UPDATE tracks SET isFinished = :finished WHERE id = :trackId")
    suspend fun updateEpisodeFinished(trackId: String, finished: Boolean)

    @Query("UPDATE tracks SET positionMs = :positionMs WHERE id = :trackId")
    suspend fun updateEpisodePosition(trackId: String, positionMs: Long)

    @Query("SELECT * FROM tracks WHERE localUri IS NOT NULL AND localUri != ''")
    suspend fun getAllDownloadedTracks(): List<TrackEntity>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN books b ON b.id = t.bookId
        WHERE b.source = 'PLEX'
          AND b.librarySectionKey = '__plex_playlists__'
          AND t.localUri IS NOT NULL AND t.localUri != ''
        ORDER BY t.bookId ASC, t.trackIndex ASC
        """
    )
    fun observeDownloadedPlaylistTracks(): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN books b ON b.id = t.bookId
        WHERE b.source = 'PLEX'
          AND b.librarySectionKey = '__plex_playlists__'
          AND t.localUri IS NOT NULL AND t.localUri != ''
        ORDER BY t.bookId ASC, t.trackIndex ASC
        """
    )
    suspend fun getDownloadedPlaylistTracks(): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM tracks WHERE localUri = :localUri")
    suspend fun countTracksUsingLocalUri(localUri: String): Int
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY trackIndex ASC, chapterIndex ASC")
    suspend fun getChaptersForBook(bookId: String): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND trackIndex = :trackIndex ORDER BY chapterIndex ASC")
    suspend fun getChaptersForTrack(bookId: String, trackIndex: Int): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY trackIndex ASC, chapterIndex ASC")
    fun observeChaptersForBook(bookId: String): Flow<List<ChapterEntity>>

    @Upsert
    suspend fun upsertChapters(chapters: List<ChapterEntity>)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChaptersForBook(bookId: String)

    @Query("DELETE FROM chapters WHERE bookId = :bookId AND trackIndex = :trackIndex")
    suspend fun deleteChaptersForTrack(bookId: String, trackIndex: Int)
}

@Dao
interface PlaybackPositionDao {
    @Query("SELECT * FROM playback_positions WHERE bookId = :bookId LIMIT 1")
    suspend fun getPosition(bookId: String): PlaybackPositionEntity?

    @Query("SELECT * FROM playback_positions WHERE bookId = :bookId LIMIT 1")
    fun observePosition(bookId: String): Flow<PlaybackPositionEntity?>

    @Query("SELECT * FROM playback_positions ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getMostRecentPosition(): PlaybackPositionEntity?

    @Upsert
    suspend fun upsertPosition(position: PlaybackPositionEntity)

    @Query("DELETE FROM playback_positions WHERE bookId = :bookId")
    suspend fun deletePosition(bookId: String)
}

@Dao
interface PodcastFeedDao {
    @Query("SELECT * FROM podcast_feeds")
    suspend fun getAllFeeds(): List<PodcastFeedEntity>

    @Query("SELECT * FROM podcast_feeds")
    fun observeAllFeeds(): Flow<List<PodcastFeedEntity>>

    @Query(
        """
        SELECT
            f.bookId AS bookId,
            f.lastDownloadedAt AS lastDownloadedAt,
            f.hasUnseenEpisodes AS hasUnseenEpisodes,
            COALESCE(MAX(CASE WHEN t.localUri IS NOT NULL AND t.localUri != '' AND t.isArchived = 0 THEN t.publishedAt ELSE 0 END), 0) AS latestDownloadedPublishedAt,
            COALESCE(MAX(CASE WHEN t.isArchived = 0 THEN t.publishedAt ELSE 0 END), 0) AS latestActivePublishedAt,
            COALESCE(SUM(CASE WHEN t.localUri IS NOT NULL AND t.localUri != '' AND t.isArchived = 0 AND t.isFinished = 0 AND t.positionMs = 0 THEN 1 ELSE 0 END), 0) AS unplayedDownloadedCount,
            COALESCE(SUM(CASE WHEN t.localUri IS NOT NULL AND t.localUri != '' THEN 1 ELSE 0 END), 0) AS downloadedCount
        FROM podcast_feeds f
        LEFT JOIN tracks t ON t.bookId = f.bookId
        GROUP BY f.bookId
        """
    )
    fun observePodcastTileMeta(): Flow<List<PodcastTileMetaRow>>

    @Query("SELECT * FROM podcast_feeds WHERE bookId = :bookId LIMIT 1")
    suspend fun getFeedByBookId(bookId: String): PodcastFeedEntity?

    @Query("SELECT * FROM podcast_feeds WHERE bookId = :bookId LIMIT 1")
    fun observeFeedByBookId(bookId: String): Flow<PodcastFeedEntity?>

    @Query("SELECT * FROM podcast_feeds WHERE feedUrl = :feedUrl LIMIT 1")
    suspend fun getFeedByUrl(feedUrl: String): PodcastFeedEntity?

    @Upsert
    suspend fun upsertFeed(feed: PodcastFeedEntity)

    @Query("UPDATE podcast_feeds SET lastDownloadedAt = :downloadedAt WHERE bookId = :bookId")
    suspend fun updateLastDownloadedAt(bookId: String, downloadedAt: Long)

    @Query("UPDATE podcast_feeds SET hasUnseenEpisodes = :hasUnseen WHERE bookId = :bookId")
    suspend fun updateHasUnseenEpisodes(bookId: String, hasUnseen: Boolean)

    @Query("DELETE FROM podcast_feeds WHERE bookId = :bookId")
    suspend fun deleteFeedByBookId(bookId: String)
}

@Dao
interface PodcastNowPlayingDao {
    @Query(
        """
        SELECT
            np.trackId AS trackId,
            np.bookId AS bookId,
            np.downloadedAt AS downloadedAt,
            np.sortOrder AS sortOrder,
            t.trackIndex AS trackIndex,
            t.title AS episodeTitle,
            t.durationMs AS durationMs,
            t.streamUrl AS streamUrl,
            t.localUri AS localUri,
            t.container AS container,
            t.publishedAt AS publishedAt,
            t.description AS description,
            t.positionMs AS positionMs,
            b.title AS podcastTitle,
            b.author AS podcastAuthor,
            b.thumbUrl AS podcastThumbUrl,
            b.cachedThumbPath AS podcastCachedThumbPath
        FROM podcast_now_playing np
        INNER JOIN tracks t ON t.id = np.trackId
        INNER JOIN books b ON b.id = np.bookId
        WHERE b.source = 'PODCAST'
          AND t.isArchived = 0
          AND t.isFinished = 0
        ORDER BY np.sortOrder ASC, np.downloadedAt ASC, np.trackId ASC
        """
    )
    fun observeNowPlayingItems(): Flow<List<PodcastNowPlayingItemRow>>

    @Query(
        """
        SELECT
            np.trackId AS trackId,
            np.bookId AS bookId,
            np.downloadedAt AS downloadedAt,
            np.sortOrder AS sortOrder,
            t.trackIndex AS trackIndex,
            t.title AS episodeTitle,
            t.durationMs AS durationMs,
            t.streamUrl AS streamUrl,
            t.localUri AS localUri,
            t.container AS container,
            t.publishedAt AS publishedAt,
            t.description AS description,
            t.positionMs AS positionMs,
            b.title AS podcastTitle,
            b.author AS podcastAuthor,
            b.thumbUrl AS podcastThumbUrl,
            b.cachedThumbPath AS podcastCachedThumbPath
        FROM podcast_now_playing np
        INNER JOIN tracks t ON t.id = np.trackId
        INNER JOIN books b ON b.id = np.bookId
        WHERE b.source = 'PODCAST'
          AND t.isArchived = 0
          AND t.isFinished = 0
        ORDER BY np.sortOrder ASC, np.downloadedAt ASC, np.trackId ASC
        """
    )
    suspend fun getNowPlayingItems(): List<PodcastNowPlayingItemRow>

    @Query("SELECT MAX(sortOrder) FROM podcast_now_playing")
    suspend fun getMaxSortOrder(): Int?

    @Query("SELECT COUNT(*) > 0 FROM podcast_now_playing WHERE trackId = :trackId")
    suspend fun exists(trackId: String): Boolean

    @Upsert
    suspend fun upsert(entry: PodcastNowPlayingEntity)

    @Upsert
    suspend fun upsertAll(entries: List<PodcastNowPlayingEntity>)

    @Query("UPDATE podcast_now_playing SET sortOrder = :sortOrder WHERE trackId = :trackId")
    suspend fun updateSortOrder(trackId: String, sortOrder: Int)

    @Query("DELETE FROM podcast_now_playing WHERE trackId = :trackId")
    suspend fun removeByTrackId(trackId: String)

    @Query("DELETE FROM podcast_now_playing WHERE trackId IN (:trackIds)")
    suspend fun removeByTrackIds(trackIds: List<String>)

    @Query("DELETE FROM podcast_now_playing")
    suspend fun clearAll()
}
