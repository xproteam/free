package com.iptv.oynatici;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

/** Ana ekran: büyük Canlı TV / Filmler / Diziler kutuları, favoriler, kaynaklar ve ayarlar. */
public class MainActivity extends AppCompatActivity {

    private Repository repo;
    private final Repository.Listener repoListener = this::updateUi;

    private TextView tvLiveCount;
    private TextView tvMovieCount;
    private TextView tvSeriesCount;
    private TextView tvStatus;
    private TextView tvAccount;
    private ProgressBar progressBar;

    private final ActivityResultLauncher<Intent> loginLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK) {
                    repo.reloadAccount();
                    repo.refresh();
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        repo = Repository.get(this);

        tvLiveCount = findViewById(R.id.tvLiveCount);
        tvMovieCount = findViewById(R.id.tvMovieCount);
        tvSeriesCount = findViewById(R.id.tvSeriesCount);
        tvStatus = findViewById(R.id.tvStatus);
        tvAccount = findViewById(R.id.tvAccount);
        progressBar = findViewById(R.id.progressBar);

        findViewById(R.id.tileLive).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_LIVE));
        findViewById(R.id.tileMovies).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_VOD));
        findViewById(R.id.tileSeries).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_SERIES));
        findViewById(R.id.tileFav).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_FAV));
        findViewById(R.id.btnFavTop).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_FAV));
        findViewById(R.id.btnSearch).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_ALL));
        findViewById(R.id.btnUser).setOnClickListener(v -> showAccountInfo());
        findViewById(R.id.tileSources).setOnClickListener(v -> showSourceChooser());
        findViewById(R.id.tileSettings).setOnClickListener(v -> showSettings());
        findViewById(R.id.tileRefresh).setOnClickListener(v -> {
            if (!repo.getAccount().hasSource()) {
                showSourceChooser();
            } else if (!repo.isLoading()) {
                repo.refresh();
            }
        });

        if (repo.getAccount().hasSource()) {
            repo.loadInitial();
        } else if (savedInstanceState == null) {
            showSourceChooser();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        repo.addListener(repoListener);
        updateUi();
    }

    @Override
    protected void onStop() {
        super.onStop();
        repo.removeListener(repoListener);
    }

    private void openBrowse(String mode) {
        if (!repo.getAccount().hasSource()) {
            showSourceChooser();
            return;
        }
        if (repo.getData().total() == 0) {
            if (repo.isLoading()) {
                Toast.makeText(this, "Liste yükleniyor, lütfen bekle.", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Liste boş, yeniden yükleniyor...", Toast.LENGTH_SHORT).show();
                repo.refresh();
            }
            return;
        }
        Intent i = new Intent(this, BrowseActivity.class);
        i.putExtra(BrowseActivity.EXTRA_MODE, mode);
        startActivity(i);
    }

    private void updateUi() {
        ContentBundle d = repo.getData();
        tvLiveCount.setText(d.liveItems.size() + " kanal");
        tvMovieCount.setText(d.vodItems.size() + " film");
        tvSeriesCount.setText(d.seriesItems.size() + " dizi");

        Account acc = repo.getAccount();
        String label;
        if (acc.isXtream()) {
            label = "Aktif liste: Xtream API";
        } else if (acc.isM3u()) {
            label = "Aktif liste: M3U / M3U8";
        } else {
            label = "Kaynak seçilmedi";
        }
        if (!d.accountInfo.isEmpty()) {
            label += "   " + d.accountInfo;
        }
        tvAccount.setText(label);

        if (repo.isLoading()) {
            progressBar.setVisibility(View.VISIBLE);
            tvStatus.setTextColor(0xFF94A3B8);
            tvStatus.setText(repo.getMessage());
        } else {
            progressBar.setVisibility(View.GONE);
            if (!repo.getError().isEmpty()) {
                tvStatus.setTextColor(0xFFF87171);
                tvStatus.setText("Hata: " + repo.getError());
            } else if (!acc.hasSource()) {
                tvStatus.setTextColor(0xFF94A3B8);
                tvStatus.setText("Başlamak için «Kaynaklar» kutusuna dokun.");
            } else if (d.total() == 0) {
                tvStatus.setTextColor(0xFF94A3B8);
                tvStatus.setText("Liste boş. «Yenile» kutusuna dokun.");
            } else {
                tvStatus.setTextColor(0xFF10B981);
                tvStatus.setText("Hazır • " + d.total() + " içerik");
            }
        }

        String warning = repo.consumeWarning();
        if (!warning.isEmpty()) {
            Toast.makeText(this, warning, Toast.LENGTH_LONG).show();
        }
    }

    private void showAccountInfo() {
        Account acc = repo.getAccount();
        String type = acc.isXtream() ? "Xtream API" : (acc.isM3u() ? "M3U / M3U8" : "Kaynak yok");
        StringBuilder sb = new StringBuilder("Tür: ").append(type);
        if (acc.isXtream() && !acc.host.isEmpty()) {
            sb.append("\nSunucu: ").append(acc.host).append("\nKullanıcı: ").append(acc.user);
        } else if (acc.isM3u() && !acc.m3uUrl.isEmpty()) {
            sb.append("\nAdres: ").append(acc.m3uUrl);
        }
        String info = repo.getData().accountInfo;
        if (!info.isEmpty()) sb.append("\nDurum: ").append(info);
        new AlertDialog.Builder(this)
                .setTitle("Hesap")
                .setMessage(sb.toString())
                .setPositiveButton("Tamam", null)
                .setNeutralButton("Listeyi değiştir", (d, w) -> showSourceChooser())
                .show();
    }

    private void showSourceChooser() {
        final String[] options = {"Xtream API ile giriş", "M3U / M3U8 ekle"};
        new AlertDialog.Builder(this)
                .setTitle("Kaynak ekle")
                .setItems(options, (dialog, which) -> {
                    Class<?> target = which == 0 ? XtreamLoginActivity.class : M3uLoginActivity.class;
                    loginLauncher.launch(new Intent(this, target));
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    private void showSettings() {
        final String[] items = {"Kaliteyi ekran çözünürlüğüne göre sınırla (daha akıcı, daha az ısınma)"};
        final boolean[] checked = {Settings.limitToDisplay(this)};
        new AlertDialog.Builder(this)
                .setTitle("Ayarlar")
                .setMultiChoiceItems(items, checked, (dialog, which, isChecked) ->
                        Settings.setLimitToDisplay(this, isChecked))
                .setNeutralButton("Önbelleği temizle", (dialog, which) -> {
                    repo.clearCache();
                    Toast.makeText(this, "Önbellek temizlendi. Bir sonraki açılışta liste yeniden indirilir.",
                            Toast.LENGTH_LONG).show();
                })
                .setPositiveButton("Tamam", null)
                .show();
    }
}
