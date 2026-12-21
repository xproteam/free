package com.iptv.oynatici;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Film ve dizi bölümlerinde kaldığın yeri hatırlar. Sınır aşılınca yalnızca en eski kayıtlar silinir. */
public final class ResumeStore {

    private static final String PREF = "iptv_resume";
    private static final String TS = "#t";
    private static final int MAX_ENTRIES = 400;
    private static final int TRIM_TO = 300;

    private ResumeStore() {
    }

    private static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static long get(Context ctx, String key) {
        return sp(ctx).getLong(key, 0L);
    }

    public static void put(Context ctx, String key, long positionMs) {
        SharedPreferences p = sp(ctx);
        p.edit().putLong(key, positionMs).putLong(key + TS, System.currentTimeMillis()).apply();
        trimIfNeeded(p);
    }

    public static void clear(Context ctx, String key) {
        sp(ctx).edit().remove(key).remove(key + TS).apply();
    }

    private static void trimIfNeeded(SharedPreferences p) {
        Map<String, ?> all = p.getAll();
        if (all.size() <= MAX_ENTRIES * 2) return;
        final List<String[]> entries = new ArrayList<>(); // {anahtar, zaman}
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String k = e.getKey();
            if (k.endsWith(TS)) continue;
            Object t = all.get(k + TS);
            entries.add(new String[]{k, t instanceof Long ? String.valueOf((Long) t) : "0"});
        }
        if (entries.size() <= MAX_ENTRIES) return;
        Collections.sort(entries, (a, b) -> Long.compare(Long.parseLong(a[1]), Long.parseLong(b[1])));
        SharedPreferences.Editor ed = p.edit();
        for (int i = 0; i < entries.size() - TRIM_TO; i++) {
            ed.remove(entries.get(i)[0]).remove(entries.get(i)[0] + TS);
        }
        ed.apply();
    }
}
