package com.chrisclark.plexbook.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.BookWithProgress
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.DownloadStatus
import com.chrisclark.plexbook.domain.model.HomeCollectionTile
import com.chrisclark.plexbook.domain.model.PodcastTileMeta
import com.chrisclark.plexbook.ui.theme.LocalPlexBookColors
import com.chrisclark.plexbook.ui.theme.WarmLightText

/**
 * Audiobook card matching plexbook_capacitor `.book-card`:
 * 10dp rounded panel, 1:1 artwork, single-line bold title & muted author,
 * thin 3dp Plex-gold progress bar inside card info, and compact uppercase source label
 * (PLEX / LOCAL in accent-dark, DOWNLOADED in green).
 */
@Composable
fun BookCard(
    item: BookWithProgress,
    downloadProgress: DownloadProgress?,
    isCurrentlyPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isOnline: Boolean = true,
    onDownloadClick: (() -> Unit)? = null,
    onCancelDownloadClick: (() -> Unit)? = null,
    onDeleteDownloadClick: (() -> Unit)? = null,
    podcastTileMeta: PodcastTileMeta? = null
) {
    val book = item.book
    val extendedColors = LocalPlexBookColors.current

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = extendedColors.panel
        ),
        border = if (isCurrentlyPlaying) {
            BorderStroke(1.5.dp, extendedColors.accent)
        } else {
            BorderStroke(0.5.dp, extendedColors.border.copy(alpha = 0.65f))
        },
        elevation = CardDefaults.cardElevation(defaultElevation = if (isCurrentlyPlaying) 4.dp else 2.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(extendedColors.artworkBackground)
            ) {
                val artModel = book.displayArtwork
                if (artModel != null) {
                    AsyncImage(
                        model = artModel,
                        contentDescription = book.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        val fallbackIcon = when {
                            book.isPodcastItem -> Icons.Rounded.Podcasts
                            book.isPlaylistItem -> Icons.AutoMirrored.Rounded.QueueMusic
                            book.isMusicLibraryItem -> Icons.Rounded.LibraryMusic
                            else -> Icons.Rounded.Headphones
                        }
                        Icon(
                            imageVector = fallbackIcon,
                            contentDescription = null,
                            tint = extendedColors.muted.copy(alpha = 0.4f),
                            modifier = Modifier.size(48.dp)
                        )
                    }
                }

                // Active download progress overlay on cover
                val isDownloading = downloadProgress != null &&
                    (downloadProgress.status == DownloadStatus.DOWNLOADING || downloadProgress.status == DownloadStatus.QUEUED)
                if (isDownloading) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.76f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                            val pct = (downloadProgress.progressFraction * 100).toInt()
                            Text(
                                text = if (downloadProgress.status == DownloadStatus.QUEUED) {
                                    "Queued..."
                                } else {
                                    "Downloading $pct%"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { downloadProgress.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = extendedColors.accent,
                                trackColor = Color.White.copy(alpha = 0.25f)
                            )
                        }
                    }
                }

                // Quick download / downloaded badge on artwork corner for Plex items
                if (book.source == BookSource.PLEX && !book.isVirtualPlaylistAlbum) {
                    val actionClick: (() -> Unit)? = when {
                        isDownloading -> onCancelDownloadClick
                        book.isDownloaded -> onDeleteDownloadClick
                        isOnline -> onDownloadClick
                        else -> null
                    }
                    if (actionClick != null || book.isDownloaded) {
                        Surface(
                            onClick = { actionClick?.invoke() },
                            enabled = actionClick != null,
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.65f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(7.dp)
                                .size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                when {
                                    isDownloading -> CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = extendedColors.accent
                                    )

                                    book.isDownloaded -> Icon(
                                        imageVector = Icons.Rounded.OfflinePin,
                                        contentDescription = "Downloaded",
                                        tint = extendedColors.downloadedText,
                                        modifier = Modifier.size(17.dp)
                                    )

                                    else -> Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Download ${book.title}",
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // New episode indicator badge on podcast cover tiles
                if (book.isPodcastItem && podcastTileMeta?.hasNewEpisode == true) {
                    val count = podcastTileMeta.unplayedDownloadedCount
                    val badgeLabel = if (count > 1) "NEW · $count" else "NEW"
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = extendedColors.accent,
                        border = BorderStroke(1.dp, Color.Black.copy(alpha = 0.22f)),
                        shadowElevation = 3.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp
                            ),
                            color = WarmLightText,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // `.book-card-info`
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 18.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    ),
                    color = extendedColors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // `.book-card-progress` (3dp track below author)
                if (item.progressPercent > 0f) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { item.progressPercent },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = extendedColors.seekFill,
                        trackColor = extendedColors.seekTrack
                    )
                }

                // `.book-card-source` (compact uppercase label)
                Spacer(modifier = Modifier.height(5.dp))
                val (sourceLabel, sourceColor) = when {
                    book.isPodcastItem && book.isDownloaded ->
                        "PODCAST • OFFLINE" to extendedColors.downloadedText
                    book.isPodcastItem ->
                        "PODCAST" to extendedColors.accentDark
                    book.source == BookSource.PLEX && book.isDownloaded ->
                        "DOWNLOADED" to extendedColors.downloadedText
                    !book.isDownloaded && item.localTrackCount > 0 ->
                        (if (item.localTrackCount == 1) "1 LOCAL TRACK" else "${item.localTrackCount} LOCAL TRACKS") to extendedColors.downloadedText
                    book.isPlaylistItem ->
                        "PLAYLIST" to extendedColors.accentDark
                    book.source == BookSource.LOCAL ->
                        "LOCAL" to extendedColors.accentDark
                    else ->
                        "PLEX" to extendedColors.accentDark
                }
                Text(
                    text = if (item.position?.finished == true) "$sourceLabel • FINISHED" else sourceLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp
                    ),
                    color = sourceColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Home-page collection tile ("Podcasts" / "Music") matching [BookCard] geometry,
 * rendering a 2x2 collage of up to 4 thumbnails from the active Now Playing queue.
 */
@Composable
fun HomeCollectionCard(
    tile: HomeCollectionTile,
    fallbackIcon: ImageVector,
    isCurrentlyPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onQuickPlay: (() -> Unit)? = null
) {
    val extendedColors = LocalPlexBookColors.current

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = extendedColors.panel
        ),
        border = if (isCurrentlyPlaying) {
            BorderStroke(1.5.dp, extendedColors.accent)
        } else {
            BorderStroke(0.5.dp, extendedColors.border.copy(alpha = 0.65f))
        },
        elevation = CardDefaults.cardElevation(defaultElevation = if (isCurrentlyPlaying) 4.dp else 2.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(extendedColors.artworkBackground)
            ) {
                CollageArtworkGrid(
                    artworks = tile.thumbnails.take(4),
                    contentDescription = tile.title,
                    fallbackIcon = fallbackIcon
                )

                if (tile.showNewBadge) {
                    val badgeLabel = if (tile.newBadgeCount > 1) "NEW · ${tile.newBadgeCount}" else "NEW"
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = extendedColors.accent,
                        border = BorderStroke(1.dp, Color.Black.copy(alpha = 0.22f)),
                        shadowElevation = 3.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp
                            ),
                            color = WarmLightText,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                if (onQuickPlay != null) {
                    Surface(
                        onClick = onQuickPlay,
                        shape = CircleShape,
                        color = extendedColors.accent,
                        shadowElevation = 3.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(7.dp)
                            .size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Play ${tile.title}",
                                tint = WarmLightText,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = tile.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 18.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tile.subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    ),
                    color = extendedColors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = tile.footerLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp
                    ),
                    color = extendedColors.accentDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CollageArtworkGrid(
    artworks: List<String>,
    contentDescription: String,
    fallbackIcon: ImageVector
) {
    val extendedColors = LocalPlexBookColors.current
    val dividerColor = extendedColors.panel

    when (artworks.size) {
        0 -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = null,
                    tint = extendedColors.muted.copy(alpha = 0.4f),
                    modifier = Modifier.size(48.dp)
                )
            }
        }

        1 -> {
            AsyncImage(
                model = artworks[0],
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        2 -> {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(dividerColor),
                horizontalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                artworks.forEach { url ->
                    AsyncImage(
                        model = url,
                        contentDescription = contentDescription,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }

        else -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(dividerColor),
                verticalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                ) {
                    CollageCell(
                        artwork = artworks.getOrNull(0),
                        contentDescription = contentDescription,
                        fallbackIcon = fallbackIcon,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    CollageCell(
                        artwork = artworks.getOrNull(1),
                        contentDescription = contentDescription,
                        fallbackIcon = fallbackIcon,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                ) {
                    CollageCell(
                        artwork = artworks.getOrNull(2),
                        contentDescription = contentDescription,
                        fallbackIcon = fallbackIcon,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    CollageCell(
                        artwork = artworks.getOrNull(3),
                        contentDescription = contentDescription,
                        fallbackIcon = fallbackIcon,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }
    }
}

@Composable
private fun CollageCell(
    artwork: String?,
    contentDescription: String,
    fallbackIcon: ImageVector,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalPlexBookColors.current
    if (artwork != null) {
        AsyncImage(
            model = artwork,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(extendedColors.artworkBackground),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = extendedColors.muted.copy(alpha = 0.35f),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
