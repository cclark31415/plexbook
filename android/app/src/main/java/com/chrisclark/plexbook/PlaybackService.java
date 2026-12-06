package com.chrisclark.plexbook;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.Nullable;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.audio.AudioRendererEventListener;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.session.CommandButton;
import androidx.media3.session.LibraryResult;
import androidx.media3.session.MediaLibraryService;
import androidx.media3.session.MediaSession;
import androidx.media3.session.SessionCommand;
import androidx.media3.session.SessionCommands;
import androidx.media3.session.SessionResult;
import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;

@UnstableApi
public class PlaybackService extends MediaLibraryService {
    public static final String ACTION_REWIND_30 = "ACTION_REWIND_30";
    public static final String ACTION_FORWARD_30 = "ACTION_FORWARD_30";
    private static final String ROOT_ID = "root";

    private MediaLibrarySession mediaLibrarySession = null;
    private ExoPlayer player = null;
    private static final CustomAudioProcessor audioProcessor = new CustomAudioProcessor();

    private final Handler fftHandler = new Handler(Looper.getMainLooper());
    private boolean isFftRunning = false;
    private final Runnable fftRunnable = new Runnable() {
        @Override
        public void run() {
            if (player != null && player.isPlaying()) {
                MediaSessionPlugin.emitFrequencyData(CustomAudioProcessor.getFrequencies());
                fftHandler.postDelayed(this, 16);
            } else {
                isFftRunning = false;
            }
        }
    };

    private void startFftTimer() {
        if (!isFftRunning) {
            isFftRunning = true;
            fftHandler.post(fftRunnable);
        }
    }

    private void stopFftTimer() {
        isFftRunning = false;
        fftHandler.removeCallbacks(fftRunnable);
    }

    public static float[] getFftFrequencies() {
        return CustomAudioProcessor.getFrequencies();
    }

    public static class CustomAudioProcessor extends BaseAudioProcessor {
        public static final java.util.concurrent.ConcurrentLinkedQueue<float[]> frequencyQueue = new java.util.concurrent.ConcurrentLinkedQueue<>();
        public static float[] lastFrequencies = new float[32];

        public static float[] getFrequencies() {
            float[] freqs = frequencyQueue.poll();
            if (freqs != null) {
                lastFrequencies = freqs;
            }
            return lastFrequencies;
        }

        @Override
        public AudioFormat onConfigure(AudioFormat inputAudioFormat) throws UnhandledAudioFormatException {
            return inputAudioFormat;
        }

        @Override
        public void queueInput(ByteBuffer inputBuffer) {
            int remaining = inputBuffer.remaining();
            if (remaining <= 0) return;

            int frameSizeBytes = 4096;
            int frameCount = Math.max(1, remaining / frameSizeBytes);
            int stepPerFrame = remaining / frameCount;

            ByteOrder originalOrder = inputBuffer.order();
            inputBuffer.order(ByteOrder.LITTLE_ENDIAN);
            int originalPosition = inputBuffer.position();

            for (int f = 0; f < frameCount; f++) {
                float[] frameFreqs = new float[32];
                int frameStart = originalPosition + (f * stepPerFrame);
                int frameEnd = (f == frameCount - 1) ? originalPosition + remaining : frameStart + stepPerFrame;
                int frameSamples = (frameEnd - frameStart) / 2;

                if (frameSamples >= 32) {
                    int step = frameSamples / 32;
                    for (int i = 0; i < 32; i++) {
                        int pos = frameStart + (i * step * 2);
                        if (pos + 1 < frameEnd) {
                            short sample = inputBuffer.getShort(pos);
                            frameFreqs[i] = Math.abs(sample) / 32768.0f;
                        }
                    }
                }
                frequencyQueue.offer(frameFreqs);
                if (frequencyQueue.size() > 100) {
                    frequencyQueue.poll();
                }
            }

            inputBuffer.order(originalOrder);
            inputBuffer.position(originalPosition);

            ByteBuffer buffer = replaceOutputBuffer(remaining);
            buffer.put(inputBuffer);
            buffer.flip();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();

        DefaultAudioSink customAudioSink = new DefaultAudioSink.Builder(this)
            .setAudioProcessors(new AudioProcessor[]{ audioProcessor })
            .build();

        DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(this) {
            @Override
            protected void buildAudioRenderers(
                Context context,
                int extensionRendererMode,
                MediaCodecSelector mediaCodecSelector,
                boolean enableDecoderFallback,
                AudioSink audioSink,
                Handler eventHandler,
                AudioRendererEventListener eventListener,
                ArrayList<Renderer> out) {
                super.buildAudioRenderers(
                    context,
                    extensionRendererMode,
                    mediaCodecSelector,
                    enableDecoderFallback,
                    customAudioSink,
                    eventHandler,
                    eventListener,
                    out
                );
            }
        };

        player = new ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(30000)
            .setSeekForwardIncrementMs(30000)
            .build();

        player.addListener(new Player.Listener() {
            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (isPlaying) {
                    startFftTimer();
                } else {
                    stopFftTimer();
                }
            }
        });

        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );

        SessionCommand customRewind = new SessionCommand(ACTION_REWIND_30, Bundle.EMPTY);
        SessionCommand customForward = new SessionCommand(ACTION_FORWARD_30, Bundle.EMPTY);

        CommandButton rewindButton = new CommandButton.Builder(CommandButton.ICON_REWIND)
            .setDisplayName("-30s")
            .setSessionCommand(customRewind)
            .build();

        CommandButton forwardButton = new CommandButton.Builder(CommandButton.ICON_FAST_FORWARD)
            .setDisplayName("+30s")
            .setSessionCommand(customForward)
            .build();

        mediaLibrarySession = new MediaLibrarySession.Builder(this, player, new MediaLibrarySession.Callback() {
            @Override
            public MediaSession.ConnectionResult onConnect(
                MediaSession session,
                MediaSession.ControllerInfo controller) {
                MediaSession.ConnectionResult defaultResult =
                    MediaLibrarySession.Callback.super.onConnect(session, controller);

                SessionCommands sessionCommands = defaultResult.availableSessionCommands
                    .buildUpon()
                    .add(customRewind)
                    .add(customForward)
                    .build();

                Player.Commands playerCommands = new Player.Commands.Builder()
                    .addAllCommands()
                    .build();

                return MediaSession.ConnectionResult.accept(sessionCommands, playerCommands);
            }

            @Override
            public ListenableFuture<MediaSession.MediaItemsWithStartPosition> onPlaybackResumption(
                MediaSession session,
                MediaSession.ControllerInfo controller) {
                Player p = session.getPlayer();
                if (p != null && p.getCurrentMediaItem() != null) {
                    MediaSession.MediaItemsWithStartPosition items = new MediaSession.MediaItemsWithStartPosition(
                        ImmutableList.of(p.getCurrentMediaItem()),
                        p.getCurrentMediaItemIndex(),
                        p.getCurrentPosition()
                    );
                    return Futures.immediateFuture(items);
                }
                return MediaLibrarySession.Callback.super.onPlaybackResumption(session, controller);
            }

            @Override
            public ListenableFuture<LibraryResult<MediaItem>> onGetLibraryRoot(
                MediaLibrarySession session,
                MediaSession.ControllerInfo browser,
                @Nullable LibraryParams params) {
                MediaMetadata metadata = new MediaMetadata.Builder()
                    .setTitle("PlexBook Library")
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .build();

                MediaItem rootItem = new MediaItem.Builder()
                    .setMediaId(ROOT_ID)
                    .setMediaMetadata(metadata)
                    .build();

                return Futures.immediateFuture(LibraryResult.ofItem(rootItem, params));
            }

            @Override
            public ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> onGetChildren(
                MediaLibrarySession session,
                MediaSession.ControllerInfo browser,
                String parentId,
                int page,
                int pageSize,
                @Nullable LibraryParams params) {
                if (ROOT_ID.equals(parentId) && player != null && player.getCurrentMediaItem() != null) {
                    return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(player.getCurrentMediaItem()), params));
                }
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params));
            }

            @Override
            public ListenableFuture<SessionResult> onCustomCommand(
                MediaSession session,
                MediaSession.ControllerInfo controller,
                SessionCommand customCommand,
                Bundle args) {
                if (ACTION_REWIND_30.equals(customCommand.customAction)) {
                    session.getPlayer().seekBack();
                    return Futures.immediateFuture(new SessionResult(SessionResult.RESULT_SUCCESS));
                } else if (ACTION_FORWARD_30.equals(customCommand.customAction)) {
                    session.getPlayer().seekForward();
                    return Futures.immediateFuture(new SessionResult(SessionResult.RESULT_SUCCESS));
                }
                return MediaLibrarySession.Callback.super.onCustomCommand(session, controller, customCommand, args);
            }
        })
        .setSessionActivity(pendingIntent)
        .setMediaButtonPreferences(ImmutableList.of(rewindButton, forwardButton))
        .setCustomLayout(ImmutableList.of(rewindButton, forwardButton))
        .build();
    }

    @Override
    public void onTaskRemoved(@Nullable Intent rootIntent) {
        // Keep foreground service persistent
    }

    @Override
    public void onDestroy() {
        stopFftTimer();
        if (player != null) {
            player.release();
            player = null;
        }
        if (mediaLibrarySession != null) {
            mediaLibrarySession.release();
            mediaLibrarySession = null;
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public MediaLibrarySession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return mediaLibrarySession;
    }
}
