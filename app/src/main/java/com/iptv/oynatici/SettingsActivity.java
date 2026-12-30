package com.iptv.oynatici;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;

/** Uygulama içi ayarlar sayfası (gri sistem diyaloğu yerine). */
public class SettingsActivity extends BaseActivity {

    private static final int MAX_BACKUP_BYTES = 60_000_000;
    private final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<String> createBackup = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/json"),
            uri -> {
                if (uri != null) writeBackup(uri);
            });

    private final ActivityResultLauncher<String[]> openBackup = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) readBackupAndConfirm(uri);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(Ui.isTv(this) ? R.layout.activity_settings_tv : R.layout.activity_settings);
        if (Ui.isTv(this)) findViewById(R.id.rowPreviewMobile).setVisibility(android.view.View.GONE);

        ChildMode.gate(this);
        final Repository repo = Repository.get(this);
        final android.widget.TextView tvChild = findViewById(R.id.tvChildVal);
        final Runnable showChild = () -> tvChild.setText(ChildMode.enabled(this) ? "Açık" : "Kapalı");
        showChild.run();
        findViewById(R.id.rowChild).setOnClickListener(v -> ChildMode.configure(this, showChild));
        findViewById(R.id.rowTest).setOnClickListener(v -> ConnectionTest.show(this));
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
                        ChildMode.disable(this);
                        ((android.widget.TextView) findViewById(R.id.tvChildVal)).setText("Kapalı");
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
        final String[] buffers = {"Hızlı", "Dengeli", "Kararlı", "Otomatik"};
        tvFormat.setText(formats[Math.max(0, Math.min(1, Settings.liveFormat(this)))]);
        tvBuffer.setText(buffers[Math.max(0, Math.min(3, Settings.bufferProfile(this)))]);
        final android.widget.TextView tvStart = findViewById(R.id.tvStartPageVal);
        final String[] pages = {"Ana ekran", "Canlı TV", "Filmler", "Diziler", "Favoriler", "Son izlenenler"};
        tvStart.setText(pages[Math.max(0, Math.min(pages.length - 1, Settings.startPage(this)))]);
        findViewById(R.id.rowStartPage).setOnClickListener(v -> {
            int next = (Settings.startPage(this) + 1) % pages.length;
            Settings.setStartPage(this, next);
            tvStart.setText(pages[next]);
        });
        final android.widget.TextView tvPrev = findViewById(R.id.tvPreviewVal);
        final android.widget.TextView tvPrevMobile = findViewById(R.id.tvPreviewMobileVal);
        tvPrev.setText(Settings.livePreview(this) ? "Açık" : "Kapalı");
        tvPrevMobile.setText(Settings.previewOnMobileData(this) ? "Açık" : "Kapalı");
        findViewById(R.id.rowPreview).setOnClickListener(v -> {
            boolean now = !Settings.livePreview(this);
            Settings.setLivePreview(this, now);
            tvPrev.setText(now ? "Açık" : "Kapalı");
        });
        findViewById(R.id.rowPreviewMobile).setOnClickListener(v -> {
            boolean now = !Settings.previewOnMobileData(this);
            Settings.setPreviewOnMobileData(this, now);
            tvPrevMobile.setText(now ? "Açık" : "Kapalı");
        });
        findViewById(R.id.rowBackup).setOnClickListener(v -> {
            String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.ROOT)
                    .format(new java.util.Date());
            createBackup.launch("kaplan-yedek-" + stamp + ".json");
        });
        findViewById(R.id.rowRestore).setOnClickListener(v ->
                openBackup.launch(new String[]{"application/json", "text/plain", "application/octet-stream"}));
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

        ((android.widget.TextView) findViewById(R.id.tvThemeVal)).setText(ThemeColor.NAMES[ThemeColor.current(this)]);
        findViewById(R.id.rowTheme).setOnClickListener(v -> {
            Settings.setThemeColor(this, (ThemeColor.current(this) + 1) % ThemeColor.NAMES.length);
            recreate();
        });

        final String[] cardNames = {"Küçük", "Orta", "Büyük"};
        final android.widget.TextView tvSize = findViewById(R.id.tvPreviewSizeVal);
        tvSize.setText(cardNames[Settings.previewSize(this)]);
        findViewById(R.id.rowPreviewSize).setOnClickListener(v -> {
            int next = (Settings.previewSize(this) + 1) % cardNames.length;
            Settings.setPreviewSize(this, next);
            tvSize.setText(cardNames[next]);
        });

        ((android.widget.TextView) findViewById(R.id.tvTextSizeVal))
                .setText(ThemeColor.TEXT_NAMES[Settings.textSize(this)]);
        findViewById(R.id.rowTextSize).setOnClickListener(v -> {
            Settings.setTextSize(this, (Settings.textSize(this) + 1) % ThemeColor.TEXT_NAMES.length);
            recreate();
        });

        final android.widget.TextView tvSeek = findViewById(R.id.tvSeekStepVal);
        tvSeek.setText(Settings.SEEK_SECONDS[Settings.seekStep(this)] + " sn");
        findViewById(R.id.rowSeekStep).setOnClickListener(v -> {
            Settings.setSeekStep(this, (Settings.seekStep(this) + 1) % Settings.SEEK_SECONDS.length);
            tvSeek.setText(Settings.SEEK_SECONDS[Settings.seekStep(this)] + " sn");
        });

        final android.widget.TextView tvCard = findViewById(R.id.tvCardSizeVal);
        tvCard.setText(cardNames[Settings.cardSize(this)]);
        findViewById(R.id.rowCardSize).setOnClickListener(v -> {
            Settings.setCardSize(this, (Settings.cardSize(this) + 1) % cardNames.length);
            tvCard.setText(cardNames[Settings.cardSize(this)]);
        });
        ((android.widget.TextView) findViewById(R.id.tvBlackVal))
                .setText(Settings.blackTheme(this) ? "Açık" : "Kapalı");
        findViewById(R.id.rowBlack).setOnClickListener(v -> {
            Settings.setBlackTheme(this, !Settings.blackTheme(this));
            recreate();
        });

        ((android.widget.TextView) findViewById(R.id.tvUpdateVal)).setText(Updater.version(this));
        findViewById(R.id.rowUpdate).setOnClickListener(v -> Updater.check(this));
        Extras.addSettingsRows(this);
        restorePosition(savedInstanceState);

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

    /** Tema, yazı boyutu gibi ayarlar ekranı yeniden kurar: kaydırma yeri ve seçili satır korunur. */
    private android.widget.ScrollView scroller() {
        android.view.ViewParent p = findViewById(R.id.rowUpdate).getParent();
        while (p != null && !(p instanceof android.widget.ScrollView)) p = p.getParent();
        return (android.widget.ScrollView) p;
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        android.widget.ScrollView s = scroller();
        if (s != null) out.putInt("scrollY", s.getScrollY());
        android.view.View f = getCurrentFocus();
        if (f != null) out.putInt("focusId", f.getId());
    }

    private void restorePosition(Bundle state) {
        final android.widget.ScrollView s = scroller();
        if (state == null || s == null) return;
        final int y = state.getInt("scrollY");
        final int id = state.getInt("focusId", android.view.View.NO_ID);
        s.post(() -> {
            android.view.View f = id == android.view.View.NO_ID ? null : findViewById(id);
            if (f != null) f.requestFocus();
            s.scrollTo(0, y);
        });
    }

    private interface PinCallback {
        void onPin(String pin);
    }

    // ------------------------------------------------------------ yedekleme

    private void writeBackup(final Uri uri) {
        io.execute(() -> {
            String error = null;
            try {
                byte[] data = BackupManager.export(getApplicationContext()).getBytes("UTF-8");
                try (java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new java.io.IOException("Dosya açılamadı.");
                    out.write(data);
                }
            } catch (Throwable t) {
                error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            }
            final String err = error;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(this, err == null
                        ? "Yedek kaydedildi. Dosya giriş bilgilerini içerir; güvenli sakla."
                        : "Yedek alınamadı: " + err, Toast.LENGTH_LONG).show();
            });
        });
    }

    private void readBackupAndConfirm(final Uri uri) {
        io.execute(() -> {
            org.json.JSONObject parsed = null;
            String error = null;
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new java.io.IOException("Dosya açılamadı.");
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                byte[] chunk = new byte[16 * 1024];
                int n;
                while ((n = in.read(chunk)) != -1) {
                    buf.write(chunk, 0, n);
                    if (buf.size() > MAX_BACKUP_BYTES) throw new java.io.IOException("Dosya çok büyük.");
                }
                parsed = BackupManager.parse(buf.toString("UTF-8"));
            } catch (Throwable t) {
                error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            }
            final org.json.JSONObject root = parsed;
            final String err = error;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (root == null) {
                    Toast.makeText(this, "Geri yüklenemedi: " + err, Toast.LENGTH_LONG).show();
                    return;
                }
                int count = root.optJSONArray("profiles").length();
                AlertDialog d = new AlertDialog.Builder(this)
                        .setTitle("Yedekten geri yükle")
                        .setMessage("Yedekte " + count + " liste var. Mevcut listeler, favoriler, son izlenenler "
                                + "ve ayarlar yedektekilerle DEĞİŞTİRİLECEK. Devam edilsin mi?")
                        .setPositiveButton("Geri yükle", (dialog, which) -> applyRestore(root))
                        .setNegativeButton("Vazgeç", null)
                        .create();
                Ui.show(d);
            });
        });
    }

    private void applyRestore(final org.json.JSONObject root) {
        io.execute(() -> {
            BackupManager.Summary sum = null;
            String error = null;
            try {
                sum = BackupManager.restore(getApplicationContext(), root);
            } catch (Throwable t) {
                error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            }
            final BackupManager.Summary fs = sum;
            final String err = error;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (fs == null) {
                    Toast.makeText(this, "Geri yüklenemedi: " + err, Toast.LENGTH_LONG).show();
                    return;
                }
                Repository repo = Repository.get(this);
                repo.reloadAccount();   // yeni profil, favori ve geçmiş verisini yükle
                repo.loadInitial();     // önbellek yoksa listeyi ağdan indirir
                Toast.makeText(this, fs.profiles + " liste ve " + fs.favorites
                        + " favori geri yüklendi. Liste yükleniyor...", Toast.LENGTH_LONG).show();
                finish();
            });
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        io.shutdown();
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
