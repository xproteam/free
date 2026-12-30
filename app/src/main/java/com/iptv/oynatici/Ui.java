package com.iptv.oynatici;

import android.content.Context;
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

    /** Telefonda dikeyken durum/gezinme çubukları görünür kalır. */
    public static void showSystemBars(Window w) {
        WindowCompat.setDecorFitsSystemWindows(w, false);
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView());
        c.show(WindowInsetsCompat.Type.systemBars());
    }

    /** TV'de ve yatayken tam ekran (çubuklar gizli), telefonda dikeyken çubuklar görünür. */
    public static void applyBars(android.app.Activity a) {
        boolean landscape = a.getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        if (isTv(a) || landscape) hideSystemBars(a.getWindow());
        else showSystemBars(a.getWindow());
    }

    /** Sürüm numarası elle yazılmaz; paketten okunur. */
    static void showVersion(Context c, android.widget.TextView tv) {
        if (tv == null) return;
        try {
            tv.setText("v" + c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            tv.setText("");
        }
    }

    /** Cihaz şu an internete bağlı mı? */
    @SuppressWarnings("deprecation")
    public static boolean isOnline(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true; // bilinmiyorsa engelleme
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                android.net.Network n = cm.getActiveNetwork();
                android.net.NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
                return nc != null && nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
            }
            android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (SecurityException e) {
            return true;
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
        applySafeInsets(root, true, true, true, true, 0, 0);
    }

    public static void applySafeInsets(final View root, final boolean left, final boolean top,
                                       final boolean right, final boolean bottom) {
        applySafeInsets(root, left, top, right, bottom, 0, 0);
    }

    /** extraH / extraV (px): TV ekranlarında kenarlara taşan görüntüyü (overscan) önlemek için ek boşluk. */
    public static void applySafeInsets(final View root, final boolean left, final boolean top,
                                       final boolean right, final boolean bottom,
                                       final int extraH, final int extraV) {
        final int l = root.getPaddingLeft();
        final int t = root.getPaddingTop();
        final int r = root.getPaddingRight();
        final int b = root.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(l + extraH + (left ? safe.left : 0), t + extraV + (top ? safe.top : 0),
                    r + extraH + (right ? safe.right : 0),
                    b + extraV + (bottom ? Math.max(safe.bottom, ime.bottom) : 0));
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    /** Android TV / Google TV (veya kumandalı cihaz) mı? */
    public static boolean isTv(Context c) {
        android.app.UiModeManager um = (android.app.UiModeManager) c.getSystemService(Context.UI_MODE_SERVICE);
        if (um != null && um.getCurrentModeType() == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) {
            return true;
        }
        return c.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK);
    }

    /** Az belleği olan (düşük seviye TV kutusu / eski telefon) cihaz mı? */
    public static boolean isLowRam(Context c) {
        android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        return am != null && (am.isLowRamDevice() || am.getMemoryClass() <= 96);
    }

    /** Ölçülü (mobil veri) bağlantıda mı? Önizleme gibi otomatik veri tüketimi için. */
    public static boolean isMetered(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    c.getSystemService(Context.CONNECTIVITY_SERVICE);
            return cm != null && cm.isActiveNetworkMetered();
        } catch (SecurityException e) {
            return false;
        }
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
