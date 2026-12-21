package com.iptv.oynatici;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Favori kanal / film / dizi anahtarlarını saklar. */
public final class Favorites {

    private static final String PREF_PREFIX = "iptv_favorites_";
    private static final String KEY = "keys";

    private final SharedPreferences sp;
    // Süzme arka planda okur, ana iş parçacığı yazar
    private final Set<String> keys = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    /** @param scope kaynağa özgü anahtar (Account.cacheKey); farklı sunucuların ID'leri karışmasın diye. */
    public Favorites(Context ctx, String scope) {
        sp = ctx.getApplicationContext().getSharedPreferences(PREF_PREFIX + scope, Context.MODE_PRIVATE);
        Set<String> saved = sp.getStringSet(KEY, null);
        if (saved != null) {
            keys.addAll(saved);
        }
    }

    public boolean contains(StreamItem item) {
        return keys.contains(item.favKey());
    }

    /** Yeni durumu döndürür (true = favoride). */
    public boolean toggle(StreamItem item) {
        String k = item.favKey();
        boolean nowFav;
        if (keys.contains(k)) {
            keys.remove(k);
            nowFav = false;
        } else {
            keys.add(k);
            nowFav = true;
        }
        // getStringSet'in döndürdüğü kümeyi değiştirmemek için yeni küme yazılır
        sp.edit().putStringSet(KEY, new HashSet<>(keys)).apply();
        return nowFav;
    }

    public int size() {
        return keys.size();
    }
}
