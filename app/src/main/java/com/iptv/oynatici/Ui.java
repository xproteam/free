package com.iptv.oynatici;

import android.app.Dialog;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/** Tam ekran, çentik ve diyalog yardımcıları. */
public final class Ui {

    private Ui() {
    }

    /** Pencere çentik/kamera deliği bölgesine de çizebilsin (yatayda kenarda siyah şerit kalmaz). */
    public static void allowCutout(Window w) {
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
    }

    public static void hideSystemBars(Window w) {
        WindowCompat.setDecorFitsSystemWindows(w, false);
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView());
        c.hide(WindowInsetsCompat.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    /**
     * Kök görünümün arka planı ekranı tam kaplar; yalnızca iç boşluk (padding) çentik/çubuk/klavye
     * kadar artırılır. Böylece içerik çentiğin altında kalmaz ama kenarda siyahlık da oluşmaz.
     */
    public static void applySafeInsets(final View root) {
        applySafeInsets(root, true, true, true, true);
    }

    /** Yalnızca seçilen kenarlara güvenli alan boşluğu ekler (örn. sağdan açılan panel). */
    public static void applySafeInsets(final View root, final boolean left, final boolean top,
                                       final boolean right, final boolean bottom) {
        final int l = root.getPaddingLeft();
        final int t = root.getPaddingTop();
        final int r = root.getPaddingRight();
        final int b = root.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(l + (left ? safe.left : 0), t + (top ? safe.top : 0),
                    r + (right ? safe.right : 0), b + (bottom ? Math.max(safe.bottom, ime.bottom) : 0));
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    /** Diyalog açılırken sistem çubuklarının geri gelip düzeni zıplatmasını önler. */
    public static void show(AlertDialog dialog) {
        Window w = dialog.getWindow();
        if (w != null) {
            w.setFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        dialog.show();
        if (w != null) {
            hideSystemBars(w);
            w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
    }

    public static void show(Dialog dialog) {
        Window w = dialog.getWindow();
        if (w != null) {
            w.setFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        dialog.show();
        if (w != null) {
            hideSystemBars(w);
            w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
    }
}
