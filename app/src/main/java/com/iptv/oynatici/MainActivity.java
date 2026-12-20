package com.iptv.oynatici;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

/** Ana ekran: büyük Canlı TV / Filmler / Diziler kutuları, favoriler, kaynaklar ve ayarlar. */
public class MainActivity extends BaseActivity {

    private Repository repo;
    private final Repository.Listener repoListener = this::updateUi;

    private TextView tvLiveCount;
    private TextView tvMovieCount;
    private TextView tvSeriesCount;
    private TextView tvStatus;
    private TextView tvAccount;
    private ProgressBar progressBar;
    private boolean freshLaunch;
    private TextView tvResume;
    private StreamItem resumeItem;
    private ContentBundle resumeBundle;

    private final ActivityResultLauncher<Intent> loginLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK) {
                    repo.reloadAccount();
                    if (repo.getAccount().hasSource()) {
                        repo.refresh();
                    }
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
        freshLaunch = savedInstanceState == null;
        tvResume = findViewById(R.id.tvResume);
        tvResume.setOnClickListener(v -> playResume());

        findViewById(R.id.tileLive).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_LIVE));
        findViewById(R.id.tileMovies).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_VOD));
        findViewById(R.id.tileSeries).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_SERIES));
        findViewById(R.id.tileFav).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_FAV));
        findViewById(R.id.btnFavTop).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_FAV));
        findViewById(R.id.btnSearch).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_ALL));
        findViewById(R.id.btnUser).setOnClickListener(v -> showSourceChooser());
        findViewById(R.id.tileSources).setOnClickListener(v -> showSourceChooser());
        findViewById(R.id.tileSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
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
        resumeBundle = null; // oynatıcıdan dönünce «Devam et» yeniden hesaplansın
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
        updateResume(d, acc);

        if (repo.isLoading()) {
            progressBar.setVisibility(View.VISIBLE);
            tvStatus.setTextColor(0xFF93A0B5);
            tvStatus.setText(repo.getMessage());
        } else {
            progressBar.setVisibility(View.GONE);
            if (!repo.getError().isEmpty()) {
                tvStatus.setTextColor(0xFFE5707A);
                tvStatus.setText("Hata: " + repo.getError());
            } else if (!acc.hasSource()) {
                tvStatus.setTextColor(0xFF93A0B5);
                tvStatus.setText("Başlamak için «Listeler» kutusuna dokun.");
            } else if (d.total() == 0) {
                tvStatus.setTextColor(0xFF93A0B5);
                tvStatus.setText("Liste boş. «Yenile» kutusuna dokun.");
            } else {
                tvStatus.setTextColor(0xFF2DB38A);
                tvStatus.setText("Hazır • " + d.total() + " içerik");
            }
        }

        String warning = repo.consumeWarning();
        if (!warning.isEmpty()) {
            Toast.makeText(this, warning, Toast.LENGTH_LONG).show();
        }
    }

    /** Gri sistem diyaloğu yerine uygulamanın kendi tam ekran «Kaynak ekle / Hesap» sayfası. */
    private void showSourceChooser() {
        loginLauncher.launch(new Intent(this, SourcesActivity.class));
    }

    // ------------------------------------------------------------ Devam et (son izlenen)

    private void updateResume(ContentBundle d, Account acc) {
        if (d != resumeBundle) {
            resumeBundle = d;
            resumeItem = findLastPlayed(d, acc);
        }
        if (resumeItem == null) {
            tvResume.setVisibility(View.GONE);
        } else {
            tvResume.setText("▶  Devam: " + resumeItem.name);
            tvResume.setVisibility(View.VISIBLE);
            if (freshLaunch && Settings.autoStart(this)) {
                freshLaunch = false;
                playResume(); // «Açılışta son yayını aç» ayarı
            }
        }
    }

    private StreamItem findLastPlayed(ContentBundle d, Account acc) {
        if (d.total() == 0 || !acc.hasSource()) return null;
        String saved = Settings.lastPlayed(this);
        String prefix = acc.cacheKey() + "#";
        if (!saved.startsWith(prefix)) return null;
        String fk = saved.substring(prefix.length());
        for (StreamItem it : d.liveItems) if (it.favKey().equals(fk)) return it;
        for (StreamItem it : d.vodItems) if (it.favKey().equals(fk)) return it;
        return null;
    }

    private void playResume() {
        if (resumeItem == null) return;
        List<StreamItem> queue = new ArrayList<>();
        int start = 0;
        if (resumeItem.kind == StreamItem.Kind.LIVE) {
            for (StreamItem s : repo.getData().liveItems) {
                if (!s.categoryId.equals(resumeItem.categoryId)) continue;
                if (s == resumeItem) start = queue.size();
                queue.add(s);
            }
        } else {
            queue.add(resumeItem);
        }
        PlaybackQueue.set(queue, start);
        startActivity(new Intent(this, PlayerActivity.class));
    }
}
