package com.iptv.oynatici;

import android.content.Context;
import android.content.SharedPreferences;

/** Film ve dizi bölümlerinde kaldığın yeri hatırlar. */
public final class ResumeStore {

    private static final String PREF = "iptv_resume";
    private static final int MAX_ENTRIES = 400;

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
        SharedPreferences.Editor e = p.edit();
        if (p.getAll().size() > MAX_ENTRIES) {
            e.clear(); // basit sınır: şişmeyi önler
        }
        e.putLong(key, positionMs).apply();
    }

    public static void clear(Context ctx, String key) {
        sp(ctx).edit().remove(key).apply();
    }
}
