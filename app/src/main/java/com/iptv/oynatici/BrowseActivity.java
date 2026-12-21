package com.iptv.oynatici;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/** Canlı TV / Filmler / Diziler / Favoriler: solda kategori paneli, sağda liste veya afiş ızgarası. */
public class BrowseActivity extends BaseActivity
        implements MediaAdapter.Listener, CategoryAdapter.Listener {

    public static final String EXTRA_MODE = "mode";
    public static final String MODE_LIVE = "live";
    public static final String MODE_VOD = "vod";
    public static final String MODE_SERIES = "series";
    public static final String MODE_FAV = "fav";
    public static final String MODE_ALL = "all";

    private static final String CAT_ALL = "__all";
    private static final String CAT_FAV = "__fav";
    private static final String STATE_CAT = "cat";
    private static final long SEARCH_DEBOUNCE_MS = 250L;

    private enum Mode {LIVE, VOD, SERIES, FAV, ALL}

    private Repository repo;
    private Mode mode = Mode.LIVE;
    private int style = MediaAdapter.STYLE_ROW;

    private TextView tvCount;
    private TextView tvEmpty;
    private EditText etSearch;
    private EditText etCatSearch;
    private final List<CategoryAdapter.Entry> allEntries = new ArrayList<>();
    private ProgressBar progress;
    private RecyclerView rvItems;
    private RecyclerView rvCategories;
    private LinearLayout sidebar;

    private MediaAdapter itemsAdapter;
    private CategoryAdapter categoryAdapter;

    private static final String[] SORT_LABELS = {"Sırala: Varsayılan", "Sırala: A → Z", "Sırala: Z → A", "Sırala: Puan"};
    private int sortMode = 0;
    private int filterToken = 0;
    private final java.util.concurrent.ExecutorService filterExec = java.util.concurrent.Executors.newSingleThreadExecutor();
    private ContentBundle countsFor;
    private boolean countsHide;
    private final Map<String, Integer> countsCache = new HashMap<>();
    private boolean hideAdult;
    private Set<String> adultLive = new HashSet<>();
    private Set<String> adultVod = new HashSet<>();
    private Set<String> adultSeries = new HashSet<>();
    private TextView btnSort;

    private String selectedCat = CAT_ALL;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable filterRunnable = this::applyFilters;
    private final Repository.Listener repoListener = this::onRepoChanged;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_browse);

        repo = Repository.get(this);

        String m = getIntent().getStringExtra(EXTRA_MODE);
        if (MODE_VOD.equals(m)) mode = Mode.VOD;
        else if (MODE_SERIES.equals(m)) mode = Mode.SERIES;
        else if (MODE_FAV.equals(m)) mode = Mode.FAV;
        else if (MODE_ALL.equals(m)) mode = Mode.ALL;
        else mode = Mode.LIVE;
        if (mode == Mode.VOD || mode == Mode.SERIES) style = MediaAdapter.STYLE_POSTER;
        else if (mode == Mode.LIVE) style = MediaAdapter.STYLE_CHANNEL;
        else style = MediaAdapter.STYLE_ROW;

        if (savedInstanceState != null) {
            String s = savedInstanceState.getString(STATE_CAT);
            if (s != null) selectedCat = s;
        }

        View btnBack = findViewById(R.id.btnBack);
        TextView tvTitle = findViewById(R.id.tvBrowseTitle);
        tvCount = findViewById(R.id.tvBrowseCount);
        tvEmpty = findViewById(R.id.tvEmpty);
        etSearch = findViewById(R.id.etSearch);
        etCatSearch = findViewById(R.id.etCatSearch);
        progress = findViewById(R.id.browseProgress);
        rvItems = findViewById(R.id.rvItems);
        rvCategories = findViewById(R.id.rvCategories);
        sidebar = findViewById(R.id.sidebar);

        btnSort = findViewById(R.id.btnSort);
        btnSort.setText(SORT_LABELS[sortMode]);
        btnSort.setOnClickListener(v -> {
            sortMode = (sortMode + 1) % (style == MediaAdapter.STYLE_POSTER ? 4 : 3);
            btnSort.setText(SORT_LABELS[sortMode]);
            applyFilters();
        });
        tvTitle.setText(titleForMode());
        btnBack.setOnClickListener(v -> finish());

        itemsAdapter = new MediaAdapter(repo.getFavorites(), this, style);
        rvItems.setHasFixedSize(true);
        rvItems.setItemViewCacheSize(style == MediaAdapter.STYLE_ROW ? 12 : 24);
        if (style == MediaAdapter.STYLE_ROW) {
            rvItems.setLayoutManager(new LinearLayoutManager(this));
        } else {
            rvItems.setLayoutManager(new GridLayoutManager(this, computeSpan()));
        }
        rvItems.setAdapter(itemsAdapter);
        if (style != MediaAdapter.STYLE_ROW) {
            // Hızlı kaydırmada görsel indirmeyi duraklat, durunca sürdür: akıcı kaydırma
            rvItems.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrollStateChanged(@androidx.annotation.NonNull RecyclerView rv, int state) {
                    if (state == RecyclerView.SCROLL_STATE_SETTLING) {
                        com.bumptech.glide.Glide.with(BrowseActivity.this).pauseRequests();
                    } else if (state == RecyclerView.SCROLL_STATE_IDLE) {
                        com.bumptech.glide.Glide.with(BrowseActivity.this).resumeRequests();
                    }
                }
            });
        }

        categoryAdapter = new CategoryAdapter(this);
        rvCategories.setLayoutManager(new LinearLayoutManager(this));
        rvCategories.setAdapter(categoryAdapter);
        if (mode == Mode.FAV || mode == Mode.ALL) {
            sidebar.setVisibility(View.GONE);
        }
        if (mode == Mode.ALL) {
            etSearch.requestFocus();
            getWindow().setSoftInputMode(
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }

        etCatSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterSidebar();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                handler.removeCallbacks(filterRunnable);
                handler.postDelayed(filterRunnable, SEARCH_DEBOUNCE_MS);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
            handler.removeCallbacks(filterRunnable);
            applyFilters();
            return true;
        });

        if (!repo.getAccount().hasSource()) {
            finish();
            return;
        }
        hideAdult = ParentalLock.enabled(this);
        refreshAdult();
        repo.loadInitial(); // süreç yeniden başlatıldıysa veriyi geri yükler
        buildCategories();
        applyFilters();
    }

    @Override
    protected void onStart() {
        super.onStart();
        repo.addListener(repoListener);
        onRepoChanged();
    }

    @Override
    protected void onStop() {
        super.onStop();
        repo.removeListener(repoListener);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_CAT, selectedCat);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        filterToken++;
        filterExec.shutdownNow();
    }

    private void onRepoChanged() {
        progress.setVisibility(repo.isLoading() ? View.VISIBLE : View.GONE);
        refreshAdult();
        buildCategories();
        applyFilters(false);
    }

    private String titleForMode() {
        switch (mode) {
            case VOD:
                return "FİLMLER";
            case SERIES:
                return "DİZİLER";
            case FAV:
                return "FAVORİLER";
            case ALL:
                return "ARAMA";
            default:
                return "CANLI TV";
        }
    }

    private int computeSpan() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float widthDp = dm.widthPixels / dm.density;
        boolean hasSidebar = mode != Mode.FAV && mode != Mode.ALL;
        float sidebarDp = hasSidebar ? getResources().getDimension(R.dimen.sidebar_width) / dm.density : 0f;
        float available = widthDp - sidebarDp - 16f;
        float cell = style == MediaAdapter.STYLE_CHANNEL ? 128f : 112f;
        int span = (int) (available / cell);
        if (span < 2) span = 2;
        if (span > 8) span = 8;
        return span;
    }

    // ------------------------------------------------------------ veri kümeleri

    private List<StreamItem> poolForMode() {
        ContentBundle d = repo.getData();
        switch (mode) {
            case VOD:
                return d.vodItems;
            case SERIES:
                return d.seriesItems;
            default:
                return d.liveItems;
        }
    }

    private List<CategoryOption> categoriesForMode() {
        ContentBundle d = repo.getData();
        switch (mode) {
            case VOD:
                return d.vodCategories;
            case SERIES:
                return d.seriesCategories;
            default:
                return d.liveCategories;
        }
    }

    private void buildCategories() {
        if (mode == Mode.FAV || mode == Mode.ALL) return;
        List<StreamItem> pool = poolForMode();
        Favorites favs = repo.getFavorites();

        ContentBundle cur = repo.getData();
        Set<String> skip = skipFor(mode);
        if (cur != countsFor || countsHide != hideAdult) { // sayımlar yalnızca veri değişince yeniden hesaplanır
            countsCache.clear();
            for (StreamItem it : pool) {
                if (skip.contains(it.categoryId)) continue;
                Integer c = countsCache.get(it.categoryId);
                countsCache.put(it.categoryId, c == null ? 1 : c + 1);
            }
            countsFor = cur;
            countsHide = hideAdult;
        }
        Map<String, Integer> counts = countsCache;
        int favCount = 0;
        if (favs.size() > 0) {
            for (StreamItem it : pool) {
                if (!skip.contains(it.categoryId) && favs.contains(it)) favCount++;
            }
        }

        List<CategoryAdapter.Entry> list = new ArrayList<>();
        int total = 0;
        for (Integer n : counts.values()) total += n;
        list.add(new CategoryAdapter.Entry(CAT_ALL, "TÜMÜ", total));
        list.add(new CategoryAdapter.Entry(CAT_FAV, "★ FAVORİLER", favCount));
        boolean selectedExists = CAT_ALL.equals(selectedCat) || CAT_FAV.equals(selectedCat);
        for (CategoryOption c : categoriesForMode()) {
            if (skip.contains(c.id)) continue;
            Integer n = counts.get(c.id);
            if (n != null && n > 0) {
                list.add(new CategoryAdapter.Entry(c.id, c.title, n));
                if (c.id.equals(selectedCat)) selectedExists = true;
            }
        }
        if (!selectedExists) selectedCat = CAT_ALL;
        allEntries.clear();
        allEntries.addAll(list);
        filterSidebar();
    }

    private void filterSidebar() {
        String q = StreamItem.normalize(etCatSearch.getText().toString().trim());
        if (q.isEmpty()) {
            categoryAdapter.setEntries(new ArrayList<>(allEntries), selectedCat);
            return;
        }
        List<CategoryAdapter.Entry> filtered = new ArrayList<>();
        for (CategoryAdapter.Entry e : allEntries) {
            if (StreamItem.normalize(e.title).contains(q)) filtered.add(e);
        }
        categoryAdapter.setEntries(filtered, selectedCat);
    }

    private void applyFilters() {
        applyFilters(true);
    }

    /** @param resetScroll yalnızca kategori/arama değişince başa dön; veri güncellenince kaldığın yerde kal. */
    private void applyFilters(final boolean resetScroll) {
        // Süzme ve sıralama arka planda: 100 binlerce satırlık listede arayüz takılmaz
        final int tok = ++filterToken;
        final String q = StreamItem.normalize(etSearch.getText().toString().trim());
        final ContentBundle d = repo.getData();
        final Favorites favs = repo.getFavorites();
        final Mode m = mode;
        final String sel = selectedCat;
        final int sort = sortMode;
        final Set<String> aL = adultLive;
        final Set<String> aV = adultVod;
        final Set<String> aS = adultSeries;
        filterExec.execute(() -> {
            final List<StreamItem> out = new ArrayList<>();
            if (m == Mode.ALL) {
                if (!q.isEmpty()) {
                    collect(d.liveItems, q, favs, false, "", aL, out);
                    collect(d.vodItems, q, favs, false, "", aV, out);
                    collect(d.seriesItems, q, favs, false, "", aS, out);
                }
            } else if (m == Mode.FAV) {
                collect(d.liveItems, q, favs, true, "", aL, out);
                collect(d.vodItems, q, favs, true, "", aV, out);
                collect(d.seriesItems, q, favs, true, "", aS, out);
            } else {
                boolean onlyFav = CAT_FAV.equals(sel);
                String cat = (CAT_ALL.equals(sel) || onlyFav) ? "" : sel;
                List<StreamItem> pool = m == Mode.VOD ? d.vodItems : (m == Mode.SERIES ? d.seriesItems : d.liveItems);
                Set<String> skip = m == Mode.VOD ? aV : (m == Mode.SERIES ? aS : aL);
                collect(pool, q, favs, onlyFav, cat, skip, out);
            }
            sortList(out, sort);
            runOnUiThread(() -> {
                if (tok != filterToken || isFinishing() || isDestroyed()) return; // daha yeni bir süzme var
                showResults(out, q, resetScroll);
            });
        });
    }

    private void showResults(List<StreamItem> out, String q, boolean resetScroll) {
        itemsAdapter.setItems(out);
        if (resetScroll) rvItems.scrollToPosition(0);
        tvCount.setText(out.size() + " öğe");

        if (out.isEmpty()) {
            tvEmpty.setVisibility(View.VISIBLE);
            if (mode == Mode.ALL && q.isEmpty()) {
                tvEmpty.setText("Kanal, film veya dizi adı yaz.");
            } else if (repo.isLoading()) {
                tvEmpty.setText("Liste yükleniyor...");
            } else if (!repo.getError().isEmpty()) {
                tvEmpty.setText("Hata: " + repo.getError());
            } else if (mode == Mode.FAV || CAT_FAV.equals(selectedCat)) {
                tvEmpty.setText("Henüz favori yok.\nBir öğenin kalbine dokunarak ekle.");
            } else {
                tvEmpty.setText("Sonuç bulunamadı.");
            }
        } else {
            tvEmpty.setVisibility(View.GONE);
        }
    }

    private static void sortList(List<StreamItem> out, int sortMode) {
        if (sortMode == 1) {
            Collections.sort(out, (a, b) -> a.name.compareToIgnoreCase(b.name));
        } else if (sortMode == 2) {
            Collections.sort(out, (a, b) -> b.name.compareToIgnoreCase(a.name));
        } else if (sortMode == 3) {
            Collections.sort(out, (a, b) -> Float.compare(b.ratingNum, a.ratingNum));
        }
    }

    private void refreshAdult() {
        if (!hideAdult) return;
        ContentBundle d = repo.getData();
        adultLive = ParentalLock.adultIds(d.liveCategories);
        adultVod = ParentalLock.adultIds(d.vodCategories);
        adultSeries = ParentalLock.adultIds(d.seriesCategories);
    }

    private Set<String> skipFor(Mode m) {
        if (m == Mode.VOD) return adultVod;
        if (m == Mode.SERIES) return adultSeries;
        return adultLive;
    }

    private static void collect(List<StreamItem> pool, String q, Favorites favs, boolean onlyFav,
                                String categoryId, Set<String> skipCats, List<StreamItem> out) {
        boolean anyCat = categoryId.isEmpty();
        for (StreamItem it : pool) {
            if (!anyCat && !categoryId.equals(it.categoryId)) continue;
            if (!skipCats.isEmpty() && skipCats.contains(it.categoryId)) continue;
            if (onlyFav && !favs.contains(it)) continue;
            if (q.isEmpty() || it.searchKey.contains(q)) {
                out.add(it);
            }
        }
    }

    // ------------------------------------------------------------ olaylar

    @Override
    public void onCategorySelected(String id) {
        selectedCat = id;
        categoryAdapter.setSelectedId(id);
        applyFilters();
    }

    @Override
    public void onItemClick(StreamItem item) {
        Account account = repo.getAccount();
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
            for (StreamItem s : itemsAdapter.getItems()) {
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
        boolean nowFav = repo.getFavorites().toggle(item);
        Toast.makeText(this, nowFav ? "Favorilere eklendi" : "Favorilerden çıkarıldı",
                Toast.LENGTH_SHORT).show();
        buildCategories();
        if (mode == Mode.FAV || CAT_FAV.equals(selectedCat)) {
            applyFilters(false);
        }
    }
}
