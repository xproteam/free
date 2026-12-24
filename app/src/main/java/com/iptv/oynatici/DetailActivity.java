package com.iptv.oynatici;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Film ayrıntı sayfası: afiş, özet, oyuncular, süre/yıl; Oynat / Devam et / Baştan / Favori / Fragman. */
public class DetailActivity extends BaseActivity {

    public static final String EXTRA_ID = "id";
    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_ICON = "icon";
    public static final String EXTRA_EXT = "ext";
    public static final String EXTRA_RATING = "rating";
    public static final String EXTRA_CAT_ID = "cat_id";
    public static final String EXTRA_CAT_NAME = "cat_name";

    private static final long CACHE_TTL_MS = 10 * 60_000L;
    private static final java.util.LinkedHashMap<String, Object[]> CACHE =
            new java.util.LinkedHashMap<String, Object[]>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Object[]> e) {
                    return size() > 16;
                }
            };

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private Repository repo;
    private Account account;
    private StreamItem item;
    private String trailerUrl = "";

    private TextView tvTitle;
    private TextView tvRating;
    private TextView tvMeta;
    private TextView tvPlot;
    private TextView tvCast;
    private TextView tvDirector;
    private TextView btnPlay;
    private TextView btnRestart;
    private TextView btnFav;
    private TextView btnTrailer;
    private View pbDetail;
    private ImageView ivPoster;
    private ImageView ivBackdrop;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);

        // Arka plan görseli ekranı (çentik dahil) tam kaplasın: güvenli alan boşluğu kökten alınıp içeriğe verilir
        View root = ((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, null);
        root.setPadding(0, 0, 0, 0);
        boolean tvMode = Ui.isTv(this);
        float dens = getResources().getDisplayMetrics().density;
        Ui.applySafeInsets(findViewById(R.id.detailContent), true, true, true, true,
                tvMode ? (int) (24 * dens) : 0, tvMode ? (int) (12 * dens) : 0);

        repo = Repository.get(this);
        account = repo.getAccount();

        Intent in = getIntent();
        String id = in.getStringExtra(EXTRA_ID);
        if (id == null || !account.isXtream()) {
            finish();
            return;
        }
        item = new StreamItem(StreamItem.Kind.VOD, id, str(in, EXTRA_NAME), str(in, EXTRA_CAT_ID),
                str(in, EXTRA_CAT_NAME), str(in, EXTRA_ICON), str(in, EXTRA_EXT), str(in, EXTRA_RATING), "");

        tvTitle = findViewById(R.id.tvTitle);
        tvRating = findViewById(R.id.tvRating);
        tvMeta = findViewById(R.id.tvMeta);
        tvPlot = findViewById(R.id.tvPlot);
        tvCast = findViewById(R.id.tvCast);
        tvDirector = findViewById(R.id.tvDirector);
        btnPlay = findViewById(R.id.btnPlay);
        btnRestart = findViewById(R.id.btnRestart);
        btnFav = findViewById(R.id.btnFav);
        btnTrailer = findViewById(R.id.btnTrailer);
        pbDetail = findViewById(R.id.pbDetail);
        ivPoster = findViewById(R.id.ivPoster);
        ivBackdrop = findViewById(R.id.ivBackdrop);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        btnPlay.setOnClickListener(v -> play(false));
        btnRestart.setOnClickListener(v -> play(true));
        btnFav.setOnClickListener(v -> {
            boolean now = repo.getFavorites().toggle(item);
            Toast.makeText(this, now ? "Favorilere eklendi" : "Favorilerden çıkarıldı", Toast.LENGTH_SHORT).show();
            updateFav();
        });
        btnTrailer.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(trailerUrl)));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, "Fragmanı açacak uygulama bulunamadı.", Toast.LENGTH_SHORT).show();
            }
        });

        tvTitle.setText(item.name);
        showBasics();
        loadPoster(item.icon);
        updateFav();
        updatePlayButtons();
        loadInfo();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (item != null) updatePlayButtons(); // oynatıcıdan dönünce «Devam et» durumu yenilensin
    }

    private static String str(Intent in, String key) {
        String s = in.getStringExtra(key);
        return s == null ? "" : s;
    }

    private String resumeKey() {
        return account.cacheKey() + "|" + item.favKey();
    }

    // ------------------------------------------------------------ bilgi yükleme

    private void showBasics() {
        String r = item.rating.trim();
        if (!r.isEmpty() && !"0".equals(r) && !"0.0".equals(r)) {
            tvRating.setText("★ " + r);
            tvRating.setVisibility(View.VISIBLE);
        }
        tvMeta.setText(item.categoryName);
        tvPlot.setText("");
    }

    private void loadInfo() {
        final String cacheKey = account.cacheKey() + "|" + item.id;
        synchronized (CACHE) {
            Object[] hit = CACHE.get(cacheKey);
            if (hit != null && System.currentTimeMillis() - (Long) hit[0] < CACHE_TTL_MS) {
                pbDetail.setVisibility(View.GONE);
                showInfo((XtreamApi.VodInfo) hit[1]);
                return;
            }
        }
        final Account acc = account;
        io.execute(() -> {
            XtreamApi.VodInfo info = null;
            String error = null;
            try {
                info = XtreamApi.fetchVodInfo(acc.host, acc.user, acc.pass, item.id);
                synchronized (CACHE) {
                    CACHE.put(cacheKey, new Object[]{System.currentTimeMillis(), info});
                }
            } catch (Throwable t) {
                error = Http.friendly(t, acc.user, acc.pass);
            }
            final XtreamApi.VodInfo fi = info;
            final String fe = error;
            handler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                pbDetail.setVisibility(View.GONE);
                if (fi != null) {
                    showInfo(fi);
                } else {
                    // Ayrıntı alınamasa da film oynatılabilir; yalnızca kısa bir not göster
                    tvPlot.setText("Ayrıntılar alınamadı (" + fe + "). Yine de oynatabilirsin.");
                }
            });
        });
    }

    private void showInfo(XtreamApi.VodInfo v) {
        List<String> meta = new ArrayList<>();
        if (!v.year.isEmpty()) meta.add(v.year);
        if (!v.duration.isEmpty()) meta.add(v.duration);
        if (!v.genre.isEmpty()) meta.add(v.genre);
        if (meta.isEmpty() && !item.categoryName.isEmpty()) meta.add(item.categoryName);
        tvMeta.setText(join(meta, "  •  "));

        if (tvRating.getVisibility() != View.VISIBLE && !v.rating.isEmpty() && !"0".equals(v.rating)) {
            tvRating.setText("★ " + v.rating);
            tvRating.setVisibility(View.VISIBLE);
        }
        tvPlot.setText(v.plot.isEmpty() ? "Bu film için özet bilgisi yok." : v.plot);
        if (!v.cast.isEmpty()) {
            tvCast.setText("Oyuncular: " + v.cast);
            tvCast.setVisibility(View.VISIBLE);
        }
        if (!v.director.isEmpty()) {
            tvDirector.setText("Yönetmen: " + v.director);
            tvDirector.setVisibility(View.VISIBLE);
        }
        if (!v.trailer.isEmpty()) {
            trailerUrl = v.trailer;
            btnTrailer.setVisibility(View.VISIBLE);
        }
        if (!v.backdrop.isEmpty()) {
            Glide.with(this).load(v.backdrop).diskCacheStrategy(DiskCacheStrategy.ALL)
                    .override(1280, 720).centerCrop().into(ivBackdrop);
        }
        if (item.icon.isEmpty() && !v.poster.isEmpty()) {
            loadPoster(v.poster);
        }
        // Liste kaydında uzantı yoksa sunucunun söylediğini kullan (oynatma adresi için gerekli)
        if (item.ext.isEmpty() && !v.ext.isEmpty()) {
            item = new StreamItem(item.kind, item.id, item.name, item.categoryId, item.categoryName,
                    item.icon, v.ext, item.rating, "");
        }
    }

    private void loadPoster(String url) {
        if (url == null || url.trim().isEmpty()) return;
        Glide.with(this).load(url.trim()).diskCacheStrategy(DiskCacheStrategy.ALL)
                .override(300, 450).centerCrop().into(ivPoster);
    }

    private static String join(List<String> parts, String sep) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() > 0) sb.append(sep);
            sb.append(p);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ düğmeler

    private void updateFav() {
        btnFav.setText(repo.getFavorites().contains(item) ? "♥  Favoride" : "♡  Favori");
    }

    private void updatePlayButtons() {
        long pos = ResumeStore.get(this, resumeKey());
        boolean done = ResumeStore.isDone(this, resumeKey());
        if (pos > 0) {
            btnPlay.setText("▶  DEVAM ET  " + formatPos(pos));
            btnRestart.setVisibility(View.VISIBLE);
        } else if (done) {
            btnPlay.setText("▶  TEKRAR İZLE");
            btnRestart.setVisibility(View.GONE);
        } else {
            btnPlay.setText("▶  OYNAT");
            btnRestart.setVisibility(View.GONE);
        }
    }

    private static String formatPos(long ms) {
        long s = Math.max(0L, ms / 1000L);
        long h = s / 3600L;
        long m = (s % 3600L) / 60L;
        long sec = s % 60L;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec)
                : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }

    private void play(boolean fromStart) {
        String url = item.resolvePlayUrl(account.host, account.user, account.pass);
        if (url.isEmpty()) {
            Toast.makeText(this, "Oynatma adresi oluşturulamadı.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (fromStart) ResumeStore.clear(this, resumeKey());
        List<StreamItem> queue = new ArrayList<>();
        queue.add(item);
        PlaybackQueue.set(queue, 0);
        startActivity(new Intent(this, PlayerActivity.class));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        io.shutdownNow();
    }
}
