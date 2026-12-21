package com.iptv.oynatici;

import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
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

        final SwitchCompat swParental = findViewById(R.id.swParental);
        final SwitchCompat swAuto = findViewById(R.id.swAuto);
        swParental.setChecked(ParentalLock.enabled(this));
        swAuto.setChecked(Settings.autoStart(this));

        findViewById(R.id.rowAuto).setOnClickListener(v -> {
            boolean now = !swAuto.isChecked();
            swAuto.setChecked(now);
            Settings.setAutoStart(this, now);
        });
        findViewById(R.id.rowParental).setOnClickListener(v -> {
            if (ParentalLock.enabled(this)) {
                askPin("Kilidi kapat — PIN gir", pin -> {
                    long wait = ParentalLock.lockedOutMs(this);
                    if (wait > 0) {
                        Toast.makeText(this, "Çok fazla yanlış deneme. " + (wait / 1000 + 1) + " sn bekle.",
                                Toast.LENGTH_SHORT).show();
                    } else if (ParentalLock.checkPin(this, pin)) {
                        ParentalLock.disable(this);
                        swParental.setChecked(false);
                        Toast.makeText(this, "Yetişkin içerik kilidi kapatıldı.", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "PIN yanlış.", Toast.LENGTH_SHORT).show();
                    }
                });
            } else {
                askPin("Yeni PIN belirle (en az 4 rakam)", pin -> {
                    if (pin.length() < 4) {
                        Toast.makeText(this, "PIN en az 4 rakam olmalı.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    ParentalLock.enable(this, pin);
                    swParental.setChecked(true);
                    Toast.makeText(this, "Kilit açıldı: yetişkin kategoriler gizlendi.", Toast.LENGTH_LONG).show();
                });
            }
        });

        final android.widget.TextView tvFormat = findViewById(R.id.tvFormatVal);
        final android.widget.TextView tvBuffer = findViewById(R.id.tvBufferVal);
        final String[] formats = {"TS", "HLS"};
        final String[] buffers = {"Hızlı", "Dengeli", "Kararlı"};
        tvFormat.setText(formats[Math.max(0, Math.min(1, Settings.liveFormat(this)))]);
        tvBuffer.setText(buffers[Math.max(0, Math.min(2, Settings.bufferProfile(this)))]);
        findViewById(R.id.rowFormat).setOnClickListener(v -> {
            int next = (Settings.liveFormat(this) + 1) % formats.length;
            Settings.setLiveFormat(this, next);
            tvFormat.setText(formats[next]);
        });
        findViewById(R.id.rowBuffer).setOnClickListener(v -> {
            int next = (Settings.bufferProfile(this) + 1) % buffers.length;
            Settings.setBufferProfile(this, next);
            tvBuffer.setText(buffers[next]);
        });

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

    private interface PinCallback {
        void onPin(String pin);
    }

    private void askPin(String title, final PinCallback cb) {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        et.setHint("PIN");
        et.setPadding(48, 32, 48, 32);
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(et)
                .setPositiveButton("Tamam", (dialog, which) -> cb.onPin(et.getText().toString().trim()))
                .setNegativeButton("Vazgeç", null)
                .create();
        Ui.show(d);
    }
}
