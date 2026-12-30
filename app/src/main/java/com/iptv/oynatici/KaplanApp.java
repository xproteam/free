package com.iptv.oynatici;

import android.app.Application;

/** Uygulama süreci başlar başlamaz hata raporlayıcıyı kurar (hiçbir ekran açılmadan önce). */
public class KaplanApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Extras.applyUserAgent(this);
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) { }
            @Override public void onActivityStarted(android.app.Activity a) { }
            @Override public void onActivityResumed(android.app.Activity a) {
                License.resumed(a);
                if (!Ui.isTv(a)) return;
                final android.view.View root = a.getWindow().getDecorView();
                if (root.getTag() != null) return;
                root.setTag(Boolean.TRUE);
                root.getViewTreeObserver().addOnGlobalLayoutListener(() -> hoverFocus(root));
                hoverFocus(root);
            }
            @Override public void onActivityPaused(android.app.Activity a) { License.paused(); }
            @Override public void onActivityStopped(android.app.Activity a) { }
            @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
            @Override public void onActivityDestroyed(android.app.Activity a) { }
        });
        CrashReporter.install(this);
    }

    /** Air mouse imleci bir öğenin üstüne gelince odak oraya taşınır; D-pad ile aynı seçim görünür. */
    private static void hoverFocus(android.view.View v) {
        if (v.isFocusable() && v.isClickable() && !(v instanceof android.widget.EditText)) {
            v.setOnHoverListener(HOVER);
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int n = 0; n < g.getChildCount(); n++) hoverFocus(g.getChildAt(n));
        }
    }

    private static final android.view.View.OnHoverListener HOVER = (x, e) -> {
                android.graphics.Rect r = new android.graphics.Rect();
                // Yarım görünen satırda odak isteme: liste kendi kendine kaymasın
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_HOVER_ENTER
                        && x.getLocalVisibleRect(r) && r.height() >= x.getHeight()) x.requestFocus();
                return false;
    };
}
