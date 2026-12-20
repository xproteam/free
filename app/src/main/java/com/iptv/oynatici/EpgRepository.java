package com.iptv.oynatici;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Program rehberi için küçük, hızlı katman: ağ işi arka planda (en fazla 2 iş parçacığı),
 * sonuçlar bellekte kısa süre önbelleğe alınır, aynı kanal için art arda istek tek isteğe indirilir.
 * Böylece kanal değiştirirken veya paneli açarken arayüz asla beklemez.
 */
public final class EpgRepository {

    public interface Callback {
        /** Ana iş parçacığında çağrılır. Bilgi yoksa liste boştur. */
        void onResult(List<EpgEntry> list);
    }

    private static final long TTL_MS = 120_000L;
    private static final int LIMIT = 12;

    private static final ExecutorService IO = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final class Cached {
        final long at;
        final List<EpgEntry> list;

        Cached(long at, List<EpgEntry> list) {
            this.at = at;
            this.list = list;
        }
    }

    private static final Map<String, Cached> CACHE = new LinkedHashMap<String, Cached>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Cached> eldest) {
            return size() > 80;
        }
    };
    private static final Map<String, List<Callback>> WAITING = new HashMap<>();

    private EpgRepository() {
    }

    private static String key(Account a, String streamId) {
        return a.host + "|" + a.user + "|" + streamId;
    }

    /** Süresi dolmamış önbellek varsa döndürür, yoksa null. */
    public static List<EpgEntry> peek(Account a, String streamId) {
        synchronized (CACHE) {
            Cached c = CACHE.get(key(a, streamId));
            if (c != null && System.currentTimeMillis() - c.at < TTL_MS) return c.list;
            return null;
        }
    }

    public static void load(final Account acc, final String streamId, boolean force, final Callback cb) {
        final String k = key(acc, streamId);
        if (!force) {
            List<EpgEntry> hit = peek(acc, streamId);
            if (hit != null) {
                cb.onResult(hit);
                return;
            }
        }
        synchronized (WAITING) {
            List<Callback> list = WAITING.get(k);
            if (list != null) { // aynı istek zaten sürüyor
                list.add(cb);
                return;
            }
            list = new ArrayList<>();
            list.add(cb);
            WAITING.put(k, list);
        }
        IO.execute(() -> {
            List<EpgEntry> result;
            try {
                result = XtreamApi.fetchEpgList(acc.host, acc.user, acc.pass, streamId, LIMIT);
            } catch (Throwable t) {
                result = new ArrayList<>();
            }
            final List<EpgEntry> res = result;
            synchronized (CACHE) {
                CACHE.put(k, new Cached(System.currentTimeMillis(), res));
            }
            final List<Callback> cbs;
            synchronized (WAITING) {
                cbs = WAITING.remove(k);
            }
            if (cbs == null) return;
            MAIN.post(() -> {
                for (Callback c : cbs) c.onResult(res);
            });
        });
    }
}
