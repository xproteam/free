package com.iptv.oynatici;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.appcompat.app.AppCompatActivity;

/**
 * Açılış ekranı: düz bir renk yerine «KAPLAN PLAYER» banner'ı gösterir.
 * Bu sürede kayıtlı liste arka planda önbellekten okunur; ana ekran açıldığında veri çoğunlukla hazırdır.
 */
public class SplashActivity extends AppCompatActivity {

    /** Banner'ın en az ne kadar görüneceği (ms). Çok kısa olursa marka görünmeden geçer, çok uzun olursa sıkar. */
    private static final long MIN_SHOW_MS = 1700L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean launched = false;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(ThemeColor.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.allowCutout(getWindow());
        if (Ui.isTv(this)) {
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }
        setContentView(R.layout.activity_splash);
        Ui.showVersion(this, findViewById(R.id.tvVersion));
        Ui.hideSystemBars(getWindow());

        playIntroAnimation();

        // Ön yükleme: liste önbellekten okunmaya başlar (ağır iş zaten arka planda yapılır)
        try {
            Repository repo = Repository.get(this);
            if (repo.getAccount().hasSource()) {
                repo.loadInitial();
            }
        } catch (RuntimeException ignored) {
            // ön yükleme başarısızsa ana ekran kendisi yükler
        }

        handler.postDelayed(this::goNext, MIN_SHOW_MS);
    }

    private void playIntroAnimation() {
        final View logo = findViewById(R.id.ivSplashLogo);
        final View brand = findViewById(R.id.llSplashBrand);
        final View line = findViewById(R.id.vSplashLine);
        final View tag = findViewById(R.id.tvSplashTag);
        final View progress = findViewById(R.id.pbSplash);
        float dp = getResources().getDisplayMetrics().density;

        // Logo sistem açılış penceresinde zaten görünür; hafifçe «nefes alır»
        logo.setScaleX(0.9f);
        logo.setScaleY(0.9f);
        logo.animate().scaleX(1f).scaleY(1f).setDuration(750L)
                .setInterpolator(new OvershootInterpolator(1.4f)).start();

        brand.setAlpha(0f);
        brand.setTranslationY(18f * dp);
        brand.animate().alpha(1f).translationY(0f).setStartDelay(250L).setDuration(550L)
                .setInterpolator(new DecelerateInterpolator()).start();

        line.setAlpha(0f);
        line.setScaleX(0.1f);
        line.animate().alpha(1f).scaleX(1f).setStartDelay(500L).setDuration(600L)
                .setInterpolator(new DecelerateInterpolator()).start();

        tag.setAlpha(0f);
        tag.animate().alpha(1f).setStartDelay(750L).setDuration(500L).start();

        progress.setAlpha(0f);
        progress.animate().alpha(1f).setStartDelay(600L).setDuration(400L).start();
    }

    private void goNext() {
        if (launched || isFinishing() || isDestroyed()) return;
        launched = true;
        startActivity(new Intent(this, MainActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }
}
