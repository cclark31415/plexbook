package com.chrisclark.plexbook.domain.util

import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.ProgressScope
import com.chrisclark.plexbook.domain.model.TimeDisplayMode
import com.chrisclark.plexbook.domain.model.Track

data class ScrubberDisplayState(
    val elapsedMs: Long,
    val totalMs: Long,
    val remainingMs: Long,
    val fraction: Float,
    val leftLabel: String,
    val rightLabel: String
)

data class SeekTarget(
    val trackIndex: Int,
    val positionMs: Long
)

object ChapterTimeCalculator {

    fun findChapterIndex(
        chapters: List<Chapter>,
        trackIndex: Int,
        positionMs: Long
    ): Int {
        if (chapters.isEmpty()) return -1
        var matchedIndex = -1
        for (i in chapters.indices) {
            val ch = chapters[i]
            if (ch.trackIndex < trackIndex) {
                matchedIndex = i
            } else if (ch.trackIndex == trackIndex && ch.startOffsetMs <= positionMs + 500L) {
                matchedIndex = i
            } else if (ch.trackIndex > trackIndex) {
                break
            }
        }
        if (matchedIndex == -1) {
            matchedIndex = chapters.indexOfFirst { it.trackIndex == trackIndex }
        }
        return matchedIndex
    }

    fun chapterBoundsMs(
        chapters: List<Chapter>,
        chapterIndex: Int,
        tracks: List<Track>,
        currentTrackDurationMs: Long
    ): Pair<Long, Long> {
        val chapter = chapters.getOrNull(chapterIndex)
            ?: return 0L to currentTrackDurationMs.coerceAtLeast(0L)
        val startMs = chapter.startOffsetMs.coerceAtLeast(0L)
        val explicitEnd = chapter.endOffsetMs
        if (explicitEnd != null && explicitEnd > startMs) {
            return startMs to explicitEnd
        }
        val nextInSameTrack = chapters.getOrNull(chapterIndex + 1)
            ?.takeIf { it.trackIndex == chapter.trackIndex }
        if (nextInSameTrack != null && nextInSameTrack.startOffsetMs > startMs) {
            return startMs to nextInSameTrack.startOffsetMs
        }
        val trackDur = tracks.getOrNull(chapter.trackIndex)?.durationMs
            ?.takeIf { it > 0L }
            ?: currentTrackDurationMs.coerceAtLeast(startMs)
        return startMs to trackDur.coerceAtLeast(startMs)
    }

    fun effectiveProgressScope(
        state: PlaybackState,
        preferredScope: ProgressScope
    ): ProgressScope {
        val isSingleTrackScoped = state.book?.isMusicOrPlaylist == true || state.book?.isPodcastItem == true
        return if (isSingleTrackScoped) {
            ProgressScope.CURRENT_CHAPTER
        } else {
            preferredScope
        }
    }

    fun computeScrubberDisplay(
        state: PlaybackState,
        scope: ProgressScope,
        timeDisplayMode: TimeDisplayMode
    ): ScrubberDisplayState {
        val isSingleTrackScoped = state.book?.isMusicOrPlaylist == true || state.book?.isPodcastItem == true
        val effectiveScope = effectiveProgressScope(state, scope)

        val (elapsedMs, totalMs) = when {
            isSingleTrackScoped -> {
                val duration = state.currentTrackDurationMs
                    .takeIf { it > 0L }
                    ?: state.currentTrack?.durationMs?.coerceAtLeast(0L)
                    ?: 0L
                val elapsed = state.currentPositionMs.coerceIn(0L, duration.coerceAtLeast(0L))
                elapsed to duration
            }

            effectiveScope == ProgressScope.CURRENT_CHAPTER -> {
                if (state.chapters.isNotEmpty() && state.currentChapterIndex in state.chapters.indices) {
                    val (startMs, endMs) = chapterBoundsMs(
                        chapters = state.chapters,
                        chapterIndex = state.currentChapterIndex,
                        tracks = state.tracks,
                        currentTrackDurationMs = state.currentTrackDurationMs
                    )
                    val duration = (endMs - startMs).coerceAtLeast(0L)
                    val elapsed = (state.currentPositionMs - startMs).coerceIn(0L, duration)
                    elapsed to duration
                } else {
                    val duration = state.currentTrackDurationMs
                        .takeIf { it > 0L }
                        ?: state.currentTrack?.durationMs?.coerceAtLeast(0L)
                        ?: 0L
                    val elapsed = state.currentPositionMs.coerceIn(0L, duration.coerceAtLeast(0L))
                    elapsed to duration
                }
            }

            else -> {
                val total = state.totalBookDurationMs.coerceAtLeast(0L)
                val elapsed = state.totalBookPositionMs.coerceIn(0L, total.coerceAtLeast(0L))
                elapsed to total
            }
        }

        val remainingMs = (totalMs - elapsedMs).coerceAtLeast(0L)
        val fraction = if (totalMs > 0L) {
            (elapsedMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

        val leftLabel = TimeFormatter.formatDurationMs(elapsedMs)
        val rightLabel = when (timeDisplayMode) {
            TimeDisplayMode.TOTAL -> TimeFormatter.formatDurationMs(totalMs)
            TimeDisplayMode.REMAINING -> TimeFormatter.formatRemainingMs(remainingMs)
        }

        return ScrubberDisplayState(
            elapsedMs = elapsedMs,
            totalMs = totalMs,
            remainingMs = remainingMs,
            fraction = fraction,
            leftLabel = leftLabel,
            rightLabel = rightLabel
        )
    }

    fun resolveSeekTarget(
        state: PlaybackState,
        scope: ProgressScope,
        fraction: Float
    ): SeekTarget {
        val clamped = fraction.coerceIn(0f, 1f)
        if (state.book?.isMusicOrPlaylist == true || state.book?.isPodcastItem == true) {
            val dur = state.currentTrackDurationMs
                .takeIf { it > 0L }
                ?: state.currentTrack?.durationMs
                ?: 0L
            return SeekTarget(
                trackIndex = state.currentTrackIndex,
                positionMs = (dur * clamped).toLong().coerceAtLeast(0L)
            )
        }
        return when (scope) {
            ProgressScope.CURRENT_CHAPTER -> {
                if (state.chapters.isNotEmpty() && state.currentChapterIndex in state.chapters.indices) {
                    val chapter = state.chapters[state.currentChapterIndex]
                    val (startMs, endMs) = chapterBoundsMs(
                        chapters = state.chapters,
                        chapterIndex = state.currentChapterIndex,
                        tracks = state.tracks,
                        currentTrackDurationMs = state.currentTrackDurationMs
                    )
                    val targetPos = startMs + ((endMs - startMs) * clamped).toLong()
                    SeekTarget(trackIndex = chapter.trackIndex, positionMs = targetPos.coerceAtLeast(0L))
                } else {
                    val dur = state.currentTrackDurationMs
                        .takeIf { it > 0L }
                        ?: state.currentTrack?.durationMs
                        ?: 0L
                    SeekTarget(
                        trackIndex = state.currentTrackIndex,
                        positionMs = (dur * clamped).toLong().coerceAtLeast(0L)
                    )
                }
            }

            ProgressScope.TOTAL_BOOK -> {
                val total = state.totalBookDurationMs.coerceAtLeast(0L)
                val targetTotalMs = (total * clamped).toLong()
                if (state.tracks.isEmpty()) {
                    SeekTarget(trackIndex = 0, positionMs = targetTotalMs)
                } else {
                    var cumulative = 0L
                    for (i in state.tracks.indices) {
                        val trackDur = state.tracks[i].durationMs.coerceAtLeast(0L)
                        if (targetTotalMs <= cumulative + trackDur || i == state.tracks.lastIndex) {
                            return SeekTarget(
                                trackIndex = i,
                                positionMs = (targetTotalMs - cumulative).coerceAtLeast(0L)
                            )
                        }
                        cumulative += trackDur
                    }
                    SeekTarget(trackIndex = 0, positionMs = 0L)
                }
            }
        }
    }

    fun computeBookPercent(
        tracks: List<Track>,
        trackIndex: Int,
        positionMs: Long,
        fallbackDurationMs: Long
    ): Float {
        val total = tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
            .takeIf { it > 0L }
            ?: fallbackDurationMs.coerceAtLeast(0L)
        if (total <= 0L) return 0f
        val preceding = tracks.take(trackIndex).sumOf { it.durationMs.coerceAtLeast(0L) }
        val overall = (preceding + positionMs.coerceAtLeast(0L)).coerceIn(0L, total)
        return (overall.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }
}
