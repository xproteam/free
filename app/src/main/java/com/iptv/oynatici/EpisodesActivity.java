package com.iptv.oynatici;

import android.content.Intent;
import android.os.Bundle;
import com.bumptech.glide.Glide;
import android.widget.ImageView;
import android.view.ViewGroup;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Xtream dizisinin sezon ve bölümlerini gösterir. */
public class EpisodesActivity extends BaseActivity implements MediaAdapter.Listener {

    public static final String EXTRA_SERIES_ID = "series_id";
    public static final String EXTRA_NAME = "series_name";
    public static final String EXTRA_ICON = "series_icon";
    public static final String EXTRA_CAT_ID = "series_cat_id";
    public static final String EXTRA_CAT_NAME = "series_cat_name";

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView tvPlot;
    private TextView tvStatus;
    private ProgressBar progress;
    private Spinner spSeason;
    private MediaAdapter adapter;
    private RecyclerView recyclerView;

    private final List<StreamItem> allEpisodes = new ArrayList<>();
    private final List<String> seasonIds = new ArrayList<>();
    private String resumeScope = "";
    private int initialSeasonPos = 0;
    private String initialFocusKey = null;

    /** Aynı diziyi tekrar açınca bekletmemek için kısa süreli bellek önbelleği. */
    private static final long DETAIL_TTL_MS = 10 * 60_000L;
    private static final java.util.LinkedHashMap<String, Object[]> DETAIL_CACHE =
            new java.util.LinkedHashMap<String, Object[]>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Object[]> e) {
                    return size() > 8;
                }
            };

    /** Dizinin afişi sayfanın arkasında soluk olarak görünür. */
    private void showBackdrop(String url) {
        if (url == null || url.trim().isEmpty()) return;
        ViewGroup content = findViewById(android.R.id.content);
        View page = content.getChildAt(0);
        ImageView back = new ImageView(this);
        back.setScaleType(ImageView.ScaleType.CENTER_CROP);
        back.setAlpha(0.22f);
        content.setBackgroundResource(R.drawable.bg_login);
        page.setBackground(null);
        content.addView(back, 0, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Glide.with(this).load(url.trim()).into(back);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_episodes);

        Button btnBack = findViewById(R.id.btnBack);
        TextView tvTitle = findViewById(R.id.tvSeriesTitle);
        tvPlot = findViewById(R.id.tvPlot);
        tvStatus = findViewById(R.id.tvEpStatus);
        progress = findViewById(R.id.epProgress);
        spSeason = findViewById(R.id.spSeason);
        RecyclerView recycler = findViewById(R.id.epRecycler);

        final String seriesId = getIntent().getStringExtra(EXTRA_SERIES_ID);
        final String name = getIntent().getStringExtra(EXTRA_NAME);
        final String icon = getIntent().getStringExtra(EXTRA_ICON);
        tvTitle.setText(name == null ? "Dizi" : name);
        showBackdrop(icon);
        btnBack.setOnClickListener(v -> finish());

        recycler.setLayoutManager(new LinearLayoutManager(this));
        adapter = new MediaAdapter(null, this);
        recycler.setAdapter(adapter);
        this.recyclerView = recycler;

        final Account account = Account.load(this);
        final boolean m3u = seriesId != null && seriesId.startsWith(SeriesGrouper.ID_PREFIX);
        if (seriesId == null || (!m3u && (!account.isXtream() || !account.hasXtreamCredentials()))) {
            Toast.makeText(this, "Dizi bilgisi alınamadı.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        resumeScope = account.cacheKey();
        adapter.setMetaProvider(item -> {
            String k = resumeScope + "|" + item.favKey();
            if (ResumeStore.isDone(this, k)) return "✓ İzlendi";
            long pos = ResumeStore.get(this, k);
            if (pos > 0) return "▶ " + formatPos(pos) + "'den devam";
            return "";
        });

        if (m3u) {
            progress.setVisibility(View.GONE);
            XtreamApi.SeriesDetail local = new XtreamApi.SeriesDetail();
            local.episodes.addAll(SeriesGrouper.episodes(Repository.get(this).getData(), seriesId));
            if (local.episodes.isEmpty()) tvStatus.setText("Bölüm bulunamadı. Ana ekrandan listeyi yenile.");
            else showEpisodes(local);
            return;
        }

        final String cacheKey = account.cacheKey() + "|" + seriesId;
        synchronized (DETAIL_CACHE) {
            Object[] hit = DETAIL_CACHE.get(cacheKey);
            if (hit != null && System.currentTimeMillis() - (Long) hit[0] < DETAIL_TTL_MS) {
                progress.setVisibility(View.GONE);
                showEpisodes((XtreamApi.SeriesDetail) hit[1]);
                return;
            }
        }

        io.execute(() -> {
            XtreamApi.SeriesDetail detail = null;
            String error = null;
            try {
                detail = XtreamApi.fetchSeries(account.host, account.user, account.pass, seriesId, icon);
                synchronized (DETAIL_CACHE) {
                    DETAIL_CACHE.put(cacheKey, new Object[]{System.currentTimeMillis(), detail});
                }
            } catch (Throwable t) {
                error = Http.friendly(t, account.user, account.pass);
            }
            final XtreamApi.SeriesDetail d = detail;
            final String err = error;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                progress.setVisibility(View.GONE);
                if (d == null) {
                    tvStatus.setText("Hata: " + err);
                } else {
                    showEpisodes(d);
                }
            });
        });
    }

    private void showEpisodes(XtreamApi.SeriesDetail detail) {
        allEpisodes.clear();
        allEpisodes.addAll(detail.episodes);

        if (!detail.plot.isEmpty()) {
            tvPlot.setText(detail.plot);
            tvPlot.setVisibility(View.VISIBLE);
        }

        // Sezonlar (sıralı, tekrarsız)
        List<String> labels = new ArrayList<>();
        seasonIds.clear();
        for (StreamItem e : allEpisodes) {
            if (!seasonIds.contains(e.categoryId)) {
                seasonIds.add(e.categoryId);
            }
        }
        for (String sid : seasonIds) {
            int count = 0;
            for (StreamItem e : allEpisodes) {
                if (e.categoryId.equals(sid)) count++;
            }
            labels.add("Sezon " + sid + "  (" + count + " bölüm)");
        }

        pickContinueEpisode();

        ArrayAdapter<String> sa = new ArrayAdapter<>(this, R.layout.spinner_item, labels);
        sa.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spSeason.setAdapter(sa);
        spSeason.setVisibility(seasonIds.size() > 1 ? View.VISIBLE : View.GONE);
        spSeason.setSelection(initialSeasonPos, false);
        spSeason.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                showSeason(position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        showSeason(initialSeasonPos);
    }

    /** Yarım kalan bölümü, yoksa izlenmemiş ilk bölümü bulur; sezonu ve kaydırmayı ona göre ayarlar. */
    private void pickContinueEpisode() {
        initialSeasonPos = 0;
        initialFocusKey = null;
        StreamItem target = null;
        for (StreamItem e : allEpisodes) {
            if (ResumeStore.get(this, resumeScope + "|" + e.favKey()) > 0) {
                target = e; // yarım kalan
                break;
            }
        }
        if (target == null) {
            for (StreamItem e : allEpisodes) {
                if (!ResumeStore.isDone(this, resumeScope + "|" + e.favKey())) {
                    target = e; // ilk izlenmemiş
                    break;
                }
            }
        }
        if (target != null) {
            initialSeasonPos = Math.max(0, seasonIds.indexOf(target.categoryId));
            initialFocusKey = target.favKey();
        }
    }

    private static String formatPos(long ms) {
        long s = Math.max(0L, ms / 1000L);
        long h = s / 3600L;
        long m = (s % 3600L) / 60L;
        long sec = s % 60L;
        return h > 0 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, sec)
                : String.format(java.util.Locale.ROOT, "%d:%02d", m, sec);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Oynatıcıdan dönünce «izlendi / devam» işaretleri yenilensin
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void showSeason(int position) {
        if (position < 0 || position >= seasonIds.size()) return;
        String sid = seasonIds.get(position);
        List<StreamItem> list = new ArrayList<>();
        for (StreamItem e : allEpisodes) {
            if (e.categoryId.equals(sid)) list.add(e);
        }
        adapter.setItems(list);
        if (initialFocusKey != null) {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).favKey().equals(initialFocusKey)) {
                    recyclerView.scrollToPosition(i);
                    break;
                }
            }
            initialFocusKey = null;
        }
        tvStatus.setText("Toplam " + allEpisodes.size() + " bölüm  —  Sezon " + sid + ": " + list.size());
    }

    @Override
    public void onItemClick(StreamItem item) {
        // Kuyruk tüm bölümleri içerir: bölüm bitince sonraki bölüm (ve sezon) otomatik açılır
        int idx = allEpisodes.indexOf(item);
        String catId = getIntent().getStringExtra(EXTRA_CAT_ID);
        String catName = getIntent().getStringExtra(EXTRA_CAT_NAME);
        String series = getIntent().getStringExtra(EXTRA_NAME);
        List<StreamItem> queue = new ArrayList<>();
        for (StreamItem e : allEpisodes) {
            queue.add(new StreamItem(e.kind, e.id, series == null ? e.name : series + " • " + e.name,
                    catId, catName, e.icon, e.ext, e.rating, e.directUrl));
        }
        LockStore.link(this, queue, getIntent().getStringExtra(EXTRA_SERIES_ID));
        PlaybackQueue.set(queue, Math.max(idx, 0));
        startActivity(new Intent(this, PlayerActivity.class));
    }

    @Override
    public void onFavoriteToggle(StreamItem item) {
        // Bölümlerde favori yok
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        io.shutdownNow();
    }
}
