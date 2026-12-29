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

    /** 0 = Hızlı, 1 = Dengeli, 3 = Otomatik (varsayılan; cihazın belleğine göre seçer), 2 = Kararlı (büyük tampon; yavaş/dalgalı bağlantı ve 4K için). */
    public static int bufferProfile(Context c) {
        return sp(c).getInt("buffer_profile", 3);
    }

    public static void setBufferProfile(Context c, int v) {
        sp(c).edit().putInt("buffer_profile", v).apply();
    }

    // ---- Canlı TV önizleme (köşedeki küçük oynatıcı)

    /** Canlı TV listesinde köşede küçük bir oynatıcı göster (varsayılan açık). */
    public static boolean livePreview(Context c) {
        return sp(c).getBoolean("live_preview", true);
    }

    public static void setLivePreview(Context c, boolean v) {
        sp(c).edit().putBoolean("live_preview", v).apply();
    }

    /** Mobil veride (ölçülü bağlantı) de önizleme oynat (varsayılan kapalı: veri tasarrufu). */
    public static boolean previewOnMobileData(Context c) {
        return sp(c).getBoolean("preview_mobile", false);
    }

    public static void setPreviewOnMobileData(Context c, boolean v) {
        sp(c).edit().putBoolean("preview_mobile", v).apply();
    }

    /** Oynatıcıda en son seçilen en-boy oranı. */
    public static int resizeMode(Context c) {
        return sp(c).getInt("resize_mode", 0);
    }

    public static void setResizeMode(Context c, int v) {
        sp(c).edit().putInt("resize_mode", v).apply();
    }

    /** 0 = Turuncu, 1 = Mavi, 2 = Yeşil, 3 = Mor. */
    public static int themeColor(Context c) {
        // attachBaseContext içinde de çağrılır: bu aşamada getApplicationContext() boş olabilir
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("theme_color", 0);
    }

    public static void setThemeColor(Context c, int v) {
        sp(c).edit().putInt("theme_color", v).apply();
    }

    /** Canlı TV önizleme boyutu: 0 Küçük, 1 Orta, 2 Büyük. */
    public static int previewSize(Context c) {
        return Math.max(0, Math.min(2, sp(c).getInt("preview_size", 1)));
    }

    public static void setPreviewSize(Context c, int v) {
        sp(c).edit().putInt("preview_size", v).apply();
    }

    /** 0 Küçük, 1 Normal, 2 Büyük, 3 Çok büyük. */
    public static int textSize(Context c) {
        // attachBaseContext içinde de çağrılır
        return Math.max(0, Math.min(3, c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("text_size", 1)));
    }

    public static void setTextSize(Context c, int v) {
        sp(c).edit().putInt("text_size", v).apply();
    }

    static final int[] SEEK_SECONDS = {10, 30, 60};

    public static int seekStep(Context c) {
        return Math.max(0, Math.min(SEEK_SECONDS.length - 1, sp(c).getInt("seek_step", 0)));
    }

    public static void setSeekStep(Context c, int v) {
        sp(c).edit().putInt("seek_step", v).apply();
    }

    /** 0 kapalı, 1-3 artan ses yükseltme. */
    public static int volumeBoost(Context c) {
        return Math.max(0, Math.min(3, sp(c).getInt("volume_boost", 0)));
    }

    public static void setVolumeBoost(Context c, int v) {
        sp(c).edit().putInt("volume_boost", v).apply();
    }

    /** 0 küçük, 1 orta, 2 büyük. */
    public static int cardSize(Context c) {
        return Math.max(0, Math.min(2, sp(c).getInt("card_size", 1)));
    }

    public static void setCardSize(Context c, int v) {
        sp(c).edit().putInt("card_size", v).apply();
    }

    public static boolean blackTheme(Context c) {
        // attachBaseContext içinde de çağrılır
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("black_theme", false);
    }

    public static void setBlackTheme(Context c, boolean on) {
        sp(c).edit().putBoolean("black_theme", on).apply();
    }

    // ---- Açılış sayfası ve sıralama

    /** Uygulama açılınca otomatik gidilecek sayfa: 0 Ana ekran, 1 Canlı TV, 2 Filmler, 3 Diziler, 4 Favoriler, 5 Son izlenenler. */
    public static int startPage(Context c) {
        return sp(c).getInt("start_page", 0);
    }

    public static void setStartPage(Context c, int v) {
        sp(c).edit().putInt("start_page", v).apply();
    }

    /** Liste sıralaması her ekran türü için ayrı hatırlanır (mode: LIVE, VOD, SERIES, FAV, ALL). */
    public static int sortMode(Context c, String mode) {
        return sp(c).getInt("sort_" + mode, 0);
    }

    public static void setSortMode(Context c, String mode, int v) {
        sp(c).edit().putInt("sort_" + mode, v).apply();
    }
}
