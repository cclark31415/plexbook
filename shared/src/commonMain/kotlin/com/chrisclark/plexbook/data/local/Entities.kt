package com.chrisclark.plexbook.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.BookWithProgress
import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.PlaybackPosition
import com.chrisclark.plexbook.domain.model.PodcastFeed
import com.chrisclark.plexbook.domain.model.PodcastNowPlayingItem
import com.chrisclark.plexbook.domain.model.PodcastTileMeta
import com.chrisclark.plexbook.domain.model.Track

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
    val source: String,
    val title: String,
    val sortTitle: String,
    val author: String,
    val thumbUrl: String?,
    val cachedThumbPath: String?,
    val ratingKey: String?,
    val totalDurationMs: Long,
    val isDownloaded: Boolean,
    val downloadFolderPath: String?,
    val addedAt: Long,
    val librarySectionKey: String? = null,
    val librarySectionTitle: String? = null
)

@Entity(
    tableName = "tracks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["bookId"])]
)
data class TrackEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val trackIndex: Int,
    val title: String,
    val durationMs: Long,
    val streamUrl: String?,
    val localUri: String?,
    val container: String?,
    val thumbUrl: String? = null,
    val guid: String? = null,
    @ColumnInfo(defaultValue = "0")
    val publishedAt: Long = 0L,
    val description: String? = null,
    @ColumnInfo(defaultValue = "0")
    val isArchived: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val isFinished: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val positionMs: Long = 0L,
    val chaptersUrl: String? = null,
    val albumRatingKey: String? = null,
    val albumTitle: String? = null,
    val artistName: String? = null
)

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["bookId"])]
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val trackIndex: Int,
    val chapterIndex: Int,
    val title: String,
    val startOffsetMs: Long,
    val endOffsetMs: Long?
)

@Entity(
    tableName = "playback_positions",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class PlaybackPositionEntity(
    @PrimaryKey val bookId: String,
    val trackIndex: Int,
    val positionMs: Long,
    val percent: Float,
    val finished: Boolean,
    val updatedAt: Long
)

@Entity(
    tableName = "podcast_feeds",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["feedUrl"], unique = true)]
)
data class PodcastFeedEntity(
    @PrimaryKey val bookId: String,
    val feedUrl: String,
    val username: String? = null,
    val password: String? = null,
    val description: String? = null,
    val lastSyncedAt: Long = 0L,
    @ColumnInfo(defaultValue = "0")
    val lastDownloadedAt: Long = 0L,
    @ColumnInfo(defaultValue = "0")
    val hasUnseenEpisodes: Boolean = false
)

data class PodcastTileMetaRow(
    val bookId: String,
    val lastDownloadedAt: Long,
    val hasUnseenEpisodes: Boolean,
    val latestDownloadedPublishedAt: Long,
    val latestActivePublishedAt: Long,
    val unplayedDownloadedCount: Int,
    val downloadedCount: Int
)

@Entity(
    tableName = "podcast_now_playing",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["sortOrder"])
    ]
)
data class PodcastNowPlayingEntity(
    @PrimaryKey val trackId: String,
    val bookId: String,
    val downloadedAt: Long,
    val sortOrder: Int
)

data class PodcastNowPlayingItemRow(
    val trackId: String,
    val bookId: String,
    val downloadedAt: Long,
    val sortOrder: Int,
    val trackIndex: Int,
    val episodeTitle: String,
    val durationMs: Long,
    val streamUrl: String?,
    val localUri: String?,
    val container: String?,
    val publishedAt: Long,
    val description: String?,
    val positionMs: Long,
    val podcastTitle: String,
    val podcastAuthor: String,
    val podcastThumbUrl: String?,
    val podcastCachedThumbPath: String?
)

data class BookWithProgressEntity(
    @Embedded val book: BookEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "bookId"
    )
    val position: PlaybackPositionEntity?
)

fun BookEntity.toDomain(): Book = Book(
    id = id,
    source = when (source) {
        BookSource.LOCAL.name -> BookSource.LOCAL
        BookSource.PODCAST.name -> BookSource.PODCAST
        else -> BookSource.PLEX
    },
    title = title,
    sortTitle = sortTitle,
    author = author,
    thumbUrl = thumbUrl,
    cachedThumbPath = cachedThumbPath,
    ratingKey = ratingKey,
    librarySectionKey = librarySectionKey,
    librarySectionTitle = librarySectionTitle,
    totalDurationMs = totalDurationMs,
    isDownloaded = isDownloaded,
    downloadFolderPath = downloadFolderPath,
    addedAt = addedAt
)

fun Book.toEntity(): BookEntity = BookEntity(
    id = id,
    source = source.name,
    title = title,
    sortTitle = sortTitle,
    author = author,
    thumbUrl = thumbUrl,
    cachedThumbPath = cachedThumbPath,
    ratingKey = ratingKey,
    totalDurationMs = totalDurationMs,
    isDownloaded = isDownloaded,
    downloadFolderPath = downloadFolderPath,
    addedAt = addedAt,
    librarySectionKey = librarySectionKey,
    librarySectionTitle = librarySectionTitle
)

fun TrackEntity.toDomain(): Track = Track(
    id = id,
    bookId = bookId,
    trackIndex = trackIndex,
    title = title,
    durationMs = durationMs,
    streamUrl = streamUrl,
    localUri = localUri,
    container = container,
    thumbUrl = thumbUrl,
    guid = guid,
    publishedAt = publishedAt,
    description = description,
    isArchived = isArchived,
    isFinished = isFinished,
    positionMs = positionMs,
    chaptersUrl = chaptersUrl,
    albumRatingKey = albumRatingKey,
    albumTitle = albumTitle,
    artistName = artistName
)

fun Track.toEntity(): TrackEntity = TrackEntity(
    id = id,
    bookId = bookId,
    trackIndex = trackIndex,
    title = title,
    durationMs = durationMs,
    streamUrl = streamUrl,
    localUri = localUri,
    container = container,
    thumbUrl = thumbUrl,
    guid = guid,
    publishedAt = publishedAt,
    description = description,
    isArchived = isArchived,
    isFinished = isFinished,
    positionMs = positionMs,
    chaptersUrl = chaptersUrl,
    albumRatingKey = albumRatingKey,
    albumTitle = albumTitle,
    artistName = artistName
)

fun ChapterEntity.toDomain(): Chapter = Chapter(
    id = id,
    bookId = bookId,
    trackIndex = trackIndex,
    chapterIndex = chapterIndex,
    title = title,
    startOffsetMs = startOffsetMs,
    endOffsetMs = endOffsetMs
)

fun Chapter.toEntity(): ChapterEntity = ChapterEntity(
    id = id,
    bookId = bookId,
    trackIndex = trackIndex,
    chapterIndex = chapterIndex,
    title = title,
    startOffsetMs = startOffsetMs,
    endOffsetMs = endOffsetMs
)

fun PlaybackPositionEntity.toDomain(): PlaybackPosition = PlaybackPosition(
    bookId = bookId,
    trackIndex = trackIndex,
    positionMs = positionMs,
    percent = percent,
    finished = finished,
    updatedAt = updatedAt
)

fun PlaybackPosition.toEntity(): PlaybackPositionEntity = PlaybackPositionEntity(
    bookId = bookId,
    trackIndex = trackIndex,
    positionMs = positionMs,
    percent = percent,
    finished = finished,
    updatedAt = updatedAt
)

fun PodcastFeedEntity.toDomain(): PodcastFeed = PodcastFeed(
    bookId = bookId,
    feedUrl = feedUrl,
    username = username,
    password = password,
    description = description,
    lastSyncedAt = lastSyncedAt,
    lastDownloadedAt = lastDownloadedAt,
    hasUnseenEpisodes = hasUnseenEpisodes
)

fun PodcastFeed.toEntity(): PodcastFeedEntity = PodcastFeedEntity(
    bookId = bookId,
    feedUrl = feedUrl,
    username = username,
    password = password,
    description = description,
    lastSyncedAt = lastSyncedAt,
    lastDownloadedAt = lastDownloadedAt,
    hasUnseenEpisodes = hasUnseenEpisodes
)

fun PodcastTileMetaRow.toDomain(): PodcastTileMeta = PodcastTileMeta(
    bookId = bookId,
    lastDownloadedAt = lastDownloadedAt,
    hasUnseenEpisodes = hasUnseenEpisodes,
    latestDownloadedPublishedAt = latestDownloadedPublishedAt,
    latestActivePublishedAt = latestActivePublishedAt,
    unplayedDownloadedCount = unplayedDownloadedCount,
    downloadedCount = downloadedCount
)

fun PodcastNowPlayingItemRow.toDomain(): PodcastNowPlayingItem = PodcastNowPlayingItem(
    trackId = trackId,
    bookId = bookId,
    downloadedAt = downloadedAt,
    sortOrder = sortOrder,
    trackIndex = trackIndex,
    episodeTitle = episodeTitle,
    durationMs = durationMs,
    streamUrl = streamUrl,
    localUri = localUri,
    container = container,
    publishedAt = publishedAt,
    description = description,
    positionMs = positionMs,
    podcastTitle = podcastTitle,
    podcastAuthor = podcastAuthor,
    podcastThumbUrl = podcastThumbUrl,
    podcastCachedThumbPath = podcastCachedThumbPath
)

fun BookWithProgressEntity.toDomain(): BookWithProgress = BookWithProgress(
    book = book.toDomain(),
    position = position?.toDomain()
)
