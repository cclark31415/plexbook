package com.chrisclark.plexbook.domain.util

import kotlin.math.abs

object SortKey {
    private val LEADING_ARTICLES = Regex("^(the|a|an)\\s+", RegexOption.IGNORE_CASE)

    fun compute(title: String): String {
        val trimmed = title.trim()
        return LEADING_ARTICLES.replaceFirst(trimmed, "").trim().lowercase()
    }
}

object TimeFormatter {
    fun formatDurationMs(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
        } else {
            "$minutes:${seconds.toString().padStart(2, '0')}"
        }
    }

    fun formatRemainingMs(remainingMs: Long): String {
        val clamped = abs(remainingMs.coerceAtLeast(0L))
        return "-${formatDurationMs(clamped)}"
    }

    fun formatSpeed(speed: Float): String {
        val quarterSteps = kotlin.math.round(speed * 4f).toInt()
        val normalized = quarterSteps / 4f
        return when {
            quarterSteps % 4 == 0 -> "${quarterSteps / 4}x"
            quarterSteps % 2 == 0 -> "${normalized}x"
            else -> "${normalized}x"
        }
    }
}
