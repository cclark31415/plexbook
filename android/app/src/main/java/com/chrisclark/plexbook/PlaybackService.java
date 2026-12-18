package com.chrisclark.plexbook;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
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
import androidx.media3.session.SessionError;
import androidx.media3.session.SessionResult;
import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

@UnstableApi
public class PlaybackService extends MediaLibraryService {
    public static final String ACTION_REWIND_30 = "ACTION_REWIND_30";
    public static final String ACTION_FORWARD_30 = "ACTION_FORWARD_30";
    private static final String ROOT_ID = "root";
    private static final String CONTINUE_LISTENING_ID = "continue_listening";
    private static final String DEFAULT_BOOK_MEDIA_ID = "current_book";

    private static final String PREFS_NAME = "PlexBookPlaybackState";
    private static final String KEY_MEDIA_ID = "media_id";
    private static final String KEY_URL = "url";
    private static final String KEY_TITLE = "title";
    private static final String KEY_ARTIST = "artist";
    private static final String KEY_CHAPTER = "chapter";
    private static final String KEY_ARTWORK_URL = "artwork_url";
    private static final String KEY_POSITION_MS = "position_ms";
    private static final String KEY_SPEED = "speed";
    private static final String KEY_CHAPTERS_JSON = "chapters_json";

    public static final class ChapterMarker {
        public final String name;
        public final long startMs;

        public ChapterMarker(String name, long startMs) {
            this.name = name != null ? name : "";
            this.startMs = Math.max(0L, startMs);
        }
    }

    private static volatile PlaybackService activeInstance = null;

    private MediaLibrarySession mediaLibrarySession = null;
    private ExoPlayer player = null;
    private static final CustomAudioProcessor audioProcessor = new CustomAudioProcessor();

    private final List<ChapterMarker> activeChapters = new ArrayList<>();
    private int activeChapterIndex = -1;
    private String activeBookTitle = "PlexBook";
    private String activeBookArtist = "";
    private String activeArtworkUrl = "";
    private String activeChapterName = "";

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

    private boolean isChapterTimerRunning = false;
    private final Runnable chapterCheckRunnable = new Runnable() {
        @Override
        public void run() {
            if (player != null && player.isPlaying()) {
                syncChapterMetadataForPosition(player.getCurrentPosition(), false);
                fftHandler.postDelayed(this, 1000);
            } else {
                isChapterTimerRunning = false;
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

    private void startChapterTimer() {
        if (!isChapterTimerRunning && !activeChapters.isEmpty()) {
            isChapterTimerRunning = true;
            fftHandler.post(chapterCheckRunnable);
        }
    }

    private void stopChapterTimer() {
        isChapterTimerRunning = false;
        fftHandler.removeCallbacks(chapterCheckRunnable);
    }

    public static float[] getFftFrequencies() {
        return CustomAudioProcessor.getFrequencies();
    }

    public static MediaMetadata buildAudiobookMetadata(
        @Nullable String title,
        @Nullable String artist,
        @Nullable String chapter,
        @Nullable String artworkUrl) {
        String safeTitle = !TextUtils.isEmpty(title) ? title : "PlexBook";
        String safeArtist = artist != null ? artist : "";
        String safeChapter = chapter != null ? chapter : "";

        MediaMetadata.Builder metaBuilder = new MediaMetadata.Builder()
            .setTitle(safeTitle)
            .setArtist(safeArtist)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK);

        if (!TextUtils.isEmpty(safeChapter)) {
            metaBuilder.setDisplayTitle(safeTitle + " • " + safeChapter);
            metaBuilder.setSubtitle(safeChapter);
            metaBuilder.setAlbumTitle(safeChapter);
            if (!TextUtils.isEmpty(safeArtist)) {
                metaBuilder.setDescription(safeArtist);
            }
        } else {
            metaBuilder.setDisplayTitle(safeTitle);
            if (!TextUtils.isEmpty(safeArtist)) {
                metaBuilder.setSubtitle(safeArtist);
            }
        }

        if (!TextUtils.isEmpty(artworkUrl)) {
            try {
                metaBuilder.setArtworkUri(Uri.parse(artworkUrl));
            } catch (Exception ignored) {}
        }

        return metaBuilder.build();
    }

    public static int findChapterIndexForPosition(@Nullable List<ChapterMarker> chapters, long positionMs) {
        if (chapters == null || chapters.isEmpty()) return -1;
        long pos = Math.max(0L, positionMs);
        int last = 0;
        for (int i = 0; i < chapters.size(); i++) {
            if (chapters.get(i).startMs <= pos + 500L) {
                last = i;
            } else {
                break;
            }
        }
        return last;
    }

    public static void saveLastChapters(Context context, @Nullable List<ChapterMarker> chapters) {
        if (context == null) return;
        JSONArray arr = new JSONArray();
        if (chapters != null) {
            List<ChapterMarker> sorted = new ArrayList<>(chapters);
            Collections.sort(sorted, new Comparator<ChapterMarker>() {
                @Override
                public int compare(ChapterMarker a, ChapterMarker b) {
                    return Long.compare(a.startMs, b.startMs);
                }
            });
            for (ChapterMarker c : sorted) {
                try {
                    JSONObject obj = new JSONObject();
                    obj.put("name", c.name);
                    obj.put("startMs", c.startMs);
                    arr.put(obj);
                } catch (Exception ignored) {}
            }
        }
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit().putString(KEY_CHAPTERS_JSON, arr.toString()).apply();
    }

    public static List<ChapterMarker> loadLastChapters(Context context) {
        List<ChapterMarker> result = new ArrayList<>();
        if (context == null) return result;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String json = prefs.getString(KEY_CHAPTERS_JSON, null);
        if (TextUtils.isEmpty(json)) return result;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj != null) {
                    String name = obj.optString("name", "");
                    long startMs = obj.optLong("startMs", 0L);
                    result.add(new ChapterMarker(name, startMs));
                }
            }
            Collections.sort(result, new Comparator<ChapterMarker>() {
                @Override
                public int compare(ChapterMarker a, ChapterMarker b) {
                    return Long.compare(a.startMs, b.startMs);
                }
            });
        } catch (Exception ignored) {}
        return result;
    }

    public static void updateActiveChapters(Context context, @Nullable List<ChapterMarker> chapters) {
        saveLastChapters(context, chapters);
        PlaybackService svc = activeInstance;
        if (svc == null) return;
        final List<ChapterMarker> copy = new ArrayList<>();
        if (chapters != null) {
            copy.addAll(chapters);
            Collections.sort(copy, new Comparator<ChapterMarker>() {
                @Override
                public int compare(ChapterMarker a, ChapterMarker b) {
                    return Long.compare(a.startMs, b.startMs);
                }
            });
        }
        svc.fftHandler.post(() -> svc.onActiveChaptersUpdated(copy));
    }

    public static boolean applyMetadataUpdate(
        Context context,
        @Nullable String title,
        @Nullable String artist,
        @Nullable String chapter,
        @Nullable String artworkUrl,
        @Nullable List<ChapterMarker> chapters) {
        saveLastMetadata(context, title, artist, chapter, artworkUrl);
        if (chapters != null) {
            saveLastChapters(context, chapters);
        }
        PlaybackService svc = activeInstance;
        if (svc == null) return false;
        final List<ChapterMarker> chaptersCopy;
        if (chapters != null) {
            chaptersCopy = new ArrayList<>(chapters);
            Collections.sort(chaptersCopy, new Comparator<ChapterMarker>() {
                @Override
                public int compare(ChapterMarker a, ChapterMarker b) {
                    return Long.compare(a.startMs, b.startMs);
                }
            });
        } else {
            chaptersCopy = null;
        }
        svc.fftHandler.post(() -> svc.onMetadataUpdateFromApp(title, artist, chapter, artworkUrl, chaptersCopy));
        return true;
    }

    public static void syncBookMetadataToService(
        Context context,
        @Nullable String title,
        @Nullable String artist,
        @Nullable String chapter,
        @Nullable String artworkUrl,
        @Nullable List<ChapterMarker> chapters) {
        PlaybackService svc = activeInstance;
        if (svc == null) return;
        final List<ChapterMarker> chaptersCopy = new ArrayList<>();
        if (chapters != null) {
            chaptersCopy.addAll(chapters);
            Collections.sort(chaptersCopy, new Comparator<ChapterMarker>() {
                @Override
                public int compare(ChapterMarker a, ChapterMarker b) {
                    return Long.compare(a.startMs, b.startMs);
                }
            });
        }
        svc.fftHandler.post(() -> {
            if (!TextUtils.isEmpty(title)) svc.activeBookTitle = title;
            if (artist != null) svc.activeBookArtist = artist;
            if (chapter != null) svc.activeChapterName = chapter;
            if (artworkUrl != null) svc.activeArtworkUrl = artworkUrl;
            svc.activeChapters.clear();
            svc.activeChapters.addAll(chaptersCopy);
            svc.activeChapterIndex = -1;
            if (svc.player != null && svc.player.isPlaying() && !svc.activeChapters.isEmpty()) {
                svc.startChapterTimer();
            }
        });
    }

    public static void saveLastPlaybackState(
        Context context,
        @Nullable String mediaId,
        @Nullable String url,
        @Nullable String title,
        @Nullable String artist,
        @Nullable String chapter,
        @Nullable String artworkUrl,
        long positionMs) {
        if (context == null || TextUtils.isEmpty(url)) return;
        String safeMediaId = !TextUtils.isEmpty(mediaId) ? mediaId : DEFAULT_BOOK_MEDIA_ID;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit()
            .putString(KEY_MEDIA_ID, safeMediaId)
            .putString(KEY_URL, url)
            .putString(KEY_TITLE, title != null ? title : "PlexBook")
            .putString(KEY_ARTIST, artist != null ? artist : "")
            .putString(KEY_CHAPTER, chapter != null ? chapter : "")
            .putString(KEY_ARTWORK_URL, artworkUrl != null ? artworkUrl : "")
            .putLong(KEY_POSITION_MS, Math.max(0L, positionMs))
            .apply();
    }

    public static void saveLastMetadata(
        Context context,
        @Nullable String title,
        @Nullable String artist,
        @Nullable String chapter,
        @Nullable String artworkUrl) {
        if (context == null) return;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        if (title != null) editor.putString(KEY_TITLE, title);
        if (artist != null) editor.putString(KEY_ARTIST, artist);
        if (chapter != null) editor.putString(KEY_CHAPTER, chapter);
        if (artworkUrl != null) editor.putString(KEY_ARTWORK_URL, artworkUrl);
        editor.apply();
    }

    public static void saveLastPosition(Context context, long positionMs) {
        if (context == null || positionMs < 0L) return;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit().putLong(KEY_POSITION_MS, positionMs).apply();
    }

    public static void saveLastSpeed(Context context, float speed) {
        if (context == null || speed <= 0f) return;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit().putFloat(KEY_SPEED, speed).apply();
    }

    public static long loadLastPositionMs(Context context) {
        if (context == null) return 0L;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        return Math.max(0L, prefs.getLong(KEY_POSITION_MS, 0L));
    }

    public static float loadLastSpeed(Context context) {
        if (context == null) return 1.0f;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        float speed = prefs.getFloat(KEY_SPEED, 1.0f);
        return speed > 0f ? speed : 1.0f;
    }

    @Nullable
    public static String loadLastMediaUrl(Context context) {
        if (context == null) return null;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        return prefs.getString(KEY_URL, null);
    }

    @Nullable
    public static MediaItem loadLastMediaItem(Context context) {
        if (context == null) return null;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String url = prefs.getString(KEY_URL, null);
        if (TextUtils.isEmpty(url)) return null;

        try {
            Uri uri = Uri.parse(url);
            if ("file".equals(uri.getScheme())) {
                String path = uri.getPath();
                if (TextUtils.isEmpty(path) || !new File(path).exists()) {
                    return null;
                }
            }
            String mediaId = prefs.getString(KEY_MEDIA_ID, DEFAULT_BOOK_MEDIA_ID);
            if (TextUtils.isEmpty(mediaId)) mediaId = DEFAULT_BOOK_MEDIA_ID;
            String title = prefs.getString(KEY_TITLE, "PlexBook");
            String artist = prefs.getString(KEY_ARTIST, "");
            String chapter = prefs.getString(KEY_CHAPTER, "");
            String artworkUrl = prefs.getString(KEY_ARTWORK_URL, "");

            List<ChapterMarker> savedChapters = loadLastChapters(context);
            if (!savedChapters.isEmpty()) {
                long savedPosMs = Math.max(0L, prefs.getLong(KEY_POSITION_MS, 0L));
                int idx = findChapterIndexForPosition(savedChapters, savedPosMs);
                if (idx >= 0 && idx < savedChapters.size() && !TextUtils.isEmpty(savedChapters.get(idx).name)) {
                    chapter = savedChapters.get(idx).name;
                }
            }

            MediaMetadata metadata = buildAudiobookMetadata(title, artist, chapter, artworkUrl);

            return new MediaItem.Builder()
                .setMediaId(mediaId)
                .setUri(uri)
                .setMediaMetadata(metadata)
                .build();
        } catch (Exception e) {
            return null;
        }
    }

    private MediaItem buildRootItem() {
        return new MediaItem.Builder()
            .setMediaId(ROOT_ID)
            .setMediaMetadata(new MediaMetadata.Builder()
                .setTitle("PlexBook Library")
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build())
            .build();
    }

    private MediaItem buildContinueListeningItem() {
        return new MediaItem.Builder()
            .setMediaId(CONTINUE_LISTENING_ID)
            .setMediaMetadata(new MediaMetadata.Builder()
                .setTitle("Continue Listening")
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_AUDIO_BOOKS)
                .build())
            .build();
    }

    private MediaItem ensureValidLibraryItem(MediaItem item) {
        String mediaId = !TextUtils.isEmpty(item.mediaId) ? item.mediaId : DEFAULT_BOOK_MEDIA_ID;
        MediaMetadata meta = item.mediaMetadata;
        boolean needsMetadataFix = meta.isBrowsable == null || meta.isPlayable == null;
        if (!needsMetadataFix && mediaId.equals(item.mediaId)) {
            return item;
        }
        MediaMetadata.Builder metaBuilder = meta.buildUpon();
        if (meta.isBrowsable == null) metaBuilder.setIsBrowsable(false);
        if (meta.isPlayable == null) metaBuilder.setIsPlayable(true);
        if (meta.mediaType == null) metaBuilder.setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK);
        return item.buildUpon()
            .setMediaId(mediaId)
            .setMediaMetadata(metaBuilder.build())
            .build();
    }

    @Nullable
    private MediaItem getCurrentOrPersistedMediaItem() {
        if (player != null && player.getCurrentMediaItem() != null) {
            return ensureValidLibraryItem(player.getCurrentMediaItem());
        }
        return loadLastMediaItem(this);
    }

    private void notifyBrowseTreeChanged() {
        if (mediaLibrarySession != null) {
            int count = getCurrentOrPersistedMediaItem() != null ? 1 : 0;
            mediaLibrarySession.notifyChildrenChanged(CONTINUE_LISTENING_ID, count, null);
            mediaLibrarySession.notifyChildrenChanged(ROOT_ID, 1, null);
        }
    }

    private void onActiveChaptersUpdated(List<ChapterMarker> chapters) {
        activeChapters.clear();
        activeChapters.addAll(chapters);
        activeChapterIndex = -1;
        if (player != null) {
            if (player.getCurrentMediaItem() != null) {
                syncChapterMetadataForPosition(player.getCurrentPosition(), true);
            }
            if (player.isPlaying() && !activeChapters.isEmpty()) {
                startChapterTimer();
            } else if (activeChapters.isEmpty()) {
                stopChapterTimer();
            }
        }
    }

    private void onMetadataUpdateFromApp(
        @Nullable String title,
        @Nullable String artist,
        @Nullable String chapter,
        @Nullable String artworkUrl,
        @Nullable List<ChapterMarker> chapters) {
        if (!TextUtils.isEmpty(title)) activeBookTitle = title;
        if (artist != null) activeBookArtist = artist;
        if (chapter != null) activeChapterName = chapter;
        if (artworkUrl != null) activeArtworkUrl = artworkUrl;
        if (chapters != null) {
            activeChapters.clear();
            activeChapters.addAll(chapters);
        }

        if (player == null || player.getCurrentMediaItem() == null) {
            return;
        }

        String resolvedChapter = chapter;
        if (!activeChapters.isEmpty()) {
            int idx = findChapterIndexForPosition(activeChapters, player.getCurrentPosition());
            if (idx >= 0 && idx < activeChapters.size()) {
                activeChapterIndex = idx;
                if (TextUtils.isEmpty(resolvedChapter)) {
                    resolvedChapter = activeChapters.get(idx).name;
                }
            }
        }
        applyMetadataToCurrentItem(activeBookTitle, activeBookArtist, resolvedChapter, activeArtworkUrl);
    }

    private void syncChapterMetadataForPosition(long positionMs, boolean force) {
        if (player == null || player.getCurrentMediaItem() == null || activeChapters.isEmpty()) {
            return;
        }
        int idx = findChapterIndexForPosition(activeChapters, positionMs);
        if (idx < 0 || idx >= activeChapters.size()) return;
        String chapterName = activeChapters.get(idx).name;
        if (!force && idx == activeChapterIndex && TextUtils.equals(chapterName, activeChapterName)) {
            return;
        }
        activeChapterIndex = idx;
        activeChapterName = chapterName;

        MediaItem currentItem = player.getCurrentMediaItem();
        String title = !TextUtils.isEmpty(activeBookTitle)
            ? activeBookTitle
            : (currentItem.mediaMetadata.title != null ? currentItem.mediaMetadata.title.toString() : "PlexBook");
        String artist = !TextUtils.isEmpty(activeBookArtist)
            ? activeBookArtist
            : (currentItem.mediaMetadata.artist != null ? currentItem.mediaMetadata.artist.toString() : "");
        String artwork = !TextUtils.isEmpty(activeArtworkUrl)
            ? activeArtworkUrl
            : (currentItem.mediaMetadata.artworkUri != null ? currentItem.mediaMetadata.artworkUri.toString() : "");

        saveLastMetadata(this, title, artist, chapterName, artwork);
        applyMetadataToCurrentItem(title, artist, chapterName, artwork);
    }

    private void applyMetadataToCurrentItem(
        @Nullable String title,
        @Nullable String artist,
        @Nullable String chapter,
        @Nullable String artworkUrl) {
        if (player == null) return;
        MediaItem currentItem = player.getCurrentMediaItem();
        int currentIndex = player.getCurrentMediaItemIndex();
        if (currentItem == null || currentIndex < 0) return;

        String resolvedTitle = !TextUtils.isEmpty(title)
            ? title
            : (currentItem.mediaMetadata.title != null ? currentItem.mediaMetadata.title.toString() : "PlexBook");
        String resolvedArtist = artist != null
            ? artist
            : (currentItem.mediaMetadata.artist != null ? currentItem.mediaMetadata.artist.toString() : "");
        String resolvedArtwork = !TextUtils.isEmpty(artworkUrl)
            ? artworkUrl
            : (currentItem.mediaMetadata.artworkUri != null ? currentItem.mediaMetadata.artworkUri.toString() : "");

        MediaMetadata newMeta = buildAudiobookMetadata(resolvedTitle, resolvedArtist, chapter, resolvedArtwork);
        if (newMeta.equals(currentItem.mediaMetadata)) {
            return;
        }

        String mediaId = !TextUtils.isEmpty(currentItem.mediaId) ? currentItem.mediaId : DEFAULT_BOOK_MEDIA_ID;
        MediaItem updatedItem = currentItem.buildUpon()
            .setMediaId(mediaId)
            .setMediaMetadata(newMeta)
            .build();
        player.replaceMediaItem(currentIndex, updatedItem);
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
        activeInstance = this;

        SharedPreferences prefs = getApplicationContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        activeBookTitle = prefs.getString(KEY_TITLE, "PlexBook");
        activeBookArtist = prefs.getString(KEY_ARTIST, "");
        activeChapterName = prefs.getString(KEY_CHAPTER, "");
        activeArtworkUrl = prefs.getString(KEY_ARTWORK_URL, "");
        activeChapters.clear();
        activeChapters.addAll(loadLastChapters(this));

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
                    startChapterTimer();
                    if (player != null && player.getCurrentMediaItem() != null) {
                        syncChapterMetadataForPosition(player.getCurrentPosition(), false);
                    }
                } else {
                    stopFftTimer();
                    stopChapterTimer();
                    if (player != null && player.getCurrentMediaItem() != null) {
                        long posMs = player.getCurrentPosition();
                        saveLastPosition(PlaybackService.this, posMs);
                        syncChapterMetadataForPosition(posMs, false);
                    }
                }
            }

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY && player != null && player.getCurrentMediaItem() != null) {
                    syncChapterMetadataForPosition(player.getCurrentPosition(), false);
                }
            }

            @Override
            public void onMediaItemTransition(@Nullable MediaItem mediaItem, int reason) {
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                    activeChapterIndex = -1;
                }
                if (player != null && mediaItem != null) {
                    syncChapterMetadataForPosition(player.getCurrentPosition(), false);
                }
                notifyBrowseTreeChanged();
            }

            @Override
            public void onMediaMetadataChanged(MediaMetadata mediaMetadata) {
                notifyBrowseTreeChanged();
            }

            @Override
            public void onPositionDiscontinuity(
                Player.PositionInfo oldPosition,
                Player.PositionInfo newPosition,
                int reason) {
                if (player != null && player.getCurrentMediaItem() != null) {
                    long posMs = newPosition.positionMs >= 0 ? newPosition.positionMs : player.getCurrentPosition();
                    if (posMs > 0) {
                        saveLastPosition(PlaybackService.this, posMs);
                    }
                    syncChapterMetadataForPosition(posMs, false);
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
            public ListenableFuture<MediaSession.ConnectionResult> onConnectAsync(
                MediaSession session,
                MediaSession.ControllerInfo controller) {
                SessionCommands sessionCommands =
                    MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                        .buildUpon()
                        .add(customRewind)
                        .add(customForward)
                        .build();

                Player.Commands playerCommands =
                    MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS;

                return Futures.immediateFuture(
                    new MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                        .setAvailableSessionCommands(sessionCommands)
                        .setAvailablePlayerCommands(playerCommands)
                        .build());
            }

            @Override
            public ListenableFuture<MediaSession.MediaItemsWithStartPosition> onPlaybackResumption(
                MediaSession session,
                MediaSession.ControllerInfo controller,
                boolean isForPlayback) {
                Player p = session.getPlayer();
                if (p != null && p.getCurrentMediaItem() != null) {
                    MediaItem current = ensureValidLibraryItem(p.getCurrentMediaItem());
                    long posMs = p.getCurrentPosition();
                    return Futures.immediateFuture(
                        new MediaSession.MediaItemsWithStartPosition(
                            ImmutableList.of(current),
                            0,
                            posMs));
                }

                MediaItem saved = loadLastMediaItem(PlaybackService.this);
                if (saved != null) {
                    long savedPosMs = loadLastPositionMs(PlaybackService.this);
                    if (isForPlayback && p != null) {
                        float speed = loadLastSpeed(PlaybackService.this);
                        if (speed > 0f && speed != 1.0f) {
                            p.setPlaybackSpeed(speed);
                        }
                    }
                    return Futures.immediateFuture(
                        new MediaSession.MediaItemsWithStartPosition(
                            ImmutableList.of(saved),
                            0,
                            savedPosMs));
                }

                return Futures.immediateFailedFuture(
                    new UnsupportedOperationException("No recent audiobook available to resume"));
            }

            @Override
            public ListenableFuture<List<MediaItem>> onAddMediaItems(
                MediaSession mediaSession,
                MediaSession.ControllerInfo controller,
                List<MediaItem> mediaItems) {
                List<MediaItem> resolved = new ArrayList<>(mediaItems.size());
                MediaItem available = getCurrentOrPersistedMediaItem();
                for (MediaItem item : mediaItems) {
                    if (item.localConfiguration != null) {
                        resolved.add(ensureValidLibraryItem(item));
                    } else if (available != null
                        && (TextUtils.isEmpty(item.mediaId)
                            || item.mediaId.equals(available.mediaId)
                            || DEFAULT_BOOK_MEDIA_ID.equals(item.mediaId))) {
                        if (item.mediaMetadata != null
                            && (!TextUtils.isEmpty(item.mediaMetadata.title)
                                || !TextUtils.isEmpty(item.mediaMetadata.displayTitle)
                                || !TextUtils.isEmpty(item.mediaMetadata.subtitle))) {
                            MediaMetadata merged = available.mediaMetadata.buildUpon()
                                .populate(item.mediaMetadata)
                                .setIsBrowsable(false)
                                .setIsPlayable(true)
                                .build();
                            resolved.add(available.buildUpon().setMediaMetadata(merged).build());
                        } else {
                            resolved.add(available);
                        }
                    } else {
                        resolved.add(item);
                    }
                }
                return Futures.immediateFuture(resolved);
            }

            @Override
            public ListenableFuture<MediaSession.MediaItemsWithStartPosition> onSetMediaItems(
                MediaSession mediaSession,
                MediaSession.ControllerInfo controller,
                List<MediaItem> mediaItems,
                int startIndex,
                long startPositionMs) {
                boolean hasUnresolvedItem = false;
                for (MediaItem item : mediaItems) {
                    if (item.localConfiguration == null) {
                        hasUnresolvedItem = true;
                        break;
                    }
                }
                if (!hasUnresolvedItem) {
                    List<MediaItem> valid = new ArrayList<>(mediaItems.size());
                    for (MediaItem item : mediaItems) {
                        valid.add(ensureValidLibraryItem(item));
                    }
                    return Futures.immediateFuture(
                        new MediaSession.MediaItemsWithStartPosition(valid, startIndex, startPositionMs));
                }

                MediaItem available = getCurrentOrPersistedMediaItem();
                if (available == null) {
                    return Futures.immediateFailedFuture(
                        new UnsupportedOperationException("No audiobook available to play"));
                }

                long resolvedPosMs = startPositionMs;
                if (resolvedPosMs == C.TIME_UNSET || resolvedPosMs <= 0L) {
                    long livePos = (player != null && player.getCurrentMediaItem() != null)
                        ? player.getCurrentPosition()
                        : 0L;
                    resolvedPosMs = livePos > 0L ? livePos : loadLastPositionMs(PlaybackService.this);
                }
                return Futures.immediateFuture(
                    new MediaSession.MediaItemsWithStartPosition(
                        ImmutableList.of(available),
                        0,
                        resolvedPosMs));
            }

            @Override
            public ListenableFuture<LibraryResult<MediaItem>> onGetLibraryRoot(
                MediaLibrarySession session,
                MediaSession.ControllerInfo browser,
                @Nullable LibraryParams params) {
                return Futures.immediateFuture(LibraryResult.ofItem(buildRootItem(), params));
            }

            @Override
            public ListenableFuture<LibraryResult<MediaItem>> onGetItem(
                MediaLibrarySession session,
                MediaSession.ControllerInfo browser,
                String mediaId) {
                if (ROOT_ID.equals(mediaId)) {
                    return Futures.immediateFuture(LibraryResult.ofItem(buildRootItem(), null));
                }
                if (CONTINUE_LISTENING_ID.equals(mediaId)) {
                    return Futures.immediateFuture(LibraryResult.ofItem(buildContinueListeningItem(), null));
                }
                MediaItem item = getCurrentOrPersistedMediaItem();
                if (item != null && item.mediaId.equals(mediaId)) {
                    return Futures.immediateFuture(LibraryResult.ofItem(item, null));
                }
                return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE));
            }

            @Override
            public ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> onGetChildren(
                MediaLibrarySession session,
                MediaSession.ControllerInfo browser,
                String parentId,
                int page,
                int pageSize,
                @Nullable LibraryParams params) {
                if (ROOT_ID.equals(parentId)) {
                    return Futures.immediateFuture(
                        LibraryResult.ofItemList(ImmutableList.of(buildContinueListeningItem()), params));
                }
                if (CONTINUE_LISTENING_ID.equals(parentId)) {
                    MediaItem item = getCurrentOrPersistedMediaItem();
                    if (item != null) {
                        return Futures.immediateFuture(
                            LibraryResult.ofItemList(ImmutableList.of(item), params));
                    }
                    return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params));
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

        // Restore last played audiobook (paused) on cold service start so Android Auto's
        // dashboard widget and Now Playing card populate immediately even if the phone UI isn't open.
        MediaItem restored = loadLastMediaItem(this);
        if (restored != null) {
            long savedPosMs = loadLastPositionMs(this);
            float savedSpeed = loadLastSpeed(this);
            activeChapterIndex = findChapterIndexForPosition(activeChapters, savedPosMs);
            if (activeChapterIndex >= 0 && activeChapterIndex < activeChapters.size()) {
                activeChapterName = activeChapters.get(activeChapterIndex).name;
            }
            player.setMediaItem(restored, savedPosMs);
            if (savedSpeed > 0f && savedSpeed != 1.0f) {
                player.setPlaybackSpeed(savedSpeed);
            }
            player.prepare();
        }
    }

    @Override
    public void onTaskRemoved(@Nullable Intent rootIntent) {
        if (player != null && player.getCurrentMediaItem() != null) {
            saveLastPosition(this, player.getCurrentPosition());
        }
        // Keep foreground service persistent when playing
    }

    @Override
    public void onDestroy() {
        stopFftTimer();
        stopChapterTimer();
        if (activeInstance == this) {
            activeInstance = null;
        }
        if (player != null) {
            if (player.getCurrentMediaItem() != null) {
                saveLastPosition(this, player.getCurrentPosition());
            }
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
