package com.chrisclark.plexbook.ui.adaptive

import androidx.compose.runtime.Immutable

enum class FoldPosture {
    FLAT,
    TABLETOP,
    BOOK
}

@Immutable
data class AdaptiveLayoutInfo(
    val widthDp: Int = 412,
    val heightDp: Int = 915,
    val posture: FoldPosture = FoldPosture.FLAT,
    val hingeSizeDp: Int = 0
) {
    val isExpandedWidth: Boolean
        get() = widthDp >= 720

    val isMediumWidth: Boolean
        get() = widthDp in 600 until 720

    val useTwoPanePlayer: Boolean
        get() = posture == FoldPosture.BOOK || (posture == FoldPosture.FLAT && widthDp >= 700)

    val useTabletopPlayer: Boolean
        get() = posture == FoldPosture.TABLETOP

    val libraryGridColumns: Int
        get() = when {
            widthDp >= 1000 -> 5
            widthDp >= 760 -> 4
            widthDp >= 560 -> 3
            else -> 2
        }
}
