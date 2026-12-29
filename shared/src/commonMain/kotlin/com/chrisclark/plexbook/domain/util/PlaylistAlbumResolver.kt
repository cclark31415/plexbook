package com.chrisclark.plexbook.domain.util

import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.BookWithProgress
import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.PLAYLIST_ALBUM_ID_PREFIX
import com.chrisclark.plexbook.domain.model.PLAYLIST_ALBUM_SECTION_KEY
import com.chrisclark.plexbook.domain.model.Track

/**
 * Resolves music albums (and therefore artists) that have locally downloaded tracks
 * via one or more downloaded Plex playlists.
 */
object PlaylistAlbumResolver {

    private val PLEX_THUMB_METADATA_REGEX = Regex("/library/metadata/([0-9A-Za-z_-]+)/thumb")
    private const val PLAYLIST_TITLE_SEPARATOR = " \u2014 "

    data class ResolvedPlaylistAlbum(
        val bookWithProgress: BookWithProgress,
        val tracks: List<Track>,
        val isDirectBookMatch: Boolean
    )

    internal fun extractMetadataRatingKeyFromThumb(thumbUrl: String?): String? {
        if (thumbUrl.isNullOrBlank()) return null
        val withoutQuery = thumbUrl.substringBefore('?')
        return PLEX_THUMB_METADATA_REGEX.find(withoutQuery)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
    }

    internal fun trackIdentityKey(track: Track): String {
        return PlexTrackDeduplication.canonicalKey(
            bookId = track.bookId,
            trackId = track.id,
            streamUrl = track.streamUrl
        ) ?: track.localUri?.takeIf { it.isNotBlank() } ?: track.id
    }

    internal fun cleanPlaylistTrackTitle(rawTitle: String): String {
        return if (rawTitle.contains(PLAYLIST_TITLE_SEPARATOR)) {
            rawTitle.substringBeforeLast(PLAYLIST_TITLE_SEPARATOR).trim().ifBlank { rawTitle }
        } else {
            rawTitle
        }
    }

    internal fun extractArtistFromPlaylistTrack(track: Track): String {
        val explicit = track.artistName?.trim()?.takeIf { it.isNotBlank() }
        if (explicit != null) return explicit
        if (track.title.contains(PLAYLIST_TITLE_SEPARATOR)) {
            return track.title.substringAfterLast(PLAYLIST_TITLE_SEPARATOR).trim()
        }
        return ""
    }

    internal fun virtualPlaylistAlbumId(
        albumRatingKey: String?,
        albumTitle: String,
        artistName: String
    ): String {
        val cleanKey = albumRatingKey?.trim()?.takeIf { it.isNotBlank() }
        if (cleanKey != null) {
            return "$PLAYLIST_ALBUM_ID_PREFIX$cleanKey"
        }
        val signature = "${albumTitle.trim().lowercase()}|${artistName.trim().lowercase()}"
        return "${PLAYLIST_ALBUM_ID_PREFIX}hash-${fnv1a64Hex(signature)}"
    }

    /**
     * Groups [downloadedPlaylistTracks] into their source music albums, matching existing
     * synced Plex albums in [allBooks] whenever available and falling back to virtual album
     * entries when an album is not present in [allBooks].
     */
    fun resolvePlaylistDerivedAlbums(
        allBooks: List<BookWithProgress>,
        downloadedPlaylistTracks: List<Track>
    ): List<ResolvedPlaylistAlbum> {
        if (downloadedPlaylistTracks.isEmpty()) return emptyList()

        val musicAlbums = allBooks.filter { it.book.isMusicLibraryItem }
        val musicAlbumsById = musicAlbums.associateBy { it.book.id }
        val musicAlbumsByTitleAndAuthor = musicAlbums.associateBy {
            "${it.book.title.trim().lowercase()}|${it.book.author.trim().lowercase()}"
        }

        class AlbumAccumulator(
            val albumId: String,
            val matchedBook: BookWithProgress?,
            val albumRatingKey: String?,
            val albumTitle: String,
            val artistName: String,
            val tracksByIdentity: LinkedHashMap<String, Track> = LinkedHashMap()
        )

        val groups = LinkedHashMap<String, AlbumAccumulator>()

        for (track in downloadedPlaylistTracks) {
            if (track.localUri.isNullOrBlank()) continue

            val explicitRatingKey = track.albumRatingKey?.trim()?.takeIf { it.isNotBlank() }
            val thumbRatingKey = if (explicitRatingKey == null) {
                extractMetadataRatingKeyFromThumb(track.thumbUrl)
            } else {
                null
            }
            val parsedArtist = extractArtistFromPlaylistTrack(track)
            val explicitAlbumTitle = track.albumTitle?.trim()?.takeIf { it.isNotBlank() }

            val matchedRealBook = explicitRatingKey?.let { musicAlbumsById["plex-$it"] }
                ?: thumbRatingKey?.let { musicAlbumsById["plex-$it"] }
                ?: if (explicitAlbumTitle != null && parsedArtist.isNotBlank()) {
                    musicAlbumsByTitleAndAuthor["${explicitAlbumTitle.lowercase()}|${parsedArtist.lowercase()}"]
                } else {
                    null
                }

            val albumId: String
            val albumTitle: String
            val artistName: String
            val effectiveRatingKey: String?

            if (matchedRealBook != null) {
                albumId = matchedRealBook.book.id
                albumTitle = matchedRealBook.book.title
                artistName = matchedRealBook.book.author
                effectiveRatingKey = matchedRealBook.book.ratingKey ?: explicitRatingKey ?: thumbRatingKey
            } else if (explicitAlbumTitle != null) {
                albumTitle = explicitAlbumTitle
                artistName = parsedArtist.ifBlank { "Unknown Artist" }
                effectiveRatingKey = explicitRatingKey
                albumId = virtualPlaylistAlbumId(effectiveRatingKey, albumTitle, artistName)
            } else {
                continue
            }

            val accumulator = groups.getOrPut(albumId) {
                AlbumAccumulator(
                    albumId = albumId,
                    matchedBook = matchedRealBook,
                    albumRatingKey = effectiveRatingKey,
                    albumTitle = albumTitle,
                    artistName = artistName
                )
            }
            val identityKey = trackIdentityKey(track)
            if (identityKey !in accumulator.tracksByIdentity) {
                accumulator.tracksByIdentity[identityKey] = track
            }
        }

        return groups.values
            .map { acc ->
                val tracks = acc.tracksByIdentity.values.toList()
                val bookWithProgress = if (acc.matchedBook != null) {
                    acc.matchedBook.copy(localTrackCount = tracks.size)
                } else {
                    val thumb = tracks.firstNotNullOfOrNull { it.thumbUrl?.takeIf { u -> u.isNotBlank() } }
                    val totalDurationMs = tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
                    BookWithProgress(
                        book = Book(
                            id = acc.albumId,
                            source = BookSource.PLEX,
                            title = acc.albumTitle,
                            sortTitle = SortKey.compute(acc.albumTitle),
                            author = acc.artistName,
                            thumbUrl = thumb,
                            ratingKey = acc.albumRatingKey,
                            librarySectionKey = PLAYLIST_ALBUM_SECTION_KEY,
                            librarySectionTitle = "Music",
                            totalDurationMs = totalDurationMs,
                            isDownloaded = false
                        ),
                        position = null,
                        localTrackCount = tracks.size
                    )
                }
                ResolvedPlaylistAlbum(
                    bookWithProgress = bookWithProgress,
                    tracks = tracks,
                    isDirectBookMatch = acc.matchedBook != null
                )
            }
            .sortedBy { it.bookWithProgress.book.sortTitle }
    }

    /**
     * Converts downloaded playlist tracks belonging to a single album into a clean,
     * deduplicated album playback queue with cleaned track titles and 1:1 chapters.
     */
    fun buildPlayableAlbumTracks(
        albumBookId: String,
        playlistTracks: List<Track>
    ): Pair<List<Track>, List<Chapter>> {
        val uniqueTracks = LinkedHashMap<String, Track>()
        for (track in playlistTracks) {
            if (track.localUri.isNullOrBlank()) continue
            val identityKey = trackIdentityKey(track)
            if (identityKey !in uniqueTracks) {
                uniqueTracks[identityKey] = track
            }
        }
        val tracks = uniqueTracks.values.mapIndexed { idx, track ->
            track.copy(
                id = "$albumBookId-pltr-$idx-${track.id}",
                bookId = albumBookId,
                trackIndex = idx,
                title = cleanPlaylistTrackTitle(track.title)
            )
        }
        val chapters = tracks.mapIndexed { idx, track ->
            Chapter(
                id = "$albumBookId-plch-$idx",
                bookId = albumBookId,
                trackIndex = idx,
                chapterIndex = idx,
                title = track.title,
                startOffsetMs = 0L,
                endOffsetMs = track.durationMs.takeIf { it > 0L }
            )
        }
        return tracks to chapters
    }

    private fun fnv1a64Hex(input: String): String {
        var hash = -0x340d631b7bdddcdbL
        for (byte in input.encodeToByteArray()) {
            hash = hash xor (byte.toLong() and 0xffL)
            hash *= 0x100000001b3L
        }
        return hash.toULong().toString(16).padStart(16, '0')
    }
}
