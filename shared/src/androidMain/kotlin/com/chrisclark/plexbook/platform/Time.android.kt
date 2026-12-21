package com.chrisclark.plexbook.platform

import java.io.File

actual fun currentEpochMillis(): Long = System.currentTimeMillis()

actual fun findDownloadedTrackFile(folderPath: String, trackIndex: Int, container: String?): String? {
    val dir = File(folderPath)
    if (!dir.isDirectory) return null
    val prefix = "track_${trackIndex.toString().padStart(3, '0')}"
    val ext = container?.lowercase()?.takeIf { it.isNotBlank() } ?: "m4b"
    val exact = File(dir, "$prefix.$ext")
    if (exact.isFile && exact.length() > 0L) return exact.absolutePath
    val fallback = dir.listFiles()?.firstOrNull { file ->
        file.isFile && file.length() > 0L && file.name.startsWith("$prefix.")
    }
    return fallback?.absolutePath
}
