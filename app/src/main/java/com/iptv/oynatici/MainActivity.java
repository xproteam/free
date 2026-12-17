package com.iptv.oynatici;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private static final String PREFS = "iptv_pro_prefs";

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private Button btnToggleLogin;
    private LinearLayout cardLogin;
    private Button btnModeXtream;
    private Button btnModeM3u;
    private LinearLayout panelXtream;
    private LinearLayout panelM3u;

    private EditText etHost;
    private EditText etUser;
    private EditText etPass;
    private EditText etM3uUrl;
    private EditText etM3uRaw;
    private Button btnLoad;

    private Button btnTabLive;
    private Button btnTabVod;
    private Button btnTabSeries;

    private Spinner spCategory;
    private EditText etSearch;
    private TextView tvStatus;
    private ProgressBar progressBar;
    private RecyclerView recyclerView;

    private MediaAdapter adapter;
    private ArrayAdapter<CategoryOption> categoryAdapter;
    private final List<CategoryOption> currentCategories = new ArrayList<>();

    private final List<MediaItem> liveItems = new ArrayList<>();
    private final List<MediaItem> vodItems = new ArrayList<>();
    private final List<MediaItem> seriesItems = new ArrayList<>();

    private final List<CategoryOption> liveCats = new ArrayList<>();
    private final List<CategoryOption> vodCats = new ArrayList<>();
    private final List<CategoryOption> seriesCats = new ArrayList<>();

    private boolean isM3uMode = false;
    private MediaItem.Kind activeKind = MediaItem.Kind.LIVE;
    private String selectedCategoryId = "";

    private String savedHost = "";
    private String savedUser = "";
    private String savedPass = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        btnToggleLogin = findViewById(R.id.btnToggleLogin);
        cardLogin = findViewById(R.id.cardLogin);
        btnModeXtream = findViewById(R.id.btnModeXtream);
        btnModeM3u = findViewById(R.id.btnModeM3u);
        panelXtream = findViewById(R.id.panelXtream);
        panelM3u = findViewById(R.id.panelM3u);

        etHost = findViewById(R.id.etHost);
        etUser = findViewById(R.id.etUser);
        etPass = findViewById(R.id.etPass);
        etM3uUrl = findViewById(R.id.etM3uUrl);
        etM3uRaw = findViewById(R.id.etM3uRaw);
        btnLoad = findViewById(R.id.btnLoad);

        btnTabLive = findViewById(R.id.btnTabLive);
        btnTabVod = findViewById(R.id.btnTabVod);
        btnTabSeries = findViewById(R.id.btnTabSeries);

        spCategory = findViewById(R.id.spCategory);
        etSearch = findViewById(R.id.etSearch);
        tvStatus = findViewById(R.id.tvStatus);
        progressBar = findViewById(R.id.progressBar);
        recyclerView = findViewById(R.id.recyclerView);

        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setHasFixedSize(true);
        recyclerView.setItemViewCacheSize(24);
        adapter = new MediaAdapter(this::handleItemClick);
        recyclerView.setAdapter(adapter);

        currentCategories.add(new CategoryOption("", "Tüm Kategoriler"));
        categoryAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, currentCategories);
        categoryAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spCategory.setAdapter(categoryAdapter);

        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        isM3uMode = sp.getBoolean("is_m3u_mode", false);
        savedHost = sp.getString("host", "");
        savedUser = sp.getString("user", "");
        savedPass = sp.getString("pass", "");
        String savedM3uUrl = sp.getString("m3u_url", "");
        String savedM3uRaw = sp.getString("m3u_raw", "");

        etHost.setText(savedHost);
        etUser.setText(savedUser);
        etPass.setText(savedPass);
        etM3uUrl.setText(savedM3uUrl);
        etM3uRaw.setText(savedM3uRaw);

        updateModeUi();
        updateTabUi();

        btnToggleLogin.setOnClickListener(v -> {
            if (cardLogin.getVisibility() == View.VISIBLE) {
                cardLogin.setVisibility(View.GONE);
            } else {
                cardLogin.setVisibility(View.VISIBLE);
            }
        });

        btnModeXtream.setOnClickListener(v -> {
            isM3uMode = false;
            updateModeUi();
        });

        btnModeM3u.setOnClickListener(v -> {
            isM3uMode = true;
            updateModeUi();
        });

        btnTabLive.setOnClickListener(v -> switchKind(MediaItem.Kind.LIVE));
        btnTabVod.setOnClickListener(v -> switchKind(MediaItem.Kind.VOD));
        btnTabSeries.setOnClickListener(v -> switchKind(MediaItem.Kind.SERIES));

        btnLoad.setOnClickListener(v -> startLoad());

        spCategory.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < currentCategories.size()) {
                    selectedCategoryId = currentCategories.get(position).id;
                    applyFilters();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilters();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    private void updateModeUi() {
        panelXtream.setVisibility(isM3uMode ? View.GONE : View.VISIBLE);
        panelM3u.setVisibility(isM3uMode ? View.VISIBLE : View.GONE);
        btnModeXtream.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                !isM3uMode ? 0xFF0EA5E9 : 0xFF1E293B));
        btnModeM3u.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                isM3uMode ? 0xFF0EA5E9 : 0xFF1E293B));
    }

    private void updateTabUi() {
        btnTabLive.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                activeKind == MediaItem.Kind.LIVE ? 0xFF10B981 : 0xFF1E293B));
        btnTabVod.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                activeKind == MediaItem.Kind.VOD ? 0xFF0EA5E9 : 0xFF1E293B));
        btnTabSeries.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                activeKind == MediaItem.Kind.SERIES ? 0xFFF59E0B : 0xFF1E293B));
    }

    private void switchKind(MediaItem.Kind kind) {
        activeKind = kind;
        updateTabUi();
        rebuildCategorySpinnerForActiveKind();
        applyFilters();
    }

    private void rebuildCategorySpinnerForActiveKind() {
        currentCategories.clear();
        currentCategories.add(new CategoryOption("", "Tüm Kategoriler"));

        List<CategoryOption> sourceCats;
        if (activeKind == MediaItem.Kind.LIVE) {
            sourceCats = liveCats;
        } else if (activeKind == MediaItem.Kind.VOD) {
            sourceCats = vodCats;
        } else {
            sourceCats = seriesCats;
        }

        currentCategories.addAll(sourceCats);
        categoryAdapter.notifyDataSetChanged();
        spCategory.setSelection(0);
        selectedCategoryId = "";
    }

    private void startLoad() {
        SharedPreferences.Editor editor = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
        editor.putBoolean("is_m3u_mode", isM3uMode);

        if (!isM3uMode) {
            String host = XtreamStreamLoader.normalizeBaseHost(etHost.getText().toString());
            String user = etUser.getText().toString().trim();
            String pass = etPass.getText().toString().trim();

            if (host.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                Toast.makeText(this, "Xtream için sunucu, kullanıcı adı ve şifre gir.", Toast.LENGTH_SHORT).show();
                return;
            }

            savedHost = host;
            savedUser = user;
            savedPass = pass;
            editor.putString("host", host).putString("user", user).putString("pass", pass).apply();

            btnLoad.setEnabled(false);
            progressBar.setVisibility(View.VISIBLE);
            tvStatus.setText("Xtream Canlı TV, Film ve Dizi listeleri akış halinde yükleniyor...");

            ioExecutor.execute(() -> {
                try {
                    XtreamStreamLoader.XtreamBundle bundle = XtreamStreamLoader.loadXtreamAll(host, user, pass);
                    mainHandler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        btnLoad.setEnabled(true);
                        progressBar.setVisibility(View.GONE);
                        cardLogin.setVisibility(View.GONE);
                        applyBundle(bundle);
                    });
                } catch (Throwable t) {
                    Log.e(TAG, "Xtream yükleme hatası", t);
                    mainHandler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        btnLoad.setEnabled(true);
                        progressBar.setVisibility(View.GONE);
                        tvStatus.setText("Hata: " + t.getMessage());
                    });
                }
            });
        } else {
            String m3uUrl = etM3uUrl.getText().toString().trim();
            String m3uRaw = etM3uRaw.getText().toString();
            editor.putString("m3u_url", m3uUrl).putString("m3u_raw", m3uRaw).apply();

            btnLoad.setEnabled(false);
            progressBar.setVisibility(View.VISIBLE);
            tvStatus.setText("M3U listesi işleniyor...");

            ioExecutor.execute(() -> {
                try {
                    XtreamStreamLoader.XtreamBundle bundle = XtreamStreamLoader.loadM3u(m3uUrl, m3uRaw);
                    mainHandler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        btnLoad.setEnabled(true);
                        progressBar.setVisibility(View.GONE);
                        cardLogin.setVisibility(View.GONE);
                        applyBundle(bundle);
                    });
                } catch (Throwable t) {
                    Log.e(TAG, "M3U yükleme hatası", t);
                    mainHandler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        btnLoad.setEnabled(true);
                        progressBar.setVisibility(View.GONE);
                        tvStatus.setText("M3U Hatası: " + t.getMessage());
                    });
                }
            });
        }
    }

    private void applyBundle(XtreamStreamLoader.XtreamBundle bundle) {
        liveItems.clear();
        vodItems.clear();
        seriesItems.clear();
        liveCats.clear();
        vodCats.clear();
        seriesCats.clear();

        liveItems.addAll(bundle.liveItems);
        vodItems.addAll(bundle.vodItems);
        seriesItems.addAll(bundle.seriesItems);

        liveCats.addAll(bundle.liveCategories);
        vodCats.addAll(bundle.vodCategories);
        seriesCats.addAll(bundle.seriesCategories);

        rebuildCategorySpinnerForActiveKind();
        applyFilters();
    }

    private void applyFilters() {
        List<MediaItem> pool;
        if (activeKind == MediaItem.Kind.LIVE) {
            pool = liveItems;
        } else if (activeKind == MediaItem.Kind.VOD) {
            pool = vodItems;
        } else {
            pool = seriesItems;
        }

        String q = etSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<MediaItem> filtered = new ArrayList<>();

        for (MediaItem item : pool) {
            boolean catOk = selectedCategoryId == null
                    || selectedCategoryId.isEmpty()
                    || selectedCategoryId.equals(item.groupOrCategoryId);
            if (!catOk) continue;

            boolean searchOk = q.isEmpty()
                    || (item.name != null && item.name.toLowerCase(Locale.ROOT).contains(q));
            if (searchOk) {
                filtered.add(item);
            }
        }

        adapter.setItems(filtered);
        tvStatus.setText(
                "Canlı: " + liveItems.size()
                        + "  |  Film: " + vodItems.size()
                        + "  |  Dizi: " + seriesItems.size()
                        + "  —  Gösterilen: " + filtered.size()
        );
    }

    private void handleItemClick(MediaItem item) {
        if (item.kind == MediaItem.Kind.SERIES && (item.directUrl == null || item.directUrl.isEmpty())) {
            Toast.makeText(this, "Dizi seçildi: " + item.name + " (ID: " + item.id + ")", Toast.LENGTH_SHORT).show();
            return;
        }

        String url = item.resolvePlayUrl(savedHost, savedUser, savedPass);
        if (url.isEmpty()) {
            Toast.makeText(this, "Oynatma URL'si oluşturulamadı.", Toast.LENGTH_SHORT).show();
            return;
        }

        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_URL, url);
        intent.putExtra(PlayerActivity.EXTRA_TITLE, item.name);
        startActivity(intent);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ioExecutor.shutdownNow();
    }
}
