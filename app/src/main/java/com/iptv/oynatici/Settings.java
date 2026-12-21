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

    public static final String[] BUFFER_LABELS = {"Hızlı başlangıç", "Dengeli", "Kararlı (kasma azaltır)"};
    public static final String[] UA_LABELS = {"VLC (önerilen)", "Chrome", "ExoPlayer", "Kaplan Player"};
    private static final String[] UA_VALUES = {
            "VLC/3.0.20 LibVLC/3.0.20",
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36",
            "ExoPlayerLib/1.4.1",
            "KaplanPlayer/6.5"
    };

    /** Canlı yayın tampon profili: 0 hızlı, 1 dengeli, 2 kararlı. */
    public static int bufferProfile(Context c) {
        return sp(c).getInt("buffer_profile", 1);
    }

    public static void setBufferProfile(Context c, int v) {
        sp(c).edit().putInt("buffer_profile", v).apply();
    }

    public static int userAgentIndex(Context c) {
        return sp(c).getInt("ua_index", 0);
    }

    public static void setUserAgentIndex(Context c, int v) {
        sp(c).edit().putInt("ua_index", v).apply();
        Http.setUserAgent(UA_VALUES[Math.max(0, Math.min(UA_VALUES.length - 1, v))]);
    }

    /** Uygulama açılışında kayıtlı kullanıcı aracısını uygular. */
    public static void applyUserAgent(Context c) {
        int i = userAgentIndex(c);
        Http.setUserAgent(UA_VALUES[Math.max(0, Math.min(UA_VALUES.length - 1, i))]);
    }
}
