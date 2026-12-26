package com.chrisclark.plexbook.files

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.chrisclark.plexbook.data.local.BookDao
import com.chrisclark.plexbook.data.local.BookEntity
import com.chrisclark.plexbook.data.local.ChapterDao
import com.chrisclark.plexbook.data.local.ChapterEntity
import com.chrisclark.plexbook.data.local.TrackDao
import com.chrisclark.plexbook.data.local.TrackEntity
import com.chrisclark.plexbook.data.local.toDomain
import com.chrisclark.plexbook.data.parser.Mp4ChapterParser
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.util.SortKey
import com.chrisclark.plexbook.platform.LocalFileByteReader
import com.chrisclark.plexbook.platform.LocalFileImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.UUID

class AndroidLocalFileByteReader(
    private val context: Context
) : LocalFileByteReader {

    override suspend fun readHeaderBytes(uri: String, maxBytes: Int): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = Uri.parse(uri)
            val stream = if (parsed.scheme == "file" || parsed.scheme == null) {
                FileInputStream(File(parsed.path ?: uri))
            } else {
                context.contentResolver.openInputStream(parsed)
            } ?: return@runCatching null

            stream.use { input ->
                val buffer = ByteArray(maxBytes)
                var totalRead = 0
                while (totalRead < maxBytes) {
                    val read = input.read(buffer, totalRead, maxBytes - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }
                if (totalRead == buffer.size) buffer else buffer.copyOf(totalRead)
            }
        }.getOrNull()
    }

    override suspend fun readText(uri: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = Uri.parse(uri)
            val stream = if (parsed.scheme == "file" || parsed.scheme == null) {
                FileInputStream(File(parsed.path ?: uri))
            } else {
                context.contentResolver.openInputStream(parsed)
            } ?: return@runCatching null

            stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()
    }

    override suspend fun readTailBytes(uri: String, maxBytes: Int): Pair<ByteArray, Long>? = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = Uri.parse(uri)
            if (parsed.scheme == "file" || parsed.scheme == null) {
                val file = File(parsed.path ?: uri)
                if (!file.exists()) return@runCatching null
                val totalLen = file.length()
                val startOffset = (totalLen - maxBytes).coerceAtLeast(0L)
                val toRead = (totalLen - startOffset).toInt()
                FileInputStream(file).use { fis ->
                    fis.channel.position(startOffset)
                    val buf = ByteArray(toRead)
                    var readTotal = 0
                    while (readTotal < toRead) {
                        val r = fis.read(buf, readTotal, toRead - readTotal)
                        if (r <= 0) break
                        readTotal += r
                    }
                    (if (readTotal == buf.size) buf else buf.copyOf(readTotal)) to startOffset
                }
            } else {
                context.contentResolver.openAssetFileDescriptor(parsed, "r")?.use { afd ->
                    val totalLen = afd.length
                    if (totalLen <= 0L) return@runCatching null
                    val startOffset = (totalLen - maxBytes).coerceAtLeast(0L)
                    val toRead = (totalLen - startOffset).toInt()
                    FileInputStream(afd.fileDescriptor).use { fis ->
                        fis.channel.position(startOffset)
                        val buf = ByteArray(toRead)
                        var readTotal = 0
                        while (readTotal < toRead) {
                            val r = fis.read(buf, readTotal, toRead - readTotal)
                            if (r <= 0) break
                            readTotal += r
                        }
                        (if (readTotal == buf.size) buf else buf.copyOf(readTotal)) to startOffset
                    }
                }
            }
        }.getOrNull()
    }
}

class AndroidLocalFileImporter(
    private val context: Context,
    private val bookDao: BookDao,
    private val trackDao: TrackDao,
    private val chapterDao: ChapterDao,
    private val byteReader: LocalFileByteReader
) : LocalFileImporter {

    companion object {
        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "m4b", "m4a", "mp4", "ogg", "opus", "flac", "wav", "aac", "wma"
        )
    }

    override suspend fun importFiles(uris: List<String>): Int = withContext(Dispatchers.IO) {
        var importedCount = 0
        for (uriString in uris) {
            val uri = Uri.parse(uriString)
            persistUriPermission(uri)
            val fileName = queryDisplayName(uri) ?: uri.lastPathSegment ?: "Audiobook"
            val ext = fileName.substringAfterLast('.', "").lowercase()
            val metadata = extractAudioMetadata(uri)

            val bookId = "local-${UUID.randomUUID()}"
            val title = metadata.album?.takeIf { it.isNotBlank() }
                ?: metadata.title?.takeIf { it.isNotBlank() }
                ?: fileName.substringBeforeLast('.')
            val author = metadata.artist?.takeIf { it.isNotBlank() } ?: "Local Audiobook"
            val coverPath = metadata.embeddedArt?.let { saveCoverArt(bookId, it) }

            val bookEntity = BookEntity(
                id = bookId,
                source = BookSource.LOCAL.name,
                title = title,
                sortTitle = SortKey.compute(title),
                author = author,
                thumbUrl = null,
                cachedThumbPath = coverPath,
                ratingKey = null,
                totalDurationMs = metadata.durationMs,
                isDownloaded = true,
                downloadFolderPath = null,
                addedAt = System.currentTimeMillis()
            )
            val trackEntity = TrackEntity(
                id = "$bookId-track-0",
                bookId = bookId,
                trackIndex = 0,
                title = metadata.title?.takeIf { it.isNotBlank() } ?: title,
                durationMs = metadata.durationMs,
                streamUrl = null,
                localUri = uriString,
                container = ext.ifBlank { null }
            )

            bookDao.upsertBook(bookEntity)
            trackDao.upsertTracks(listOf(trackEntity))

            if (ext in setOf("m4b", "m4a", "mp4", "mov")) {
                extractAndSaveMp4Chapters(bookId, 0, uriString)
            }
            importedCount++
        }
        importedCount
    }

    override suspend fun importFolder(treeUri: String): Book? = withContext(Dispatchers.IO) {
        val uri = Uri.parse(treeUri)
        persistUriPermission(uri)
        val rootDoc = DocumentFile.fromTreeUri(context, uri) ?: return@withContext null

        val audioFiles = collectAudioFiles(rootDoc)
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name.orEmpty() })
        if (audioFiles.isEmpty()) return@withContext null

        val bookId = "local-${UUID.randomUUID()}"
        val folderName = rootDoc.name?.takeIf { it.isNotBlank() } ?: "Local Audiobook"

        var bookAuthor = "Local Audiobook"
        var coverPath: String? = null
        var totalDuration = 0L
        val trackEntities = mutableListOf<TrackEntity>()
        val chapterEntities = mutableListOf<ChapterEntity>()

        audioFiles.forEachIndexed { index, doc ->
            val fileUri = doc.uri.toString()
            val fileName = doc.name ?: "Track ${index + 1}"
            val ext = fileName.substringAfterLast('.', "").lowercase()
            val meta = extractAudioMetadata(doc.uri)

            if (index == 0) {
                if (!meta.artist.isNullOrBlank()) bookAuthor = meta.artist
                if (meta.embeddedArt != null) coverPath = saveCoverArt(bookId, meta.embeddedArt)
            }
            totalDuration += meta.durationMs

            val trackTitle = meta.title?.takeIf { it.isNotBlank() }
                ?: fileName.substringBeforeLast('.')
            trackEntities.add(
                TrackEntity(
                    id = "$bookId-track-$index",
                    bookId = bookId,
                    trackIndex = index,
                    title = trackTitle,
                    durationMs = meta.durationMs,
                    streamUrl = null,
                    localUri = fileUri,
                    container = ext.ifBlank { null }
                )
            )

            if (audioFiles.size == 1 && ext in setOf("m4b", "m4a", "mp4", "mov")) {
                val parsed = parseChaptersForLocalUri(fileUri)
                parsed.forEachIndexed { cIdx, ch ->
                    chapterEntities.add(
                        ChapterEntity(
                            id = "$bookId-ch-0-$cIdx",
                            bookId = bookId,
                            trackIndex = 0,
                            chapterIndex = cIdx,
                            title = ch.title,
                            startOffsetMs = ch.startTimeMs,
                            endOffsetMs = parsed.getOrNull(cIdx + 1)?.startTimeMs
                        )
                    )
                }
            }
        }

        if (chapterEntities.isEmpty() && trackEntities.size > 1) {
            trackEntities.forEachIndexed { idx, t ->
                chapterEntities.add(
                    ChapterEntity(
                        id = "$bookId-trch-$idx",
                        bookId = bookId,
                        trackIndex = idx,
                        chapterIndex = idx,
                        title = t.title,
                        startOffsetMs = 0L,
                        endOffsetMs = t.durationMs.takeIf { it > 0L }
                    )
                )
            }
        }

        val bookEntity = BookEntity(
            id = bookId,
            source = BookSource.LOCAL.name,
            title = folderName,
            sortTitle = SortKey.compute(folderName),
            author = bookAuthor,
            thumbUrl = null,
            cachedThumbPath = coverPath,
            ratingKey = null,
            totalDurationMs = totalDuration,
            isDownloaded = true,
            downloadFolderPath = treeUri,
            addedAt = System.currentTimeMillis()
        )

        bookDao.upsertBook(bookEntity)
        trackDao.upsertTracks(trackEntities)
        if (chapterEntities.isNotEmpty()) {
            chapterDao.upsertChapters(chapterEntities)
        }

        bookEntity.toDomain()
    }

    private fun collectAudioFiles(dir: DocumentFile): List<DocumentFile> {
        val collected = mutableListOf<DocumentFile>()
        for (child in dir.listFiles()) {
            if (child.isDirectory) {
                collected.addAll(collectAudioFiles(child))
            } else if (child.isFile) {
                val name = child.name.orEmpty()
                val ext = name.substringAfterLast('.', "").lowercase()
                val mime = child.type.orEmpty()
                if (ext in AUDIO_EXTENSIONS || mime.startsWith("audio/")) {
                    collected.add(child)
                }
            }
        }
        return collected
    }

    private suspend fun extractAndSaveMp4Chapters(bookId: String, trackIndex: Int, uriString: String) {
        val parsed = parseChaptersForLocalUri(uriString)
        if (parsed.isEmpty()) return
        val entities = parsed.mapIndexed { idx, ch ->
            ChapterEntity(
                id = "$bookId-ch-$trackIndex-$idx",
                bookId = bookId,
                trackIndex = trackIndex,
                chapterIndex = idx,
                title = ch.title,
                startOffsetMs = ch.startTimeMs,
                endOffsetMs = parsed.getOrNull(idx + 1)?.startTimeMs
            )
        }
        chapterDao.upsertChapters(entities)
    }

    private suspend fun parseChaptersForLocalUri(uriString: String) = runCatching {
        val head = byteReader.readHeaderBytes(uriString, 4 * 1024 * 1024)
        val fromHead = if (head != null) Mp4ChapterParser.parseFromBytes(head, 0L) else emptyList()
        if (fromHead.isNotEmpty()) return@runCatching fromHead

        val tail = byteReader.readTailBytes(uriString, 4 * 1024 * 1024) ?: return@runCatching emptyList()
        val moovOffset = Mp4ChapterParser.findMoovOffset(tail.first)
        if (moovOffset < 0) return@runCatching emptyList()
        Mp4ChapterParser.parseFromBytes(
            tail.first.copyOfRange(moovOffset, tail.first.size),
            tail.second + moovOffset
        )
    }.getOrDefault(emptyList())

    private fun persistUriPermission(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private data class ExtractedMeta(
        val title: String? = null,
        val album: String? = null,
        val artist: String? = null,
        val durationMs: Long = 0L,
        val embeddedArt: ByteArray? = null
    )

    private fun extractAudioMetadata(uri: Uri): ExtractedMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
            val art = retriever.embeddedPicture
            ExtractedMeta(
                title = title,
                album = album,
                artist = artist,
                durationMs = durationMs,
                embeddedArt = art
            )
        } catch (_: Throwable) {
            ExtractedMeta()
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun saveCoverArt(bookId: String, artBytes: ByteArray): String? {
        return runCatching {
            val coversDir = File(context.filesDir, "local_covers").apply { mkdirs() }
            val outFile = File(coversDir, "$bookId.jpg")
            outFile.writeBytes(artBytes)
            outFile.absolutePath
        }.getOrNull()
    }
}
