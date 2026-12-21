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

    @Upsert
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Query("DELETE FROM tracks WHERE bookId = :bookId")
    suspend fun deleteTracksForBook(bookId: String)

    @Query("UPDATE tracks SET localUri = :localUri WHERE id = :trackId")
    suspend fun updateLocalUri(trackId: String, localUri: String?)

    @Query("UPDATE tracks SET localUri = NULL WHERE bookId = :bookId")
    suspend fun clearLocalUrisForBook(bookId: String)

    @Query("SELECT * FROM tracks WHERE localUri IS NOT NULL AND localUri != ''")
    suspend fun getAllDownloadedTracks(): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM tracks WHERE localUri = :localUri")
    suspend fun countTracksUsingLocalUri(localUri: String): Int
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY trackIndex ASC, chapterIndex ASC")
    suspend fun getChaptersForBook(bookId: String): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY trackIndex ASC, chapterIndex ASC")
    fun observeChaptersForBook(bookId: String): Flow<List<ChapterEntity>>

    @Upsert
    suspend fun upsertChapters(chapters: List<ChapterEntity>)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChaptersForBook(bookId: String)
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
