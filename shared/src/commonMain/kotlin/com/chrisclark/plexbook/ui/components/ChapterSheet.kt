package com.chrisclark.plexbook.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.DownloadStatus
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.util.TimeFormatter
import com.chrisclark.plexbook.ui.theme.LocalPlexBookColors

/**
 * Custom Chapter / Track Queue Modal Window:
 * centered modal overlay with gold header, prominent top-right X close button,
 * bordered rows highlighting the active chapter/song in `--accent-light` + `--accent`,
 * and per-track download buttons for multi-track Plex albums and playlists.
 */
@Composable
fun ChapterSelectionSheet(
    chapters: List<Chapter>,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Select Chapter",
    tracks: List<Track> = emptyList(),
    trackDownloads: Map<String, DownloadProgress> = emptyMap(),
    allowTrackDownload: Boolean = false,
    isMusicQueue: Boolean = false,
    isOnline: Boolean = true,
    onDownloadTrack: ((String) -> Unit)? = null,
    onCancelTrackDownload: ((String) -> Unit)? = null,
    onDeleteTrackDownload: ((String) -> Unit)? = null
) {
    val extendedColors = LocalPlexBookColors.current
    val listState = rememberLazyListState()
    val tracksByIndex = tracks.associateBy { it.trackIndex }

    LaunchedEffect(currentChapterIndex) {
        if (currentChapterIndex in chapters.indices) {
            listState.scrollToItem((currentChapterIndex - 2).coerceAtLeast(0))
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 520.dp),
            shape = RoundedCornerShape(14.dp),
            color = extendedColors.panel,
            border = BorderStroke(1.dp, extendedColors.border),
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = extendedColors.accent
                        )
                        if (isMusicQueue && chapters.isNotEmpty()) {
                            Text(
                                text = "${chapters.size} ${if (chapters.size == 1) "song" else "songs"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = extendedColors.muted
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close modal",
                            tint = extendedColors.muted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(thickness = 1.dp, color = extendedColors.border)
                Spacer(modifier = Modifier.height(10.dp))

                if (chapters.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isMusicQueue || allowTrackDownload) {
                                "No tracks found."
                            } else {
                                "No chapters found for this audiobook."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = extendedColors.muted
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 440.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(chapters, key = { _, ch -> ch.id }) { index, chapter ->
                            val isActive = index == currentChapterIndex
                            val rowBg = if (isActive) {
                                extendedColors.accentLight
                            } else {
                                MaterialTheme.colorScheme.background
                            }
                            val rowBorder = if (isActive) {
                                extendedColors.accent
                            } else {
                                extendedColors.border
                            }
                            val matchedTrack = if (allowTrackDownload || isMusicQueue) {
                                tracksByIndex[chapter.trackIndex]
                            } else {
                                null
                            }
                            val trackDl = matchedTrack?.id?.let { trackDownloads[it] }
                            val isTrackDownloading = trackDl != null &&
                                (trackDl.status == DownloadStatus.DOWNLOADING || trackDl.status == DownloadStatus.QUEUED)
                            val isTrackDownloaded = matchedTrack != null && !matchedTrack.localUri.isNullOrBlank()

                            // Parse optional "Song — Artist" format used for playlist entries
                            val separator = " \u2014 "
                            val hasArtistSplit = isMusicQueue && chapter.title.contains(separator)
                            val displayTitle = if (hasArtistSplit) {
                                chapter.title.substringBeforeLast(separator).trim().ifBlank { chapter.title }
                            } else {
                                chapter.title
                            }
                            val displayArtist = if (hasArtistSplit) {
                                chapter.title.substringAfterLast(separator).trim().takeIf { it.isNotBlank() }
                            } else {
                                null
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(rowBg)
                                    .border(1.dp, rowBorder, RoundedCornerShape(10.dp))
                                    .clickable {
                                        onSelectChapter(index)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isMusicQueue) {
                                    Box(
                                        modifier = Modifier.width(26.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isActive) {
                                            Icon(
                                                imageVector = Icons.Rounded.GraphicEq,
                                                contentDescription = "Now playing",
                                                tint = extendedColors.accentDark,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        } else {
                                            Text(
                                                text = "${index + 1}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = extendedColors.muted,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = displayTitle,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = if (isActive && isMusicQueue) {
                                            extendedColors.accentDark
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (displayArtist != null) {
                                        Text(
                                            text = displayArtist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extendedColors.muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(10.dp))
                                val timeDisplayMs = if ((allowTrackDownload || isMusicQueue) && matchedTrack != null && chapter.startOffsetMs == 0L && matchedTrack.durationMs > 0L) {
                                    matchedTrack.durationMs
                                } else {
                                    chapter.startOffsetMs
                                }
                                Text(
                                    text = TimeFormatter.formatDurationMs(timeDisplayMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extendedColors.muted
                                )

                                if (allowTrackDownload && matchedTrack != null) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    when {
                                        isTrackDownloading -> {
                                            IconButton(
                                                onClick = { onCancelTrackDownload?.invoke(matchedTrack.id) },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                    color = extendedColors.accent
                                                )
                                            }
                                        }

                                        isTrackDownloaded -> {
                                            IconButton(
                                                onClick = { onDeleteTrackDownload?.invoke(matchedTrack.id) },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.OfflinePin,
                                                    contentDescription = "Remove downloaded song",
                                                    tint = extendedColors.downloadedText,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        isOnline && onDownloadTrack != null -> {
                                            IconButton(
                                                onClick = { onDownloadTrack(matchedTrack.id) },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Download,
                                                    contentDescription = "Download ${matchedTrack.title}",
                                                    tint = extendedColors.accentDark,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
