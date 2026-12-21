package com.iptv.oynatici;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Film ve dizi bölümlerinde kaldığın yeri ve «izlendi» durumunu hatırlar.
 * Kayıt sayısı sınırı aşınca yalnızca EN ESKİ kayıtlar silinir (eskiden tümü birden siliniyordu).
 */
public final class ResumeStore {

    private static final String PREF = "iptv_resume";
    private static final String TIME_PREFIX = "t|";
    private static final int MAX_ENTRIES = 600;
    private static final int EVICT = 120;
    private static final long DONE = -1L;

    private ResumeStore() {
    }

    private static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** Kaldığın konum (ms); yoksa veya izlendiyse 0. */
    public static long get(Context ctx, String key) {
        long v = sp(ctx).getLong(key, 0L);
        return v > 0 ? v : 0L;
    }

    public static boolean isDone(Context ctx, String key) {
        return sp(ctx).getLong(key, 0L) == DONE;
    }

    public static void put(Context ctx, String key, long positionMs) {
        write(ctx, key, Math.max(1L, positionMs));
    }

    /** Bölüm sonuna kadar izlendi. */
    public static void markDone(Context ctx, String key) {
        write(ctx, key, DONE);
    }

    public static void clear(Context ctx, String key) {
        sp(ctx).edit().remove(key).remove(TIME_PREFIX + key).apply();
    }

    private static void write(Context ctx, String key, long value) {
        SharedPreferences p = sp(ctx);
        SharedPreferences.Editor e = p.edit();
        trimIfNeeded(p, e);
        e.putLong(key, value).putLong(TIME_PREFIX + key, System.currentTimeMillis()).apply();
    }

    private static void trimIfNeeded(SharedPreferences p, SharedPreferences.Editor e) {
        Map<String, ?> all = p.getAll();
        int positions = 0;
        for (String k : all.keySet()) {
            if (!k.startsWith(TIME_PREFIX)) positions++;
        }
        if (positions <= MAX_ENTRIES) return;

        final Map<String, ?> snapshot = all;
        List<String> keys = new ArrayList<>();
        for (String k : snapshot.keySet()) {
            if (!k.startsWith(TIME_PREFIX)) keys.add(k);
        }
        Collections.sort(keys, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return Long.compare(time(snapshot, a), time(snapshot, b));
            }
        });
        for (int i = 0; i < EVICT && i < keys.size(); i++) {
            e.remove(keys.get(i)).remove(TIME_PREFIX + keys.get(i));
        }
    }

    private static long time(Map<String, ?> all, String key) {
        Object o = all.get(TIME_PREFIX + key);
        return o instanceof Long ? (Long) o : 0L;
    }
}
