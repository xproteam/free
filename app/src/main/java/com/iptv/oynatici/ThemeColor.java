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

    static Context wrap(Context base) {
        int theme = current(base);
        if (theme == 0) return base;
        Configuration c = new Configuration();
        c.fontScale = 0f; // kullanıcının yazı boyutu ayarı ezilmesin
        c.mcc = 900 + theme;
        return base.createConfigurationContext(c);
    }
}
