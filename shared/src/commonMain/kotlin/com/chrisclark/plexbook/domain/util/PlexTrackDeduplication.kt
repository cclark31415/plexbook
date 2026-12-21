package com.chrisclark.plexbook.domain.util

/**
 * Computes a stable, server-independent identity key for a Plex audio track so that the exact same
 * album song appearing across multiple playlists (and its source album) links to one shared local
 * file without duplicating storage, while a different song with the same title on another album
 * receives a distinct key and separate file.
 */
object PlexTrackDeduplication {

    private val PLEX_PART_REGEX = Regex("/library/parts/([0-9A-Za-z_-]+)")

    /**
     * Returns a filesystem-safe canonical key for a Plex track, or null for non-Plex / local items.
     *
     * Priority:
     * 1. Plex media part ID from [streamUrl] (`/library/parts/<partId>/...`) — uniquely identifies
     *    the exact audio file of a specific album track in Plex, independent of server host/token.
     * 2. Plex track `ratingKey` embedded in [trackId] (`plex-...-track-<ratingKey>-<index>`) —
     *    globally unique per album track in Plex.
     */
    fun canonicalKey(
        bookId: String,
        trackId: String,
        streamUrl: String?
    ): String? {
        if (!bookId.startsWith("plex-")) return null

        val partId = extractPartId(streamUrl)
        if (!partId.isNullOrBlank()) {
            return "plex_part_$partId"
        }

        val ratingKey = extractTrackRatingKey(trackId)
        if (!ratingKey.isNullOrBlank()) {
            return "plex_rk_$ratingKey"
        }

        return null
    }

    internal fun extractPartId(streamUrl: String?): String? {
        if (streamUrl.isNullOrBlank()) return null
        val withoutQuery = streamUrl.substringBefore('?')
        return PLEX_PART_REGEX.find(withoutQuery)?.groupValues?.getOrNull(1)
    }

    internal fun extractTrackRatingKey(trackId: String): String? {
        val marker = "-track-"
        val markerIdx = trackId.indexOf(marker)
        if (markerIdx < 0) return null
        val tail = trackId.substring(markerIdx + marker.length)
        if (tail.isBlank()) return null
        val ratingKey = tail.substringBeforeLast('-', missingDelimiterValue = tail)
        return ratingKey.takeIf { it.isNotBlank() && it.all { ch -> ch.isLetterOrDigit() || ch == '_' } }
    }
}
