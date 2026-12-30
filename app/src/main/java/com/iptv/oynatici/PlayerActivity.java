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
    private AlertDialog pinDialog;
    private final Runnable hideZap = () -> {
        View b = findViewById(R.id.zapBanner);
        if (b != null) b.setVisibility(View.GONE);
    };
    static boolean pipActive = false;       // küçük pencere açıkken liste ikinci yayın başlatmasın
    private boolean returnToPreview = false; // önizlemeden açıldı: dönüşte oynatıcı iade edilir
    private boolean adopting = false;        // önizlemeden devralınan yayın yeniden başlatılmaz
    private android.media.audiofx.LoudnessEnhancer booster;
    private static final String[] BOOST_NAMES = {"Kapalı", "Orta", "Yüksek", "Çok yüksek"};
    private static final int[] BOOST_GAIN_MB = {0, 600, 1200, 1800};
    private CastHelper castHelper;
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
    private boolean inPip = false;
    private boolean scrubbing = false;
    private int panelMode = PANEL_NONE;
    private int sleepMinutes = 0;
    private float speed = 1f;

    private List<EpgEntry> epgList = new ArrayList<>();
    private long lastEpgRequest = 0L;

    private final SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.ROOT);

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
        returnToPreview = false;
        PreviewHandoff.requestStop();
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

    private final AnalyticsListener dropListener = new AnalyticsListener() {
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
    };

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlayerError(PlaybackException error) {
            handleError(error);
        }

        @Override
        public void onPlaybackStateChanged(int state) {
            progressBuffering.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
            handler.removeCallbacks(stallRunnable);
            if (state == Player.STATE_BUFFERING && current != null && isLive()) {
                handler.postDelayed(stallRunnable, 20_000L);
            }
            if (state == Player.STATE_READY) {
                reconnects = 0;
                hideMessage();
                if (!historyAdded && current != null && !isCatchUp()) {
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
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(ThemeColor.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Ui.allowCutout(getWindow());
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);
        Ui.hideSystemBars(getWindow());

        account = Account.load(this);
        current = PlaybackQueue.current();
        returnToPreview = PreviewHandoff.consumeReturnWanted();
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

        resizeModeIndex = Math.max(0, Math.min(resizeModes.length - 1, Settings.resizeMode(this)));
        playerView.setResizeMode(resizeModes[resizeModeIndex]);

        setupButtons();
        setupSeekBar();

        setupGestures();

        castHelper = CastHelper.create(this, findViewById(R.id.btnPip), new CastHelper.Listener() {
            @Override
            public void onCastConnected() {
                if (player == null || current == null) return;
                saveResume(); // TV, telefonda kalınan yerden sürsün
                castCurrent();
            }

            @Override
            public void onCastDisconnected(long positionMs) {
                if (player == null || current == null) return;
                if (!isLive() && !isCatchUp() && positionMs > 10_000L) {
                    ResumeStore.put(PlayerActivity.this, resumeKey(), positionMs);
                }
                hideMessage();
                playVariant(true);
            }
        });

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
        tip(btnRew, seekMs() / 1000 + " sn geri");
        tip(btnFwd, seekMs() / 1000 + " sn ileri");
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
        btnRew.setOnClickListener(v -> {
            seekBy(-seekMs());
            flash("−" + seekMs() / 1000 + " sn");
        });
        btnFwd.setOnClickListener(v -> {
            seekBy(seekMs());
            flash("+" + seekMs() / 1000 + " sn");
        });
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
            Settings.setResizeMode(this, resizeModeIndex);
            flash("En-boy: " + resizeLabels[resizeModeIndex]);
            scheduleHide();
        });
        findViewById(R.id.btnAudio).setOnClickListener(v -> showAudioMenu());
        findViewById(R.id.btnSubs).setOnClickListener(v -> openTrackDialog(C.TRACK_TYPE_TEXT, "Altyazı"));
        findViewById(R.id.btnQuality).setOnClickListener(v -> openTrackDialog(C.TRACK_TYPE_VIDEO, "Video kalitesi"));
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
        if (castHelper != null) castHelper.register();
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
        if (castHelper != null) castHelper.unregister();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        if (pinDialog != null) {
            pinDialog.setOnDismissListener(null);
            pinDialog.dismiss();
        }
        if (inPip) pipActive = false;
        if (playerView != null) playerView.setPlayer(null);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            Ui.hideSystemBars(getWindow());
        }
    }

    // ------------------------------------------------------------------ oynatıcı kurulum / bitiş

    /** Canlı yayın hata vermeden tamponlamada takılırsa yeniden bağlanır. */
    private final Runnable stallRunnable = new Runnable() {
        @Override
        public void run() {
            if (player == null || player.getPlaybackState() != Player.STATE_BUFFERING
                    || !player.getPlayWhenReady() || reconnects >= MAX_RECONNECTS) return;
            reconnects++;
            showMessage("Yayın takıldı, yeniden bağlanılıyor (" + reconnects + "/" + MAX_RECONNECTS + ")...");
            player.stop();
            player.seekToDefaultPosition();
            player.prepare();
        }
    };

    private void startPlayback() {
        if (player != null || current == null) return;
        if (adoptPreviewPlayer()) return;

        OkHttpDataSource.Factory httpFactory = new OkHttpDataSource.Factory(HttpClients.get())
                .setUserAgent(Http.userAgent);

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
        player.addAnalyticsListener(dropListener);
        playerView.setPlayer(player);
        applyBoost();
        if (speed != 1f) player.setPlaybackParameters(new PlaybackParameters(speed));

        loadCurrent();
    }

    private boolean adoptPreviewPlayer() {
        ExoPlayer running = PreviewHandoff.take(current);
        if (running == null) return false;
        player = running;
        adopting = true;
        player.setWakeMode(C.WAKE_MODE_NETWORK);
        player.setTrackSelectionParameters(player.getTrackSelectionParameters()
                .buildUpon().clearVideoSizeConstraints().build()); // önizlemedeki 720p sınırı kalksın
        player.addListener(playerListener);
        player.addAnalyticsListener(dropListener);
        playerView.setPlayer(player);
        applyBoost();
        loadCurrent();
        return true;
    }

    /** Devralınan oynatıcı zaten çalıyor: yalnızca ekrandaki durumu eşitle. */
    private void continueAdopted() {
        adopting = false;
        MediaItem playing = player.getCurrentMediaItem();
        if (playing != null && playing.localConfiguration != null) {
            for (int i = 0; i < variants.size(); i++) {
                if (variants.get(i).url.equals(playing.localConfiguration.uri.toString())) variantIndex = i;
            }
        }
        player.setPlayWhenReady(true);
        playerListener.onVideoSizeChanged(player.getVideoSize());
        boolean ready = player.getPlaybackState() == Player.STATE_READY;
        progressBuffering.setVisibility(ready ? View.GONE : View.VISIBLE);
        if (ready) {
            historyAdded = true;
            HistoryStore.add(this, account.cacheKey(), current);
        }
        updatePlayIcon();
    }

    @Override
    public void finish() {
        handBackToPreview();
        super.finish();
    }

    /** Canlı yayın çalıyorsa oynatıcıyı kapatmadan küçük önizlemeye iade et. */
    private void handBackToPreview() {
        if (!returnToPreview || inPip || player == null || !isLive() || casting()
                || !PreviewHandoff.healthy(player)) return;
        returnToPreview = false;
        handler.removeCallbacks(retryRunnable);
        player.removeListener(playerListener);
        player.removeAnalyticsListener(dropListener);
        releaseBoost();
        PreviewHandoff.give(player, current);
        player = null;
    }

    private void stopPlayback() {
        if (casting() && current != null && !isLive() && !isCatchUp() && castHelper.position() > 10_000L) {
            ResumeStore.put(this, resumeKey(), castHelper.position());
        }
        saveResume();
        handler.removeCallbacks(stallRunnable);
        handler.removeCallbacks(retryRunnable);
        handler.removeCallbacks(epgRunnable);
        handler.removeCallbacks(tickRunnable);
        if (player != null) {
            player.removeListener(playerListener);
            playerView.setPlayer(null);
            releaseBoost();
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

        if (ChildMode.blocks(this, current)) {
            Toast.makeText(this, "Bu içerik çocuk modunda kapalı.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        if (pinDialog != null) {
            pinDialog.setOnDismissListener(null);
            pinDialog.dismiss();
            pinDialog = null;
        }
        if (LockStore.blocked(this, current)) {
            // Kanal değiştirme, liste, rakamla geçiş ve «Devam et» hep buradan geçer
            handler.removeCallbacks(retryRunnable);
            player.stop();
            player.clearMediaItems();
            refreshTitle();
            final StreamItem wanted = current;
            pinDialog = LockStore.ask(this, () -> {
                LockStore.unlock(this, wanted);
                loadCurrent();
            }, this::finish);
            return;
        }

        heavyDropEvents = 0;
        dropWarned = false;
        qualityTag = "";
        refreshTitle();
        epgList = new ArrayList<>();
        renderEpg();
        updateModeUi();
        historyAdded = false;
        buildVariants(url);
        variantIndex = 0;
        reconnects = 0;
        hideMessage();
        handler.removeCallbacks(retryRunnable);
        if (adopting) continueAdopted();
        else if (casting()) castCurrent();
        else playVariant(true);
        startEpgIfNeeded();
        if (isLive() && !controlsVisible && !inPip) showZapBanner();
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

    private boolean casting() {
        return castHelper != null && castHelper.isConnected();
    }

    /** Geçerli yayını TV'ye gönderir; telefondaki oynatma durur (tek bağlantı hakkı boşa harcanmasın). */
    private void castCurrent() {
        handler.removeCallbacks(retryRunnable);
        player.stop();
        player.clearMediaItems();
        long start = isLive() || isCatchUp() ? 0L : ResumeStore.get(this, resumeKey());
        castHelper.load(current.resolvePlayUrl(account.host, account.user, account.pass),
                current.name, isLive(), start);
        showMessage("Chromecast'te oynatılıyor");
        if (!isCatchUp()) HistoryStore.add(this, account.cacheKey(), current);
    }

    private void playVariant(boolean allowResume) {
        if (player == null || variantIndex >= variants.size()) return;
        Variant v = variants.get(variantIndex);

        MediaItem.Builder b = new MediaItem.Builder().setUri(Uri.parse(v.url));
        if (v.mime != null) {
            b.setMimeType(v.mime);
        }

        long start = C.TIME_UNSET;
        if (allowResume && current.kind != StreamItem.Kind.LIVE && !isCatchUp()) {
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
        if (isCatchUp()) return;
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
        btnRew.setVisibility(live ? View.GONE : View.VISIBLE);
        btnFwd.setVisibility(live ? View.GONE : View.VISIBLE);
        btnSpeed.setVisibility(live ? View.GONE : View.VISIBLE);
        btnEpg.setVisibility(xtreamLive() ? View.VISIBLE : View.GONE);
        vodBox.setVisibility(live ? View.GONE : View.VISIBLE);
        liveBox.setVisibility(live && xtreamLive() ? View.VISIBLE : View.GONE);
        // Xtream bölümleri favori listesinde gösterilemez (liste yalnızca dizileri içerir): kalbi gizle
        btnFav.setVisibility(isCatchUp() || (current.kind == StreamItem.Kind.SERIES && current.hasDirectUrl()
                && (account.isXtream() || current.id.startsWith("ep:"))) ? View.GONE : View.VISIBLE);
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
        if (casting()) {
            castHelper.togglePlay();
            return;
        }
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
        if (player == null || isLive()) return;
        long dur = player.getDuration();
        long target = player.getCurrentPosition() + deltaMs;
        if (dur != C.TIME_UNSET && dur > 0) target = Math.min(target, dur - 1000L);
        player.seekTo(Math.max(0L, target));
        updateProgressUi();
        scheduleHide();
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

    private void showZapBanner() {
        ((TextView) findViewById(R.id.zapTitle))
                .setText((PlaybackQueue.index() + 1) + "   " + current.name);
        ImageView logo = findViewById(R.id.zapLogo);
        Glide.with(this).load(current.icon).into(logo);
        findViewById(R.id.zapBanner).setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideZap);
        handler.postDelayed(hideZap, 4000L);
    }

    private void showControls() {
        handler.removeCallbacks(hideZap);
        hideZap.run();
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

    private long infoBytes = -1L;
    private long infoTime = 0L;
    private int infoFrames = 0;

    /** Kontroller açıkken saniyede bir: çözünürlük, kare hızı, codec, indirme hızı, tampon. */
    private void updateStreamInfo() {
        TextView tv = findViewById(R.id.tvStreamInfo);
        if (casting() || player.getVideoFormat() == null) {
            tv.setVisibility(View.GONE);
            infoBytes = -1L;
            return;
        }
        androidx.media3.common.Format f = player.getVideoFormat();
        androidx.media3.exoplayer.DecoderCounters counters = player.getVideoDecoderCounters();
        long now = android.os.SystemClock.elapsedRealtime();
        long bytes = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid());
        int frames = counters == null ? 0 : counters.renderedOutputBufferCount;
        StringBuilder sb = new StringBuilder();
        if (f.width > 0 && f.height > 0) sb.append(f.width).append('×').append(f.height);
        if (f.sampleMimeType != null) sb.append("  ").append(f.sampleMimeType.replace("video/", "").toUpperCase(Locale.ROOT));
        long ms = now - infoTime;
        if (infoBytes >= 0 && ms <= 500) return;
        // İki ölçüm arası çok uzunsa (kontroller kapalıydı) veya kanal yeni açıldıysa hız hesaplanmaz
        if (infoBytes >= 0 && ms > 500 && ms < 3000) {
            if (frames >= infoFrames) sb.append("\n").append(Math.round((frames - infoFrames) * 1000f / ms)).append(" kare/sn");
            if (bytes >= infoBytes) {
                sb.append("  •  ").append(String.format(Locale.ROOT, "%.1f Mbps", (bytes - infoBytes) * 8f / ms / 1000f));
            }
        }
        sb.append("\nTampon ").append(player.getTotalBufferedDuration() / 1000L).append(" sn");
        if (counters != null) sb.append("  •  atlanan kare ").append(counters.droppedBufferCount);
        infoBytes = bytes;
        infoTime = now;
        infoFrames = frames;
        tv.setText(sb);
        tv.setVisibility(View.VISIBLE);
    }

    private void updateProgressUi() {
        if (player == null || current == null) return;
        updateStreamInfo();
        if (isLive()) {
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
            if (panelMode == PANEL_EPG && !showingArchive) fillEpgPanel();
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
        ((TextView) findViewById(R.id.zapEpg)).setText(
                tvEpg.getVisibility() == View.VISIBLE ? tvEpg.getText() : "");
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
        Runnable action; // tıklanabilir bilgi satırı (arşiv)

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
                if (r.action != null) {
                    h.root.setOnClickListener(v -> r.action.run());
                } else {
                    h.root.setOnClickListener(null);
                    h.root.setClickable(false);
                }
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
        showingArchive = false;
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
        showingArchive = false;
        panelMode = PANEL_NONE;
        sidePanel.setVisibility(View.GONE);
        if (controlsVisible) {
            if (Ui.isTv(this)) btnPlayPause.requestFocus();
            scheduleHide();
        }
    }

    private void fillEpgPanel() {
        long now = System.currentTimeMillis() / 1000L;
        List<Row> rows = new ArrayList<>();
        Row archive = new Row("", "⟲  Geçmiş programlar", "Arşivden izle (sağlayıcı destekliyorsa)",
                null, false, -1);
        archive.action = this::loadArchive;
        rows.add(archive);
        for (EpgEntry e : epgList) {
            String time = hm.format(new Date(e.start * 1000L)) + " – " + hm.format(new Date(e.end * 1000L));
            if (e.isNow(now)) time = "ŞİMDİ  " + time;
            rows.add(new Row(time, e.title, e.desc == null ? "" : e.desc, null, e.isNow(now), -1));
        }
        rvPanel.setAdapter(new PanelAdapter(rows, false));
        tvPanelEmpty.setVisibility(View.GONE);
        focusPanelRow(0);
    }

    /** Kumandada panel açılınca odak panele geçsin. */
    private void focusPanelRow(final int pos) {
        if (!Ui.isTv(this)) return;
        rvPanel.postDelayed(() -> {
            RecyclerView.ViewHolder h = rvPanel.findViewHolderForAdapterPosition(Math.max(0, pos));
            if (h != null && panelMode != PANEL_NONE) h.itemView.requestFocus();
        }, 80L);
    }

    // ------------------------------------------------------------------ geriye dönük izleme

    private boolean showingArchive = false;

    private boolean isCatchUp() {
        return current != null && current.id.startsWith(CatchUp.ID_PREFIX);
    }

    private void showArchiveRows(List<Row> rows) {
        tvPanelTitle.setText("Geçmiş programlar");
        tvPanelEmpty.setVisibility(View.GONE);
        rvPanel.setAdapter(new PanelAdapter(rows, false));
    }

    private void loadArchive() {
        if (!xtreamLive()) return;
        showingArchive = true;
        final StreamItem channel = current;
        final Account acc = account;
        List<Row> wait = new ArrayList<>();
        wait.add(new Row("", "Yükleniyor...", "", null, false, -1));
        showArchiveRows(wait);
        new Thread(() -> {
            List<CatchUp.Program> found = null;
            String error = "";
            try {
                found = XtreamApi.fetchArchive(acc.host, acc.user, acc.pass, channel.id);
            } catch (Throwable t) {
                error = Http.friendly(t, acc.user, acc.pass);
            }
            final List<CatchUp.Program> list = found;
            final String err = error;
            handler.post(() -> {
                if (isFinishing() || isDestroyed() || channel != current || !showingArchive) return;
                SimpleDateFormat day = new SimpleDateFormat("dd.MM  HH:mm", Locale.ROOT);
                List<Row> rows = new ArrayList<>();
                if (list == null) {
                    rows.add(new Row("", "Arşiv alınamadı", err, null, false, -1));
                } else if (list.isEmpty()) {
                    rows.add(new Row("", "Bu kanal için arşiv yok", "", null, false, -1));
                } else {
                    for (CatchUp.Program p : list) {
                        Row row = new Row(day.format(new Date(p.start * 1000L)), p.title, "", null, false, -1);
                        row.action = () -> playArchive(channel, p);
                        rows.add(row);
                    }
                }
                showArchiveRows(rows);
            });
        }).start();
    }

    private void playArchive(StreamItem channel, CatchUp.Program p) {
        String url = CatchUp.url(account.host, account.user, account.pass, channel.id, p);
        if (url.isEmpty()) {
            flash("Bu program için arşiv adresi oluşturulamadı");
            return;
        }
        List<StreamItem> queue = new ArrayList<>();
        queue.add(new StreamItem(StreamItem.Kind.VOD, CatchUp.ID_PREFIX + channel.id + ":" + p.start,
                channel.name + " • " + p.title, channel.categoryId, channel.categoryName, channel.icon, "ts", "", url));
        closePanel();
        stopPlayback(); // tampon ayarları canlıdan kayda göre yeniden kurulsun
        PlaybackQueue.set(queue, 0);
        current = PlaybackQueue.current();
        startPlayback();
        showControls(); // konum çubuğu güncellemesi yeniden başlasın
    }

    private void fillListPanel() {
        List<StreamItem> items = PlaybackQueue.snapshot();
        int cur = PlaybackQueue.index();
        tvPanelTitle.setText(isLive() ? "Kanallar (" + items.size() + ")" : "Bölümler (" + items.size() + ")");
        rvPanel.setAdapter(new PanelAdapter(items, cur));
        tvPanelEmpty.setVisibility(View.GONE);
        ((LinearLayoutManager) rvPanel.getLayoutManager()).scrollToPositionWithOffset(Math.max(0, cur - 2), 0);
        focusPanelRow(cur);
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

    private long seekMs() {
        return Settings.SEEK_SECONDS[Settings.seekStep(this)] * 1000L;
    }

    private void showAudioMenu() {
        String[] items = {"Ses dili / parçası", "Ses yükseltme: " + BOOST_NAMES[Settings.volumeBoost(this)]};
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Ses")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        openTrackDialog(C.TRACK_TYPE_AUDIO, "Ses");
                        return;
                    }
                    Settings.setVolumeBoost(this, (Settings.volumeBoost(this) + 1) % BOOST_NAMES.length);
                    applyBoost();
                    flash("Ses yükseltme: " + BOOST_NAMES[Settings.volumeBoost(this)]);
                })
                .create();
        Ui.show(d);
        scheduleHide();
    }

    private void applyBoost() {
        if (player == null) return;
        int level = Settings.volumeBoost(this);
        try {
            if (level == 0) {
                releaseBoost();
                return;
            }
            if (booster == null) {
                booster = new android.media.audiofx.LoudnessEnhancer(player.getAudioSessionId());
            }
            booster.setTargetGain(BOOST_GAIN_MB[level]);
            booster.setEnabled(true);
        } catch (RuntimeException e) {
            releaseBoost(); // cihaz ses efektini desteklemiyor
        }
    }

    private void releaseBoost() {
        if (booster != null) {
            booster.release();
            booster = null;
        }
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
                    btnSpeed.setColorFilter(speed == 1f ? 0xFFFFFFFF : getResources().getColor(R.color.accent));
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
                    btnSleep.setColorFilter(sleepMinutes > 0 ? getResources().getColor(R.color.accent) : 0xFFFFFFFF);
                    dialog.dismiss();
                })
                .create();
        Ui.show(d);
        scheduleHide();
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
            public boolean onSingleTapConfirmed(MotionEvent e) {
                onRootTap();
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (locked) setLocked(false);
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (locked || isLive()) return false;
                boolean left = e.getX() < playerRoot.getWidth() / 2f;
                seekBy(left ? -seekMs() : seekMs());
                flash((left ? "−" : "+") + seekMs() / 1000 + " sn");
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (locked || e1 == null || panelMode != PANEL_NONE) return false;
                if (Math.abs(dy) < Math.abs(dx)) return false;
                // Orta şerit «aşağı çekip küçültme» için ayrıldı
                if (returnToPreview && isLive() && inMiddle(e1.getX())) return true;
                float h = Math.max(1f, playerRoot.getHeight());
                if (e1.getX() < playerRoot.getWidth() / 2f) {
                    adjustBrightness(dy / (h * 0.8f));
                } else {
                    adjustVolume(dy / (h * 0.8f));
                }
                return true;
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (locked || e1 == null || panelMode != PANEL_NONE || !isLive()) return false;
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                float min = 80f * getResources().getDisplayMetrics().density;
                if (Math.abs(dx) > min && Math.abs(dx) > 1.5f * Math.abs(dy)) {
                    zap(dx < 0 ? 1 : -1); // sola kaydır = sonraki kanal
                    return true;
                }
                if (returnToPreview && dy > min && dy > 1.5f * Math.abs(dx) && inMiddle(e1.getX())) {
                    finish(); // yayın kesilmeden önizlemeli görünüme döner
                    return true;
                }
                return false;
            }
        });
        playerRoot.setOnTouchListener((v, e) -> {
            gd.onTouchEvent(e);
            return true;
        });
    }

    private boolean inMiddle(float x) {
        float w = playerRoot.getWidth();
        return x > w * 0.33f && x < w * 0.67f;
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
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;

        if (locked) {
            if (down && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER)) {
                setLocked(false);
            }
            // geri: kilit uyarısı; ses tuşları kilitliyken de çalışsın
            if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_VOLUME_UP
                    || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE) {
                return super.dispatchKeyEvent(event);
            }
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
            if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_SPACE) {
                togglePlay();
                return true;
            }
            // Ayrı «Oynat» ve «Duraklat» tuşları yalnızca kendi işini yapsın
            if (k == KeyEvent.KEYCODE_MEDIA_PLAY) {
                if (player != null && (!player.getPlayWhenReady()
                        || player.getPlaybackState() == Player.STATE_ENDED)) togglePlay();
                return true;
            }
            if (k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                if (player != null) player.pause();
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
                if (isLive() && k == KeyEvent.KEYCODE_DPAD_LEFT && PlaybackQueue.hasOthers()) {
                    openPanel(PANEL_LIST); // canlıda sol tuş = kanal listesi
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
                if (!isLive() && k == KeyEvent.KEYCODE_DPAD_LEFT) {
                    seekBy(-seekMs());
                    flash("−" + seekMs() / 1000 + " sn");
                    return true;
                }
                if (!isLive() && k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    seekBy(seekMs());
                    flash("+" + seekMs() / 1000 + " sn");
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
        if (player == null || current == null || current.kind == StreamItem.Kind.LIVE || isCatchUp()) return;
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
        pipActive = inPip;
        if (inPip) returnToPreview = false; // liste artık altta değil olabilir: oynatıcı iade edilmez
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
