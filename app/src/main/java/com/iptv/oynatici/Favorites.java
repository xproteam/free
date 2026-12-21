package com.iptv.oynatici;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Favori kanal / film / dizi kayıtları.
 * Türe göre ayrı kümelerde tutulur: {@link #contains} her çağrıda yeni metin üretmez ve iş parçacığı
 * güvenlidir; böylece arka planda süzme yapılırken ana iş parçacığı favori değiştirebilir.
 */
public final class Favorites {

    private static final String PREF_PREFIX = "iptv_favorites_";
    private static final String KEY = "keys";

    private final SharedPreferences sp;
    private final Set<String> live = newSet();
    private final Set<String> vod = newSet();
    private final Set<String> series = newSet();
    private final Set<String> urls = newSet();
    private volatile int version = 0;

    private static Set<String> newSet() {
        return Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    }

    /** @param scope kaynağa özgü anahtar (Account.cacheKey); farklı sunucuların ID'leri karışmasın diye. */
    public Favorites(Context ctx, String scope) {
        sp = ctx.getApplicationContext().getSharedPreferences(PREF_PREFIX + scope, Context.MODE_PRIVATE);
        Set<String> saved = sp.getStringSet(KEY, null);
        if (saved != null) {
            for (String k : saved) {
                int bar = k.indexOf('|');
                if (bar <= 0) continue;
                String tag = k.substring(0, bar);
                String val = k.substring(bar + 1);
                if ("u".equals(tag)) urls.add(val);
                else if ("LIVE".equals(tag)) live.add(val);
                else if ("VOD".equals(tag)) vod.add(val);
                else if ("SERIES".equals(tag)) series.add(val);
            }
        }
    }

    private Set<String> idSet(StreamItem.Kind kind) {
        if (kind == StreamItem.Kind.LIVE) return live;
        if (kind == StreamItem.Kind.VOD) return vod;
        return series;
    }

    public boolean contains(StreamItem item) {
        if (!item.directUrl.isEmpty()) return urls.contains(item.directUrl);
        return idSet(item.kind).contains(item.id);
    }

    /** Yeni durumu döndürür (true = favoride). */
    public synchronized boolean toggle(StreamItem item) {
        Set<String> set;
        String val;
        if (!item.directUrl.isEmpty()) {
            set = urls;
            val = item.directUrl;
        } else {
            set = idSet(item.kind);
            val = item.id;
        }
        boolean nowFav;
        if (set.contains(val)) {
            set.remove(val);
            nowFav = false;
        } else {
            set.add(val);
            nowFav = true;
        }
        version++;
        persist();
        return nowFav;
    }

    private void persist() {
        Set<String> out = new HashSet<>();
        for (String v : urls) out.add("u|" + v);
        for (String v : live) out.add("LIVE|" + v);
        for (String v : vod) out.add("VOD|" + v);
        for (String v : series) out.add("SERIES|" + v);
        // getStringSet'in döndürdüğü kümeyi değiştirmemek için her seferinde yeni küme yazılır
        sp.edit().putStringSet(KEY, out).apply();
    }

    public int size() {
        return live.size() + vod.size() + series.size() + urls.size();
    }

    /** Her değişiklikte artar; ekranlar kendi görünümlerini ne zaman tazeleyeceklerini bununla anlar. */
    public int version() {
        return version;
    }
}
