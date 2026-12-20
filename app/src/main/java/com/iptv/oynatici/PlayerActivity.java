package com.iptv.oynatici;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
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
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.TrackSelectionDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

@UnstableApi
public class PlayerActivity extends AppCompatActivity {

    private static final int MAX_RECONNECTS = 3;
    private static final long RECONNECT_DELAY_MS = 2_000L;
    private static final long EPG_REFRESH_MS = 60_000L;

    /** Aynı yayını farklı biçimde denemek için (örn. .ts yerine .m3u8). */
    private static final class Variant {
        final String url;
        final String mime;

        Variant(String url, String mime) {
            this.url = url;
            this.mime = mime;
        }
    }

    private PlayerView playerView;
    private LinearLayout topOverlay;
    private TextView tvTitle;
    private TextView tvEpg;
    private TextView tvMessage;
    private Button btnPrev;
    private Button btnNext;

    private ExoPlayer player;
    private Account account;
    private StreamItem current;

    private final List<Variant> variants = new ArrayList<>();
    private int variantIndex = 0;
    private int reconnects = 0;
    private int resizeModeIndex = 0;
    private int heavyDropEvents = 0;
    private boolean dropWarned = false;

    /** Kanal değiştirirken bağlantı havuzu yeniden kullanılsın diye paylaşılır. */
    private static OkHttpClient httpClient;

    private static synchronized OkHttpClient client() {
        if (httpClient == null) {
            httpClient = new OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .retryOnConnectionFailure(true)
                    .build();
        }
        return httpClient;
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService epgExecutor = Executors.newSingleThreadExecutor();

    private final int[] resizeModes = {
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_FILL,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    };
    private final String[] resizeLabels = {"Sığdır", "Doldur", "Yakınlaştır"};

    private final Runnable retryRunnable = new Runnable() {
        @Override
        public void run() {
            if (player == null || current == null) return;
            if (current.kind == StreamItem.Kind.LIVE) {
                player.seekToDefaultPosition();
            }
            player.prepare();
            player.setPlayWhenReady(true);
        }
    };

    private final Runnable epgRunnable = new Runnable() {
        @Override
        public void run() {
            fetchEpg();
            handler.postDelayed(this, EPG_REFRESH_MS);
        }
    };

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlayerError(PlaybackException error) {
            handleError(error);
        }

        @Override
        public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_READY) {
                reconnects = 0;
                hideMessage();
            } else if (state == Player.STATE_ENDED) {
                onStreamEnded();
            }
        }
    };

    // ------------------------------------------------------------------ yaşam döngüsü

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);
        enableImmersiveFullscreen();

        account = Account.load(this);
        current = PlaybackQueue.current();
        if (current == null) {
            Toast.makeText(this, "Oynatılacak yayın bulunamadı.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        playerView = findViewById(R.id.playerView);
        topOverlay = findViewById(R.id.topOverlay);
        tvTitle = findViewById(R.id.tvPlayingTitle);
        tvEpg = findViewById(R.id.tvEpg);
        tvMessage = findViewById(R.id.tvMessage);
        btnPrev = findViewById(R.id.btnPrev);
        btnNext = findViewById(R.id.btnNext);
        Button btnBack = findViewById(R.id.btnBack);
        final Button btnAspect = findViewById(R.id.btnAspect);
        Button btnTracks = findViewById(R.id.btnTracks);
        Button btnExternal = findViewById(R.id.btnExternal);

        btnBack.setOnClickListener(v -> finish());
        btnPrev.setOnClickListener(v -> zap(-1));
        btnNext.setOnClickListener(v -> zap(1));
        btnTracks.setOnClickListener(v -> showTrackMenu());
        btnExternal.setOnClickListener(v -> openExternalPlayer());
        btnAspect.setOnClickListener(v -> {
            resizeModeIndex = (resizeModeIndex + 1) % resizeModes.length;
            playerView.setResizeMode(resizeModes[resizeModeIndex]);
            btnAspect.setText(resizeLabels[resizeModeIndex]);
        });

        playerView.setControllerShowTimeoutMs(4000);
        playerView.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener) visibility ->
                topOverlay.setVisibility(visibility == View.VISIBLE ? View.VISIBLE : View.GONE));
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (Build.VERSION.SDK_INT > 23) {
            startPlayback();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        enableImmersiveFullscreen();
        if (Build.VERSION.SDK_INT <= 23 || player == null) {
            startPlayback();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (Build.VERSION.SDK_INT <= 23) {
            stopPlayback();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (Build.VERSION.SDK_INT > 23) {
            stopPlayback();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        epgExecutor.shutdownNow();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            enableImmersiveFullscreen();
        }
    }

    private void enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.hide(WindowInsetsCompat.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    // ------------------------------------------------------------------ oynatıcı kurulum / bitiş

    private void startPlayback() {
        if (player != null || current == null) return;

        OkHttpDataSource.Factory httpFactory = new OkHttpDataSource.Factory(client())
                .setUserAgent(Http.USER_AGENT);

        // Yalnızca cihazın kendi (donanım) çözücüleri; yazılım çözücü yalnızca donanım yoksa devreye girer
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
                .setEnableDecoderFallback(true);

        // Tampon profili: canlıda hızlı başlangıç, film/dizide (4K dahil) geniş ama bellekle sınırlı tampon.
        boolean live = current.kind == StreamItem.Kind.LIVE;
        DefaultLoadControl.Builder lc = new DefaultLoadControl.Builder()
                .setPrioritizeTimeOverSizeThresholds(false); // bellek sınırı süreyi aşmasın (4K'da çökmeyi önler)
        if (live) {
            lc.setBufferDurationsMs(15_000, 50_000, 2_500, 5_000).setBackBuffer(0, false);
        } else {
            lc.setBufferDurationsMs(30_000, 90_000, 2_500, 5_000)
                    .setTargetBufferBytes(150 * 1024 * 1024)
                    .setBackBuffer(15_000, true);
        }
        DefaultLoadControl loadControl = lc.build();

        DefaultTrackSelector trackSelector = new DefaultTrackSelector(this);
        DefaultTrackSelector.Parameters.Builder pb = trackSelector.buildUponParameters();
        pb.clearVideoSizeConstraints();
        pb.setAllowVideoMixedMimeTypeAdaptiveness(true);
        pb.setAllowAudioMixedMimeTypeAdaptiveness(true);
        pb.setSelectUndeterminedTextLanguage(true);
        if (Settings.limitToDisplay(this)) {
            // Uyarlanabilir yayınlarda ekrandan büyük çözünürlüğü seçme: boşuna çözme yükü olmaz
            pb.setViewportSizeToPhysicalDisplaySize(this, true);
        }
        trackSelector.setParameters(pb);

        player = new ExoPlayer.Builder(this, renderers)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(this).setDataSourceFactory(httpFactory))
                .setTrackSelector(trackSelector)
                .setLoadControl(loadControl)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();

        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        player.setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT);
        player.addListener(playerListener);
        player.addAnalyticsListener(new AnalyticsListener() {
            @Override
            public void onDroppedVideoFrames(AnalyticsListener.EventTime eventTime, int droppedFrames,
                                             long elapsedMs) {
                if (droppedFrames >= 15) {
                    heavyDropEvents++;
                    if (heavyDropEvents >= 3 && !dropWarned) {
                        dropWarned = true;
                        Toast.makeText(PlayerActivity.this,
                                "Görüntü takılıyor. «Ses/Altyazı → Video kalitesi» menüsünden "
                                        + "daha düşük çözünürlük seçebilirsin.", Toast.LENGTH_LONG).show();
                    }
                }
            }
        });
        playerView.setPlayer(player);

        loadCurrent();
    }

    private void stopPlayback() {
        saveResume();
        handler.removeCallbacks(retryRunnable);
        handler.removeCallbacks(epgRunnable);
        if (player != null) {
            player.removeListener(playerListener);
            playerView.setPlayer(null);
            player.release();
            player = null;
        }
    }

    // ------------------------------------------------------------------ yayını yükleme

    private void loadCurrent() {
        current = PlaybackQueue.current();
        if (current == null || player == null) {
            finish();
            return;
        }
        String url = current.resolvePlayUrl(account.host, account.user, account.pass);
        if (url.isEmpty()) {
            Toast.makeText(this, "Geçersiz yayın adresi.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        heavyDropEvents = 0;
        dropWarned = false;
        tvTitle.setText(current.name);
        tvEpg.setText("");
        tvEpg.setVisibility(View.GONE);
        updateNavButtons();
        buildVariants(url);
        variantIndex = 0;
        reconnects = 0;
        hideMessage();
        handler.removeCallbacks(retryRunnable);
        playVariant(true);
        startEpgIfNeeded();
    }

    private void buildVariants(String url) {
        variants.clear();
        int q = url.indexOf('?');
        String path = q >= 0 ? url.substring(0, q) : url;
        String query = q >= 0 ? url.substring(q) : "";
        String lowerPath = path.toLowerCase(Locale.ROOT);

        if (lowerPath.endsWith(".m3u8")) {
            variants.add(new Variant(url, MimeTypes.APPLICATION_M3U8));
        } else {
            variants.add(new Variant(url, null));
        }

        if (current.kind == StreamItem.Kind.LIVE && !lowerPath.endsWith(".m3u8")) {
            if (lowerPath.endsWith(".ts") && lowerPath.contains("/live/")) {
                // Xtream canlı yayın: .ts olmazsa .m3u8 dene
                String alt = path.substring(0, path.length() - 3) + ".m3u8" + query;
                variants.add(new Variant(alt, MimeTypes.APPLICATION_M3U8));
            } else {
                int slash = path.lastIndexOf('/');
                String lastSegment = slash >= 0 ? path.substring(slash + 1) : path;
                if (!lastSegment.contains(".")) {
                    // Uzantısız adres: HLS olabilir
                    variants.add(new Variant(url, MimeTypes.APPLICATION_M3U8));
                }
            }
        }
    }

    private void playVariant(boolean allowResume) {
        if (player == null || variantIndex >= variants.size()) return;
        Variant v = variants.get(variantIndex);

        MediaItem.Builder b = new MediaItem.Builder().setUri(Uri.parse(v.url));
        if (v.mime != null) {
            b.setMimeType(v.mime);
        }

        long start = C.TIME_UNSET;
        if (allowResume && current.kind != StreamItem.Kind.LIVE) {
            long pos = ResumeStore.get(this, resumeKey());
            if (pos > 5_000L) {
                start = pos;
            }
        }
        if (start != C.TIME_UNSET) {
            player.setMediaItem(b.build(), start);
        } else {
            player.setMediaItem(b.build());
        }
        player.prepare();
        player.setPlayWhenReady(true);
    }

    // ------------------------------------------------------------------ hata ve yeniden bağlanma

    private void handleError(PlaybackException error) {
        if (player == null) return;

        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition();
            player.prepare();
            return;
        }

        boolean transientNetwork =
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                        || error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                        || error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED;

        if (transientNetwork && reconnects < MAX_RECONNECTS) {
            reconnects++;
            showMessage("Bağlantı koptu, yeniden deneniyor (" + reconnects + "/" + MAX_RECONNECTS + ")...");
            handler.removeCallbacks(retryRunnable);
            handler.postDelayed(retryRunnable, RECONNECT_DELAY_MS);
            return;
        }

        if (variantIndex + 1 < variants.size()) {
            variantIndex++;
            reconnects = 0;
            showMessage("Farklı yayın biçimi deneniyor...");
            playVariant(true);
            return;
        }

        showMessage("Oynatılamadı (" + error.getErrorCodeName() + ").\n"
                + "Yayın şu an kapalı olabilir. «VLC/Dış» ile deneyebilirsin.");
    }

    private void onStreamEnded() {
        if (current == null) return;
        if (current.kind == StreamItem.Kind.LIVE) {
            // Canlı yayının bitmesi normal değildir: yeniden bağlan
            if (reconnects < MAX_RECONNECTS) {
                reconnects++;
                showMessage("Yayın kesildi, yeniden bağlanılıyor (" + reconnects + "/" + MAX_RECONNECTS + ")...");
                handler.removeCallbacks(retryRunnable);
                handler.postDelayed(retryRunnable, RECONNECT_DELAY_MS);
            } else {
                showMessage("Yayın sona erdi.");
            }
            return;
        }
        ResumeStore.clear(this, resumeKey());
        if (current.kind == StreamItem.Kind.SERIES && PlaybackQueue.moveNoWrap()) {
            loadCurrent(); // sonraki bölüm
        }
    }

    // ------------------------------------------------------------------ kanal değiştirme

    private void zap(int delta) {
        if (!PlaybackQueue.move(delta)) return;
        saveResume();
        loadCurrent();
    }

    private void updateNavButtons() {
        int vis = PlaybackQueue.hasOthers() ? View.VISIBLE : View.GONE;
        btnPrev.setVisibility(vis);
        btnNext.setVisibility(vis);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && playerView != null) {
            int k = event.getKeyCode();
            if (k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_PAGE_UP) {
                zap(1);
                return true;
            }
            if (k == KeyEvent.KEYCODE_CHANNEL_DOWN || k == KeyEvent.KEYCODE_PAGE_DOWN) {
                zap(-1);
                return true;
            }
            boolean liveNoUi = current != null && current.kind == StreamItem.Kind.LIVE
                    && !playerView.isControllerFullyVisible();
            if (liveNoUi && k == KeyEvent.KEYCODE_DPAD_UP) {
                zap(-1);
                return true;
            }
            if (liveNoUi && k == KeyEvent.KEYCODE_DPAD_DOWN) {
                zap(1);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    // ------------------------------------------------------------------ izleme konumu

    private String resumeKey() {
        return account.cacheKey() + "|" + current.favKey();
    }

    private void saveResume() {
        if (player == null || current == null || current.kind == StreamItem.Kind.LIVE) return;
        long dur = player.getDuration();
        long pos = player.getCurrentPosition();
        if (dur == C.TIME_UNSET || dur <= 0) return;
        if (pos > 10_000L && pos < dur - 30_000L) {
            ResumeStore.put(this, resumeKey(), pos);
        } else {
            ResumeStore.clear(this, resumeKey());
        }
    }

    // ------------------------------------------------------------------ EPG

    private void startEpgIfNeeded() {
        handler.removeCallbacks(epgRunnable);
        boolean xtreamLive = current.kind == StreamItem.Kind.LIVE
                && !current.hasDirectUrl()
                && account.isXtream()
                && account.hasXtreamCredentials();
        if (xtreamLive) {
            handler.post(epgRunnable);
        }
    }

    private void fetchEpg() {
        final StreamItem item = current;
        if (item == null) return;
        final Account acc = account;
        try {
            epgExecutor.execute(() -> {
                final String summary = XtreamApi.fetchEpgSummary(acc.host, acc.user, acc.pass, item.id);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || item != current) return;
                    if (summary.isEmpty()) {
                        tvEpg.setVisibility(View.GONE);
                    } else {
                        tvEpg.setText(summary);
                        tvEpg.setVisibility(View.VISIBLE);
                    }
                });
            });
        } catch (RuntimeException ignored) {
            // yürütücü kapatılmış olabilir
        }
    }

    // ------------------------------------------------------------------ menüler ve mesajlar

    private void showTrackMenu() {
        if (player == null) return;
        final String[] labels = {"Ses", "Altyazı", "Video kalitesi"};
        final int[] types = {C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_TEXT, C.TRACK_TYPE_VIDEO};
        new AlertDialog.Builder(this)
                .setTitle("Oynatma ayarları")
                .setItems(labels, (dialog, which) -> {
                    if (player == null) return;
                    if (!player.getCurrentTracks().containsType(types[which])) {
                        Toast.makeText(this, "Bu yayında seçilebilir " + labels[which].toLowerCase(new Locale("tr"))
                                + " seçeneği yok.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    new TrackSelectionDialogBuilder(this, labels[which], player, types[which])
                            .build()
                            .show();
                })
                .show();
    }

    private void openExternalPlayer() {
        if (current == null) return;
        String url = current.resolvePlayUrl(account.host, account.user, account.pass);
        if (url.isEmpty()) return;
        if (player != null) {
            player.pause();
        }
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(Uri.parse(url), "video/*");
        intent.putExtra("title", current.name);
        try {
            startActivity(Intent.createChooser(intent, "Dış oynatıcı seç"));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Cihazda dış video oynatıcı bulunamadı.", Toast.LENGTH_SHORT).show();
        }
    }

    private void showMessage(String text) {
        tvMessage.setText(text);
        tvMessage.setVisibility(View.VISIBLE);
    }

    private void hideMessage() {
        tvMessage.setVisibility(View.GONE);
    }
}
