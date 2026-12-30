package com.iptv.oynatici;

import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.FocusFinder;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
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
    private CastHelper castHelper;
    private static final int REQ_VOICE = 41;
    private int lastItemPos = 0;            // kumandada listede kalınan yer
    private boolean focusItemsPending = false;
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
        setContentView(Ui.isTv(this) ? R.layout.activity_browse_tv : R.layout.activity_browse);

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
        // Canlı kanal açılabilen her ekranda: tam ekrandan dönünce önizlemeli görünüm gelir
        previewEnabled = mode != Mode.VOD && mode != Mode.SERIES && Settings.livePreview(this);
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
        itemsAdapter.setShowNumbers(mode == Mode.LIVE);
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
        setupBottomNav();
        itemsAdapter.setLongPressListener(this::showItemMenu);
        findViewById(R.id.btnVoice).setOnClickListener(v -> startVoiceSearch());
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((old, now) -> {
            if (within(now, rvItems)) {
                View item = rvItems.findContainingItemView(now);
                if (item == null) return;
                int pos = rvItems.getChildAdapterPosition(item);
                if (pos != RecyclerView.NO_POSITION) lastItemPos = pos;
            }
        });

        categoryAdapter = new CategoryAdapter(this);
        categoryAdapter.setLongPressListener(this::onCategoryLongPress);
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
        RecentSearches.attach(etSearch);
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
        if (castHelper != null) castHelper.register();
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
        if (castHelper != null) castHelper.unregister();
        repo.removeListener(repoListener);
        releasePreview();
        // Tam ekrana devredilen oynatıcıdan küçük görünümü ayır (dönüşte yeniden bağlanabilsin)
        PlayerView small = findViewById(R.id.previewView);
        if (small != null) small.setPlayer(null);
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
        float cell = (style == MediaAdapter.STYLE_CHANNEL ? 128f : 112f)
                * new float[]{0.8f, 1f, 1.35f}[Settings.cardSize(this)];
        int span = (int) (available / cell);
        if (span < 2) span = 2;
        if (span > 10) span = 10;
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
        if (ChildMode.enabled(this)) {
            Set<String> ok = ChildMode.allowed(this, repo.getAccount().cacheKey());
            ChildMode.addBlocked(ok, d.liveItems, StreamItem.Kind.LIVE, adultLive);
            ChildMode.addBlocked(ok, d.vodItems, StreamItem.Kind.VOD, adultVod);
            ChildMode.addBlocked(ok, d.seriesItems, StreamItem.Kind.SERIES, adultSeries);
        }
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
                Extras.skip(this, repo.getAccount().cacheKey(), StreamItem.Kind.LIVE, adultLive),
                Extras.skip(this, repo.getAccount().cacheKey(), StreamItem.Kind.VOD, adultVod),
                Extras.skip(this, repo.getAccount().cacheKey(), StreamItem.Kind.SERIES, adultSeries),
                repo.getAccount().cacheKey());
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
            if (s.sortMode == 0) s.favs.sortByOrder(r.items);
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
        if (onlyFav && s.sortMode == 0) s.favs.sortByOrder(r.items);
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
            buildChips();
            filterSidebar();
        }
        updateCategoryButton();
        boolean tv = Ui.isTv(this);
        boolean hadItemFocus = within(getCurrentFocus(), rvItems);
        boolean hadCatFocus = within(getCurrentFocus(), rvCategories);
        itemsAdapter.setItems(r.items);
        if (resetScroll) {
            rvItems.scrollToPosition(0);
            lastItemPos = 0;
        }
        if (tv && !tvFocusPending) {
            // Liste yenilenince odak üstteki geri tuşuna kaçmasın
            if (!r.items.isEmpty() && (focusItemsPending || hadItemFocus)) {
                focusItemsPending = false;
                rvItems.postDelayed(this::focusItems, 60L);
            } else if (hadCatFocus || hadItemFocus || focusItemsPending) {
                focusItemsPending = false;
                rvCategories.postDelayed(this::focusSidebar, 60L);
            }
        }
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
                tvEmpty.setText("Henüz favori yok.\nKalbe dokun veya öğede OK / parmağını basılı tut.");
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
        btnCategories.setText("☰");
        btnCategories.setContentDescription("Kategoriler: " + title);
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

    private String chipKey = "";

    /** Dikey ekranda kategoriler yana kayan düğmeler olarak da görünür. */
    private void buildChips() {
        LinearLayout row = findViewById(R.id.chipRow);
        if (row == null || !hasCategories()) return;
        StringBuilder key = new StringBuilder(selectedCat);
        for (CategoryAdapter.Entry e : allEntries) key.append('|').append(e.id);
        if (key.toString().equals(chipKey)) return;
        chipKey = key.toString();
        row.removeAllViews();
        float d = getResources().getDisplayMetrics().density;
        TextView selected = null;
        for (CategoryAdapter.Entry e : allEntries) {
            final String id = e.id;
            boolean on = id.equals(selectedCat);
            TextView chip = new TextView(this);
            chip.setText(e.title);
            chip.setSingleLine(true);
            chip.setTextSize(13f);
            chip.setTextColor(getResources().getColor(on ? R.color.on_accent : R.color.text_primary));
            chip.setBackgroundResource(R.drawable.bg_button_soft);
            if (on) {
                chip.getBackground().mutate().setColorFilter(getResources().getColor(R.color.accent),
                        android.graphics.PorterDuff.Mode.SRC_IN);
                selected = chip;
            }
            chip.setPadding((int) (14 * d), (int) (8 * d), (int) (14 * d), (int) (8 * d));
            chip.setOnClickListener(v -> onCategorySelected(id));
            chip.setOnLongClickListener(v -> onCategoryLongPress(id));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd((int) (8 * d));
            row.addView(chip, lp);
        }
        findViewById(R.id.chipScroll).setVisibility(View.VISIBLE);
        final View target = selected;
        if (target != null) {
            final View scroll = findViewById(R.id.chipScroll);
            scroll.post(() -> scroll.scrollTo(Math.max(0, target.getLeft() - (int) (40 * d)), 0));
        }
    }

    private void setupBottomNav() {
        int[] ids = {R.id.navLive, R.id.navMovies, R.id.navSeries, R.id.navFav};
        String[] modes = {MODE_LIVE, MODE_VOD, MODE_SERIES, MODE_FAV};
        Mode[] values = {Mode.LIVE, Mode.VOD, Mode.SERIES, Mode.FAV};
        for (int i = 0; i < ids.length; i++) {
            TextView tab = findViewById(ids[i]);
            if (tab == null) return; // yatay düzende alt menü yok
            if (mode == values[i]) {
                tab.setTextColor(getResources().getColor(R.color.accent));
                android.graphics.drawable.Drawable top = tab.getCompoundDrawables()[1];
                if (top != null) {
                    top.mutate().setColorFilter(getResources().getColor(R.color.accent),
                            android.graphics.PorterDuff.Mode.SRC_IN);
                }
                continue;
            }
            final String target = modes[i];
            tab.setOnClickListener(v -> {
                startActivity(new Intent(this, BrowseActivity.class).putExtra(EXTRA_MODE, target));
                finish();
                overridePendingTransition(0, 0);
            });
        }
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
        focusItemsPending = Ui.isTv(this); // kumandada kategori seçilince doğrudan kanallara geç
        categoryAdapter.setSelectedId(id);
        rebuild(true);
    }

    @Override
    public void onItemClick(StreamItem item) {
        if (LockStore.blocked(this, item)) {
            LockStore.ask(this, () -> {
                LockStore.unlock(this, item);
                itemsAdapter.notifyDataSetChanged();
                onItemClick(item);
            }, null);
            return;
        }
        RecentSearches.add(this, etSearch.getText().toString());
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
            i.putExtra(EpisodesActivity.EXTRA_CAT_ID, item.categoryId);
            i.putExtra(EpisodesActivity.EXTRA_CAT_NAME, item.categoryName);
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
        boolean fromPreview = previewEnabled && item.kind == StreamItem.Kind.LIVE
                && !CastHelper.isCasting(this);
        Bundle grow = null;
        if (fromPreview && preview != null && previewItem != null && sameStream(previewItem, item)) {
            // Aynı kanal zaten çalıyor: kapatıp açma, oynatıcıyı tam ekrana devret
            ExoPlayer running = preview.handOff();
            if (running != null) {
                PreviewHandoff.give(running, item);
                preview = null;
                View v = findViewById(R.id.previewView);
                grow = ActivityOptions.makeScaleUpAnimation(v, 0, 0, v.getWidth(), v.getHeight()).toBundle();
            }
        }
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
        PreviewHandoff.setReturnWanted(fromPreview);
        startActivity(new Intent(this, PlayerActivity.class), grow);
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
        // Favoriler / arama / geçmişte panel, bir kanal oynatılınca açılır
        previewPane.setVisibility(mode == Mode.LIVE ? View.VISIBLE : View.GONE);
        // Önizleme paneline yer açmak için kategori paneli daralır
        sidebar.getLayoutParams().width = getResources().getDimensionPixelSize(R.dimen.sidebar_width_live);
        sidebar.requestLayout();
        applyPreviewSize();
        castHelper = CastHelper.create(this, findViewById(R.id.btnSort), new CastHelper.Listener() {
            @Override
            public void onCastConnected() {
                releasePreview(); // TV'ye yansıtırken telefonda ikinci bağlantı açık kalmasın
                android.widget.Toast.makeText(BrowseActivity.this,
                        "Chromecast bağlı: bir kanala veya filme dokun.", android.widget.Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onCastDisconnected(long positionMs) {
                resumePreview();
            }
        });

        tvPreviewTitle = findViewById(R.id.tvPreviewTitle);
        tvPreviewCat = findViewById(R.id.tvPreviewCat);
        tvPreviewEpg = findViewById(R.id.tvPreviewEpg);
        tvPreviewHint = findViewById(R.id.tvPreviewHint);
        btnPreviewFav = findViewById(R.id.btnPreviewFav);
        pbPreview = findViewById(R.id.pbPreview);

        findViewById(R.id.previewView).setOnClickListener(v -> {
            if (previewItem != null) playFullscreen(previewItem);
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

    /** Ayarlardaki boyuta göre önizleme panelini büyütür (Küçük = düzen dosyasındaki hali). */
    private void applyPreviewSize() {
        int size = Settings.previewSize(this);
        if (size == 0) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        LinearLayout pane = (LinearLayout) previewPane;
        if (isPortrait()) {
            // Dikey: video üste, kanal bilgisi altına; Orta = %75, Büyük = tam genişlik
            pane.setOrientation(LinearLayout.VERTICAL);
            View frame = pane.getChildAt(0);
            LinearLayout.LayoutParams video = (LinearLayout.LayoutParams) frame.getLayoutParams();
            video.width = size == 2 ? LinearLayout.LayoutParams.MATCH_PARENT : (int) (dm.widthPixels * 0.75f);
            video.gravity = android.view.Gravity.CENTER_HORIZONTAL;
            frame.setLayoutParams(video);
            for (int i = 1; i < pane.getChildCount(); i++) {
                View child = pane.getChildAt(i);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) child.getLayoutParams();
                lp.width = LinearLayout.LayoutParams.MATCH_PARENT;
                lp.height = LinearLayout.LayoutParams.WRAP_CONTENT;
                lp.weight = 0;
                child.setLayoutParams(lp);
            }
        } else {
            // Yatay: panel genişler; video ekran yüksekliğine sığmalı ve kanal listesine yer kalmalı
            int normal = getResources().getDimensionPixelSize(R.dimen.preview_width);
            int wanted = (int) (dm.widthPixels * (size == 1 ? 0.42f : 0.52f));
            int maxByHeight = (int) (dm.heightPixels * (size == 1 ? 0.60f : 0.70f) * 16f / 9f);
            int maxByList = dm.widthPixels - getResources().getDimensionPixelSize(R.dimen.sidebar_width_live)
                    - (int) (200 * dm.density);
            ViewGroup.LayoutParams lp = pane.getLayoutParams();
            lp.width = Math.max(normal, Math.min(wanted, Math.min(maxByHeight, maxByList)));
            pane.setLayoutParams(lp);
        }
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
        boolean back = returningFromPlayer;
        returningFromPlayer = false;
        boolean useQueue = back || PreviewHandoff.has(q) || (mode == Mode.LIVE && previewItem == null);
        if (useQueue && q != null && q.kind == StreamItem.Kind.LIVE && !ParentalLock.hides(this, q)) {
            previewItem = q; // tam ekranda kanal değiştirdiysen son kanal görünür
        }
        if (previewItem == null && mode == Mode.LIVE) {
            for (StreamItem h : HistoryStore.list(this, repo.getAccount().cacheKey())) {
                if (h.kind == StreamItem.Kind.LIVE && !ParentalLock.hides(this, h)) {
                    previewItem = h;
                    break;
                }
            }
        }
        if (previewItem == null) {
            PreviewHandoff.clear();
            tvPreviewHint.setVisibility(View.VISIBLE);
            return;
        }
        updatePreviewInfo();
        boolean hadFocus = Ui.isTv(this) && within(getCurrentFocus(), rvItems);
        itemsAdapter.notifyDataSetChanged(); // «Önizlemede» işareti doğru kanalda olsun
        if (hadFocus) rvItems.postDelayed(this::focusItems, 60L);
        previewPane.setVisibility(View.VISIBLE);
        if (back) showInList(previewItem);
        // Tam ekrandan dönen çalan yayın, mobil veri kısıtına takılmadan küçük ekranda sürer
        boolean sleeping = PreviewHandoff.consumeStop();
        if (sleeping || PlayerActivity.pipActive || LockStore.blocked(this, previewItem)) {
            PreviewHandoff.clear();
            tvPreviewHint.setText("Önizleme durdu. Devam için bir kanal seç.");
            tvPreviewHint.setVisibility(View.VISIBLE);
            previewItem = null; // aynı kanala tek dokunuş yeniden önizlesin
        } else if (PreviewHandoff.has(previewItem) || previewAllowedNow()) {
            startPlayer(previewItem);
        } else {
            PreviewHandoff.clear();
            tvPreviewHint.setText("Önizleme kapalı (mobil veri veya Chromecast).\nTam ekran için kutuya dokun.");
            tvPreviewHint.setVisibility(View.VISIBLE);
        }
    }

    /** Tam ekranda kanal değiştirildiyse liste o kanala gelsin. */
    private void showInList(StreamItem item) {
        List<StreamItem> list = itemsAdapter.getItems();
        for (int i = 0; i < list.size(); i++) {
            if (sameStream(list.get(i), item)) {
                lastItemPos = i;
                rvItems.scrollToPosition(i);
                if (Ui.isTv(this)) rvItems.postDelayed(this::focusItems, 120L);
                return;
            }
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
        previewPane.setVisibility(View.VISIBLE);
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
        ExoPlayer returned = PreviewHandoff.take(item);
        if (returned != null) preview.adopt(returned, item, repo.getAccount());
        else preview.play(item, repo.getAccount());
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
        btnPreviewFav.setText(fav ? "♥  Favorilerde" : "♡  Favorilere ekle");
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

    // ------------------------------------------------------------ kumanda (D-pad) odağı

    private static boolean within(View v, View parent) {
        while (v != null && parent != null) {
            if (v == parent) return true;
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        return false;
    }

    /** Listede kalınan öğeye odaklan. */
    private void focusItems() {
        int count = itemsAdapter.getItemCount();
        if (count == 0) return;
        final int pos = Math.max(0, Math.min(lastItemPos, count - 1));
        RecyclerView.ViewHolder h = rvItems.findViewHolderForAdapterPosition(pos);
        if (h != null) {
            h.itemView.requestFocus();
            return;
        }
        rvItems.scrollToPosition(pos);
        rvItems.postDelayed(() -> {
            RecyclerView.ViewHolder v = rvItems.findViewHolderForAdapterPosition(pos);
            if (v != null) v.itemView.requestFocus();
        }, 60L);
    }

    /** Sol panelde seçili kategoriye odaklan. */
    private void focusSidebar() {
        if (!hasSidebar() || categoryAdapter.getItemCount() == 0) return;
        final int pos = categoryAdapter.selectedPosition();
        RecyclerView.ViewHolder h = rvCategories.findViewHolderForAdapterPosition(pos);
        if (h != null) {
            h.itemView.requestFocus();
            return;
        }
        rvCategories.scrollToPosition(pos);
        rvCategories.postDelayed(() -> {
            RecyclerView.ViewHolder v = rvCategories.findViewHolderForAdapterPosition(pos);
            if (v != null) v.itemView.requestFocus();
        }, 60L);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        View f = getCurrentFocus();
        if (event.getAction() == KeyEvent.ACTION_DOWN && f != null && rvItems != null) {
            int k = event.getKeyCode();
            boolean left = k == KeyEvent.KEYCODE_DPAD_LEFT;
            boolean right = k == KeyEvent.KEYCODE_DPAD_RIGHT;
            if (within(f, rvItems)) {
                if (k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_BOOKMARK
                        || k == KeyEvent.KEYCODE_PROG_YELLOW) {
                    View item = rvItems.findContainingItemView(f);
                    int pos = item == null ? RecyclerView.NO_POSITION : rvItems.getChildAdapterPosition(item);
                    if (pos != RecyclerView.NO_POSITION && pos < itemsAdapter.getItems().size()) {
                        showItemMenu(itemsAdapter.getItems().get(pos));
                        return true;
                    }
                }
                if (Ui.isTv(this) && (left || right)) {
                    View next = FocusFinder.getInstance().findNextFocus((ViewGroup) rvItems, f,
                            left ? View.FOCUS_LEFT : View.FOCUS_RIGHT);
                    if (next != null) next.requestFocus();
                    else if (left) focusSidebar();
                    else if (previewEnabled) findViewById(R.id.previewView).requestFocus();
                    return true;
                }
                if (Ui.isTv(this) && k == KeyEvent.KEYCODE_DPAD_DOWN && !rvItems.canScrollVertically(1)
                        && FocusFinder.getInstance().findNextFocus((ViewGroup) rvItems, f, View.FOCUS_DOWN) == null) {
                    return true; // listenin sonunda odak başka yere sıçramasın
                }
            } else if (Ui.isTv(this) && hasSidebar() && within(f, sidebar)) {
                boolean typing = f == etCatSearch && etCatSearch.length() > 0;
                if (right && !typing) {
                    focusItems();
                    return true;
                }
                if (left && !typing) return true;
            } else if (Ui.isTv(this) && previewEnabled && left && within(f, previewPane)) {
                focusItems();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    // ------------------------------------------------------------ öğe menüsü ve favori sırası

    private void showItemMenu(final StreamItem item) {
        final Favorites favs = repo.getFavorites();
        boolean fav = favs.contains(item);
        boolean reorder = fav && sortMode == 0 && etSearch.length() == 0
                && (mode == Mode.FAV || CAT_FAV.equals(selectedCat));
        List<String> labels = new ArrayList<>();
        labels.add("▶  Aç");
        labels.add(fav ? "♡  Favorilerden çıkar" : "♥  Favorilere ekle");
        if (reorder) {
            labels.add("⤒  En başa taşı");
            labels.add("↑  Yukarı taşı");
            labels.add("↓  Aşağı taşı");
        }
        final boolean lockedItem = LockStore.has(this, LockStore.itemKey(item));
        labels.add(lockedItem ? "🔓  Kilidi kaldır" : "🔒  Kilitle");
        final int lockIndex = labels.size() - 1;
        if (item.kind == StreamItem.Kind.LIVE) {
            labels.add("⊞  Çoklu ekrana ekle");
            labels.add(Recorder.active ? "■  Kaydı durdur" : "●  Kaydet");
        }
        if (!GridActivity.PICKED.isEmpty()) {
            labels.add("▦  Çoklu ekranı aç (" + GridActivity.PICKED.size() + ")");
            labels.add("✕  Çoklu ekran listesini temizle");
        }
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(item.name)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    String label = labels.get(which);
                    if (label.startsWith("⊞") || label.startsWith("●")) addOrRecord(item, label.startsWith("●"));
                    else if (label.startsWith("■")) Recorder.stopRecording();
                    else if (label.startsWith("▦")) {
                        releasePreview();
                        GridActivity.open(this, new ArrayList<>(GridActivity.PICKED));
                    } else if (label.startsWith("✕")) GridActivity.PICKED.clear();
                    else if (which == lockIndex) toggleLock(LockStore.itemKey(item), !lockedItem);
                    else if (which == 0) onItemClick(item);
                    else if (which == 1) onFavoriteToggle(item);
                    else moveFavorite(item, which);
                })
                .create();
        Ui.show(d);
    }

    private void addOrRecord(StreamItem item, boolean record) {
        if (LockStore.blocked(this, item)) {
            LockStore.ask(this, () -> {
                LockStore.unlock(this, item);
                addOrRecord(item, record);
            }, null);
            return;
        }
        Account acc = repo.getAccount();
        String url = item.resolvePlayUrl(acc.host, acc.user, acc.pass);
        if (url.isEmpty()) return;
        if (record) {
            releasePreview(); // çoğu hesap tek bağlantıya izin verir
            if (acc.isXtream()) url = url.replace(".m3u8", ".ts");
            Recorder.ask(this, item.name, url);
            return;
        }
        int max = Ui.isLowRam(this) ? 2 : 4;
        if (GridActivity.PICKED.size() >= max) {
            Toast.makeText(this, "En fazla " + max + " ekran.", Toast.LENGTH_SHORT).show();
        } else if (!GridActivity.PICKED.contains(url)) {
            GridActivity.PICKED.add(url);
            Toast.makeText(this, "Eklendi. Her ekran ayrı bir sunucu bağlantısı kullanır.", Toast.LENGTH_LONG).show();
        }
    }

    private void toggleLock(String key, boolean lock) {
        if (!ParentalLock.enabled(this)) {
            Toast.makeText(this, "Önce Ayarlar > Ebeveyn kilidi ile bir PIN belirle.", Toast.LENGTH_LONG).show();
            return;
        }
        Runnable apply = () -> {
            LockStore.set(this, key, lock);
            if (lock && previewItem != null && LockStore.blocked(this, previewItem)) {
                releasePreview();
                previewItem = null;
                tvPreviewHint.setVisibility(View.VISIBLE);
            }
            itemsAdapter.notifyDataSetChanged();
            categoryAdapter.notifyDataSetChanged();
            Toast.makeText(this, lock ? "Kilitlendi." : "Kilit kaldırıldı.", Toast.LENGTH_SHORT).show();
        };
        if (lock) apply.run();
        else LockStore.ask(this, apply, null); // kilidi kaldırmak PIN ister
    }

    /** Kategoriye basılı tutunca kilitle / kilidi kaldır. */
    private boolean onCategoryLongPress(String id) {
        if (CAT_ALL.equals(id) || CAT_FAV.equals(id)) return false;
        StreamItem.Kind kind;
        if (mode == Mode.LIVE) kind = StreamItem.Kind.LIVE;
        else if (mode == Mode.VOD) kind = StreamItem.Kind.VOD;
        else if (mode == Mode.SERIES) kind = StreamItem.Kind.SERIES;
        else return false;
        String key = LockStore.categoryKey(kind, id);
        boolean locked = LockStore.has(this, key);
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Kategori")
                .setItems(new String[]{locked ? "🔓  Kilidi kaldır" : "🔒  Kategoriyi kilitle", "🙈  Kategoriyi gizle"},
                        (dialog, which) -> {
                            if (which == 0) {
                                toggleLock(key, !locked);
                                return;
                            }
                            // Kilitli kategori PIN bilmeden gizlenip açılamasın diye gizleme kilidi korur
                            Extras.hide(this, repo.getAccount().cacheKey(), kind, id);
                            rebuild(true);
                        })
                .create();
        Ui.show(d);
        return true;
    }

    /** @param action 2 = en başa, 3 = yukarı, 4 = aşağı */
    private void moveFavorite(StreamItem item, int action) {
        List<StreamItem> list = new ArrayList<>(itemsAdapter.getItems());
        int from = list.indexOf(item);
        if (from < 0) return;
        int to = action == 2 ? 0 : (action == 3 ? from - 1 : from + 1);
        if (to < 0 || to >= list.size()) return;
        list.remove(from);
        list.add(to, item);
        repo.getFavorites().setOrder(list);
        lastItemPos = to;
        focusItemsPending = Ui.isTv(this);
        rebuild(false);
    }

    // ------------------------------------------------------------ sesli arama

    private void startVoiceSearch() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR");
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Kanal, film veya dizi adı söyle");
        try {
            startActivityForResult(i, REQ_VOICE);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, "Bu cihazda sesli arama desteklenmiyor.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_VOICE || resultCode != RESULT_OK || data == null) return;
        ArrayList<String> heard = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (heard != null && !heard.isEmpty()) etSearch.setText(heard.get(0));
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
