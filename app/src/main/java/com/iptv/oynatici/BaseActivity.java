package com.iptv.oynatici;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.LayoutRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

/**
 * Tüm ekranların ortak tabanı:
 * - Tam ekran (durum/gezinme çubuğu gizli, kenardan çekince geçici görünür)
 * - Çentik / kamera deliği alanına da çizer; kenarlarda siyah şerit kalmaz.
 *   İçerik ise güvenli alana (çentik, çubuklar, klavye) taşınır, arka plan ise ekranı tamamen kaplar.
 */
public abstract class BaseActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(ThemeColor.wrap(base));
    }

    private int appliedTheme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Ui.allowCutout(getWindow());
        super.onCreate(savedInstanceState);
        appliedTheme = ThemeColor.signature(this);
        // Android TV / Google TV'yi kendisi algılar: TV'de hep yatay. Telefonda sistemin yönüne uyar (dikey/yatay).
        if (Ui.isTv(this)) {
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
    }

    @Override
    public void setContentView(@LayoutRes int layoutResID) {
        super.setContentView(layoutResID);
        View content = findViewById(android.R.id.content);
        if (content instanceof android.view.ViewGroup && ((android.view.ViewGroup) content).getChildCount() > 0) {
            // TV'lerde ekran kenarına taşan görüntüyü (overscan) önlemek için ek boşluk
            float d = getResources().getDisplayMetrics().density;
            boolean tv = Ui.isTv(this);
            Ui.applySafeInsets(((android.view.ViewGroup) content).getChildAt(0), true, true, true, true,
                    tv ? (int) (24 * d) : 0, tv ? (int) (12 * d) : 0);
        }
        Ui.applyBars(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (appliedTheme != ThemeColor.signature(this)) {
            recreate(); // ayarlardan tema rengi değiştiyse ekranı yeni renkle kur
            return;
        }
        Ui.applyBars(this);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) Ui.applyBars(this);
    }
}
