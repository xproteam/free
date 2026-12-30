package com.iptv.oynatici;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Uygulama genelinde paylaşılan içerik deposu. Ana ekran ve liste ekranları aynı veriyi kullanır;
 * yükleme, önbellek ve hata durumu burada yönetilir. Tüm alanlara yalnızca ana iş parçacığından erişilir.
 */
public final class Repository {

    public interface Listener {
        void onRepositoryChanged();
    }

    private static final String TAG = "Repository";
    private static final long CACHE_MAX_AGE_MS = 12L * 60L * 60L * 1000L;

    private static Repository instance;

    public static synchronized Repository get(Context ctx) {
        if (instance == null) {
            instance = new Repository(ctx.getApplicationContext());
        }
        return instance;
    }

    private final Context app;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    private ContentBundle data = new ContentBundle();
    private Account account;
    private Favorites favorites;
    private boolean loading = false;
    private String message = "";
    private String error = "";
    private String warning = "";
    private volatile int token = 0;
    private int netToken = -1; // süren ağ yüklemesinin sırası

    private Repository(Context app) {
        this.app = app;
        account = Account.load(app);
        favorites = new Favorites(app, account.cacheKey());
    }

    // ------------------------------------------------------------ erişim

    public ContentBundle getData() {
        return data;
    }

    public Account getAccount() {
        return account;
    }

    public Favorites getFavorites() {
        return favorites;
    }

    public boolean isLoading() {
        return loading;
    }

    public String getMessage() {
        return message;
    }

    public String getError() {
        return error;
    }

    public String consumeWarning() {
        String w = warning;
        warning = "";
        return w;
    }

    public void addListener(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void fire() {
        for (Listener l : listeners) {
            l.onRepositoryChanged();
        }
    }

    // ------------------------------------------------------------ yükleme

    /** Kaynak değiştiğinde çağrılır: hesabı yeniden okur ve eski veriyi temizler. */
    public void reloadAccount() {
        token++;
        PlaybackQueue.set(null, 0); // eski kaynağın kanalı yeni hesapla açılmaya çalışılmasın
        account = Account.load(app);
        favorites = new Favorites(app, account.cacheKey());
        data = new ContentBundle();
        loading = false;
        message = "";
        error = "";
        warning = "";
        fire();
    }

    /** Açılışta: veri yoksa önce önbellek (anında), eskiyse veya yoksa ağdan. */
    public void loadInitial() {
        if (!account.hasSource() || loading || data.total() > 0) return;
        final int tok = ++token;
        final Account acc = account;
        loading = true;
        error = "";
        message = "Kayıtlı liste okunuyor...";
        fire();

        io.execute(() -> {
            final ContentBundle cached = CacheStore.load(app, acc.cacheKey());
            main.post(() -> {
                if (tok != token) return;
                if (cached != null && cached.total() > 0) {
                    data = cached;
                    loading = false;
                    message = "";
                    fire();
                    if (System.currentTimeMillis() - cached.savedAt > CACHE_MAX_AGE_MS) {
                        refresh();
                    }
                } else {
                    loading = false;
                    refresh();
                }
            });
        });
    }

    /** Ağdan yeniden yükler. Mevcut veri, yenileme başarısız olursa korunur. */
    public void refresh() {
        if (!account.hasSource()) {
            error = "Önce bir kaynak ekle.";
            fire();
            return;
        }
        if (loading && netToken == token) return; // üst üste «Yenile» aynı listeyi defalarca indirmesin
        final int tok = ++token;
        netToken = tok;
        final Account acc = account;
        loading = true;
        error = "";
        message = acc.isXtream()
                ? "Xtream listeleri yükleniyor (büyük listelerde 1 dakikayı bulabilir)..."
                : "M3U listesi yükleniyor...";
        fire();

        io.execute(() -> {
            if (tok != token) return; // kaynak değiştiyse eskisini indirme
            try {
                final ContentBundle bundle;
                if (acc.isXtream()) {
                    bundle = XtreamApi.loadAll(acc.host, acc.user, acc.pass);
                } else if (acc.hasRaw) {
                    bundle = XtreamApi.loadM3uFile(Account.rawFile(app, acc.profileId));
                } else {
                    bundle = XtreamApi.loadM3uUrl(acc.m3uUrl);
                }
                bundle.savedAt = System.currentTimeMillis();
                if (bundle.liveFailed || bundle.vodFailed || bundle.seriesFailed) {
                    keepOldSections(bundle, CacheStore.load(app, acc.cacheKey()));
                }
                // Önce arayüz güncellenir; GZIP önbellek yazımı (birkaç sn sürebilir) kullanıcıyı bekletmez.
                main.post(() -> {
                    if (tok != token) return;
                    data = bundle;
                    loading = false;
                    message = "";
                    error = "";
                    warning = bundle.warning;
                    fire();
                });
                try {
                    CacheStore.save(app, acc.cacheKey(), bundle);
                } catch (Throwable ignored) {
                    // önbellek yazılamadıysa sadece sonraki açılış ağdan yüklenir
                }
            } catch (final Throwable t) {
                Log.e(TAG, "Yükleme hatası: " + t.getClass().getSimpleName());
                final String msg = (t instanceof OutOfMemoryError)
                        ? "Liste çok büyük, bellek yetersiz."
                        : Http.friendly(t, acc.user, acc.pass);
                main.post(() -> {
                    if (tok != token) return;
                    loading = false;
                    message = "";
                    error = msg;
                    fire();
                });
            }
        });
    }

    /** Alınamayan bölümlerde eski kayıtlı liste korunur (boş liste üzerine yazılmasın). */
    private static void keepOldSections(ContentBundle fresh, ContentBundle old) {
        if (old == null) return;
        boolean kept = false;
        if (fresh.liveFailed && !old.liveItems.isEmpty()) {
            fresh.liveItems.addAll(old.liveItems);
            fresh.liveCategories.clear();
            fresh.liveCategories.addAll(old.liveCategories);
            kept = true;
        }
        if (fresh.vodFailed && !old.vodItems.isEmpty()) {
            fresh.vodItems.addAll(old.vodItems);
            fresh.vodCategories.clear();
            fresh.vodCategories.addAll(old.vodCategories);
            kept = true;
        }
        if (fresh.seriesFailed && !old.seriesItems.isEmpty()) {
            fresh.seriesItems.addAll(old.seriesItems);
            fresh.seriesCategories.clear();
            fresh.seriesCategories.addAll(old.seriesCategories);
            kept = true;
        }
        if (kept) fresh.warning += " (eski kayıt korundu)";
    }

    public void clearCache() {
        CacheStore.clear(app, account.cacheKey());
    }
}
