package com.chrisclark.plexbook

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import com.chrisclark.plexbook.playback.PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class AndroidAutoControlsTest {

    @Test
    fun audiobookPlacesRewind30AndForward30InPrimaryBackAndForwardSlots() {
        val buttons = PlaybackService.buildMediaButtonSpecs(
            isAudiobook = true,
            hasMultipleChapters = false
        )

        assertEquals(2, buttons.size)

        val rewind = buttons[0]
        assertEquals(CommandButton.ICON_SKIP_BACK_30, rewind.icon)
        assertEquals(PlaybackService.ACTION_REWIND_30, rewind.action)
        assertEquals(CommandButton.SLOT_BACK, rewind.slot)

        val forward = buttons[1]
        assertEquals(CommandButton.ICON_SKIP_FORWARD_30, forward.icon)
        assertEquals(PlaybackService.ACTION_FORWARD_30, forward.action)
        assertEquals(CommandButton.SLOT_FORWARD, forward.slot)
    }

    @Test
    fun multiChapterAudiobookAddsChapterSkipToOverflowWhileKeepingPrimary30sSlots() {
        val buttons = PlaybackService.buildMediaButtonSpecs(
            isAudiobook = true,
            hasMultipleChapters = true
        )

        assertEquals(4, buttons.size)
        assertEquals(PlaybackService.ACTION_REWIND_30, buttons[0].action)
        assertEquals(CommandButton.SLOT_BACK, buttons[0].slot)

        assertEquals(PlaybackService.ACTION_FORWARD_30, buttons[1].action)
        assertEquals(CommandButton.SLOT_FORWARD, buttons[1].slot)

        assertEquals(PlaybackService.ACTION_PREV_CHAPTER, buttons[2].action)
        assertEquals(CommandButton.ICON_PREVIOUS, buttons[2].icon)
        assertEquals(CommandButton.SLOT_OVERFLOW, buttons[2].slot)

        assertEquals(PlaybackService.ACTION_NEXT_CHAPTER, buttons[3].action)
        assertEquals(CommandButton.ICON_NEXT, buttons[3].icon)
        assertEquals(CommandButton.SLOT_OVERFLOW, buttons[3].slot)
    }

    @Test
    fun musicAndPlaylistsKeepStandardPreviousAndNextTrackControls() {
        val buttons = PlaybackService.buildMediaButtonSpecs(
            isAudiobook = false,
            hasMultipleChapters = true
        )

        assertTrue(
            "Music/playlists should return empty preferences so standard Prev/Next track buttons occupy back/forward slots",
            buttons.isEmpty()
        )
    }
}
