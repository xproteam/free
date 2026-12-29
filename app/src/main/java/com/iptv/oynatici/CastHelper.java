package com.iptv.oynatici;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.mediarouter.app.MediaRouteButton;

import com.google.android.gms.cast.MediaInfo;
import com.google.android.gms.cast.MediaLoadRequestData;
import com.google.android.gms.cast.MediaMetadata;
import com.google.android.gms.cast.framework.CastButtonFactory;
import com.google.android.gms.cast.framework.CastContext;
import com.google.android.gms.cast.framework.CastSession;
import com.google.android.gms.cast.framework.SessionManagerListener;
import com.google.android.gms.cast.framework.media.RemoteMediaClient;

import java.util.Locale;

/**
 * Chromecast ile ilgili her şey burada. Google Play Hizmetleri olmayan cihazlarda
 * (bazı TV kutuları) sessizce devre dışı kalır.
 */
final class CastHelper {

    interface Listener {
        void onCastConnected();

        /** positionMs: TV'de kalınan yer (bilinmiyorsa 0). */
        void onCastDisconnected(long positionMs);
    }

    private final CastContext cast;
    private final Listener listener;
    private long lastPosition;

    private final SessionManagerListener<CastSession> sessions = new SessionManagerListener<CastSession>() {
        @Override
        public void onSessionStarted(CastSession s, String id) {
            listener.onCastConnected();
        }

        @Override
        public void onSessionResumed(CastSession s, boolean wasSuspended) {
            // Bağlantı kısa süre kopup geri geldiyse TV'deki yayın yeniden yüklenmez
            if (!wasSuspended) listener.onCastConnected();
        }

        @Override
        public void onSessionEnding(CastSession s) {
            RemoteMediaClient c = s.getRemoteMediaClient();
            lastPosition = c == null ? 0L : c.getApproximateStreamPosition();
        }

        @Override
        public void onSessionEnded(CastSession s, int error) {
            listener.onCastDisconnected(lastPosition);
        }

        @Override
        public void onSessionStarting(CastSession s) {
        }

        @Override
        public void onSessionStartFailed(CastSession s, int error) {
        }

        @Override
        public void onSessionResuming(CastSession s, String id) {
        }

        @Override
        public void onSessionResumeFailed(CastSession s, int error) {
        }

        @Override
        public void onSessionSuspended(CastSession s, int reason) {
        }
    };

    private CastHelper(CastContext cast, Listener listener) {
        this.cast = cast;
        this.listener = listener;
    }

    /** Yayın düğmesini verilen görünümün yanına ekler; desteklenmiyorsa null. */
    @SuppressWarnings("deprecation")
    static CastHelper create(Activity a, View anchor, Listener listener) {
        if (Ui.isTv(a)) return null;
        try {
            CastContext context = CastContext.getSharedInstance(a.getApplicationContext());
            MediaRouteButton button = new MediaRouteButton(a);
            CastButtonFactory.setUpMediaRouteButton(a.getApplicationContext(), button);
            button.setAlwaysVisible(true); // yakında cihaz bulunmasa da düğme görünsün
            button.setFocusable(true);
            int size = (int) (44 * a.getResources().getDisplayMetrics().density);
            ViewGroup row = (ViewGroup) anchor.getParent();
            row.addView(button, row.indexOfChild(anchor), new LinearLayout.LayoutParams(size, size));
            return new CastHelper(context, listener);
        } catch (Throwable t) {
            android.util.Log.w("CastHelper", "Chromecast kullanılamıyor", t);
            addUnavailableButton(a, anchor, t.getClass().getSimpleName());
            return null;
        }
    }

    /** Başlatılamazsa sessizce kaybolmasın: nedenini söyleyen bir düğme göster. */
    private static void addUnavailableButton(Activity a, View anchor, String reason) {
        if (!(anchor.getParent() instanceof ViewGroup)) return;
        android.widget.TextView b = new android.widget.TextView(a);
        b.setText("Cast");
        b.setTextColor(0xFFFFFFFF);
        b.setPadding(16, 16, 16, 16);
        b.setFocusable(true);
        b.setOnClickListener(v -> android.widget.Toast.makeText(a,
                "Chromecast başlatılamadı (Google Play Hizmetleri gerekli): " + reason,
                android.widget.Toast.LENGTH_LONG).show());
        ViewGroup row = (ViewGroup) anchor.getParent();
        row.addView(b, row.indexOfChild(anchor));
    }

    @SuppressWarnings("deprecation")
    static boolean isCasting(Context c) {
        if (Ui.isTv(c)) return false;
        try {
            CastSession s = CastContext.getSharedInstance(c.getApplicationContext())
                    .getSessionManager().getCurrentCastSession();
            return s != null && s.isConnected();
        } catch (Throwable t) {
            return false;
        }
    }

    void register() {
        cast.getSessionManager().addSessionManagerListener(sessions, CastSession.class);
    }

    void unregister() {
        cast.getSessionManager().removeSessionManagerListener(sessions, CastSession.class);
    }

    private RemoteMediaClient client() {
        CastSession s = cast.getSessionManager().getCurrentCastSession();
        return s != null && s.isConnected() ? s.getRemoteMediaClient() : null;
    }

    boolean isConnected() {
        return client() != null;
    }

    void load(String url, String title, boolean live, long startMs) {
        RemoteMediaClient c = client();
        if (c == null) return;
        // Varsayılan alıcı ham .ts oynatamaz: Xtream canlı yayını HLS olarak istenir
        if (live && url.contains("/live/")) url = url.replaceFirst("\\.ts($|\\?)", ".m3u8$1");
        String path = url.toLowerCase(Locale.ROOT);
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        String type = path.endsWith(".m3u8") ? "application/x-mpegURL"
                : path.endsWith(".mkv") ? "video/x-matroska"
                : path.endsWith(".ts") ? "video/mp2t" : "video/mp4";
        MediaMetadata meta = new MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE);
        meta.putString(MediaMetadata.KEY_TITLE, title);
        MediaInfo info = new MediaInfo.Builder(url)
                .setStreamType(live ? MediaInfo.STREAM_TYPE_LIVE : MediaInfo.STREAM_TYPE_BUFFERED)
                .setContentType(type)
                .setMetadata(meta)
                .build();
        c.load(new MediaLoadRequestData.Builder()
                .setMediaInfo(info).setAutoplay(true).setCurrentTime(startMs).build());
    }

    void togglePlay() {
        RemoteMediaClient c = client();
        if (c != null) c.togglePlayback();
    }

    long position() {
        RemoteMediaClient c = client();
        return c == null ? 0L : c.getApproximateStreamPosition();
    }
}
