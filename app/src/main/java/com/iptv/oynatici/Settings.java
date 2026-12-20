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

    private static final String KEY_LAST = "last_played";

    /** «kaynakAnahtarı#favKey» biçiminde son izlenen kanal/film. */
    public static String lastPlayed(Context c) {
        return sp(c).getString(KEY_LAST, "");
    }

    public static void setLastPlayed(Context c, String value) {
        sp(c).edit().putString(KEY_LAST, value).apply();
    }

    public static boolean autoStart(Context c) {
        return sp(c).getBoolean("auto_start", false);
    }

    public static void setAutoStart(Context c, boolean v) {
        sp(c).edit().putBoolean("auto_start", v).apply();
    }
}
