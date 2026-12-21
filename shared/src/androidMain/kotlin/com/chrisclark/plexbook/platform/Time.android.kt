package com.chrisclark.plexbook.platform

import java.io.File

actual fun currentEpochMillis(): Long = System.currentTimeMillis()

actual fun findDownloadedTrackFile(
    folderPath: String,
    trackIndex: Int,
    container: String?,
    canonicalKey: String?
): String? {
    val dir = File(folderPath)
    val ext = container?.lowercase()?.takeIf { it.isNotBlank() } ?: "m4b"

    // 1. Check shared Plex track pool (downloads/shared_tracks/<canonicalKey>.<ext>)
    if (!canonicalKey.isNullOrBlank()) {
        val sharedDir = dir.parentFile?.let { File(it, "shared_tracks") }
        if (sharedDir != null && sharedDir.isDirectory) {
            val exactShared = File(sharedDir, "$canonicalKey.$ext")
            if (exactShared.isFile && exactShared.length() > 0L) return exactShared.absolutePath
            val fallbackShared = sharedDir.listFiles()?.firstOrNull { file ->
                file.isFile && file.length() > 0L && file.name.startsWith("$canonicalKey.")
            }
            if (fallbackShared != null) return fallbackShared.absolutePath
        }
    }

    // 2. Check legacy per-book folder (downloads/<bookId>/track_XXX.<ext>)
    if (!dir.isDirectory) return null
    val prefix = "track_${trackIndex.toString().padStart(3, '0')}"
    val exact = File(dir, "$prefix.$ext")
    if (exact.isFile && exact.length() > 0L) return exact.absolutePath
    val fallback = dir.listFiles()?.firstOrNull { file ->
        file.isFile && file.length() > 0L && file.name.startsWith("$prefix.")
    }
    return fallback?.absolutePath
}
