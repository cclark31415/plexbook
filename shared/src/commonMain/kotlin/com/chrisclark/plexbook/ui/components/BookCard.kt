package com.chrisclark.plexbook.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import com.chrisclark.plexbook.ui.theme.LocalPlexBookColors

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
    onDeleteDownloadClick: (() -> Unit)? = null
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
                if (book.source == BookSource.PLEX) {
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
                    book.source == BookSource.PLEX && book.isDownloaded ->
                        "DOWNLOADED" to extendedColors.downloadedText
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
