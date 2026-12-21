package com.iptv.oynatici;

import android.content.Intent;
import android.os.Bundle;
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

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView tvPlot;
    private TextView tvStatus;
    private ProgressBar progress;
    private Spinner spSeason;
    private MediaAdapter adapter;

    private final List<StreamItem> allEpisodes = new ArrayList<>();
    private final List<String> seasonIds = new ArrayList<>();
    private int shownSeasonPos = -1;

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
        btnBack.setOnClickListener(v -> finish());

        recycler.setLayoutManager(new LinearLayoutManager(this));
        adapter = new MediaAdapter(null, this);
        recycler.setAdapter(adapter);

        final Account account = Account.load(this);
        if (seriesId == null || !account.isXtream() || !account.hasXtreamCredentials()) {
            Toast.makeText(this, "Dizi bilgisi alınamadı.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        io.execute(() -> {
            XtreamApi.SeriesDetail detail = null;
            String error = null;
            try {
                detail = XtreamApi.fetchSeries(account.host, account.user, account.pass, seriesId, icon);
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
        shownSeasonPos = -1;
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

        ArrayAdapter<String> sa = new ArrayAdapter<>(this, R.layout.spinner_item, labels);
        sa.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spSeason.setAdapter(sa);
        spSeason.setVisibility(seasonIds.size() > 1 ? View.VISIBLE : View.GONE);
        spSeason.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                showSeason(position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        showSeason(0);
    }

    private void showSeason(int position) {
        if (position < 0 || position >= seasonIds.size() || position == shownSeasonPos) return;
        shownSeasonPos = position;
        String sid = seasonIds.get(position);
        List<StreamItem> list = new ArrayList<>();
        for (StreamItem e : allEpisodes) {
            if (e.categoryId.equals(sid)) list.add(e);
        }
        adapter.setItems(list);
        tvStatus.setText("Toplam " + allEpisodes.size() + " bölüm  —  Sezon " + sid + ": " + list.size());
    }

    @Override
    public void onItemClick(StreamItem item) {
        // Kuyruk tüm bölümleri içerir: bölüm bitince sonraki bölüm (ve sezon) otomatik açılır
        int idx = allEpisodes.indexOf(item);
        PlaybackQueue.set(new ArrayList<>(allEpisodes), Math.max(idx, 0));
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
