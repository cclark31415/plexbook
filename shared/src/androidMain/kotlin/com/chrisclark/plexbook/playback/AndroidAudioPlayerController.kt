package com.chrisclark.plexbook.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.PlaybackParameters
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.SpectrumSnapshot
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.platform.AudioPlayerController
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

class AndroidAudioPlayerController(
    private val context: Context
) : AudioPlayerController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controllerDeferred = CompletableDeferred<MediaController>()

    override val playbackState: StateFlow<PlaybackState> = PlaybackStateHolder.state
    override val spectrumBands: StateFlow<SpectrumSnapshot> = SpectrumDataBus.bands

    private fun ensureController(): CompletableDeferred<MediaController> {
        if (controllerFuture == null) {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            controllerFuture = future
            future.addListener(
                {
                    runCatching { future.get() }
                        .onSuccess { ctrl ->
                            if (!controllerDeferred.isCompleted) {
                                controllerDeferred.complete(ctrl)
                            }
                        }
                        .onFailure { err ->
                            controllerFuture = null
                            if (!controllerDeferred.isCompleted) {
                                controllerDeferred.completeExceptionally(err)
                            }
                        }
                },
                MoreExecutors.directExecutor()
            )
        }
        return controllerDeferred
    }

    private suspend fun getController(): MediaController {
        if (controllerDeferred.isCompleted && controllerDeferred.isCancelled) {
            controllerDeferred = CompletableDeferred()
            controllerFuture = null
        }
        return ensureController().await()
    }

    override suspend fun loadBook(
        book: Book,
        tracks: List<Track>,
        chapters: List<Chapter>,
        startTrackIndex: Int,
        startPositionMs: Long,
        autoPlay: Boolean,
        localOnly: Boolean
    ) {
        val controller = getController()
        val args = Bundle().apply {
            putString(PlaybackService.EXTRA_BOOK_ID, book.id)
            putInt(PlaybackService.EXTRA_TRACK_INDEX, startTrackIndex)
            putLong(PlaybackService.EXTRA_POSITION_MS, startPositionMs)
            putBoolean(PlaybackService.EXTRA_AUTO_PLAY, autoPlay)
            putBoolean(PlaybackService.EXTRA_LOCAL_ONLY, localOnly)
        }
        controller.sendCustomCommand(
            SessionCommand(PlaybackService.ACTION_LOAD_BOOK, Bundle.EMPTY),
            args
        ).await()
    }

    override fun play() {
        scope.launch { runCatching { getController().play() } }
    }

    override fun pause() {
        scope.launch { runCatching { getController().pause() } }
    }

    override fun togglePlayPause() {
        scope.launch {
            runCatching {
                val ctrl = getController()
                if (ctrl.isPlaying) ctrl.pause() else ctrl.play()
            }
        }
    }

    override fun seekTo(trackIndex: Int, positionMs: Long) {
        scope.launch {
            runCatching {
                val ctrl = getController()
                val safeTrack = trackIndex.coerceIn(0, (ctrl.mediaItemCount - 1).coerceAtLeast(0))
                ctrl.seekTo(safeTrack, positionMs.coerceAtLeast(0L))
            }
        }
    }

    override fun seekBy(deltaMs: Long) {
        scope.launch {
            runCatching {
                val ctrl = getController()
                val action = when {
                    deltaMs == -30_000L -> PlaybackService.ACTION_REWIND_30
                    deltaMs == 30_000L -> PlaybackService.ACTION_FORWARD_30
                    else -> null
                }
                if (action != null) {
                    ctrl.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), Bundle.EMPTY)
                } else {
                    val target = (ctrl.currentPosition + deltaMs).coerceAtLeast(0L)
                    ctrl.seekTo(target)
                }
            }
        }
    }

    override fun skipToNextChapter() {
        scope.launch {
            runCatching {
                getController().sendCustomCommand(
                    SessionCommand(PlaybackService.ACTION_NEXT_CHAPTER, Bundle.EMPTY),
                    Bundle.EMPTY
                )
            }
        }
    }

    override fun skipToPreviousChapter() {
        scope.launch {
            runCatching {
                getController().sendCustomCommand(
                    SessionCommand(PlaybackService.ACTION_PREV_CHAPTER, Bundle.EMPTY),
                    Bundle.EMPTY
                )
            }
        }
    }

    override fun selectChapter(chapterIndex: Int) {
        scope.launch {
            runCatching {
                val args = Bundle().apply {
                    putInt(PlaybackService.EXTRA_CHAPTER_INDEX, chapterIndex)
                }
                getController().sendCustomCommand(
                    SessionCommand(PlaybackService.ACTION_SELECT_CHAPTER, Bundle.EMPTY),
                    args
                )
            }
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        val clamped = (kotlin.math.round(speed * 4f) / 4f).coerceIn(0.25f, 3.0f)
        scope.launch {
            runCatching {
                getController().playbackParameters = PlaybackParameters(clamped)
            }
        }
    }

    override fun persistCurrentPositionNow() {
        scope.launch {
            runCatching {
                getController().sendCustomCommand(
                    SessionCommand(PlaybackService.ACTION_PERSIST_NOW, Bundle.EMPTY),
                    Bundle.EMPTY
                )
            }
        }
    }

    override fun stopAndClear() {
        scope.launch {
            runCatching {
                getController().sendCustomCommand(
                    SessionCommand(PlaybackService.ACTION_CLEAR_PLAYBACK, Bundle.EMPTY),
                    Bundle.EMPTY
                )
            }
            PlaybackStateHolder.set(PlaybackState())
        }
    }

    override fun release() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controllerDeferred = CompletableDeferred()
    }
}
