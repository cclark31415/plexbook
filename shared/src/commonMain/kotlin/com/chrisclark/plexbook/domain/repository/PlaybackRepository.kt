package com.chrisclark.plexbook.domain.repository

import com.chrisclark.plexbook.data.local.PlaybackPositionDao
import com.chrisclark.plexbook.data.local.PlaybackPositionEntity
import com.chrisclark.plexbook.data.local.toDomain
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.domain.model.PlaybackPosition
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.util.ChapterTimeCalculator
import com.chrisclark.plexbook.platform.currentEpochMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class PlaybackRepository(
    private val positionDao: PlaybackPositionDao,
    private val preferencesRepository: PreferencesRepository
) {
    fun observePosition(bookId: String): Flow<PlaybackPosition?> =
        positionDao.observePosition(bookId).map { it?.toDomain() }

    suspend fun getPosition(bookId: String): PlaybackPosition? =
        positionDao.getPosition(bookId)?.toDomain()

    suspend fun getMostRecentBookId(): String? {
        val recent = positionDao.getMostRecentPosition()?.bookId
        if (!recent.isNullOrBlank()) return recent
        return preferencesRepository.preferences.first().lastPlayedBookId
    }

    suspend fun savePosition(
        bookId: String,
        trackIndex: Int,
        positionMs: Long,
        tracks: List<Track>,
        fallbackDurationMs: Long,
        finished: Boolean = false
    ) {
        val safePos = positionMs.coerceAtLeast(0L)
        val percent = if (finished) {
            1f
        } else {
            ChapterTimeCalculator.computeBookPercent(
                tracks = tracks,
                trackIndex = trackIndex,
                positionMs = safePos,
                fallbackDurationMs = fallbackDurationMs
            )
        }
        val isActuallyFinished = finished || percent >= 0.995f
        positionDao.upsertPosition(
            PlaybackPositionEntity(
                bookId = bookId,
                trackIndex = trackIndex.coerceAtLeast(0),
                positionMs = safePos,
                percent = percent,
                finished = isActuallyFinished,
                updatedAt = currentEpochMillis()
            )
        )
        preferencesRepository.setLastPlayedBookId(bookId)
    }
}
