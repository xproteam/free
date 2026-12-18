package com.iptv.oynatici;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements MediaAdapter.Listener {

    private static final String TAG = "MainActivity";
    private static final long CACHE_MAX_AGE_MS = 12L * 60L * 60L * 1000L;
    private static final long SEARCH_DEBOUNCE_MS = 250L;

    private enum Tab {LIVE, VOD, SERIES, FAV}

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView tvActiveSource;
    private TextView tvXtreamSummary;
    private TextView tvM3uSummary;
    private Button btnRefresh;
    private Button btnSources;
    private LinearLayout layoutSources;

    private Button btnTabLive;
    private Button btnTabVod;
    private Button btnTabSeries;
    private Button btnTabFav;

    private Spinner spCategory;
    private EditText etSearch;
    private TextView tvStatus;
    private ProgressBar progressBar;
    private RecyclerView recyclerView;

    private MediaAdapter adapter;
    private ArrayAdapter<CategoryOption> categoryAdapter;
    private final List<CategoryOption> currentCategories = new ArrayList<>();

    private ContentBundle data = new ContentBundle();
    private Account account;
    private Favorites favorites;

    private Tab activeTab = Tab.LIVE;
    private String selectedCategoryId = "";
    private int loadToken = 0;
    private boolean loading = false;

    private final Runnable filterRunnable = this::applyFilters;

    private final ActivityResultLauncher<Intent> loginLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK) {
                    onSourceChanged();
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvActiveSource = findViewById(R.id.tvActiveSource);
        tvXtreamSummary = findViewById(R.id.tvXtreamSummary);
        tvM3uSummary = findViewById(R.id.tvM3uSummary);
        btnRefresh = findViewById(R.id.btnRefresh);
        btnSources = findViewById(R.id.btnSources);
        layoutSources = findViewById(R.id.layoutSources);

        LinearLayout cardXtream = findViewById(R.id.cardXtreamEntry);
        LinearLayout cardM3u = findViewById(R.id.cardM3uEntry);

        btnTabLive = findViewById(R.id.btnTabLive);
        btnTabVod = findViewById(R.id.btnTabVod);
        btnTabSeries = findViewById(R.id.btnTabSeries);
        btnTabFav = findViewById(R.id.btnTabFav);

        spCategory = findViewById(R.id.spCategory);
        etSearch = findViewById(R.id.etSearch);
        tvStatus = findViewById(R.id.tvStatus);
        progressBar = findViewById(R.id.progressBar);
        recyclerView = findViewById(R.id.recyclerView);

        account = Account.load(this);
        favorites = new Favorites(this, account.cacheKey());

        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setItemViewCacheSize(12);
        adapter = new MediaAdapter(favorites, this);
        recyclerView.setAdapter(adapter);

        currentCategories.add(new CategoryOption("", "Tüm Kategoriler"));
        categoryAdapter = new ArrayAdapter<>(this, R.layout.spinner_item, currentCategories);
        categoryAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spCategory.setAdapter(categoryAdapter);

        cardXtream.setOnClickListener(v ->
                loginLauncher.launch(new Intent(this, XtreamLoginActivity.class)));
        cardM3u.setOnClickListener(v ->
                loginLauncher.launch(new Intent(this, M3uLoginActivity.class)));

        btnRefresh.setOnClickListener(v -> loadFromNetwork());
        btnSources.setOnClickListener(v -> layoutSources.setVisibility(
                layoutSources.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));

        btnTabLive.setOnClickListener(v -> switchTab(Tab.LIVE));
        btnTabVod.setOnClickListener(v -> switchTab(Tab.VOD));
        btnTabSeries.setOnClickListener(v -> switchTab(Tab.SERIES));
        btnTabFav.setOnClickListener(v -> switchTab(Tab.FAV));

        spCategory.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position < 0 || position >= currentCategories.size()) return;
                String newId = currentCategories.get(position).id;
                if (!newId.equals(selectedCategoryId)) {
                    selectedCategoryId = newId;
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
                // Her tuşta değil, yazmayı bırakınca süz (büyük listelerde takılmayı önler)
                mainHandler.removeCallbacks(filterRunnable);
                mainHandler.postDelayed(filterRunnable, SEARCH_DEBOUNCE_MS);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
            mainHandler.removeCallbacks(filterRunnable);
            applyFilters();
            return true;
        });

        updateTabUi();
        updateSummaries();

        if (account.hasSource()) {
            layoutSources.setVisibility(View.GONE);
            loadInitial();
        } else {
            layoutSources.setVisibility(View.VISIBLE);
            tvStatus.setText("Başlamak için Xtream API veya M3U / M3U8 kartına dokun.");
        }
    }

    // ---------------------------------------------------------------- kaynak ve yükleme

    private void onSourceChanged() {
        account = Account.load(this);
        favorites = new Favorites(this, account.cacheKey());
        adapter.setFavorites(favorites);
        data = new ContentBundle();
        rebuildCategorySpinner();
        applyFilters();
        updateSummaries();
        layoutSources.setVisibility(View.GONE);
        loadFromNetwork();
    }

    private void updateSummaries() {
        tvXtreamSummary.setText(account.host.isEmpty() ? "Sunucu • Kullanıcı • Şifre" : account.host);
        if (!account.m3uUrl.isEmpty()) {
            tvM3uSummary.setText(account.m3uUrl);
        } else if (account.hasRaw) {
            tvM3uSummary.setText("Ham #EXTM3U kayıtlı");
        } else {
            tvM3uSummary.setText("URL veya #EXTM3U metni");
        }
        updateActiveSourceLabel();
    }

    private void updateActiveSourceLabel() {
        String label;
        if (account.isM3u()) {
            label = "Aktif kaynak: M3U / M3U8";
        } else if (account.isXtream()) {
            label = "Aktif kaynak: Xtream API";
        } else {
            label = "Kaynak seçilmedi";
        }
        if (!data.accountInfo.isEmpty()) {
            label += " • " + data.accountInfo;
        }
        tvActiveSource.setText(label);
    }

    /** Açılışta: önce önbellek (anında), eskiyse veya yoksa ağdan yenile. */
    private void loadInitial() {
        final int token = ++loadToken;
        final Account acc = account;
        setLoading(true, "Kayıtlı liste okunuyor...");
        io.execute(() -> {
            final ContentBundle cached = CacheStore.load(getApplicationContext(), acc.cacheKey());
            mainHandler.post(() -> {
                if (token != loadToken || isFinishing() || isDestroyed()) return;
                if (cached != null && cached.total() > 0) {
                    setLoading(false, null);
                    applyBundle(cached);
                    long age = System.currentTimeMillis() - cached.savedAt;
                    if (age > CACHE_MAX_AGE_MS) {
                        loadFromNetwork();
                    }
                } else {
                    loadFromNetwork();
                }
            });
        });
    }

    private void loadFromNetwork() {
        if (!account.hasSource()) {
            Toast.makeText(this, "Önce Xtream API veya M3U ekranından kaynak ekle.", Toast.LENGTH_SHORT).show();
            layoutSources.setVisibility(View.VISIBLE);
            return;
        }
        final int token = ++loadToken;
        final Account acc = account;
        final boolean hadData = data.total() > 0;
        setLoading(true, acc.isXtream()
                ? "Xtream listeleri yükleniyor (büyük listelerde 1 dakikayı bulabilir)..."
                : "M3U listesi yükleniyor...");

        io.execute(() -> {
            try {
                final ContentBundle bundle;
                if (acc.isXtream()) {
                    bundle = XtreamApi.loadAll(acc.host, acc.user, acc.pass);
                } else if (acc.hasRaw) {
                    bundle = XtreamApi.loadM3uFile(Account.rawFile(getApplicationContext()));
                } else {
                    bundle = XtreamApi.loadM3uUrl(acc.m3uUrl);
                }
                CacheStore.save(getApplicationContext(), acc.cacheKey(), bundle);
                bundle.savedAt = System.currentTimeMillis();
                mainHandler.post(() -> {
                    if (token != loadToken || isFinishing() || isDestroyed()) return;
                    setLoading(false, null);
                    applyBundle(bundle);
                    if (!bundle.warning.isEmpty()) {
                        Toast.makeText(MainActivity.this, bundle.warning, Toast.LENGTH_LONG).show();
                    }
                });
            } catch (final Throwable t) {
                Log.e(TAG, "Yükleme hatası: " + t.getClass().getSimpleName());
                final String msg = (t instanceof OutOfMemoryError)
                        ? "Liste çok büyük, bellek yetersiz."
                        : Http.friendly(t, acc.user, acc.pass);
                mainHandler.post(() -> {
                    if (token != loadToken || isFinishing() || isDestroyed()) return;
                    setLoading(false, null);
                    if (hadData) {
                        Toast.makeText(MainActivity.this, "Yenilenemedi: " + msg, Toast.LENGTH_LONG).show();
                        applyFilters();
                    } else {
                        tvStatus.setText("Hata: " + msg);
                        layoutSources.setVisibility(View.VISIBLE);
                    }
                });
            }
        });
    }

    private void setLoading(boolean on, String message) {
        loading = on;
        btnRefresh.setEnabled(!on);
        progressBar.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on && message != null) {
            tvStatus.setText(message);
        }
    }

    private void applyBundle(ContentBundle bundle) {
        data = bundle;
        updateActiveSourceLabel();
        rebuildCategorySpinner();
        applyFilters();
    }

    // ---------------------------------------------------------------- sekmeler ve süzme

    private void switchTab(Tab tab) {
        activeTab = tab;
        updateTabUi();
        rebuildCategorySpinner();
        applyFilters();
    }

    private void updateTabUi() {
        final int inactive = 0xFF161D2C;
        btnTabLive.setBackgroundTintList(ColorStateList.valueOf(activeTab == Tab.LIVE ? 0xFF10B981 : inactive));
        btnTabVod.setBackgroundTintList(ColorStateList.valueOf(activeTab == Tab.VOD ? 0xFF0EA5E9 : inactive));
        btnTabSeries.setBackgroundTintList(ColorStateList.valueOf(activeTab == Tab.SERIES ? 0xFFF59E0B : inactive));
        btnTabFav.setBackgroundTintList(ColorStateList.valueOf(activeTab == Tab.FAV ? 0xFFCA8A04 : inactive));
    }

    private void rebuildCategorySpinner() {
        currentCategories.clear();
        currentCategories.add(new CategoryOption("", "Tüm Kategoriler"));
        if (activeTab == Tab.LIVE) {
            currentCategories.addAll(data.liveCategories);
        } else if (activeTab == Tab.VOD) {
            currentCategories.addAll(data.vodCategories);
        } else if (activeTab == Tab.SERIES) {
            currentCategories.addAll(data.seriesCategories);
        }
        spCategory.setEnabled(activeTab != Tab.FAV);
        selectedCategoryId = "";
        categoryAdapter.notifyDataSetChanged();
        spCategory.setSelection(0, false);
    }

    private void applyFilters() {
        List<StreamItem> filtered = new ArrayList<>();
        String q = StreamItem.normalize(etSearch.getText().toString().trim());

        if (activeTab == Tab.FAV) {
            collectFavorites(data.liveItems, q, filtered);
            collectFavorites(data.vodItems, q, filtered);
            collectFavorites(data.seriesItems, q, filtered);
        } else {
            List<StreamItem> pool = activeTab == Tab.LIVE ? data.liveItems
                    : (activeTab == Tab.VOD ? data.vodItems : data.seriesItems);
            boolean allCats = selectedCategoryId.isEmpty();
            for (StreamItem item : pool) {
                if (!allCats && !selectedCategoryId.equals(item.categoryId)) continue;
                if (q.isEmpty() || item.searchKey.contains(q)) {
                    filtered.add(item);
                }
            }
        }

        adapter.setItems(filtered);
        recyclerView.scrollToPosition(0);

        if (loading) return; // yükleme mesajını ezme

        if (activeTab == Tab.FAV && filtered.isEmpty() && q.isEmpty()) {
            tvStatus.setText("Henüz favori yok. Bir öğenin yıldızına dokunarak ekle.");
            return;
        }
        StringBuilder st = new StringBuilder();
        st.append("Canlı: ").append(data.liveItems.size())
                .append("  |  Film: ").append(data.vodItems.size())
                .append("  |  Dizi: ").append(data.seriesItems.size())
                .append("  —  Gösterilen: ").append(filtered.size());
        if (data.savedAt > 0) {
            st.append("  •  ").append(formatAge(System.currentTimeMillis() - data.savedAt));
        }
        tvStatus.setText(st.toString());
    }

    private void collectFavorites(List<StreamItem> pool, String q, List<StreamItem> out) {
        for (StreamItem item : pool) {
            if (!favorites.contains(item)) continue;
            if (q.isEmpty() || item.searchKey.contains(q)) {
                out.add(item);
            }
        }
    }

    private static String formatAge(long ms) {
        long min = ms / 60000L;
        if (min < 1) return "az önce güncellendi";
        if (min < 60) return min + " dk önce güncellendi";
        long h = min / 60;
        if (h < 48) return h + " sa önce güncellendi";
        return (h / 24) + " gün önce güncellendi";
    }

    // ---------------------------------------------------------------- liste olayları

    @Override
    public void onItemClick(StreamItem item) {
        if (item.isSeriesContainer()) {
            if (!account.isXtream()) {
                Toast.makeText(this, "Bölüm listesi yalnızca Xtream kaynaklarında desteklenir.",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            Intent i = new Intent(this, EpisodesActivity.class);
            i.putExtra(EpisodesActivity.EXTRA_SERIES_ID, item.id);
            i.putExtra(EpisodesActivity.EXTRA_NAME, item.name);
            i.putExtra(EpisodesActivity.EXTRA_ICON, item.icon);
            startActivity(i);
            return;
        }

        String url = item.resolvePlayUrl(account.host, account.user, account.pass);
        if (url.isEmpty()) {
            Toast.makeText(this, "Oynatma adresi oluşturulamadı. Kaynak bilgilerini kontrol et.",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        // Kuyruk: canlıda aynı türdeki görünen kanallar (kanal değiştirme), filmde yalnızca kendisi
        List<StreamItem> queue = new ArrayList<>();
        int startIndex = 0;
        if (item.kind == StreamItem.Kind.VOD) {
            queue.add(item);
        } else {
            for (StreamItem s : adapter.getItems()) {
                if (s.kind != item.kind || s.isSeriesContainer()) continue;
                if (s == item) startIndex = queue.size();
                queue.add(s);
            }
        }
        PlaybackQueue.set(queue, startIndex);
        startActivity(new Intent(this, PlayerActivity.class));
    }

    @Override
    public void onFavoriteToggle(StreamItem item) {
        boolean nowFav = favorites.toggle(item);
        Toast.makeText(this, nowFav ? "Favorilere eklendi" : "Favorilerden çıkarıldı",
                Toast.LENGTH_SHORT).show();
        if (activeTab == Tab.FAV) {
            applyFilters();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        io.shutdownNow();
    }
}
