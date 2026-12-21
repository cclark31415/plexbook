package com.chrisclark.plexbook.platform

import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.timeIntervalSince1970

actual fun currentEpochMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

actual fun findDownloadedTrackFile(
    folderPath: String,
    trackIndex: Int,
    container: String?,
    canonicalKey: String?
): String? {
    val ext = container?.lowercase()?.takeIf { it.isNotBlank() } ?: "m4b"
    if (!canonicalKey.isNullOrBlank()) {
        val parent = folderPath.substringBeforeLast('/', "")
        if (parent.isNotBlank()) {
            val sharedCandidate = "$parent/shared_tracks/$canonicalKey.$ext"
            if (NSFileManager.defaultManager.fileExistsAtPath(sharedCandidate)) {
                return sharedCandidate
            }
        }
    }
    val prefix = "track_${trackIndex.toString().padStart(3, '0')}"
    val candidate = "$folderPath/$prefix.$ext"
    return if (NSFileManager.defaultManager.fileExistsAtPath(candidate)) candidate else null
}
