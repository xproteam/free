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

    // ---- Oynatma tercihleri

    /** 0 = TS (varsayılan, hızlı başlar), 1 = HLS (m3u8; bazı sunucularda daha kararlı). */
    public static int liveFormat(Context c) {
        return sp(c).getInt("live_format", 0);
    }

    public static void setLiveFormat(Context c, int v) {
        sp(c).edit().putInt("live_format", v).apply();
    }

    /** 0 = Hızlı başlangıç, 1 = Dengeli (varsayılan), 2 = Kararlı (büyük tampon; yavaş/dalgalı bağlantı ve 4K için). */
    public static int bufferProfile(Context c) {
        return sp(c).getInt("buffer_profile", 1);
    }

    public static void setBufferProfile(Context c, int v) {
        sp(c).edit().putInt("buffer_profile", v).apply();
    }
}
