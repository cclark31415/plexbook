package com.chrisclark.plexbook.domain.model

enum class BookSource {
    PLEX,
    LOCAL
}

enum class SourceFilter {
    ALL,
    PLEX,
    LOCAL
}

enum class LibraryContentFilter {
    ALL,
    AUDIOBOOKS,
    MUSIC
}

enum class MusicViewMode {
    ARTISTS,
    ALBUMS,
    PLAYLISTS
}

const val PLEX_PLAYLIST_SECTION_KEY = "__plex_playlists__"

fun isAudiobookSectionTitle(title: String): Boolean {
    val lower = title.lowercase()
    return lower.contains("audiobook") ||
        lower.contains("audio book") ||
        lower.contains("book")
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class ProgressScope {
    CURRENT_CHAPTER,
    TOTAL_BOOK
}

enum class TimeDisplayMode {
    TOTAL,
    REMAINING
}

enum class DownloadStatus {
    NOT_DOWNLOADED,
    QUEUED,
    DOWNLOADING,
    DOWNLOADED,
    FAILED
}

data class Book(
    val id: String,
    val source: BookSource,
    val title: String,
    val sortTitle: String,
    val author: String,
    val thumbUrl: String? = null,
    val cachedThumbPath: String? = null,
    val ratingKey: String? = null,
    val librarySectionKey: String? = null,
    val librarySectionTitle: String? = null,
    val totalDurationMs: Long = 0L,
    val isDownloaded: Boolean = false,
    val downloadFolderPath: String? = null,
    val addedAt: Long = 0L
) {
    val isLocallyAvailable: Boolean
        get() = source == BookSource.LOCAL || isDownloaded

    val displayArtwork: String?
        get() = cachedThumbPath?.takeIf { it.isNotBlank() } ?: thumbUrl?.takeIf { it.isNotBlank() }

    val isPlaylistItem: Boolean
        get() = source == BookSource.PLEX &&
            librarySectionKey == PLEX_PLAYLIST_SECTION_KEY

    val isMusicLibraryItem: Boolean
        get() = source == BookSource.PLEX &&
            !isPlaylistItem &&
            !librarySectionTitle.isNullOrBlank() &&
            !isAudiobookSectionTitle(librarySectionTitle)

    val isAudiobookLibraryItem: Boolean
        get() = source == BookSource.LOCAL ||
            (!isPlaylistItem &&
                (librarySectionTitle.isNullOrBlank() || isAudiobookSectionTitle(librarySectionTitle)))
}

data class ArtistGroup(
    val name: String,
    val sortName: String,
    val albumCount: Int,
    val thumbUrl: String?,
    val albums: List<BookWithProgress>
)

data class Track(
    val id: String,
    val bookId: String,
    val trackIndex: Int,
    val title: String,
    val durationMs: Long,
    val streamUrl: String? = null,
    val localUri: String? = null,
    val container: String? = null
) {
    val playableUri: String?
        get() = localUri?.takeIf { it.isNotBlank() } ?: streamUrl?.takeIf { it.isNotBlank() }
}

data class Chapter(
    val id: String,
    val bookId: String,
    val trackIndex: Int,
    val chapterIndex: Int,
    val title: String,
    val startOffsetMs: Long,
    val endOffsetMs: Long? = null
)

data class PlaybackPosition(
    val bookId: String,
    val trackIndex: Int,
    val positionMs: Long,
    val percent: Float,
    val finished: Boolean,
    val updatedAt: Long
)

data class BookWithProgress(
    val book: Book,
    val position: PlaybackPosition? = null
) {
    val progressPercent: Float
        get() = position?.percent?.coerceIn(0f, 1f) ?: 0f

    val isStarted: Boolean
        get() = position != null && (position.positionMs > 0L || position.trackIndex > 0) && !position.finished
}

data class DownloadProgress(
    val bookId: String,
    val status: DownloadStatus = DownloadStatus.NOT_DOWNLOADED,
    val progressFraction: Float = 0f,
    val completedTracks: Int = 0,
    val totalTracks: Int = 0,
    val errorMessage: String? = null
)

data class PlaybackState(
    val book: Book? = null,
    val tracks: List<Track> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val currentTrackIndex: Int = 0,
    val currentPositionMs: Long = 0L,
    val currentTrackDurationMs: Long = 0L,
    val currentChapterIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val error: String? = null
) {
    val currentTrack: Track?
        get() = tracks.getOrNull(currentTrackIndex)

    val currentChapter: Chapter?
        get() = chapters.getOrNull(currentChapterIndex)

    val totalBookDurationMs: Long
        get() {
            val trackSum = tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
            return when {
                trackSum > 0L -> trackSum
                book != null && book.totalDurationMs > 0L -> book.totalDurationMs
                else -> currentTrackDurationMs.coerceAtLeast(0L)
            }
        }

    val totalBookPositionMs: Long
        get() {
            val preceding = tracks.take(currentTrackIndex).sumOf { it.durationMs.coerceAtLeast(0L) }
            return (preceding + currentPositionMs.coerceAtLeast(0L)).coerceAtMost(
                totalBookDurationMs.coerceAtLeast(currentPositionMs)
            )
        }
}

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val spectrumEnabled: Boolean = false,
    val progressScope: ProgressScope = ProgressScope.CURRENT_CHAPTER,
    val timeDisplayMode: TimeDisplayMode = TimeDisplayMode.TOTAL,
    val playbackSpeed: Float = 1.0f,
    val sourceFilter: SourceFilter = SourceFilter.ALL,
    val contentFilter: LibraryContentFilter = LibraryContentFilter.ALL,
    val musicViewMode: MusicViewMode = MusicViewMode.ALBUMS,
    val plexClientId: String = "",
    val plexToken: String? = null,
    val plexServerName: String? = null,
    val plexServerUrl: String? = null,
    val selectedLibraryKeys: Set<String> = emptySet(),
    val lastPlayedBookId: String? = null
) {
    val isPlexConnected: Boolean
        get() = !plexToken.isNullOrBlank() && !plexServerUrl.isNullOrBlank()
}

data class PlexPin(
    val id: Long,
    val code: String
)

data class PlexConnection(
    val uri: String,
    val local: Boolean,
    val relay: Boolean,
    val protocol: String
)

data class PlexServer(
    val name: String,
    val clientIdentifier: String,
    val accessToken: String?,
    val connections: List<PlexConnection>
)

data class PlexLibrarySection(
    val key: String,
    val title: String,
    val type: String
)

data class GitHubRelease(
    val tagName: String,
    val name: String,
    val htmlUrl: String
)

data class ParsedChapter(
    val title: String,
    val startTimeMs: Long
)

class SpectrumSnapshot(
    val bars: FloatArray,
    val peaks: FloatArray,
    val peakAlphas: FloatArray
) {
    companion object {
        fun empty(bandCount: Int = 32): SpectrumSnapshot = SpectrumSnapshot(
            bars = FloatArray(bandCount),
            peaks = FloatArray(bandCount),
            peakAlphas = FloatArray(bandCount)
        )
    }
}
