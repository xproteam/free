package com.iptv.oynatici;

import android.app.PictureInPictureParams;
import android.content.ActivityNotFoundException;
import android.content.res.Configuration;
import android.util.Rational;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.media.AudioManager;
import android.view.GestureDetector;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.TooltipCompat;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.ui.SubtitleView;
import java.util.Collections;
import android.os.SystemClock;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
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
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

/**
 * Oynatıcı: kendi çizgi-ikonlu kontrolleri, program rehberi (EPG) paneli, kanal/bölüm listesi,
 * uyku zamanlayıcı, oynatma hızı, ekran kilidi. Tüm ağ işleri arka planda; arayüz yalnızca
 * kontroller görünürken saniyede bir güncellenir (gereksiz çizim yok).
 */
@UnstableApi
public class PlayerActivity extends AppCompatActivity {

    private static final int MAX_RECONNECTS = 3;
    private static final long RECONNECT_DELAY_MS = 2_000L;
    private static final long EPG_REFRESH_MS = 90_000L;
    private static final long HIDE_DELAY_MS = 4_500L;
    private static final long RAPID_TAP_WINDOW_MS = 700L;
    private static final long INTRO_SKIP_MS = 85_000L;

    private static final int PANEL_NONE = 0;
    private static final int PANEL_EPG = 1;
    private static final int PANEL_LIST = 2;

    /** Aynı yayını farklı biçimde denemek için (örn. .ts yerine .m3u8). */
    private static final class Variant {
        final String url;
        final String mime;

        Variant(String url, String mime) {
            this.url = url;
            this.mime = mime;
        }
    }

    // ---- görünümler
    private View playerRoot;
    private PlayerView playerView;
    private View controlsLayer;
    private View sidePanel;
    private ProgressBar progressBuffering;
    private TextView tvTitle;
    private TextView tvEpg;
    private TextView tvMessage;
    private TextView tvHud;
    private ImageView btnPlayPause;
    private ImageView btnPrev;
    private ImageView btnNext;
    private ImageView btnLast;
    private ImageView btnRew;
    private ImageView btnFwd;
    private ImageView btnFav;
    private ImageView btnEpg;
    private ImageView btnChannels;
    private ImageView btnSpeed;
    private ImageView btnSleep;
    private ImageView btnUnlock;
    private View liveBox;
    private View vodBox;
    private TextView tvEpgNow;
    private TextView tvEpgTime;
    private TextView tvEpgNext;
    private ProgressBar epgProgress;
    private TextView tvPos;
    private TextView tvDur;
    private SeekBar seekBar;
    private TextView tvPanelTitle;
    private TextView tvPanelEmpty;
    private RecyclerView rvPanel;

    // ---- durum
    private ExoPlayer player;
    private Account account;
    private StreamItem current;

    private final List<Variant> variants = new ArrayList<>();
    private int variantIndex = 0;
    private int reconnects = 0;
    private int resizeModeIndex = 0;
    private int heavyDropEvents = 0;
    private boolean dropWarned = false;

    private String qualityTag = "";
    private boolean controlsVisible = false;
    private boolean locked = false;
    private static final float UNLOCK_IDLE_ALPHA = 0.45f;
    private static final long UNLOCK_FADE_DELAY_MS = 3000L;
    /** Kilit simgesini sönükleştirir (gizlemez!); tek ve iptal edilebilir bir zamanlayıcı. */
    private final Runnable fadeUnlockRunnable = new Runnable() {
        @Override
        public void run() {
            if (locked) btnUnlock.animate().alpha(UNLOCK_IDLE_ALPHA).setDuration(300L).start();
        }
    };
    private boolean historyAdded = false;
    private DefaultTrackSelector trackSelector;
    private boolean audioOnly = false;
    private long lastSkipAt = 0L;
    private int lastSkipDir = 0;
    private boolean swipeSeeking = false;
    private long swipeTargetMs = 0L;
    private TextView btnSkip;
    private int skipMode = 0; // 0 yok, 1 girişi atla, 2 sonraki bölüm
    private boolean introDismissed = false;

    private final ActivityResultLauncher<String[]> pickSubtitle = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) loadExternalSubtitle(uri);
            });

    private final Runnable skipRunnable = new Runnable() {
        @Override
        public void run() {
            updateSkipButton();
            handler.postDelayed(this, 1000L);
        }
    };
    private boolean inPip = false;
    private boolean scrubbing = false;
    private int panelMode = PANEL_NONE;
    private int sleepMinutes = 0;
    private float speed = 1f;

    private List<EpgEntry> epgList = new ArrayList<>();
    private long lastEpgRequest = 0L;

    private final SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.ROOT);

    /** Kanal değiştirirken bağlantı havuzu yeniden kullanılsın diye paylaşılır. */
    private static OkHttpClient liveClient;
    private static OkHttpClient vodClient;

    /** Canlı: 30 sn okuma süresi (takılmayı çabuk anla). Film/dizi: 60 sn (sarma sonrası yavaş sunucuyu bekle). */
    private static synchronized OkHttpClient client(boolean vod) {
        if (vod) {
            if (vodClient == null) vodClient = buildClient(60);
            return vodClient;
        }
        if (liveClient == null) liveClient = buildClient(30);
        return liveClient;
    }

    private static OkHttpClient buildClient(int readSeconds) {
        return new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(readSeconds, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build();
    }

    private final Handler handler = new Handler(Looper.getMainLooper());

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

    private final Runnable hideRunnable = this::hideControls;
    private final Runnable hudHideRunnable = () -> tvHud.setVisibility(View.GONE);
    private final Runnable sleepRunnable = () -> {
        Toast.makeText(this, "Uyku zamanlayıcı doldu, kapatılıyor.", Toast.LENGTH_LONG).show();
        finish();
    };

    /** Kontroller görünürken saniyede bir: konum çubuğu / program ilerlemesi. */
    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!controlsVisible) return;
            updateProgressUi();
            handler.postDelayed(this, 1000L);
        }
    };

    private final Runnable epgRunnable = new Runnable() {
        @Override
        public void run() {
            requestEpg(false);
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
            progressBuffering.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
            if (state == Player.STATE_READY) {
                reconnects = 0;
                hideMessage();
                if (isLive()) updateModeUi(); // süresi belli çıkan «canlı» kayıtlarda sarma düğmeleri açılsın
                if (!historyAdded && current != null) {
                    // Yayın gerçekten açıldıysa «Son izlenenler»e yaz (hızlı kanal gezerken boşuna kayıt oluşmaz)
                    historyAdded = true;
                    HistoryStore.add(PlayerActivity.this, account.cacheKey(), current);
                }
            } else if (state == Player.STATE_ENDED) {
                onStreamEnded();
            }
            updatePlayIcon();
        }

        @Override
        public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
            updatePlayIcon();
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            updatePlayIcon();
        }

        @Override
        public void onVideoSizeChanged(VideoSize size) {
            int h = size.height;
            qualityTag = h >= 2000 ? "4K" : h >= 1400 ? "1440p" : h >= 1000 ? "1080p"
                    : h >= 700 ? "720p" : h > 0 ? h + "p" : "";
            refreshTitle();
        }
    };

    // ------------------------------------------------------------------ yaşam döngüsü

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Ui.allowCutout(getWindow());
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);
        Ui.hideSystemBars(getWindow());

        account = Account.load(this);
        current = PlaybackQueue.current();
        if (current == null) {
            Toast.makeText(this, "Oynatılacak yayın bulunamadı.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        playerRoot = findViewById(R.id.playerRoot);
        playerView = findViewById(R.id.playerView);
        controlsLayer = findViewById(R.id.controlsLayer);
        sidePanel = findViewById(R.id.sidePanel);
        progressBuffering = findViewById(R.id.progressBuffering);
        tvTitle = findViewById(R.id.tvPlayingTitle);
        tvEpg = findViewById(R.id.tvEpg);
        tvMessage = findViewById(R.id.tvMessage);
        tvHud = findViewById(R.id.tvHud);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnPrev = findViewById(R.id.btnPrev);
        btnNext = findViewById(R.id.btnNext);
        btnLast = findViewById(R.id.btnLast);
        btnSkip = findViewById(R.id.btnSkip);
        btnSkip.setOnClickListener(v -> onSkipClicked());
        btnRew = findViewById(R.id.btnRew);
        btnFwd = findViewById(R.id.btnFwd);
        btnFav = findViewById(R.id.btnFav);
        btnEpg = findViewById(R.id.btnEpg);
        btnChannels = findViewById(R.id.btnChannels);
        btnSpeed = findViewById(R.id.btnSpeed);
        btnSleep = findViewById(R.id.btnSleep);
        btnUnlock = findViewById(R.id.btnUnlock);
        liveBox = findViewById(R.id.liveBox);
        vodBox = findViewById(R.id.vodBox);
        tvEpgNow = findViewById(R.id.tvEpgNow);
        tvEpgTime = findViewById(R.id.tvEpgTime);
        tvEpgNext = findViewById(R.id.tvEpgNext);
        epgProgress = findViewById(R.id.epgProgress);
        tvPos = findViewById(R.id.tvPos);
        tvDur = findViewById(R.id.tvDur);
        seekBar = findViewById(R.id.seekBar);
        tvPanelTitle = findViewById(R.id.tvPanelTitle);
        tvPanelEmpty = findViewById(R.id.tvPanelEmpty);
        rvPanel = findViewById(R.id.rvPanel);

        // Video tam ekran kalır; yalnızca düğmeler çentik / kamera deliği altında kalmasın
        Ui.applySafeInsets(controlsLayer);
        Ui.applySafeInsets(sidePanel, false, true, true, true);
        // Güvenli alan boşluğu padding yerine margin olarak uygulanır (çentikli ekranda simge ezilmesin)
        final android.widget.FrameLayout.LayoutParams unlockLp =
                (android.widget.FrameLayout.LayoutParams) btnUnlock.getLayoutParams();
        final int unlockBaseLeft = unlockLp.leftMargin;
        final int unlockBaseBottom = unlockLp.bottomMargin;
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(btnUnlock, (v, insets) -> {
            androidx.core.graphics.Insets safe = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars()
                            | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            unlockLp.leftMargin = unlockBaseLeft + safe.left;
            unlockLp.bottomMargin = unlockBaseBottom + safe.bottom;
            v.setLayoutParams(unlockLp);
            return insets;
        });
        androidx.core.view.ViewCompat.requestApplyInsets(btnUnlock);

        rvPanel.setLayoutManager(new LinearLayoutManager(this));
        rvPanel.setHasFixedSize(true);

        setupButtons();
        setupSeekBar();

        setupGestures();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (locked) {
                    flash("Kilitli — kilit simgesine dokun veya ekrana basılı tut");
                    showUnlockButton();
                } else if (panelMode != PANEL_NONE) {
                    closePanel();
                } else if (controlsVisible && Ui.isTv(PlayerActivity.this)) {
                    hideControls(); // TV: Geri önce denetimleri gizler, ikinci basış listeye döner
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        showControls();
    }

    private void tip(View v, String text) {
        v.setContentDescription(text);
        TooltipCompat.setTooltipText(v, text);
    }

    private void setupButtons() {
        tip(findViewById(R.id.btnBack), "Geri");
        tip(btnPlayPause, "Oynat / Duraklat");
        tip(btnPrev, "Önceki");
        tip(btnNext, "Sonraki");
        tip(btnLast, "Son izlenen kanala dön");
        tip(btnRew, "10 sn geri");
        tip(btnFwd, "10 sn ileri");
        tip(btnFav, "Favori");
        tip(btnEpg, "Program rehberi");
        tip(btnChannels, "Kanal / bölüm listesi");
        tip(findViewById(R.id.btnExternal), "Harici oynatıcıda aç");
        tip(findViewById(R.id.btnPip), "Küçük pencere");
        tip(findViewById(R.id.btnAspect), "En-boy oranı");
        tip(findViewById(R.id.btnAudio), "Ses");
        tip(findViewById(R.id.btnSubs), "Altyazı");
        tip(findViewById(R.id.btnQuality), "Video kalitesi");
        tip(btnSpeed, "Oynatma hızı");
        tip(btnSleep, "Uyku zamanlayıcı");
        tip(findViewById(R.id.btnLock), "Ekranı kilitle");
        tip(btnUnlock, "Kilidi aç");
        tip(findViewById(R.id.btnClosePanel), "Kapat");

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        btnPlayPause.setOnClickListener(v -> {
            togglePlay();
            scheduleHide();
        });
        btnPrev.setOnClickListener(v -> zap(-1));
        btnNext.setOnClickListener(v -> zap(1));
        btnLast.setOnClickListener(v -> lastChannel());
        btnRew.setOnClickListener(v -> seekBy(-seekStepMs()));
        btnFwd.setOnClickListener(v -> seekBy(seekStepMs()));
        btnFav.setOnClickListener(v -> toggleFavorite());
        btnEpg.setOnClickListener(v -> openPanel(PANEL_EPG));
        btnChannels.setOnClickListener(v -> openPanel(PANEL_LIST));
        findViewById(R.id.btnExternal).setOnClickListener(v -> openExternalPlayer());
        View pipBtn = findViewById(R.id.btnPip);
        boolean pipOk = Build.VERSION.SDK_INT >= 26
                && getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE);
        pipBtn.setVisibility(pipOk ? View.VISIBLE : View.GONE);
        pipBtn.setOnClickListener(v -> enterPip());
        findViewById(R.id.btnAspect).setOnClickListener(v -> {
            resizeModeIndex = (resizeModeIndex + 1) % resizeModes.length;
            playerView.setResizeMode(resizeModes[resizeModeIndex]);
            flash("En-boy: " + resizeLabels[resizeModeIndex]);
            scheduleHide();
        });
        findViewById(R.id.btnAudio).setOnClickListener(v -> openTrackDialog(C.TRACK_TYPE_AUDIO, "Ses"));
        findViewById(R.id.btnSubs).setOnClickListener(v -> showSubtitleMenu());
        findViewById(R.id.btnQuality).setOnClickListener(v -> showQualityMenu());
        btnSpeed.setOnClickListener(v -> showSpeedDialog());
        btnSleep.setOnClickListener(v -> showSleepDialog());
        findViewById(R.id.btnLock).setOnClickListener(v -> setLocked(true));
        btnUnlock.setOnClickListener(v -> setLocked(false));
        findViewById(R.id.btnClosePanel).setOnClickListener(v -> closePanel());
    }

    private void setupSeekBar() {
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) tvPos.setText(formatTime(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                scrubbing = true;
                handler.removeCallbacks(hideRunnable);
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                scrubbing = false;
                if (player != null) player.seekTo(sb.getProgress());
                scheduleHide();
            }
        });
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
        Ui.hideSystemBars(getWindow());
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
            Ui.hideSystemBars(getWindow());
        }
    }

    // ------------------------------------------------------------------ oynatıcı kurulum / bitiş

    private void startPlayback() {
        if (player != null || current == null) return;

        OkHttpDataSource.Factory httpFactory = new OkHttpDataSource.Factory(client(current.kind != StreamItem.Kind.LIVE))
                .setUserAgent(Http.USER_AGENT);

        // Yalnızca cihazın kendi (donanım) çözücüleri; yazılım çözücü yalnızca donanım yoksa devreye girer
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
                .setEnableDecoderFallback(true);

        // Tampon profili (Ayarlar → Oynatma tamponu). Boyut sınırı sayesinde 4K'da bellek taşmaz.
        boolean live = current.kind == StreamItem.Kind.LIVE;
        int profile = Math.max(0, Math.min(3, Settings.bufferProfile(this)));
        boolean lowRam = Ui.isLowRam(this);
        if (profile == 3) profile = lowRam ? 0 : 1; // Otomatik: az belleği olan cihazda küçük tampon
        DefaultLoadControl.Builder lc = new DefaultLoadControl.Builder()
                .setPrioritizeTimeOverSizeThresholds(false); // bellek sınırı süreyi aşmasın (4K'da çökmeyi önler)
        if (live) {
            int[][] p = {{8_000, 30_000, 1_500, 3_000}, {15_000, 50_000, 2_500, 5_000}, {30_000, 90_000, 4_000, 8_000}};
            lc.setBufferDurationsMs(p[profile][0], p[profile][1], p[profile][2], p[profile][3])
                    .setBackBuffer(0, false);
        } else {
            int[][] p = {{15_000, 50_000, 1_500, 3_500}, {30_000, 90_000, 2_500, 5_000}, {50_000, 150_000, 4_000, 8_000}};
            int[] mb = {100, 150, 180};
            lc.setBufferDurationsMs(p[profile][0], p[profile][1], p[profile][2], p[profile][3])
                    .setTargetBufferBytes((lowRam ? Math.min(64, mb[profile]) : mb[profile]) * 1024 * 1024)
                    .setBackBuffer(30_000, true);
        }
        DefaultLoadControl loadControl = lc.build();

        trackSelector = new DefaultTrackSelector(this);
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
                .setMediaSourceFactory(new DefaultMediaSourceFactory(this).setDataSourceFactory(new DefaultDataSource.Factory(this, httpFactory)))
                .setTrackSelector(trackSelector)
                .setLoadControl(loadControl)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();

        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        // Hızlı sarma: en yakın anahtar kare (büyük 4K dosyalarda sarma anında; tam kare modu çok yavaş olabilir)
        player.setSeekParameters(Settings.fastSeek(this) ? SeekParameters.CLOSEST_SYNC : SeekParameters.EXACT);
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
        applySubtitleSize();
        if (speed != 1f) player.setPlaybackParameters(new PlaybackParameters(speed));

        loadCurrent();
    }

    private void stopPlayback() {
        saveResume();
        handler.removeCallbacks(retryRunnable);
        handler.removeCallbacks(epgRunnable);
        handler.removeCallbacks(skipRunnable);
        handler.removeCallbacks(tickRunnable);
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
        qualityTag = "";
        refreshTitle();
        epgList = new ArrayList<>();
        renderEpg();
        updateModeUi();
        introDismissed = false;
        skipMode = 0;
        btnSkip.setVisibility(View.GONE);
        handler.removeCallbacks(skipRunnable);
        handler.postDelayed(skipRunnable, 1000L);
        historyAdded = false;
        buildVariants(url);
        variantIndex = 0;
        reconnects = 0;
        hideMessage();
        handler.removeCallbacks(retryRunnable);
        playVariant(true);
        startEpgIfNeeded();
        if (panelMode == PANEL_EPG) fillEpgPanel();
    }

    private void buildVariants(String url) {
        variants.clear();
        int q = url.indexOf('?');
        String path = q >= 0 ? url.substring(0, q) : url;
        String query = q >= 0 ? url.substring(q) : "";
        String lowerPath = path.toLowerCase(Locale.ROOT);

        boolean xtreamTs = current.kind == StreamItem.Kind.LIVE && lowerPath.endsWith(".ts")
                && lowerPath.contains("/live/");
        if (xtreamTs && Settings.liveFormat(this) == 1) {
            // Ayarlarda HLS seçili: önce .m3u8, olmazsa .ts
            String hls = path.substring(0, path.length() - 3) + ".m3u8" + query;
            variants.add(new Variant(hls, MimeTypes.APPLICATION_M3U8));
            variants.add(new Variant(url, null));
            return;
        }

        if (lowerPath.endsWith(".m3u8")) {
            variants.add(new Variant(url, MimeTypes.APPLICATION_M3U8));
        } else {
            variants.add(new Variant(url, null));
        }

        if (current.kind == StreamItem.Kind.LIVE && !lowerPath.endsWith(".m3u8")) {
            if (xtreamTs) {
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
                        || error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED
                        // Film/dizide sarma sonrası sunucu geçici 4xx/5xx verebilir: konumu koruyarak yeniden dene
                        || (!isLive() && error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS);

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
        ResumeStore.markDone(this, resumeKey());
        if (current.kind == StreamItem.Kind.SERIES && PlaybackQueue.moveNoWrap()) {
            loadCurrent(); // sonraki bölüm
        }
    }


    // ------------------------------------------------------------------ kanal değiştirme

    /** Son izlenen kanala döner (iki kanal arasında gidip gelmek için). */
    private void lastChannel() {
        if (!PlaybackQueue.backToPrevious()) {
            flash("Önceki kanal yok");
            return;
        }
        saveResume();
        loadCurrent();
        scheduleHide();
    }

    private void zap(int delta) {
        if (!PlaybackQueue.move(delta)) return;
        saveResume();
        loadCurrent();
        scheduleHide();
    }

    private void refreshTitle() {
        if (current == null) return;
        tvTitle.setText(qualityTag.isEmpty() ? current.name : current.name + "   ·   " + qualityTag);
    }

    /** Film/dizi veya süresi bilinen, sarılabilir kayıt (M3U'da «canlı» sanılan filmler dahil). */
    private boolean canSeek() {
        if (!isLive()) return true;
        return player != null && !player.isCurrentMediaItemLive() && player.isCurrentMediaItemSeekable()
                && player.getDuration() != C.TIME_UNSET && player.getDuration() > 120_000L;
    }

    private long seekStepMs() {
        return Settings.seekStepSec(this) * 1000L;
    }

    private boolean isLive() {
        return current != null && current.kind == StreamItem.Kind.LIVE;
    }

    private boolean xtreamLive() {
        return isLive() && !current.hasDirectUrl() && account.isXtream() && account.hasXtreamCredentials();
    }

    /** Canlı / film / dizi türüne göre düğmeleri ve alt çubuğu ayarlar. */
    private void updateModeUi() {
        boolean live = isLive();
        boolean others = PlaybackQueue.hasOthers();
        btnPrev.setVisibility(others ? View.VISIBLE : View.GONE);
        btnNext.setVisibility(others ? View.VISIBLE : View.GONE);
        btnLast.setVisibility(live && PlaybackQueue.hasPrevious() ? View.VISIBLE : View.GONE);
        btnChannels.setVisibility(others ? View.VISIBLE : View.GONE);
        boolean seek = canSeek();
        btnRew.setVisibility(seek ? View.VISIBLE : View.GONE);
        btnFwd.setVisibility(seek ? View.VISIBLE : View.GONE);
        btnSpeed.setVisibility(seek ? View.VISIBLE : View.GONE);
        btnEpg.setVisibility(xtreamLive() ? View.VISIBLE : View.GONE);
        vodBox.setVisibility(seek ? View.VISIBLE : View.GONE);
        liveBox.setVisibility(live && !seek && xtreamLive() ? View.VISIBLE : View.GONE);
        updateFavIcon();
        updatePlayIcon();
    }

    private void updatePlayIcon() {
        if (player == null) return;
        boolean playing = player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED;
        btnPlayPause.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    private void togglePlay() {
        if (player == null) return;
        if (player.getPlaybackState() == Player.STATE_ENDED) {
            player.seekToDefaultPosition();
            player.prepare();
            player.setPlayWhenReady(true);
        } else {
            player.setPlayWhenReady(!player.getPlayWhenReady());
        }
        updatePlayIcon();
    }

    private void seekBy(long deltaMs) {
        if (player == null || !canSeek()) return;
        long dur = player.getDuration();
        long target = player.getCurrentPosition() + deltaMs;
        if (dur != C.TIME_UNSET && dur > 0) target = Math.min(target, dur - 1000L);
        player.seekTo(Math.max(0L, target));
        updateProgressUi();
        scheduleHide();
    }

    /** Çift dokunuş veya hemen ardından gelen dokunuşlar: ilgili tarafa sarar (YouTube tarzı art arda sarma). */
    private void skipTap(int dir) {
        if (!canSeek()) return;
        seekBy(dir * seekStepMs());
        lastSkipAt = SystemClock.uptimeMillis();
        lastSkipDir = dir;
        flash((dir < 0 ? "−" : "+") + (seekStepMs() / 1000) + " sn");
    }

    // ------------------------------------------------------------------ kontrol görünürlüğü

    private void onRootTap() {
        if (locked) {
            // Kilitliyken dokunuş simgeyi parlatır ve ipucu verir; simge hiçbir zaman kaybolmaz
            showUnlockButton();
            flash("Kilidi açmak için simgeye dokun veya ekrana basılı tut");
            return;
        }
        if (panelMode != PANEL_NONE) {
            closePanel();
            return;
        }
        if (controlsVisible) hideControls();
        else showControls();
    }

    private void showControls() {
        if (locked) return;
        controlsVisible = true;
        controlsLayer.setAlpha(0f);
        controlsLayer.setVisibility(View.VISIBLE);
        controlsLayer.animate().alpha(1f).setDuration(150L).start();
        updateProgressUi();
        handler.removeCallbacks(tickRunnable);
        handler.postDelayed(tickRunnable, 1000L);
        btnPlayPause.requestFocus();
        scheduleHide();
    }

    private void hideControls() {
        if (scrubbing) {
            scheduleHide();
            return;
        }
        controlsVisible = false;
        handler.removeCallbacks(hideRunnable);
        handler.removeCallbacks(tickRunnable);
        controlsLayer.animate().alpha(0f).setDuration(150L).withEndAction(() -> {
            if (!controlsVisible) controlsLayer.setVisibility(View.GONE);
        }).start();
    }

    private void scheduleHide() {
        handler.removeCallbacks(hideRunnable);
        if (controlsVisible && !scrubbing) {
            handler.postDelayed(hideRunnable, HIDE_DELAY_MS);
        }
    }

    /** Kilit simgesini tam parlaklıkta gösterir, birkaç sn sonra sönükleştirir (ama gizlemez). */
    private void showUnlockButton() {
        btnUnlock.animate().cancel();
        btnUnlock.setVisibility(View.VISIBLE);
        btnUnlock.setAlpha(1f);
        handler.removeCallbacks(fadeUnlockRunnable);
        handler.postDelayed(fadeUnlockRunnable, UNLOCK_FADE_DELAY_MS);
    }

    private void setLocked(boolean lock) {
        locked = lock;
        handler.removeCallbacks(fadeUnlockRunnable);
        if (lock) {
            panelMode = PANEL_NONE;
            sidePanel.setVisibility(View.GONE);
            controlsVisible = false;
            handler.removeCallbacks(hideRunnable);
            handler.removeCallbacks(tickRunnable);
            controlsLayer.setVisibility(View.GONE);
            showUnlockButton();
            btnUnlock.requestFocus();
            flash("Ekran kilitlendi");
        } else {
            btnUnlock.animate().cancel();
            btnUnlock.setAlpha(1f);
            btnUnlock.setVisibility(View.GONE);
            flash("Kilit açıldı");
            showControls();
        }
    }

    /** Kısa süreli bilgi balonu. */
    private void flash(String text) {
        tvHud.setText(text);
        tvHud.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hudHideRunnable);
        handler.postDelayed(hudHideRunnable, 1400L);
    }

    // ------------------------------------------------------------------ konum çubuğu / EPG ilerlemesi

    private void updateProgressUi() {
        if (player == null || current == null) return;
        if (isLive() && !canSeek()) {
            if (xtreamLive()) updateEpgProgress();
            return;
        }
        if (scrubbing) return;
        long dur = player.getDuration();
        long pos = player.getCurrentPosition();
        if (dur != C.TIME_UNSET && dur > 0) {
            seekBar.setMax((int) Math.min(dur, Integer.MAX_VALUE));
            seekBar.setProgress((int) Math.min(pos, Integer.MAX_VALUE));
            seekBar.setSecondaryProgress((int) Math.min(player.getBufferedPosition(), Integer.MAX_VALUE));
            tvDur.setText(formatTime(dur));
        }
        tvPos.setText(formatTime(pos));
    }

    private static String formatTime(long ms) {
        long s = Math.max(0L, ms / 1000L);
        long h = s / 3600L;
        long m = (s % 3600L) / 60L;
        long sec = s % 60L;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec)
                : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }

    // ------------------------------------------------------------------ EPG

    private void startEpgIfNeeded() {
        handler.removeCallbacks(epgRunnable);
        if (xtreamLive()) {
            handler.post(epgRunnable);
        }
    }

    private void requestEpg(boolean force) {
        if (!xtreamLive()) return;
        final StreamItem item = current;
        lastEpgRequest = System.currentTimeMillis();
        EpgRepository.load(account, item.id, force, list -> {
            if (isFinishing() || isDestroyed() || item != current) return; // kanal değişmişse eski cevabı at
            epgList = list;
            renderEpg();
            if (panelMode == PANEL_EPG) fillEpgPanel();
        });
    }

    private EpgEntry epgNow(long nowSec) {
        for (EpgEntry e : epgList) if (e.isNow(nowSec)) return e;
        return null;
    }

    private EpgEntry epgNext(long nowSec) {
        for (EpgEntry e : epgList) if (e.start > nowSec) return e;
        return null;
    }

    private void renderEpg() {
        long now = System.currentTimeMillis() / 1000L;
        EpgEntry cur = epgNow(now);
        EpgEntry nxt = epgNext(now);
        if (cur != null) {
            tvEpg.setText("Şimdi: " + cur.title);
            tvEpg.setVisibility(View.VISIBLE);
            tvEpgNow.setText(cur.title);
            tvEpgTime.setText(hm.format(new Date(cur.start * 1000L)) + " – " + hm.format(new Date(cur.end * 1000L)));
        } else if (nxt != null) {
            tvEpg.setText("Sonra: " + nxt.title);
            tvEpg.setVisibility(View.VISIBLE);
            tvEpgNow.setText("Program bilgisi yok");
            tvEpgTime.setText("");
        } else {
            tvEpg.setVisibility(View.GONE);
            tvEpgNow.setText("Program bilgisi yok");
            tvEpgTime.setText("");
        }
        tvEpgNext.setText(nxt != null
                ? "Sonra  " + hm.format(new Date(nxt.start * 1000L)) + "  " + nxt.title : "");
        epgProgress.setProgress(cur != null ? cur.progress(now) : 0);
    }

    /** Saniyelik hafif güncelleme; program bittiyse (en fazla 20 sn'de bir) yeniler. */
    private void updateEpgProgress() {
        long now = System.currentTimeMillis() / 1000L;
        EpgEntry cur = epgNow(now);
        if (cur != null) {
            epgProgress.setProgress(cur.progress(now));
        } else if (!epgList.isEmpty() || System.currentTimeMillis() - lastEpgRequest > 20_000L) {
            if (System.currentTimeMillis() - lastEpgRequest > 20_000L) requestEpg(true);
            renderEpg();
        }
    }

    // ------------------------------------------------------------------ yan paneller

    private static final class Row {
        final String time;
        final String title;
        final String sub;
        final String icon;
        final boolean current;
        final int index;

        Row(String time, String title, String sub, String icon, boolean current, int index) {
            this.time = time;
            this.title = title;
            this.sub = sub;
            this.icon = icon;
            this.current = current;
            this.index = index;
        }
    }

    private final class PanelAdapter extends RecyclerView.Adapter<PanelAdapter.VH> {
        private final List<Row> rows;          // EPG listesi için
        private final List<StreamItem> items;  // kanal/bölüm listesi için (satırlar bind'de üretilir)
        private final int currentIndex;
        private final boolean clickable;

        PanelAdapter(List<Row> rows, boolean clickable) {
            this.rows = rows;
            this.items = null;
            this.currentIndex = -1;
            this.clickable = clickable;
        }

        PanelAdapter(List<StreamItem> items, int currentIndex) {
            this.rows = null;
            this.items = items;
            this.currentIndex = currentIndex;
            this.clickable = true;
        }

        private Row rowAt(int position) {
            if (rows != null) return rows.get(position);
            StreamItem it = items.get(position);
            return new Row("", it.name, "", it.icon, position == currentIndex, position);
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_panel_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            final Row r = rowAt(position);
            h.root.setBackgroundResource(r.current ? R.drawable.bg_row_current : R.drawable.bg_row);
            h.title.setText(r.title);
            h.time.setVisibility(r.time.isEmpty() ? View.GONE : View.VISIBLE);
            h.time.setText(r.time);
            h.sub.setVisibility(r.sub.isEmpty() ? View.GONE : View.VISIBLE);
            h.sub.setText(r.sub);
            if (clickable) {
                h.logo.setVisibility(View.VISIBLE);
                if (r.icon != null && !r.icon.isEmpty()) {
                    Glide.with(h.logo).load(r.icon).override(72, 72).into(h.logo);
                } else {
                    Glide.with(h.logo).clear(h.logo);
                    h.logo.setImageDrawable(null);
                }
                h.root.setOnClickListener(v -> {
                    if (PlaybackQueue.jump(r.index)) {
                        saveResume();
                        loadCurrent();
                        closePanel();
                    }
                });
            } else {
                h.logo.setVisibility(View.GONE);
                h.root.setOnClickListener(null);
                h.root.setClickable(false);
            }
        }

        @Override
        public void onViewRecycled(@NonNull VH h) {
            Glide.with(h.logo).clear(h.logo);
        }

        @Override
        public int getItemCount() {
            return rows != null ? rows.size() : items.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final View root;
            final ImageView logo;
            final TextView time;
            final TextView title;
            final TextView sub;

            VH(@NonNull View v) {
                super(v);
                root = v.findViewById(R.id.rowRoot);
                logo = v.findViewById(R.id.ivRowLogo);
                time = v.findViewById(R.id.tvRowTime);
                title = v.findViewById(R.id.tvRowTitle);
                sub = v.findViewById(R.id.tvRowSub);
            }
        }
    }

    private void openPanel(int mode) {
        panelMode = mode;
        handler.removeCallbacks(hideRunnable);
        sidePanel.setVisibility(View.VISIBLE);
        if (mode == PANEL_EPG) {
            tvPanelTitle.setText("Program rehberi");
            fillEpgPanel();
            requestEpg(false);
        } else {
            fillListPanel();
        }
    }

    private void closePanel() {
        panelMode = PANEL_NONE;
        sidePanel.setVisibility(View.GONE);
        if (controlsVisible) scheduleHide();
    }

    private void fillEpgPanel() {
        long now = System.currentTimeMillis() / 1000L;
        List<Row> rows = new ArrayList<>();
        for (EpgEntry e : epgList) {
            String time = hm.format(new Date(e.start * 1000L)) + " – " + hm.format(new Date(e.end * 1000L));
            if (e.isNow(now)) time = "ŞİMDİ  " + time;
            rows.add(new Row(time, e.title, e.desc == null ? "" : e.desc, null, e.isNow(now), -1));
        }
        rvPanel.setAdapter(new PanelAdapter(rows, false));
        tvPanelEmpty.setText("Bu kanal için program bilgisi bulunamadı.");
        tvPanelEmpty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void fillListPanel() {
        List<StreamItem> items = PlaybackQueue.snapshot();
        int cur = PlaybackQueue.index();
        tvPanelTitle.setText(isLive() ? "Kanallar (" + items.size() + ")" : "Bölümler (" + items.size() + ")");
        rvPanel.setAdapter(new PanelAdapter(items, cur));
        tvPanelEmpty.setVisibility(View.GONE);
        ((LinearLayoutManager) rvPanel.getLayoutManager()).scrollToPositionWithOffset(Math.max(0, cur - 2), 0);
    }

    // ------------------------------------------------------------------ favori, hız, uyku, ses/altyazı

    private void updateFavIcon() {
        boolean fav = current != null && Repository.get(this).getFavorites().contains(current);
        btnFav.setImageResource(fav ? R.drawable.ic_favorite : R.drawable.ic_favorite_border);
        btnFav.setColorFilter(fav ? 0xFFE0687A : 0xFFFFFFFF);
    }

    private void toggleFavorite() {
        if (current == null) return;
        boolean now = Repository.get(this).getFavorites().toggle(current);
        updateFavIcon();
        flash(now ? "Favorilere eklendi" : "Favorilerden çıkarıldı");
        scheduleHide();
    }

    private void showSpeedDialog() {
        final float[] values = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
        final String[] labels = {"0.5x", "0.75x", "1x (normal)", "1.25x", "1.5x", "2x"};
        int checked = 2;
        for (int i = 0; i < values.length; i++) if (values[i] == speed) checked = i;
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Oynatma hızı")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    speed = values[which];
                    if (player != null) player.setPlaybackParameters(new PlaybackParameters(speed));
                    btnSpeed.setColorFilter(speed == 1f ? 0xFFFFFFFF : 0xFFFF9F1C);
                    flash("Hız: " + labels[which].split(" ")[0]);
                    dialog.dismiss();
                })
                .create();
        Ui.show(d);
        scheduleHide();
    }

    private void showSleepDialog() {
        final int[] mins = {0, 15, 30, 60, 90};
        final String[] labels = {"Kapalı", "15 dakika", "30 dakika", "1 saat", "1,5 saat"};
        int checked = 0;
        for (int i = 0; i < mins.length; i++) if (mins[i] == sleepMinutes) checked = i;
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Uyku zamanlayıcı")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    sleepMinutes = mins[which];
                    handler.removeCallbacks(sleepRunnable);
                    if (sleepMinutes > 0) {
                        handler.postDelayed(sleepRunnable, sleepMinutes * 60_000L);
                        flash("Uyku zamanlayıcı: " + labels[which]);
                    } else {
                        flash("Uyku zamanlayıcı kapatıldı");
                    }
                    btnSleep.setColorFilter(sleepMinutes > 0 ? 0xFFFF9F1C : 0xFFFFFFFF);
                    dialog.dismiss();
                })
                .create();
        Ui.show(d);
        scheduleHide();
    }

    private void showSubtitleMenu() {
        if (player == null) return;
        final String[] sizes = {"Küçük", "Normal", "Büyük", "Çok büyük"};
        final String[] items = {
                "Yayındaki altyazıyı seç",
                "Altyazı dosyası ekle (.srt / .vtt)…",
                "Altyazı boyutu: " + sizes[Math.max(0, Math.min(3, Settings.subtitleSize(this)))]
        };
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Altyazı")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        openTrackDialog(C.TRACK_TYPE_TEXT, "Altyazı");
                    } else if (which == 1) {
                        pickSubtitle.launch(new String[]{"*/*"});
                    } else {
                        int next = (Settings.subtitleSize(this) + 1) % sizes.length;
                        Settings.setSubtitleSize(this, next);
                        applySubtitleSize();
                        flash("Altyazı boyutu: " + sizes[next]);
                    }
                })
                .create();
        Ui.show(d);
        scheduleHide();
    }

    private void showQualityMenu() {
        if (player == null) return;
        final String[] items = {
                "Video kalitesi seç",
                audioOnly ? "Yalnızca ses modunu kapat" : "Yalnızca ses modunu aç (görüntü kapalı, veri ve pil tasarrufu)"
        };
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Görüntü")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        openTrackDialog(C.TRACK_TYPE_VIDEO, "Video kalitesi");
                    } else {
                        setAudioOnly(!audioOnly);
                    }
                })
                .create();
        Ui.show(d);
        scheduleHide();
    }

    private void setAudioOnly(boolean on) {
        if (trackSelector == null) return;
        audioOnly = on;
        trackSelector.setParameters(trackSelector.buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, on));
        flash(on ? "Yalnızca ses modu açık" : "Görüntü açıldı");
    }

    private void applySubtitleSize() {
        SubtitleView sv = playerView.getSubtitleView();
        if (sv == null) return;
        float[] factor = {0.8f, 1f, 1.35f, 1.8f};
        sv.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION
                * factor[Math.max(0, Math.min(3, Settings.subtitleSize(this)))]);
    }

    /** Seçilen .srt/.vtt/.ass dosyasını geçerli filme ekler; konum korunur. */
    private void loadExternalSubtitle(Uri uri) {
        if (player == null) return;
        MediaItem cur = player.getCurrentMediaItem();
        if (cur == null) return;
        String name = String.valueOf(uri.getLastPathSegment()).toLowerCase(Locale.ROOT);
        String mime = name.endsWith(".vtt") ? MimeTypes.TEXT_VTT
                : (name.endsWith(".ass") || name.endsWith(".ssa")) ? MimeTypes.TEXT_SSA
                : MimeTypes.APPLICATION_SUBRIP;
        MediaItem.SubtitleConfiguration sub = new MediaItem.SubtitleConfiguration.Builder(uri)
                .setMimeType(mime)
                .setLanguage("tr")
                .setLabel("Harici altyazı")
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build();
        long pos = player.getCurrentPosition();
        boolean play = player.getPlayWhenReady();
        player.setMediaItem(cur.buildUpon().setSubtitleConfigurations(Collections.singletonList(sub)).build(), pos);
        player.prepare();
        player.setPlayWhenReady(play);
        flash("Altyazı yüklendi");
    }

    // ------------------------------------------------------------------ giriş atla / sonraki bölüm

    private void updateSkipButton() {
        if (btnSkip == null) return;
        int mode = 0;
        if (player != null && current != null && !locked && !inPip && current.kind == StreamItem.Kind.SERIES) {
            long dur = player.getDuration();
            long pos = player.getCurrentPosition();
            if (dur != C.TIME_UNSET && dur > 0) {
                if (PlaybackQueue.hasNextNoWrap() && dur - pos <= 25_000L && pos > dur / 2) {
                    mode = 2;
                } else if (!introDismissed && dur > 8 * 60_000L && pos >= 8_000L && pos < 4 * 60_000L) {
                    mode = 1;
                }
            }
        }
        if (mode != skipMode) {
            skipMode = mode;
            btnSkip.setText(mode == 2 ? "Sonraki bölüm  ⏭" : "Girişi atla  ⏭");
            btnSkip.setVisibility(mode == 0 ? View.GONE : View.VISIBLE);
        }
    }

    private void onSkipClicked() {
        if (skipMode == 2) {
            ResumeStore.markDone(this, resumeKey());
            if (PlaybackQueue.moveNoWrap()) loadCurrent();
        } else if (skipMode == 1) {
            introDismissed = true;
            seekBy(INTRO_SKIP_MS);
            skipMode = 0;
            btnSkip.setVisibility(View.GONE);
        }
    }

    private void openTrackDialog(int type, String label) {
        if (player == null) return;
        if (!player.getCurrentTracks().containsType(type)) {
            flash("Bu yayında seçilebilir " + label.toLowerCase(new Locale("tr")) + " yok");
            return;
        }
        Ui.show(new TrackSelectionDialogBuilder(this, label, player, type).build());
        scheduleHide();
    }

    // ------------------------------------------------------------------ dokunma hareketleri

    private float volumeAcc = 0f;
    private String numBuf = "";
    private final Runnable numRunnable = () -> {
        int n = 0;
        try {
            n = Integer.parseInt(numBuf);
        } catch (NumberFormatException ignored) {
        }
        numBuf = "";
        if (n >= 1 && PlaybackQueue.jump(n - 1)) {
            saveResume();
            loadCurrent();
        } else {
            flash("Kanal bulunamadı");
        }
    };

    /** Tek dokunuş: kontroller. Çift dokunuş: ±10 sn. Sol yarıda dikey kaydırma: parlaklık, sağ yarıda: ses. */
    private void setupGestures() {
        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                // Çift dokunuştan hemen sonraki tek dokunuşlar da sarmaya devam eder
                if (locked || !canSeek() || lastSkipDir == 0) return false;
                if (SystemClock.uptimeMillis() - lastSkipAt > RAPID_TAP_WINDOW_MS) return false;
                int dir = e.getX() < playerRoot.getWidth() / 2f ? -1 : 1;
                if (dir != lastSkipDir) return false;
                skipTap(dir);
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                // Art arda sarma sırasında denetimleri açıp kapatma
                if (SystemClock.uptimeMillis() - lastSkipAt < 900L) return true;
                onRootTap();
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (locked) setLocked(false);
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (locked || !canSeek()) return false;
                boolean left = e.getX() < playerRoot.getWidth() / 2f;
                skipTap(left ? -1 : 1);
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (locked || e1 == null || panelMode != PANEL_NONE) return false;
                if (Math.abs(dy) < Math.abs(dx)) {
                    // Yana kaydırma: filmde/dizide sar (bırakınca uygulanır)
                    if (!canSeek() || player == null) return false;
                    long dur = player.getDuration();
                    if (dur == C.TIME_UNSET || dur <= 0) return false;
                    if (!swipeSeeking) {
                        swipeSeeking = true;
                        swipeTargetMs = player.getCurrentPosition();
                    }
                    float w = Math.max(1f, playerRoot.getWidth());
                    long range = Math.min(180_000L, Math.max(60_000L, dur / 10L)); // ekran genişliği ≈ 1–3 dk
                    long before = player.getCurrentPosition();
                    swipeTargetMs = Math.max(0L, Math.min(dur - 1000L, swipeTargetMs - (long) (dx / w * range)));
                    long delta = swipeTargetMs - before;
                    flash(formatTime(swipeTargetMs) + "  (" + (delta < 0 ? "−" : "+") + Math.abs(delta / 1000) + " sn)");
                    return true;
                }
                float h = Math.max(1f, playerRoot.getHeight());
                if (e1.getX() < playerRoot.getWidth() / 2f) {
                    adjustBrightness(dy / (h * 0.8f));
                } else {
                    adjustVolume(dy / (h * 0.8f));
                }
                return true;
            }
        });
        playerRoot.setOnTouchListener((v, e) -> {
            gd.onTouchEvent(e);
            int act = e.getActionMasked();
            if ((act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) && swipeSeeking) {
                swipeSeeking = false;
                if (player != null && act == MotionEvent.ACTION_UP) {
                    player.seekTo(swipeTargetMs); // kaydırma bırakılınca tek seferde sar
                    updateProgressUi();
                }
            }
            return true;
        });
    }

    private void adjustBrightness(float delta) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        float cur = lp.screenBrightness < 0 ? 0.5f : lp.screenBrightness;
        lp.screenBrightness = Math.max(0.02f, Math.min(1f, cur + delta));
        getWindow().setAttributes(lp);
        flash("Parlaklık %" + Math.round(lp.screenBrightness * 100));
    }

    private void adjustVolume(float delta) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        volumeAcc += delta * max;
        int step = (int) volumeAcc;
        if (step != 0) {
            volumeAcc -= step;
            int v = Math.max(0, Math.min(max, am.getStreamVolume(AudioManager.STREAM_MUSIC) + step));
            am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
        }
        flash("Ses %" + Math.round(am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max));
    }

    /** Kumandadan rakamla kanal numarasına git (1 = listedeki ilk kanal). */
    private void appendDigit(int d) {
        if (numBuf.length() >= 4) numBuf = "";
        numBuf += d;
        flash("Kanal " + numBuf);
        handler.removeCallbacks(numRunnable);
        handler.postDelayed(numRunnable, 1800L);
    }

    // ------------------------------------------------------------------ klavye / kumanda

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int k = event.getKeyCode();
        if (skipMode != 0 && !locked && !controlsVisible
                    && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER)) {
                onSkipClicked(); // kumandada OK: «Girişi atla / Sonraki bölüm»
                return true;
            }
                boolean down = event.getAction() == KeyEvent.ACTION_DOWN;

        if (locked) {
            if (down && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER)) {
                setLocked(false);
            }
            if (k == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event); // geri: kilit uyarısı
            return true; // diğer tuşlar yutulur
        }

        if (down && playerView != null) {
            if (k == KeyEvent.KEYCODE_LAST_CHANNEL) {
                if (isLive()) lastChannel();
                return true;
            }
            if (k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_PAGE_UP) {
                zap(1);
                return true;
            }
            if (k == KeyEvent.KEYCODE_CHANNEL_DOWN || k == KeyEvent.KEYCODE_PAGE_DOWN) {
                zap(-1);
                return true;
            }
            if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                togglePlay();
                return true;
            }
            if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9 && PlaybackQueue.size() > 1) {
                appendDigit(k - KeyEvent.KEYCODE_0);
                return true;
            }
            if (panelMode == PANEL_NONE && !controlsVisible) {
                if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
                    showControls();
                    return true;
                }
                if (isLive() && k == KeyEvent.KEYCODE_DPAD_UP) {
                    zap(-1);
                    return true;
                }
                if (isLive() && k == KeyEvent.KEYCODE_DPAD_DOWN) {
                    zap(1);
                    return true;
                }
                if (canSeek() && k == KeyEvent.KEYCODE_DPAD_LEFT) {
                    seekBy(-seekStepMs());
                    flash("−" + (seekStepMs() / 1000) + " sn");
                    return true;
                }
                if (canSeek() && k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    seekBy(seekStepMs());
                    flash("+" + (seekStepMs() / 1000) + " sn");
                    return true;
                }
                if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                        || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    showControls();
                    return true;
                }
            } else if (controlsVisible) {
                scheduleHide(); // kumandada gezinirken kontroller kaybolmasın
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
        if (pos >= dur - 30_000L) {
            ResumeStore.markDone(this, resumeKey());      // sona kadar izlendi
        } else if (pos > 10_000L) {
            ResumeStore.put(this, resumeKey(), pos);      // kaldığın yer
        }
        // pos <= 10 sn: yeni açıldı; önceki kaydı silme (yarım kalan ilerleme kaybolmasın)
    }

    // ------------------------------------------------------------------ küçük pencere (Picture-in-Picture)

    private void enterPip() {
        if (Build.VERSION.SDK_INT < 26 || player == null || locked) return;
        try {
            int w = 16;
            int h = 9;
            androidx.media3.common.VideoSize vs = player.getVideoSize();
            if (vs.width > 0 && vs.height > 0) {
                // Android'in kabul ettiği en-boy sınırları içinde tut (0,42 – 2,39)
                float ratio = (float) vs.width / vs.height;
                ratio = Math.max(0.42f, Math.min(2.39f, ratio));
                w = Math.round(ratio * 1000);
                h = 1000;
            }
            enterPictureInPictureMode(new PictureInPictureParams.Builder()
                    .setAspectRatio(new Rational(w, h)).build());
        } catch (IllegalStateException | IllegalArgumentException ignored) {
            // cihaz/ayar izin vermiyorsa sessizce vazgeç
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        // Ana ekrana basılınca oynatma küçük pencerede sürsün (yalnızca oynarken)
        if (player != null && player.isPlaying() && !isFinishing()) {
            enterPip();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        inPip = isInPictureInPictureMode;
        if (inPip) {
            if (controlsVisible) hideControls();
            if (panelMode != PANEL_NONE) closePanel();
            controlsLayer.setVisibility(View.GONE);
        }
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


    // ------------------------------------------------------------------ mesajlar

    private void showMessage(String text) {
        tvMessage.setText(text);
        tvMessage.setVisibility(View.VISIBLE);
    }

    private void hideMessage() {
        tvMessage.setVisibility(View.GONE);
    }
}
