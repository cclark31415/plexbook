package com.chrisclark.plexbook.domain.model

enum class BookSource {
    PLEX,
    LOCAL,
    PODCAST
}

enum class SourceFilter {
    ALL,
    PLEX,
    LOCAL
}

enum class LibraryContentFilter {
    ALL,
    AUDIOBOOKS,
    MUSIC,
    PODCASTS
}

enum class MusicViewMode {
    ARTISTS,
    ALBUMS,
    PLAYLISTS
}

enum class SavedAppRoute {
    LIBRARY,
    PLAYER,
    PREFERENCES
}

enum class LocalImportType {
    AUDIOBOOK,
    MUSIC
}

const val PLEX_PLAYLIST_SECTION_KEY = "__plex_playlists__"
const val PLAYLIST_ALBUM_ID_PREFIX = "plex-playlist-album-"
const val PLAYLIST_ALBUM_SECTION_KEY = "__plex_playlist_albums__"
const val LOCAL_MUSIC_SECTION_KEY = "__local_music__"
const val PODCAST_NOW_PLAYING_BOOK_ID = "podcast-now-playing"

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

    val isPodcastItem: Boolean
        get() = source == BookSource.PODCAST

    val isPodcastNowPlayingQueue: Boolean
        get() = id == PODCAST_NOW_PLAYING_BOOK_ID

    val isPlaylistItem: Boolean
        get() = source == BookSource.PLEX &&
            librarySectionKey == PLEX_PLAYLIST_SECTION_KEY

    val isVirtualPlaylistAlbum: Boolean
        get() = id.startsWith(PLAYLIST_ALBUM_ID_PREFIX)

    val isMusicLibraryItem: Boolean
        get() = (source == BookSource.PLEX || source == BookSource.LOCAL) &&
            !isPlaylistItem &&
            !librarySectionTitle.isNullOrBlank() &&
            !isAudiobookSectionTitle(librarySectionTitle)

    val isAudiobookLibraryItem: Boolean
        get() = (source == BookSource.LOCAL && !isMusicLibraryItem) ||
            (source == BookSource.PLEX &&
                !isPlaylistItem &&
                (librarySectionTitle.isNullOrBlank() || isAudiobookSectionTitle(librarySectionTitle)))

    val isMusicOrPlaylist: Boolean
        get() = isMusicLibraryItem || isPlaylistItem

    /** Spoken-word content (audiobooks & podcasts) uses -30s/+30s skip controls and custom speed. */
    val isSpokenWord: Boolean
        get() = isAudiobookLibraryItem || isPodcastItem
}

data class MusicTrackDisplayInfo(
    val songTitle: String,
    val artistName: String,
    val collectionName: String,
    val subtitle: String,
    val trackNumber: Int,
    val totalTracks: Int
) {
    val trackPositionLabel: String?
        get() = if (totalTracks > 0) "Track $trackNumber of $totalTracks" else null
}

fun resolveMusicTrackDisplayInfo(
    book: Book,
    track: Track?,
    chapter: Chapter?,
    trackIndex: Int,
    totalTracks: Int
): MusicTrackDisplayInfo {
    val rawTitle = track?.title?.takeIf { it.isNotBlank() }
        ?: chapter?.title?.takeIf { it.isNotBlank() }
        ?: book.title
    val effectiveTotal = totalTracks.coerceAtLeast(if (track != null || chapter != null) 1 else 0)
    val effectiveNumber = (trackIndex + 1).coerceIn(1, effectiveTotal.coerceAtLeast(1))

    return if (book.isPlaylistItem) {
        val separator = " \u2014 "
        val hasArtistSuffix = rawTitle.contains(separator)
        val songTitle = if (hasArtistSuffix) {
            rawTitle.substringBeforeLast(separator).trim().ifBlank { rawTitle }
        } else {
            rawTitle
        }
        val artistName = if (hasArtistSuffix) {
            rawTitle.substringAfterLast(separator).trim()
        } else {
            ""
        }
        val subtitle = when {
            artistName.isNotBlank() && book.title.isNotBlank() -> "$artistName \u2022 ${book.title}"
            artistName.isNotBlank() -> artistName
            else -> book.title
        }
        MusicTrackDisplayInfo(
            songTitle = songTitle,
            artistName = artistName.ifBlank { book.author },
            collectionName = book.title,
            subtitle = subtitle,
            trackNumber = effectiveNumber,
            totalTracks = effectiveTotal
        )
    } else {
        val artistName = book.author.trim()
        val albumName = book.title.trim()
        val subtitle = when {
            artistName.isNotBlank() && albumName.isNotBlank() && !artistName.equals(albumName, ignoreCase = true) ->
                "$artistName \u2022 $albumName"
            artistName.isNotBlank() -> artistName
            else -> albumName
        }
        MusicTrackDisplayInfo(
            songTitle = rawTitle,
            artistName = artistName,
            collectionName = albumName,
            subtitle = subtitle,
            trackNumber = effectiveNumber,
            totalTracks = effectiveTotal
        )
    }
}

data class ArtistGroup(
    val name: String,
    val sortName: String,
    val albumCount: Int,
    val thumbUrl: String?,
    val albums: List<BookWithProgress>
)

val VIDEO_CONTAINER_EXTENSIONS: Set<String> = setOf(
    "mp4", "m4v", "mov", "webm", "mkv", "3gp", "3g2", "ts", "avi"
)

val AUDIO_ONLY_EXTENSIONS: Set<String> = setOf(
    "mp3", "m4a", "m4b", "aac", "ogg", "opus", "wav", "flac", "wma"
)

fun isVideoContainer(container: String?): Boolean {
    val clean = container?.trim()?.lowercase().orEmpty()
    return clean in VIDEO_CONTAINER_EXTENSIONS || clean.startsWith("video/")
}

private fun extractMediaUrlExtension(url: String?): String {
    val cleanPath = url?.substringBefore('?')?.substringBefore('#') ?: return ""
    return cleanPath.substringAfterLast('/', "").substringAfterLast('.', "").lowercase()
}

fun isTrackVideoMedia(container: String?, localUri: String?, streamUrl: String?): Boolean {
    val localExt = extractMediaUrlExtension(localUri)
    val streamExt = extractMediaUrlExtension(streamUrl)
    if (localExt in VIDEO_CONTAINER_EXTENSIONS || streamExt in VIDEO_CONTAINER_EXTENSIONS) {
        return true
    }
    if (localExt in AUDIO_ONLY_EXTENSIONS || streamExt in AUDIO_ONLY_EXTENSIONS) {
        return false
    }
    return isVideoContainer(container)
}

enum class PlayerVisualMode {
    ARTWORK,
    SPECTRUM,
    VIDEO
}

data class Track(
    val id: String,
    val bookId: String,
    val trackIndex: Int,
    val title: String,
    val durationMs: Long,
    val streamUrl: String? = null,
    val localUri: String? = null,
    val container: String? = null,
    val thumbUrl: String? = null,
    val guid: String? = null,
    val publishedAt: Long = 0L,
    val description: String? = null,
    val isArchived: Boolean = false,
    val isFinished: Boolean = false,
    val positionMs: Long = 0L,
    val chaptersUrl: String? = null,
    val albumRatingKey: String? = null,
    val albumTitle: String? = null,
    val artistName: String? = null
) {
    val playableUri: String?
        get() = localUri?.takeIf { it.isNotBlank() } ?: streamUrl?.takeIf { it.isNotBlank() }

    val isDownloaded: Boolean
        get() = !localUri.isNullOrBlank()

    val isVideoMedia: Boolean
        get() = isTrackVideoMedia(container, localUri, streamUrl)
}

data class PodcastFeed(
    val bookId: String,
    val feedUrl: String,
    val username: String? = null,
    val password: String? = null,
    val description: String? = null,
    val lastSyncedAt: Long = 0L,
    val lastDownloadedAt: Long = 0L,
    val hasUnseenEpisodes: Boolean = false
) {
    val hasCredentials: Boolean
        get() = !username.isNullOrBlank() || !password.isNullOrBlank()
}

data class PodcastTileMeta(
    val bookId: String,
    val lastDownloadedAt: Long = 0L,
    val hasUnseenEpisodes: Boolean = false,
    val latestDownloadedPublishedAt: Long = 0L,
    val latestActivePublishedAt: Long = 0L,
    val unplayedDownloadedCount: Int = 0,
    val downloadedCount: Int = 0
) {
    val hasNewEpisode: Boolean
        get() = hasUnseenEpisodes || unplayedDownloadedCount > 0
}

data class PodcastNowPlayingItem(
    val trackId: String,
    val bookId: String,
    val downloadedAt: Long,
    val sortOrder: Int,
    val trackIndex: Int,
    val episodeTitle: String,
    val durationMs: Long,
    val streamUrl: String? = null,
    val localUri: String? = null,
    val container: String? = null,
    val publishedAt: Long = 0L,
    val description: String? = null,
    val positionMs: Long = 0L,
    val podcastTitle: String,
    val podcastAuthor: String,
    val podcastThumbUrl: String? = null,
    val podcastCachedThumbPath: String? = null
) {
    val displayArtwork: String?
        get() = podcastCachedThumbPath?.takeIf { it.isNotBlank() }
            ?: podcastThumbUrl?.takeIf { it.isNotBlank() }

    val isDownloaded: Boolean
        get() = !localUri.isNullOrBlank()

    val isVideoMedia: Boolean
        get() = isTrackVideoMedia(container, localUri, streamUrl)
}

data class HomeCollectionTile(
    val title: String,
    val subtitle: String,
    val footerLabel: String,
    val thumbnails: List<String>,
    val newBadgeCount: Int = 0,
    val showNewBadge: Boolean = false,
    val quickPlayBookId: String? = null
)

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
    val position: PlaybackPosition? = null,
    val localTrackCount: Int = 0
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
    val error: String? = null,
    val hasVideoTrack: Boolean = false,
    val tracksInspected: Boolean = false,
    val videoAspectRatio: Float = 16f / 9f,
    val clearedByPodcastFinish: Boolean = false
) {
    val currentTrack: Track?
        get() = tracks.getOrNull(currentTrackIndex)

    val currentChapter: Chapter?
        get() = chapters.getOrNull(currentChapterIndex)

    val isVideoAvailable: Boolean
        get() = when {
            hasVideoTrack -> true
            tracksInspected -> false
            book != null && book.source == BookSource.PLEX -> false
            else -> currentTrack?.isVideoMedia == true
        }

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

const val MIN_SIMULTANEOUS_DOWNLOADS = 1
const val MAX_SIMULTANEOUS_DOWNLOADS = 3
const val DEFAULT_SIMULTANEOUS_DOWNLOADS = 3
val SIMULTANEOUS_DOWNLOAD_OPTIONS: List<Int> = listOf(1, 2, 3)

const val MIN_PODCAST_AUTO_DOWNLOAD = 1
const val MAX_PODCAST_AUTO_DOWNLOAD = 5
const val DEFAULT_PODCAST_AUTO_DOWNLOAD = 2
val PODCAST_AUTO_DOWNLOAD_OPTIONS: List<Int> = listOf(1, 2, 3, 4, 5)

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
    val lastPlayedBookId: String? = null,
    val lastPlayedAudiobookId: String? = null,
    val lastPlayedMusicId: String? = null,
    val lastPlayedPodcastId: String? = null,
    val lastAppRoute: SavedAppRoute = SavedAppRoute.LIBRARY,
    val lastSelectedArtistName: String? = null,
    val lastSelectedPodcastId: String? = null,
    val lastShowPodcastNowPlaying: Boolean = false,
    val maxSimultaneousDownloads: Int = DEFAULT_SIMULTANEOUS_DOWNLOADS,
    val backgroundDownloadsEnabled: Boolean = true,
    val downloadOnWifiOnly: Boolean = false,
    val podcastAutoDownloadEnabled: Boolean = true,
    val podcastAutoDownloadCount: Int = DEFAULT_PODCAST_AUTO_DOWNLOAD,
    val podcastAutoArchiveFinished: Boolean = true,
    val podcastAutoDeleteFinished: Boolean = true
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
