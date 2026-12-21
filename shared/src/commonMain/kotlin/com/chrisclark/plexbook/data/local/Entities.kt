package com.chrisclark.plexbook.data.local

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
    val container: String?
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
    source = if (source == BookSource.LOCAL.name) BookSource.LOCAL else BookSource.PLEX,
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
    container = container
)

fun Track.toEntity(): TrackEntity = TrackEntity(
    id = id,
    bookId = bookId,
    trackIndex = trackIndex,
    title = title,
    durationMs = durationMs,
    streamUrl = streamUrl,
    localUri = localUri,
    container = container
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

fun BookWithProgressEntity.toDomain(): BookWithProgress = BookWithProgress(
    book = book.toDomain(),
    position = position?.toDomain()
)
