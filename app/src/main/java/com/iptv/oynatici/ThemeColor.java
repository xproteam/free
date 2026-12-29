package com.iptv.oynatici;

import android.content.Context;
import android.content.res.Configuration;

/**
 * Tema rengi. Seçilen renk, values-mcc90x klasörlerindeki renkler yüklenecek biçimde uygulanır;
 * böylece çizim dosyalarında tema değişkeni (?attr) gerekmez.
 */
final class ThemeColor {

    static final String[] NAMES = {"Turuncu", "Mavi", "Yeşil", "Mor"};

    private ThemeColor() {
    }

    static int current(Context c) {
        return Math.max(0, Math.min(NAMES.length - 1, Settings.themeColor(c)));
    }

    static final String[] TEXT_NAMES = {"Küçük", "Normal", "Büyük", "Çok büyük"};
    private static final float[] TEXT_SCALES = {0.9f, 1f, 1.15f, 1.3f};

    /** Ekranın yeniden kurulmasını gerektiren görünüm ayarlarının özeti. */
    static int signature(Context c) {
        return current(c) * 10 + Settings.textSize(c);
    }

    static Context wrap(Context base) {
        int theme = current(base);
        int text = Settings.textSize(base);
        if (theme == 0 && text == 1) return base;
        Configuration c = new Configuration();
        // 0 = sistemin yazı boyutu aynen kalsın; aksi halde sistem ayarının üstüne çarpılır
        c.fontScale = text == 1 ? 0f
                : base.getResources().getConfiguration().fontScale * TEXT_SCALES[text];
        if (theme != 0) c.mcc = 900 + theme;
        return base.createConfigurationContext(c);
    }
}
