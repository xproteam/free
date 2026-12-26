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

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Canlı TV / Filmler / Diziler / Favoriler / Arama / Son izlenenler.
 * Solda kategori paneli, sağda liste veya afiş ızgarası.
 * Süzme, sayma ve sıralama arka plan iş parçacığında yapılır (yüz binlerce öğede bile arayüz takılmaz).
 */
@UnstableApi
public class BrowseActivity extends BaseActivity
        implements MediaAdapter.Listener, CategoryAdapter.Listener {

    public static final String EXTRA_MODE = "mode";
    public static final String MODE_LIVE = "live";
    public static final String MODE_VOD = "vod";
    public static final String MODE_SERIES = "series";
    public static final String MODE_FAV = "fav";
    public static final String MODE_ALL = "all";
    public static final String MODE_HISTORY = "history";

    private static final String CAT_ALL = "__all";
    private static final String CAT_FAV = "__fav";
    private static final String STATE_CAT = "cat";
    private static final long SEARCH_DEBOUNCE_MS = 250L;

    private enum Mode {LIVE, VOD, SERIES, FAV, ALL, HISTORY}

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

    private static final String[] SORT_LABELS = {"Sırala: Varsayılan", "Sırala: A → Z", "Sırala: Z → A", "Sırala: Puan", "Sırala: Son eklenen"};
    private int sortMode = 0;
    private boolean hideAdult;
    private Set<String> adultLive = new HashSet<>();
    private Set<String> adultVod = new HashSet<>();
    private Set<String> adultSeries = new HashSet<>();
    private TextView btnSort;
    private TextView btnCategories; // yalnızca dikey düzende var

    private String selectedCat = CAT_ALL;

    // ---- Canlı TV bölünmüş görünüm: köşede küçük oynatıcı
    private boolean previewEnabled = false;
    private PreviewPlayer preview;
    private StreamItem previewItem;
    private boolean returningFromPlayer = false;
    private View previewPane;
    private TextView tvPreviewTitle;
    private TextView tvPreviewCat;
    private TextView tvPreviewEpg;
    private TextView tvPreviewHint;
    private TextView btnPreviewFav;
    private View pbPreview;
    private int epgToken = 0;
    private boolean tvFocusPending = true;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService filterExec = Executors.newSingleThreadExecutor();
    private int filterGen = 0;

    // Ekranda gösterilen verinin «parmak izi»: değişmediyse geri dönüşte hiçbir şey yeniden hesaplanmaz
    private ContentBundle shownData;
    private Favorites shownFav;
    private int shownFavVersion = -1;
    private boolean shownAdult;

    private final Runnable filterRunnable = () -> rebuild(true);
    private final Repository.Listener repoListener = this::onRepoChanged;

    /** Arka plana verilen girdilerin değişmez kopyası. */
    private static final class Snapshot {
        final Context app;
        final Mode mode;
        final ContentBundle data;
        final Favorites favs;
        final String query;
        final String selectedCat;
        final int sortMode;
        final Set<String> adultLive;
        final Set<String> adultVod;
        final Set<String> adultSeries;
        final String scope;

        Snapshot(Context app, Mode mode, ContentBundle data, Favorites favs, String query, String selectedCat,
                 int sortMode, Set<String> adultLive, Set<String> adultVod, Set<String> adultSeries,
                 String scope) {
            this.app = app;
            this.mode = mode;
            this.data = data;
            this.favs = favs;
            this.query = query;
            this.selectedCat = selectedCat;
            this.sortMode = sortMode;
            this.adultLive = adultLive;
            this.adultVod = adultVod;
            this.adultSeries = adultSeries;
            this.scope = scope;
        }
    }

    private static final class Result {
        List<CategoryAdapter.Entry> entries; // null: kategori paneli yok
        String selectedCat;
        List<StreamItem> items = new ArrayList<>();
    }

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
        else if (MODE_HISTORY.equals(m)) mode = Mode.HISTORY;
        else mode = Mode.LIVE;
        if (mode == Mode.VOD || mode == Mode.SERIES) style = MediaAdapter.STYLE_POSTER;
        else if (mode == Mode.LIVE) style = MediaAdapter.STYLE_CHANNEL;
        else style = MediaAdapter.STYLE_ROW;
        // Canlı TV: köşede önizleme açıksa kanallar liste olarak gösterilir (ızgara yerine)
        previewEnabled = mode == Mode.LIVE && Settings.livePreview(this);
        if (previewEnabled) style = MediaAdapter.STYLE_ROW;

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
        sortMode = Settings.sortMode(this, mode.name());
        // Film/dizi: puan sıralaması; Xtream'de ayrıca «Son eklenen»
        final int sortCount = style != MediaAdapter.STYLE_POSTER ? 3 : (repo.getAccount().isXtream() ? 5 : 4);
        if (sortMode >= sortCount) sortMode = 0;
        if (mode == Mode.HISTORY) {
            btnSort.setText("Geçmişi temizle");
            btnSort.setOnClickListener(v -> confirmClearHistory());
        } else {
            btnSort.setText(SORT_LABELS[sortMode]);
            btnSort.setOnClickListener(v -> {
                sortMode = (sortMode + 1) % sortCount;
                btnSort.setText(SORT_LABELS[sortMode]);
                Settings.setSortMode(this, mode.name(), sortMode);
                rebuild(true);
            });
        }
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
        rvItems.setItemAnimator(null); // değişimlerde animasyon maliyeti yok (zayıf cihazlarda akıcılık)
        rvItems.getRecycledViewPool().setMaxRecycledViews(0, 30);
        // Hızlı kaydırmada (fling) görsel indirmeyi duraklat, durunca sürdür: düşük donanımda belirgin akıcılık
        rvItems.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_SETTLING) {
                    Glide.with(BrowseActivity.this).pauseRequests();
                } else {
                    Glide.with(BrowseActivity.this).resumeRequests();
                }
            }
        });
        setupPreview();
        setupBackHandling();

        categoryAdapter = new CategoryAdapter(this);
        rvCategories.setLayoutManager(new LinearLayoutManager(this));
        rvCategories.setAdapter(categoryAdapter);
        if (!hasSidebar()) {
            sidebar.setVisibility(View.GONE);
        }
        btnCategories = findViewById(R.id.btnCategories); // yatay düzende yok (null)
        if (btnCategories != null) {
            btnCategories.setVisibility(hasCategories() ? View.VISIBLE : View.GONE);
            btnCategories.setOnClickListener(v -> showCategoryDialog());
        }
        if (mode == Mode.ALL) {
            etSearch.requestFocus();
            getWindow().setSoftInputMode(
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }

        etCatSearch.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterSidebar();
            }
        });

        etSearch.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                handler.removeCallbacks(filterRunnable);
                handler.postDelayed(filterRunnable, SEARCH_DEBOUNCE_MS);
            }
        });
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
            handler.removeCallbacks(filterRunnable);
            rebuild(true);
            return true;
        });

        if (!repo.getAccount().hasSource()) {
            finish();
            return;
        }
        repo.loadInitial(); // süreç yeniden başlatıldıysa veriyi geri yükler
        // İlk hesaplamayı onStart yapar (burada ayrıca yapmak işi ikiye katlıyordu)
    }

    private boolean hasCategories() {
        return mode == Mode.LIVE || mode == Mode.VOD || mode == Mode.SERIES;
    }

    private boolean isPortrait() {
        return getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_PORTRAIT;
    }

    /** Sol kategori paneli yalnızca yatay düzende gösterilir; dikeyde «Kategoriler» düğmesi kullanılır. */
    private boolean hasSidebar() {
        return hasCategories() && !isPortrait();
    }

    @Override
    protected void onStart() {
        super.onStart();
        repo.addListener(repoListener);
        progress.setVisibility(repo.isLoading() ? View.VISIBLE : View.GONE);
        boolean changed = shownData != repo.getData()
                || shownFav != repo.getFavorites()
                || shownFavVersion != repo.getFavorites().version()
                || shownAdult != ParentalLock.enabled(this)
                || mode == Mode.HISTORY; // geçmiş oynatıcıdan dönünce değişmiş olabilir
        if (changed) rebuild(false); // kaldığın yerde kal; yalnızca kategori/arama değişince başa dön
        resumePreview();
    }

    @Override
    protected void onStop() {
        super.onStop();
        repo.removeListener(repoListener);
        releasePreview();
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
        filterExec.shutdownNow();
    }

    private void onRepoChanged() {
        progress.setVisibility(repo.isLoading() ? View.VISIBLE : View.GONE);
        rebuild(false);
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
            case HISTORY:
                return "SON İZLENENLER";
            default:
                return "CANLI TV";
        }
    }

    private int computeSpan() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float widthDp = dm.widthPixels / dm.density;
        float sidebarDp = hasSidebar() ? getResources().getDimension(R.dimen.sidebar_width) / dm.density : 0f;
        float available = widthDp - sidebarDp - 16f;
        float cell = style == MediaAdapter.STYLE_CHANNEL ? 128f : 112f;
        int span = (int) (available / cell);
        if (span < 2) span = 2;
        if (span > 8) span = 8;
        return span;
    }

    // ------------------------------------------------------------ yeniden hesaplama (arka plan)

    private void refreshAdult() {
        hideAdult = ParentalLock.enabled(this);
        if (!hideAdult) {
            adultLive = new HashSet<>();
            adultVod = new HashSet<>();
            adultSeries = new HashSet<>();
            return;
        }
        ContentBundle d = repo.getData();
        adultLive = ParentalLock.adultIds(d.liveCategories);
        adultVod = ParentalLock.adultIds(d.vodCategories);
        adultSeries = ParentalLock.adultIds(d.seriesCategories);
    }

    /** @param resetScroll yalnızca kategori/arama/sıralama değişince başa dön; veri güncellenince kaldığın yerde kal. */
    private void rebuild(final boolean resetScroll) {
        refreshAdult();
        shownData = repo.getData();
        shownFav = repo.getFavorites();
        shownFavVersion = shownFav.version();
        shownAdult = hideAdult;

        final int gen = ++filterGen;
        final Snapshot snap = new Snapshot(getApplicationContext(), mode, shownData, shownFav,
                StreamItem.normalize(etSearch.getText().toString().trim()), selectedCat, sortMode,
                adultLive, adultVod, adultSeries, repo.getAccount().cacheKey());
        try {
            filterExec.execute(() -> {
                Result computed;
                String failure = null;
                try {
                    computed = compute(snap);
                } catch (Throwable t) {
                    // Arka plan iş parçacığındaki beklenmedik hata uygulamayı kapatmasın; ekranda gösterilsin
                    android.util.Log.e("BrowseActivity", "Liste hazırlanamadı", t);
                    computed = new Result();
                    failure = t instanceof OutOfMemoryError ? "bellek yetersiz"
                            : t.getClass().getSimpleName();
                }
                final Result r = computed;
                final String fail = failure;
                handler.post(() -> {
                    if (gen != filterGen || isFinishing() || isDestroyed()) return; // daha yeni istek var
                    apply(r, snap, resetScroll);
                    if (fail != null) {
                        tvEmpty.setVisibility(View.VISIBLE);
                        tvEmpty.setText("Liste hazırlanamadı (" + fail + ").\nGeri dönüp tekrar dene.");
                    }
                });
            });
        } catch (RuntimeException ignored) {
            // etkinlik kapanırken yürütücü kapatılmış olabilir
        }
    }

    private static Result compute(Snapshot s) {
        Result r = new Result();
        r.selectedCat = s.selectedCat;
        String q = s.query;
        ContentBundle d = s.data;

        if (s.mode == Mode.HISTORY) {
            for (StreamItem it : HistoryStore.list(s.app, s.scope)) {
                if (it.matches(q) && !ParentalLock.hides(s.app, it)) r.items.add(it);
            }
            return r;
        }
        if (s.mode == Mode.ALL) {
            if (!q.isEmpty()) {
                collect(d.liveItems, q, s.favs, false, "", s.adultLive, r.items);
                collect(d.vodItems, q, s.favs, false, "", s.adultVod, r.items);
                collect(d.seriesItems, q, s.favs, false, "", s.adultSeries, r.items);
            }
            sort(r.items, s.sortMode);
            return r;
        }
        if (s.mode == Mode.FAV) {
            collect(d.liveItems, q, s.favs, true, "", s.adultLive, r.items);
            collect(d.vodItems, q, s.favs, true, "", s.adultVod, r.items);
            collect(d.seriesItems, q, s.favs, true, "", s.adultSeries, r.items);
            sort(r.items, s.sortMode);
            return r;
        }

        List<StreamItem> pool;
        List<CategoryOption> cats;
        Set<String> skip;
        if (s.mode == Mode.VOD) {
            pool = d.vodItems;
            cats = d.vodCategories;
            skip = s.adultVod;
        } else if (s.mode == Mode.SERIES) {
            pool = d.seriesItems;
            cats = d.seriesCategories;
            skip = s.adultSeries;
        } else {
            pool = d.liveItems;
            cats = d.liveCategories;
            skip = s.adultLive;
        }

        // Kategori sayıları (gizlenen yetişkin kategoriler sayıya da katılmaz)
        Map<String, Integer> counts = new HashMap<>();
        boolean hasSkip = !skip.isEmpty();
        boolean anyFav = s.favs.size() > 0;
        int total = 0;
        int favCount = 0;
        for (StreamItem it : pool) {
            if (hasSkip && skip.contains(it.categoryId)) continue;
            total++;
            Integer c = counts.get(it.categoryId);
            counts.put(it.categoryId, c == null ? 1 : c + 1);
            if (anyFav && s.favs.contains(it)) favCount++;
        }
        List<CategoryAdapter.Entry> entries = new ArrayList<>();
        entries.add(new CategoryAdapter.Entry(CAT_ALL, "TÜMÜ", total));
        entries.add(new CategoryAdapter.Entry(CAT_FAV, "★ FAVORİLER", favCount));
        boolean exists = CAT_ALL.equals(s.selectedCat) || CAT_FAV.equals(s.selectedCat);
        for (CategoryOption c : cats) {
            if (hasSkip && skip.contains(c.id)) continue;
            Integer n = counts.get(c.id);
            if (n != null && n > 0) {
                entries.add(new CategoryAdapter.Entry(c.id, c.title, n));
                if (c.id.equals(s.selectedCat)) exists = true;
            }
        }
        r.entries = entries;
        if (!exists) r.selectedCat = CAT_ALL;

        boolean onlyFav = CAT_FAV.equals(r.selectedCat);
        String cat = (CAT_ALL.equals(r.selectedCat) || onlyFav) ? "" : r.selectedCat;
        collect(pool, q, s.favs, onlyFav, cat, skip, r.items);
        sort(r.items, s.sortMode);
        return r;
    }

    private static void collect(List<StreamItem> pool, String q, Favorites favs, boolean onlyFav,
                                String categoryId, Set<String> skipCats, List<StreamItem> out) {
        boolean anyCat = categoryId.isEmpty();
        boolean hasSkip = !skipCats.isEmpty();
        boolean noQuery = q.isEmpty();
        if (onlyFav && favs.size() == 0) return;
        for (StreamItem it : pool) {
            if (!anyCat && !categoryId.equals(it.categoryId)) continue;
            if (hasSkip && skipCats.contains(it.categoryId)) continue;
            if (onlyFav && !favs.contains(it)) continue;
            if (noQuery || it.matches(q)) out.add(it);
        }
    }

    private static void sort(List<StreamItem> out, int sortMode) {
        if (sortMode == 1 || sortMode == 2) {
            StreamItem.sortByName(out, sortMode == 2);
        } else if (sortMode == 3) {
            Collections.sort(out, new Comparator<StreamItem>() {
                @Override
                public int compare(StreamItem a, StreamItem b) {
                    return Float.compare(b.ratingValue, a.ratingValue);
                }
            });
        } else if (sortMode == 4) {
            Collections.sort(out, new Comparator<StreamItem>() {
                @Override
                public int compare(StreamItem a, StreamItem b) {
                    return Long.compare(b.added, a.added);
                }
            });
        }
    }

    /** Ana iş parçacığı: hazır sonucu ekrana uygular. */
    private void apply(Result r, Snapshot snap, boolean resetScroll) {
        selectedCat = r.selectedCat;
        if (r.entries != null) {
            allEntries.clear();
            allEntries.addAll(r.entries);
            filterSidebar();
        }
        updateCategoryButton();
        itemsAdapter.setItems(r.items);
        if (resetScroll) rvItems.scrollToPosition(0);
        if (tvFocusPending && !r.items.isEmpty() && Ui.isTv(this)) {
            // Kumandada başlangıç odağı: kanal/film listesinin ilk öğesi
            tvFocusPending = false;
            rvItems.post(() -> {
                View first = rvItems.getChildAt(0);
                if (first != null) first.requestFocus();
            });
        }
        tvCount.setText(r.items.size() + " öğe");

        if (r.items.isEmpty()) {
            tvEmpty.setVisibility(View.VISIBLE);
            if (mode == Mode.ALL && snap.query.isEmpty()) {
                tvEmpty.setText("Kanal, film veya dizi adı yaz.");
            } else if (repo.isLoading() && repo.getData().total() == 0) {
                tvEmpty.setText("Liste yükleniyor...");
            } else if (!repo.getError().isEmpty() && repo.getData().total() == 0) {
                tvEmpty.setText("Hata: " + repo.getError());
            } else if (mode == Mode.HISTORY) {
                tvEmpty.setText("Henüz izlediğin bir şey yok.");
            } else if (mode == Mode.FAV || CAT_FAV.equals(selectedCat)) {
                tvEmpty.setText("Henüz favori yok.\nBir öğenin kalbine dokunarak ekle.");
            } else {
                tvEmpty.setText("Sonuç bulunamadı.");
            }
        } else {
            tvEmpty.setVisibility(View.GONE);
        }
    }

    private void updateCategoryButton() {
        if (btnCategories == null) return;
        String title = "Tüm kategoriler";
        for (CategoryAdapter.Entry e : allEntries) {
            if (e.id.equals(selectedCat)) {
                title = e.title;
                break;
            }
        }
        btnCategories.setText("☰  " + title + "  ▾");
    }

    /** Dikey düzende: aranabilir kategori listesi penceresi. */
    private void showCategoryDialog() {
        View v = getLayoutInflater().inflate(R.layout.dialog_categories, null);
        final EditText et = v.findViewById(R.id.etDlgCatSearch);
        RecyclerView rv = v.findViewById(R.id.rvDlgCategories);
        final AlertDialog[] dlg = new AlertDialog[1];
        final CategoryAdapter ad = new CategoryAdapter(id -> {
            if (dlg[0] != null) dlg[0].dismiss();
            onCategorySelected(id);
        });
        rv.setLayoutManager(new LinearLayoutManager(this));
        rv.setAdapter(ad);
        ad.setEntries(new ArrayList<>(allEntries), selectedCat);
        et.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = StreamItem.normalize(s.toString().trim());
                List<CategoryAdapter.Entry> list = new ArrayList<>();
                for (CategoryAdapter.Entry e : allEntries) {
                    if (q.isEmpty() || StreamItem.normalize(e.title).contains(q)) list.add(e);
                }
                ad.setEntries(list, selectedCat);
            }
        });
        dlg[0] = new AlertDialog.Builder(this).setView(v).create();
        Ui.show(dlg[0]);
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

    private void confirmClearHistory() {
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Geçmişi temizle")
                .setMessage("Son izlenenler listesi silinecek. Favoriler ve kaldığın yerler etkilenmez.")
                .setPositiveButton("Temizle", (dialog, which) -> {
                    HistoryStore.clear(this, repo.getAccount().cacheKey());
                    rebuild(true);
                })
                .setNegativeButton("Vazgeç", null)
                .create();
        Ui.show(d);
    }

    // ------------------------------------------------------------ olaylar

    @Override
    public void onCategorySelected(String id) {
        selectedCat = id;
        categoryAdapter.setSelectedId(id);
        rebuild(true);
    }

    @Override
    public void onItemClick(StreamItem item) {
        Account account = repo.getAccount();
        if (item.isSeriesContainer()) {
            if (!account.isXtream() && !item.id.startsWith(SeriesGrouper.ID_PREFIX)) {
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

        if (item.kind == StreamItem.Kind.VOD && !item.hasDirectUrl() && account.isXtream()) {
            // Film: önce ayrıntı sayfası (özet, oyuncu, Devam et / Favori / Fragman)
            Intent d = new Intent(this, DetailActivity.class);
            d.putExtra(DetailActivity.EXTRA_ID, item.id);
            d.putExtra(DetailActivity.EXTRA_NAME, item.name);
            d.putExtra(DetailActivity.EXTRA_ICON, item.icon);
            d.putExtra(DetailActivity.EXTRA_EXT, item.ext);
            d.putExtra(DetailActivity.EXTRA_RATING, item.rating);
            d.putExtra(DetailActivity.EXTRA_CAT_ID, item.categoryId);
            d.putExtra(DetailActivity.EXTRA_CAT_NAME, item.categoryName);
            startActivity(d);
            return;
        }

        String url = item.resolvePlayUrl(account.host, account.user, account.pass);
        if (url.isEmpty()) {
            Toast.makeText(this, "Oynatma adresi oluşturulamadı. Kaynak bilgilerini kontrol et.",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        if (previewEnabled && item.kind == StreamItem.Kind.LIVE) {
            // Kanala dokun/OK: köşede önizle; aynı kanala tekrar dokun/OK: tam ekran
            if (previewItem != null && sameStream(previewItem, item)) {
                playFullscreen(item);
            } else {
                startPreview(item);
            }
            return;
        }
        playFullscreen(item);
    }

    private void playFullscreen(StreamItem item) {
        releasePreview(); // iki donanım çözücüsü birden açık kalmasın (zayıf TV kutularında önemli)
        // Kuyruk: canlıda aynı türdeki görünen kanallar (kanal değiştirme), filmde yalnızca kendisi
        List<StreamItem> queue = new ArrayList<>();
        int startIndex = 0;
        if (item.kind == StreamItem.Kind.VOD
                || (mode == Mode.HISTORY && item.kind == StreamItem.Kind.SERIES)) {
            // Geçmiş sırası bölüm sırası değildir: otomatik «sonraki» alakasız/önceki bölümü açmasın
            queue.add(item);
        } else {
            boolean found = false;
            for (StreamItem s : itemsAdapter.getItems()) {
                if (s.kind != item.kind || s.isSeriesContainer()) continue;
                if (sameStream(s, item)) {
                    startIndex = queue.size();
                    found = true;
                }
                queue.add(s);
            }
            if (!found) {
                // Öğe görünen listede yok (örn. geçmişten gelen önizleme kanalı): başa ekle
                queue.add(0, item);
                startIndex = 0;
            }
        }
        PlaybackQueue.set(queue, startIndex);
        returningFromPlayer = true;
        startActivity(new Intent(this, PlayerActivity.class));
    }

    // ------------------------------------------------------------ Canlı TV önizleme (köşedeki oynatıcı)

    private static boolean sameStream(StreamItem a, StreamItem b) {
        return a.kind == b.kind && a.id.equals(b.id) && a.directUrl.equals(b.directUrl);
    }

    private void setupPreview() {
        previewPane = findViewById(R.id.previewPane);
        if (!previewEnabled) {
            previewPane.setVisibility(View.GONE);
            return;
        }
        previewPane.setVisibility(View.VISIBLE);
        // Önizleme paneline yer açmak için kategori paneli daralır
        sidebar.getLayoutParams().width = getResources().getDimensionPixelSize(R.dimen.sidebar_width_live);
        sidebar.requestLayout();

        tvPreviewTitle = findViewById(R.id.tvPreviewTitle);
        tvPreviewCat = findViewById(R.id.tvPreviewCat);
        tvPreviewEpg = findViewById(R.id.tvPreviewEpg);
        tvPreviewHint = findViewById(R.id.tvPreviewHint);
        btnPreviewFav = findViewById(R.id.btnPreviewFav);
        pbPreview = findViewById(R.id.pbPreview);

        findViewById(R.id.previewView).setOnClickListener(v -> {
            if (previewItem != null) playFullscreen(previewItem);
        });
        findViewById(R.id.btnPreviewFull).setOnClickListener(v -> {
            if (previewItem != null) playFullscreen(previewItem);
            else Toast.makeText(this, "Önce bir kanal seç.", Toast.LENGTH_SHORT).show();
        });
        btnPreviewFav.setOnClickListener(v -> {
            if (previewItem != null) {
                onFavoriteToggle(previewItem);
                updatePreviewFav();
            }
        });
        // Oynatılan kanalı listede işaretle
        itemsAdapter.setMetaProvider(it ->
                previewItem != null && sameStream(it, previewItem) ? "▶ Önizlemede" : "");
    }

    private boolean previewAllowedNow() {
        // Mobil veride (ölçülü bağlantı) otomatik önizleme veri harcar: ayardan açılmadıkça kapalı
        // Chromecast açıkken kanal doğrudan TV'ye gider; ikinci bağlantı açılmaz
        return !CastHelper.isCasting(this) && (Settings.previewOnMobileData(this) || !Ui.isMetered(this));
    }

    /** Ekran görününce: tam ekrandan dönüldüyse en son izlenen kanalı, yoksa geçmişteki son kanalı önizler. */
    private void resumePreview() {
        if (!previewEnabled) return;
        StreamItem q = PlaybackQueue.current();
        // Kuyruktaki kanal yalnızca ilk açılışta veya tam ekrandan dönüşte alınır;
        // yoksa uygulamaya geri dönünce son seçtiğin önizleme eskisiyle değişirdi
        boolean useQueue = previewItem == null || returningFromPlayer;
        returningFromPlayer = false;
        if (useQueue && q != null && q.kind == StreamItem.Kind.LIVE && !ParentalLock.hides(this, q)) {
            previewItem = q; // tam ekranda kanal değiştirdiysen son kanal görünür
        }
        if (previewItem == null) {
            for (StreamItem h : HistoryStore.list(this, repo.getAccount().cacheKey())) {
                if (h.kind == StreamItem.Kind.LIVE && !ParentalLock.hides(this, h)) {
                    previewItem = h;
                    break;
                }
            }
        }
        if (previewItem == null) {
            tvPreviewHint.setVisibility(View.VISIBLE);
            return;
        }
        updatePreviewInfo();
        itemsAdapter.notifyDataSetChanged(); // «Önizlemede» işareti doğru kanalda olsun
        if (previewAllowedNow()) {
            startPlayer(previewItem);
        } else {
            tvPreviewHint.setText("Önizleme kapalı (mobil veri veya Chromecast).\nTam ekran için ▶ düğmesine bas.");
            tvPreviewHint.setVisibility(View.VISIBLE);
        }
    }

    private void startPreview(StreamItem item) {
        if (!previewAllowedNow()) {
            playFullscreen(item); // veri tasarrufu: doğrudan tam ekran (eski davranış)
            return;
        }
        StreamItem old = previewItem;
        previewItem = item;
        updatePreviewInfo();
        startPlayer(item);
        refreshRow(old); // «Önizlemede» işareti: yalnızca iki satır yeniden çizilir
        refreshRow(item);
    }

    private void refreshRow(StreamItem item) {
        if (item == null) return;
        List<StreamItem> list = itemsAdapter.getItems();
        for (int i = 0; i < list.size(); i++) {
            if (sameStream(list.get(i), item)) {
                itemsAdapter.notifyItemChanged(i);
                return;
            }
        }
    }

    private void startPlayer(StreamItem item) {
        if (preview == null) {
            preview = new PreviewPlayer(this, (PlayerView) findViewById(R.id.previewView),
                    (buffering, error) -> {
                        if (isFinishing() || isDestroyed()) return;
                        pbPreview.setVisibility(buffering ? View.VISIBLE : View.GONE);
                        if (error != null) {
                            tvPreviewHint.setText(error);
                            tvPreviewHint.setVisibility(View.VISIBLE);
                        } else if (!buffering) {
                            tvPreviewHint.setVisibility(View.GONE);
                        }
                    });
        }
        tvPreviewHint.setVisibility(View.GONE);
        preview.play(item, repo.getAccount());
    }

    private void releasePreview() {
        epgToken++;
        if (preview != null) {
            preview.release();
            preview = null;
        }
    }

    private void updatePreviewInfo() {
        if (previewItem == null) return;
        tvPreviewTitle.setText(previewItem.name);
        tvPreviewCat.setText(previewItem.categoryName);
        tvPreviewEpg.setText("");
        updatePreviewFav();

        Account a = repo.getAccount();
        if (a.isXtream() && !previewItem.hasDirectUrl()) {
            final int tok = ++epgToken;
            EpgRepository.load(a, previewItem.id, false, list -> {
                if (tok != epgToken || isFinishing() || isDestroyed()) return;
                tvPreviewEpg.setText(summarizeEpg(list));
            });
        }
    }

    private void updatePreviewFav() {
        if (previewItem == null) return;
        boolean fav = repo.getFavorites().contains(previewItem);
        btnPreviewFav.setText(fav ? "♥" : "♡");
    }

    private static String summarizeEpg(List<EpgEntry> list) {
        long now = System.currentTimeMillis() / 1000L;
        EpgEntry cur = null;
        EpgEntry next = null;
        for (EpgEntry e : list) {
            if (e.isNow(now)) cur = e;
            else if (e.start > now && (next == null || e.start < next.start)) next = e;
        }
        StringBuilder sb = new StringBuilder();
        if (cur != null) sb.append("Şimdi: ").append(cur.title);
        if (next != null) {
            if (sb.length() > 0) sb.append("\n");
            sb.append("Sonra: ").append(next.title);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ geri tuşu (kumanda / TV)

    private void setupBackHandling() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                // TV'de içerikteyken Geri önce kategori paneline döner; panelde Geri ekrandan çıkar
                if (Ui.isTv(BrowseActivity.this) && hasSidebar() && !rvCategories.hasFocus()
                        && !etCatSearch.hasFocus()) {
                    rvCategories.requestFocus();
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });
    }

    @Override
    public void onFavoriteToggle(StreamItem item) {
        boolean nowFav = repo.getFavorites().toggle(item);
        Toast.makeText(this, nowFav ? "Favorilere eklendi" : "Favorilerden çıkarıldı",
                Toast.LENGTH_SHORT).show();
        rebuild(false); // kategori sayıları ve (favori görünümünde) liste güncellensin
    }

    /** Yalnızca onTextChanged'i kullanan sade TextWatcher. */
    private abstract static class SimpleWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void afterTextChanged(Editable s) {
        }
    }
}
