package com.iptv.oynatici;

import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;

/**
 * Önizleme ile tam ekran arasında çalan oynatıcının elden ele verilmesi:
 * yayın kapanıp yeniden bağlanmaz, yalnızca görüntünün çizildiği yüzey değişir.
 */
@UnstableApi
final class PreviewHandoff {

    private static ExoPlayer player;
    private static StreamItem item;
    private static boolean returnWanted;
    private static boolean stopRequested;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    /** Devralan ekran çıkmazsa oynatıcı arkada ses vererek kalmasın. */
    private static final Runnable EXPIRE = PreviewHandoff::clear;
    private static final long EXPIRE_MS = 8000L;

    private PreviewHandoff() {
    }

    /** Uyku zamanlayıcı: dönüşte önizleme de başlamasın. */
    static void requestStop() {
        stopRequested = true;
    }

    static boolean consumeStop() {
        boolean s = stopRequested;
        stopRequested = false;
        return s;
    }

    static boolean healthy(ExoPlayer p) {
        int s = p.getPlaybackState();
        return p.getPlayerError() == null && (s == Player.STATE_READY || s == Player.STATE_BUFFERING);
    }

    static void give(ExoPlayer p, StreamItem it) {
        clear();
        player = p;
        item = it;
        HANDLER.postDelayed(EXPIRE, EXPIRE_MS);
    }

    /** Bu kanal için devredilmiş, bekleyen bir oynatıcı var mı? */
    static boolean has(StreamItem wanted) {
        return player != null && wanted != null && wanted.kind == item.kind && wanted.id.equals(item.id)
                && wanted.directUrl.equals(item.directUrl);
    }

    /** Aynı kanalsa ve sağlamsa oynatıcıyı verir; değilse kapatır ve null döner. */
    static ExoPlayer take(StreamItem wanted) {
        if (player == null) return null;
        boolean same = wanted.kind == item.kind && wanted.id.equals(item.id)
                && wanted.directUrl.equals(item.directUrl);
        if (!same || !healthy(player)) {
            clear();
            return null;
        }
        HANDLER.removeCallbacks(EXPIRE);
        ExoPlayer p = player;
        player = null;
        item = null;
        return p;
    }

    static void clear() {
        HANDLER.removeCallbacks(EXPIRE);
        if (player != null) player.release();
        player = null;
        item = null;
    }

    /** Tam ekran önizlemeden açıldıysa, geri dönüşte oynatıcı önizlemeye iade edilir. */
    static void setReturnWanted(boolean wanted) {
        returnWanted = wanted;
    }

    static boolean consumeReturnWanted() {
        boolean w = returnWanted;
        returnWanted = false;
        return w;
    }
}
