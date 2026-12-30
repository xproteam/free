package com.iptv.oynatici;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import android.widget.ProgressBar;
import androidx.appcompat.app.AlertDialog;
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
                    // refresh=true: yeni/düzenlenen liste → ağdan indir; false: kayıtlı listeye geçiş → önbellekten aç
                    boolean refresh = result.getData() == null || result.getData().getBooleanExtra("refresh", true);
                    repo.reloadAccount();
                    resumeBundle = null;
                    if (repo.getAccount().hasSource()) {
                        if (refresh) repo.refresh();
                        else repo.loadInitial();
                    }
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(Ui.isTv(this) ? R.layout.activity_main_tv : R.layout.activity_main);
        Ui.showVersion(this, findViewById(R.id.tvVersion));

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
        findViewById(R.id.btnHistory).setOnClickListener(v -> openBrowse(BrowseActivity.MODE_HISTORY));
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

        // Kumandada yanlışlıkla çıkmayı önle: 2 sn içinde ikinci kez «Geri» gerekir
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            private long lastBack;

            @Override
            public void handleOnBackPressed() {
                long now = android.os.SystemClock.elapsedRealtime();
                if (lastBack != 0 && now - lastBack < 2000L) {
                    finish();
                } else {
                    lastBack = now;
                    Toast.makeText(MainActivity.this, "Çıkmak için tekrar geri bas.", Toast.LENGTH_SHORT).show();
                }
            }
        });

        if (savedInstanceState == null) {
            showPendingCrashReport();
            Notice.check(this);
        }

        if (Ui.isTv(this)) {
            findViewById(R.id.tileLive).requestFocus(); // kumandada ilk odak: Canlı TV kutusu
        }

        if (repo.getAccount().hasSource()) {
            repo.loadInitial();
        } else if (savedInstanceState == null) {
            showSourceChooser();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        LockStore.lockAll(); // ana ekrana dönünce açılan kilitler kapanır
        ChildMode.lockAdmin();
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
        if (acc.isXtream() || acc.isM3u()) {
            String kind = acc.isXtream() ? "Xtream" : "M3U";
            label = "Aktif liste: " + (acc.profileName.isEmpty() ? kind : acc.profileName + " (" + kind + ")");
        } else {
            label = "Kaynak seçilmedi";
        }
        if (!d.accountInfo.isEmpty()) {
            label += "   " + d.accountInfo;
        }
        if (ChildMode.enabled(this)) label = "🧒 Çocuk modu   " + label;
        tvAccount.setText(label);
        updateResume(d, acc);

        if (repo.isLoading()) {
            progressBar.setVisibility(View.VISIBLE);
            tvStatus.setTextColor(0xFFA0A4AD);
            tvStatus.setText(repo.getMessage());
        } else {
            progressBar.setVisibility(View.GONE);
            if (!repo.getError().isEmpty()) {
                tvStatus.setTextColor(0xFFD98080);
                tvStatus.setText("Hata: " + repo.getError());
            } else if (!acc.hasSource()) {
                tvStatus.setTextColor(0xFFA0A4AD);
                tvStatus.setText("Başlamak için «Listeler» kutusuna dokun.");
            } else if (d.total() == 0) {
                tvStatus.setTextColor(0xFFA0A4AD);
                tvStatus.setText("Liste boş. «Yenile» kutusuna dokun.");
            } else {
                if (Ui.isOnline(this)) {
                    tvStatus.setTextColor(0xFF86B89A);
                    tvStatus.setText("Hazır • " + d.total() + " içerik");
                } else {
                    tvStatus.setTextColor(0xFFCFAE74);
                    tvStatus.setText("Çevrimdışı • kayıtlı liste gösteriliyor (" + d.total() + " içerik)");
                }
            }
        }

        if (!repo.isLoading() && repo.getError().isEmpty() && acc.isXtream()) {
            long left = Subscription.daysLeft(d.accountInfo, java.util.Calendar.getInstance());
            if (left <= 7) {
                tvStatus.setTextColor(0xFFCFAE74);
                tvStatus.setText(left < 0 ? "Abonelik süresi dolmuş görünüyor."
                        : left == 0 ? "Abonelik bugün bitiyor!" : "Abonelik " + left + " gün sonra bitiyor.");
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
        if (!acc.hasSource() || d.total() == 0) {
            resumeItem = null;
            tvResume.setVisibility(View.GONE);
            return; // liste gelince (freshLaunch hâlâ true ise) otomatik başlatma değerlendirilir
        }
        if (d != resumeBundle) {
            resumeBundle = d;
            List<StreamItem> hist = HistoryStore.list(this, acc.cacheKey());
            resumeItem = null;
            for (StreamItem h : hist) {
                if (!ParentalLock.hides(this, h)) {
                    resumeItem = h;
                    break;
                }
            }
        }
        if (resumeItem == null) {
            tvResume.setVisibility(View.GONE);
        } else {
            tvResume.setText("▶  Devam: " + (LockStore.blocked(this, resumeItem) ? "🔒 Kilitli içerik" : resumeItem.name));
            tvResume.setVisibility(View.VISIBLE);
        }
        if (freshLaunch) {
            // Yalnızca uygulama ilk açıldığında bir kez: ayar sonradan açılsa bile kendiliğinden oynatma olmaz
            freshLaunch = false;
            if (resumeItem != null && Settings.autoStart(this)) {
                playResume();
            } else {
                openStartPage();
            }
        }
    }

    /** Ayarlardaki «Açılış sayfası»na gider (yalnızca uygulama ilk açıldığında, liste hazırken). */
    private void openStartPage() {
        String[] modes = {null, BrowseActivity.MODE_LIVE, BrowseActivity.MODE_VOD, BrowseActivity.MODE_SERIES,
                BrowseActivity.MODE_FAV, BrowseActivity.MODE_HISTORY};
        int page = Settings.startPage(this);
        if (page > 0 && page < modes.length) {
            openBrowse(modes[page]);
        }
    }

    private static boolean sameStream(StreamItem a, StreamItem b) {
        return a.kind == b.kind && a.id.equals(b.id) && a.directUrl.equals(b.directUrl);
    }

    private void playResume() {
        if (resumeItem == null) return;
        List<StreamItem> queue = new ArrayList<>();
        int start = 0;
        if (resumeItem.kind == StreamItem.Kind.LIVE) {
            // Aynı kategorideki kanallar kuyruğa girer (kanal değiştirme çalışsın)
            for (StreamItem s : repo.getData().liveItems) {
                if (!s.categoryId.equals(resumeItem.categoryId)) continue;
                if (sameStream(s, resumeItem)) start = queue.size();
                queue.add(s);
            }
        }
        if (queue.isEmpty() || !sameStream(queue.get(start), resumeItem)) {
            queue.clear();
            queue.add(resumeItem); // film, dizi bölümü veya listede artık bulunmayan kanal
            start = 0;
        }
        PlaybackQueue.set(queue, start);
        startActivity(new Intent(this, PlayerActivity.class));
    }

    /** Uygulama geçen sefer çöktüyse hata raporunu paylaşma/kopyalama seçeneği sunar. */
    private void showPendingCrashReport() {
        final String report = CrashReporter.pending(this);
        if (report == null) return;
        String firstLines = report.contains("\n\n")
                ? report.substring(report.indexOf("\n\n") + 2).split("\n", 4)[0] : "";
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Uygulama geçen sefer kapandı")
                .setMessage("Beklenmedik bir hata oldu. Hata raporunu geliştiriciye göndermek ister misin? "
                        + "Kullanıcı adı ve şifre rapordan silinir.\n\n" + firstLines)
                .setPositiveButton("Paylaş", (dialog, which) -> {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_SUBJECT, "Kaplan Player hata raporu");
                    send.putExtra(Intent.EXTRA_TEXT, report);
                    try {
                        startActivity(Intent.createChooser(send, "Hata raporunu paylaş"));
                    } catch (android.content.ActivityNotFoundException ignored) {
                    }
                    CrashReporter.clear(this);
                })
                .setNeutralButton("Kopyala", (dialog, which) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager)
                            getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Hata raporu", report));
                        Toast.makeText(this, "Rapor kopyalandı. Sohbete yapıştırabilirsin.", Toast.LENGTH_LONG).show();
                    }
                    CrashReporter.clear(this);
                })
                .setNegativeButton("Sil", (dialog, which) -> CrashReporter.clear(this))
                .create();
        Ui.show(d);
    }
}
