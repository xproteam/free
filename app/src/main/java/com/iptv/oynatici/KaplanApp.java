package com.iptv.oynatici;

import android.app.Application;

/** Uygulama süreci başlar başlamaz hata raporlayıcıyı kurar (hiçbir ekran açılmadan önce). */
public class KaplanApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        CrashReporter.install(this);
    }
}
