package com.iptv.oynatici;

import android.content.Context;
import android.content.SharedPreferences;

/** Kullanıcı ayarları. */
public final class Settings {

    private static final String PREF = "iptv_settings";
    private static final String KEY_LIMIT_DISPLAY = "limit_display";

    private Settings() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** Uyarlanabilir (HLS/DASH) yayınlarda çözünürlüğü ekran boyutuyla sınırla: daha akıcı, daha az ısınma. */
    public static boolean limitToDisplay(Context c) {
        return sp(c).getBoolean(KEY_LIMIT_DISPLAY, true);
    }

    public static void setLimitToDisplay(Context c, boolean value) {
        sp(c).edit().putBoolean(KEY_LIMIT_DISPLAY, value).apply();
    }
}
