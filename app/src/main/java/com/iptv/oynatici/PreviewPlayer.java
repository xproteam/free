package com.iptv.oynatici;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Canlı TV listesindeki köşe önizlemesi. Tam ekran oynatıcıdan daha hafiftir:
 * küçük tampon, en çok 720p video (çözme yükü ve bellek düşük), tek bir donanım çözücü.
 */
@UnstableApi
final class PreviewPlayer {

    interface Listener {
        /** buffering: yükleniyor; error: null değilse kullanıcıya gösterilecek kısa mesaj. */
        void onState(boolean buffering, String error);
    }

    private static final class Variant {
        final String url;
        final String mime;

        Variant(String url, String mime) {
            this.url = url;
            this.mime = mime;
        }
    }

    private final Context ctx;
    private final PlayerView view;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private ExoPlayer player;
    private final List<Variant> variants = new ArrayList<>();
    private int variantIndex = 0;
    private boolean retriedNetwork = false;

    PreviewPlayer(Context ctx, PlayerView view, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.view = view;
        this.listener = listener;
    }

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_BUFFERING) {
                listener.onState(true, null);
            } else if (state == Player.STATE_READY) {
                listener.onState(false, null);
            }
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            handleError(error);
        }
    };

    /** Tam ekrana geçerken oynatıcıyı kapatmadan bırakır; uygun değilse null. */
    ExoPlayer handOff() {
        if (player == null || !PreviewHandoff.healthy(player)) return null;
        handler.removeCallbacksAndMessages(null);
        player.removeListener(playerListener);
        ExoPlayer p = player;
        player = null;
        return p;
    }

    /** Tam ekrandan dönen, çalmakta olan oynatıcıyı devralır. */
    void adopt(ExoPlayer p, StreamItem item, Account acc) {
        release();
        String url = item.resolvePlayUrl(acc.host, acc.user, acc.pass);
        buildVariants(url, item.kind == StreamItem.Kind.LIVE);
        variantIndex = 0;
        MediaItem playing = p.getCurrentMediaItem();
        if (playing != null && playing.localConfiguration != null) {
            for (int i = 0; i < variants.size(); i++) {
                if (variants.get(i).url.equals(playing.localConfiguration.uri.toString())) variantIndex = i;
            }
        }
        retriedNetwork = false;
        player = p;
        player.addListener(playerListener);
        view.setPlayer(null);
        view.setPlayer(player);
        player.setPlayWhenReady(true);
        listener.onState(player.getPlaybackState() == Player.STATE_BUFFERING, null);
    }

    private ExoPlayer ensurePlayer() {
        if (player != null) return player;

        OkHttpDataSource.Factory http = new OkHttpDataSource.Factory(HttpClients.get())
                .setUserAgent(Http.USER_AGENT);

        DefaultRenderersFactory renderers = new DefaultRenderersFactory(ctx)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
                .setEnableDecoderFallback(true);

        // Tam ekranla aynı canlı tampon profili: oynatıcı büyürken yeniden kurulmaz
        int profile = Math.max(0, Math.min(3, Settings.bufferProfile(ctx)));
        if (profile == 3) profile = Ui.isLowRam(ctx) ? 0 : 1;
        int[][] t = {{8_000, 30_000, 1_500, 3_000}, {15_000, 50_000, 2_500, 5_000}, {30_000, 90_000, 4_000, 8_000}};
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(t[profile][0], t[profile][1], t[profile][2], t[profile][3])
                .setPrioritizeTimeOverSizeThresholds(false)
                .setBackBuffer(0, false)
                .build();

        DefaultTrackSelector selector = new DefaultTrackSelector(ctx);
        DefaultTrackSelector.Parameters.Builder pb = selector.buildUponParameters();
        pb.setMaxVideoSize(1280, 720); // küçük pencerede 4K çözmek boşuna yük
        selector.setParameters(pb);

        player = new ExoPlayer.Builder(ctx, renderers)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(ctx).setDataSourceFactory(http))
                .setTrackSelector(selector)
                .setLoadControl(loadControl)
                .setHandleAudioBecomingNoisy(true)
                .build();
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        player.addListener(playerListener);
        view.setPlayer(player);
        return player;
    }

    /** Verilen kanalı önizlemede oynatır (öncekinin yerine geçer). */
    void play(StreamItem item, Account acc) {
        handler.removeCallbacksAndMessages(null);
        String url = item.resolvePlayUrl(acc.host, acc.user, acc.pass);
        if (url.isEmpty()) {
            listener.onState(false, "Yayın adresi oluşturulamadı");
            return;
        }
        buildVariants(url, item.kind == StreamItem.Kind.LIVE);
        variantIndex = 0;
        retriedNetwork = false;
        listener.onState(true, null);
        start();
    }

    private void buildVariants(String url, boolean live) {
        variants.clear();
        int q = url.indexOf('?');
        String path = q >= 0 ? url.substring(0, q) : url;
        String query = q >= 0 ? url.substring(q) : "";
        String lower = path.toLowerCase(Locale.ROOT);
        boolean xtreamTs = live && lower.endsWith(".ts") && lower.contains("/live/");
        String hls = xtreamTs ? path.substring(0, path.length() - 3) + ".m3u8" + query : null;

        if (xtreamTs && Settings.liveFormat(ctx) == 1) {
            variants.add(new Variant(hls, MimeTypes.APPLICATION_M3U8));
            variants.add(new Variant(url, null));
            return;
        }
        variants.add(new Variant(url, lower.endsWith(".m3u8") ? MimeTypes.APPLICATION_M3U8 : null));
        if (xtreamTs) variants.add(new Variant(hls, MimeTypes.APPLICATION_M3U8));
    }

    private void start() {
        if (variantIndex >= variants.size()) return;
        ExoPlayer p = ensurePlayer();
        Variant v = variants.get(variantIndex);
        MediaItem.Builder b = new MediaItem.Builder().setUri(Uri.parse(v.url));
        if (v.mime != null) b.setMimeType(v.mime);
        p.setMediaItem(b.build());
        p.prepare();
        p.setPlayWhenReady(true);
    }

    private void handleError(PlaybackException error) {
        if (player == null) return;
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition();
            player.prepare();
            return;
        }
        boolean network = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                || error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                || error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED;
        if (network && !retriedNetwork) {
            retriedNetwork = true;
            handler.postDelayed(() -> {
                if (player != null) {
                    player.seekToDefaultPosition();
                    player.prepare();
                    player.setPlayWhenReady(true);
                }
            }, 2000L);
            return;
        }
        if (variantIndex + 1 < variants.size()) {
            variantIndex++;
            start();
            return;
        }
        listener.onState(false, "Önizleme açılamadı. Tam ekranda deneyebilirsin.");
    }

    boolean isActive() {
        return player != null;
    }

    void release() {
        handler.removeCallbacksAndMessages(null);
        if (player != null) {
            view.setPlayer(null);
            player.release();
            player = null;
        }
    }
}
