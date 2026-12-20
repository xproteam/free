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
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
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
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

@UnstableApi
public class PlayerActivity extends AppCompatActivity {

    private static final int MAX_RECONNECTS = 3;
    private static final long RECONNECT_DELAY_MS = 2_000L;
    private static final long CONTROLS_HIDE_DELAY_MS = 4_500L;
    private static final long SEEK_STEP_MS = 10_000L;
    private static final long PROGRESS_UPDATE_MS = 500L;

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
    private View controlsOverlay;
    private LinearLayout topOverlay;
    private LinearLayout bottomOverlay;
    private LinearLayout seekRow;
    private ProgressBar loadingSpinner;
    private TextView tvTitle;
    private TextView tvLiveBadge;
    private TextView tvMessage;
    private TextView tvPosition;
    private TextView tvDuration;
    private SeekBar seekBar;
    private ImageButton btnPrev;
    private ImageButton btnRewind;
    private ImageButton btnPlayPause;
    private ImageButton btnForward;
    private ImageButton btnNext;

    private ExoPlayer player;
    private Account account;
    private StreamItem current;

    private final List<Variant> variants = new ArrayList<>();
    private int variantIndex = 0;
    private int reconnects = 0;
    private int resizeModeIndex = 0;
    private int heavyDropEvents = 0;
    private boolean dropWarned = false;
    private boolean controlsVisible = true;
    private boolean isDraggingSeek = false;

    /** Kanal değiştirirken bağlantı havuzu yeniden kullanılsın diye paylaşılır. */
    private static OkHttpClient httpClient;

    private static synchronized OkHttpClient client() {
        if (httpClient == null) {
            httpClient = new OkHttpClient.Builder()
                    .connectTimeout(12, TimeUnit.SECONDS)
                    .readTimeout(25, TimeUnit.SECONDS)
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .retryOnConnectionFailure(true)
                    .build();
        }
        return httpClient;
    }

    private final Handler handler = new Handler(Looper.getMainLooper());

    private final int[] resizeModes = {
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_FILL,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    };
    private final String[] resizeLabels = {"Sığdır", "Doldur", "Yakınlaştır"};

    private final Runnable hideControlsRunnable = () -> setControlsVisible(false);

    private final Runnable progressRunnable = new Runnable() {
        @Override
        public void run() {
            updateProgress();
            if (controlsVisible && player != null && current != null && current.kind != StreamItem.Kind.LIVE) {
                handler.postDelayed(this, PROGRESS_UPDATE_MS);
            }
        }
    };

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

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlayerError(PlaybackException error) {
            loadingSpinner.setVisibility(View.GONE);
            handleError(error);
        }

        @Override
        public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_BUFFERING) {
                loadingSpinner.setVisibility(View.VISIBLE);
            } else if (state == Player.STATE_READY) {
                loadingSpinner.setVisibility(View.GONE);
                reconnects = 0;
                hideMessage();
                updatePlayPauseIcon();
                updateProgress();
            } else if (state == Player.STATE_ENDED) {
                loadingSpinner.setVisibility(View.GONE);
                onStreamEnded();
            } else {
                loadingSpinner.setVisibility(View.GONE);
            }
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            updatePlayPauseIcon();
        }
    };

    // ------------------------------------------------------------------ yaşam döngüsü

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Ui.allowCutout(getWindow());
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
        controlsOverlay = findViewById(R.id.controlsOverlay);
        topOverlay = findViewById(R.id.topOverlay);
        bottomOverlay = findViewById(R.id.bottomOverlay);
        seekRow = findViewById(R.id.seekRow);
        loadingSpinner = findViewById(R.id.loadingSpinner);
        Ui.applySafeInsets(topOverlay);
        Ui.applySafeInsets(bottomOverlay);

        tvTitle = findViewById(R.id.tvPlayingTitle);
        tvLiveBadge = findViewById(R.id.tvLiveBadge);
        tvMessage = findViewById(R.id.tvMessage);
        tvPosition = findViewById(R.id.tvPosition);
        tvDuration = findViewById(R.id.tvDuration);
        seekBar = findViewById(R.id.seekBar);

        btnPrev = findViewById(R.id.btnPrev);
        btnRewind = findViewById(R.id.btnRewind);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnForward = findViewById(R.id.btnForward);
        btnNext = findViewById(R.id.btnNext);

        View btnExit = findViewById(R.id.btnExit);
        final Button btnAspect = findViewById(R.id.btnAspect);
        Button btnTracks = findViewById(R.id.btnTracks);
        Button btnExternal = findViewById(R.id.btnExternal);

        // Ekrana dokununca kontrolleri aç / kapat
        playerView.setOnClickListener(v -> toggleControls());
        controlsOverlay.setOnClickListener(v -> toggleControls());

        btnExit.setOnClickListener(v -> finish());
        btnPrev.setOnClickListener(v -> {
            zap(-1);
            scheduleAutoHide();
        });
        btnNext.setOnClickListener(v -> {
            zap(1);
            scheduleAutoHide();
        });
        btnRewind.setOnClickListener(v -> {
            seekBy(-SEEK_STEP_MS);
            scheduleAutoHide();
        });
        btnForward.setOnClickListener(v -> {
            seekBy(SEEK_STEP_MS);
            scheduleAutoHide();
        });
        btnPlayPause.setOnClickListener(v -> {
            if (player != null) {
                if (player.isPlaying()) {
                    player.pause();
                } else {
                    player.play();
                }
                updatePlayPauseIcon();
            }
            scheduleAutoHide();
        });
        btnTracks.setOnClickListener(v -> {
            handler.removeCallbacks(hideControlsRunnable);
            showTrackMenu();
        });
        btnExternal.setOnClickListener(v -> openExternalPlayer());
        btnAspect.setOnClickListener(v -> {
            resizeModeIndex = (resizeModeIndex + 1) % resizeModes.length;
            playerView.setResizeMode(resizeModes[resizeModeIndex]);
            btnAspect.setText(resizeLabels[resizeModeIndex]);
            scheduleAutoHide();
        });

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser && player != null) {
                    long dur = player.getDuration();
                    if (dur > 0 && dur != C.TIME_UNSET) {
                        long target = (dur * progress) / 1000L;
                        tvPosition.setText(formatTime(target));
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                isDraggingSeek = true;
                handler.removeCallbacks(hideControlsRunnable);
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                isDraggingSeek = false;
                if (player != null) {
                    long dur = player.getDuration();
                    if (dur > 0 && dur != C.TIME_UNSET) {
                        long target = (dur * bar.getProgress()) / 1000L;
                        player.seekTo(target);
                    }
                }
                scheduleAutoHide();
            }
        });

        setControlsVisible(true);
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
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            enableImmersiveFullscreen();
        }
    }

    private void enableImmersiveFullscreen() {
        Ui.hideSystemBars(getWindow());
    }

    // ------------------------------------------------------------------ kontrol arayüzü

    private void toggleControls() {
        setControlsVisible(!controlsVisible);
    }

    private void setControlsVisible(boolean visible) {
        controlsVisible = visible;
        controlsOverlay.setVisibility(visible ? View.VISIBLE : View.GONE);
        handler.removeCallbacks(hideControlsRunnable);
        handler.removeCallbacks(progressRunnable);
        if (visible) {
            updatePlayPauseIcon();
            updateProgress();
            if (current != null && current.kind != StreamItem.Kind.LIVE) {
                handler.postDelayed(progressRunnable, PROGRESS_UPDATE_MS);
            }
            scheduleAutoHide();
        }
    }

    private void scheduleAutoHide() {
        handler.removeCallbacks(hideControlsRunnable);
        if (controlsVisible) {
            handler.postDelayed(hideControlsRunnable, CONTROLS_HIDE_DELAY_MS);
        }
    }

    private void updatePlayPauseIcon() {
        if (btnPlayPause == null) return;
        boolean playing = player != null && player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED;
        btnPlayPause.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    private void seekBy(long deltaMs) {
        if (player == null || current == null || current.kind == StreamItem.Kind.LIVE) return;
        long dur = player.getDuration();
        long target = Math.max(0L, player.getCurrentPosition() + deltaMs);
        if (dur != C.TIME_UNSET && dur > 0) {
            target = Math.min(target, dur);
        }
        player.seekTo(target);
        updateProgress();
    }

    private void updateProgress() {
        if (player == null || isDraggingSeek || current == null || current.kind == StreamItem.Kind.LIVE) return;
        long pos = Math.max(0L, player.getCurrentPosition());
        long dur = player.getDuration();
        tvPosition.setText(formatTime(pos));
        if (dur != C.TIME_UNSET && dur > 0) {
            tvDuration.setText(formatTime(dur));
            int p = (int) ((pos * 1000L) / dur);
            seekBar.setProgress(Math.max(0, Math.min(1000, p)));
        } else {
            tvDuration.setText("--:--");
            seekBar.setProgress(0);
        }
    }

    private static String formatTime(long ms) {
        long totalSec = Math.max(0L, ms / 1000L);
        long s = totalSec % 60L;
        long m = (totalSec / 60L) % 60L;
        long h = totalSec / 3600L;
        if (h > 0) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s);
        }
        return String.format(Locale.ROOT, "%02d:%02d", m, s);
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

        boolean live = current.kind == StreamItem.Kind.LIVE;
        DefaultLoadControl.Builder lc = new DefaultLoadControl.Builder()
                .setPrioritizeTimeOverSizeThresholds(false);
        if (live) {
            // Canlı yayında hızlı açılış ve düşük gecikme
            lc.setBufferDurationsMs(10_000, 35_000, 1_500, 3_500).setBackBuffer(0, false);
        } else {
            // Film/dizi (4K dahil) için kararlı ama bellek dostu tampon
            lc.setBufferDurationsMs(25_000, 75_000, 2_000, 4_500)
                    .setTargetBufferBytes(120 * 1024 * 1024)
                    .setBackBuffer(10_000, true);
        }

        DefaultTrackSelector trackSelector = new DefaultTrackSelector(this);
        DefaultTrackSelector.Parameters.Builder pb = trackSelector.buildUponParameters();
        pb.clearVideoSizeConstraints();
        pb.setAllowVideoMixedMimeTypeAdaptiveness(true);
        pb.setAllowAudioMixedMimeTypeAdaptiveness(true);
        pb.setSelectUndeterminedTextLanguage(true);
        if (Settings.limitToDisplay(this)) {
            pb.setViewportSizeToPhysicalDisplaySize(this, true);
        }
        trackSelector.setParameters(pb);

        player = new ExoPlayer.Builder(this, renderers)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(this).setDataSourceFactory(httpFactory))
                .setTrackSelector(trackSelector)
                .setLoadControl(lc.build())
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
                                "Görüntü takılıyor. «Ses / Altyazı → Video kalitesi» menüsünden "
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
        handler.removeCallbacks(progressRunnable);
        handler.removeCallbacks(hideControlsRunnable);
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

        boolean live = current.kind == StreamItem.Kind.LIVE;
        heavyDropEvents = 0;
        dropWarned = false;
        tvTitle.setText(current.name);
        tvLiveBadge.setVisibility(live ? View.VISIBLE : View.GONE);
        btnRewind.setVisibility(live ? View.GONE : View.VISIBLE);
        btnForward.setVisibility(live ? View.GONE : View.VISIBLE);
        seekRow.setVisibility(live ? View.GONE : View.VISIBLE);

        updateNavButtons();
        buildVariants(url);
        variantIndex = 0;
        reconnects = 0;
        hideMessage();
        loadingSpinner.setVisibility(View.VISIBLE);
        handler.removeCallbacks(retryRunnable);
        playVariant(true);
        setControlsVisible(true);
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
                String alt = path.substring(0, path.length() - 3) + ".m3u8" + query;
                variants.add(new Variant(alt, MimeTypes.APPLICATION_M3U8));
            } else {
                int slash = path.lastIndexOf('/');
                String lastSegment = slash >= 0 ? path.substring(slash + 1) : path;
                if (!lastSegment.contains(".")) {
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
                + "Yayın şu an kapalı olabilir. «VLC / Dış» ile deneyebilirsin.");
    }

    private void onStreamEnded() {
        if (current == null) return;
        if (current.kind == StreamItem.Kind.LIVE) {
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
            loadCurrent();
        }
    }

    // ------------------------------------------------------------------ kanal değiştirme ve kumanda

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
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int k = event.getKeyCode();
            if (k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_PAGE_UP) {
                zap(1);
                return true;
            }
            if (k == KeyEvent.KEYCODE_CHANNEL_DOWN || k == KeyEvent.KEYCODE_PAGE_DOWN) {
                zap(-1);
                return true;
            }
            if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                btnPlayPause.performClick();
                return true;
            }
            if (k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
                seekBy(SEEK_STEP_MS);
                setControlsVisible(true);
                return true;
            }
            if (k == KeyEvent.KEYCODE_MEDIA_REWIND) {
                seekBy(-SEEK_STEP_MS);
                setControlsVisible(true);
                return true;
            }
            if (!controlsVisible && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER)) {
                setControlsVisible(true);
                return true;
            }
            if (!controlsVisible && current != null && current.kind == StreamItem.Kind.LIVE) {
                if (k == KeyEvent.KEYCODE_DPAD_UP) {
                    zap(-1);
                    return true;
                }
                if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                    zap(1);
                    return true;
                }
            }
            if (controlsVisible) {
                scheduleAutoHide();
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

    // ------------------------------------------------------------------ menüler ve mesajlar

    private void showTrackMenu() {
        if (player == null) return;
        final String[] labels = {"Ses", "Altyazı", "Video kalitesi"};
        final int[] types = {C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_TEXT, C.TRACK_TYPE_VIDEO};
        AlertDialog menu = new AlertDialog.Builder(this)
                .setTitle("Oynatma ayarları")
                .setItems(labels, (dialog, which) -> {
                    if (player == null) return;
                    if (!player.getCurrentTracks().containsType(types[which])) {
                        Toast.makeText(this, "Bu yayında seçilebilir " + labels[which].toLowerCase(new Locale("tr"))
                                + " seçeneği yok.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Ui.show(new TrackSelectionDialogBuilder(this, labels[which], player, types[which])
                            .build());
                })
                .setOnDismissListener(d -> scheduleAutoHide())
                .create();
        Ui.show(menu);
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
