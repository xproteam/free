package com.iptv.oynatici;

import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.widget.SwitchCompat;

/** Uygulama içi ayarlar sayfası (gri sistem diyaloğu yerine). */
public class SettingsActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        final Repository repo = Repository.get(this);
        final SwitchCompat sw = findViewById(R.id.swLimit);
        sw.setChecked(Settings.limitToDisplay(this));

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.rowLimit).setOnClickListener(v -> {
            boolean now = !sw.isChecked();
            sw.setChecked(now);
            Settings.setLimitToDisplay(this, now);
        });
        findViewById(R.id.rowCache).setOnClickListener(v -> {
            repo.clearCache();
            if (repo.getAccount().hasSource() && !repo.isLoading()) {
                repo.refresh();
                Toast.makeText(this, "Önbellek temizlendi, liste yeniden indiriliyor.",
                        Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "Önbellek temizlendi.", Toast.LENGTH_SHORT).show();
            }
        });
    }
}
