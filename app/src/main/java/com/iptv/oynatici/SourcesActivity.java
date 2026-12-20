package com.iptv.oynatici;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;

/**
 * Uygulama içi «Kaynak ekle / Hesap» sayfası (IPTV Smarters'taki kullanıcı ekleme ekranı gibi).
 * Aktif listeyi gösterir, kaldırmayı ve Xtream / M3U ile yeni liste eklemeyi sağlar.
 */
public class SourcesActivity extends BaseActivity {

    private Repository repo;
    private View boxCurrent;
    private TextView tvCurrent;
    private TextView tvTitle;
    private TextView tvHint;

    private final ActivityResultLauncher<Intent> loginLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK);
                    finish();
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sources);
        repo = Repository.get(this);

        boxCurrent = findViewById(R.id.boxCurrent);
        tvCurrent = findViewById(R.id.tvCurrent);
        tvTitle = findViewById(R.id.tvSourcesTitle);
        tvHint = findViewById(R.id.tvSourcesHint);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.optXtream).setOnClickListener(v ->
                loginLauncher.launch(new Intent(this, XtreamLoginActivity.class)));
        findViewById(R.id.optM3u).setOnClickListener(v ->
                loginLauncher.launch(new Intent(this, M3uLoginActivity.class)));
        findViewById(R.id.btnRemove).setOnClickListener(v -> confirmRemove());

        showCurrent();
    }

    private void showCurrent() {
        Account acc = repo.getAccount();
        if (!acc.hasSource()) {
            boxCurrent.setVisibility(View.GONE);
            tvTitle.setText("Kaynak ekle");
            tvHint.setText("Yayın listenizi nasıl ekleyeceğinizi seçin.");
            return;
        }
        tvTitle.setText("Hesap");
        tvHint.setText("Listeyi değiştirmek için yeni bir kaynak ekleyin.");
        StringBuilder sb = new StringBuilder();
        if (acc.isXtream()) {
            sb.append("Tür: Xtream API\nSunucu: ").append(acc.host).append("\nKullanıcı: ").append(acc.user);
        } else {
            sb.append("Tür: M3U / M3U8\n");
            if (acc.hasRaw) {
                sb.append("Kaynak: yapıştırılan liste metni");
            } else {
                sb.append("Adres: ").append(hostOf(acc.m3uUrl)); // adresteki kullanıcı/şifre ekranda görünmesin
            }
        }
        String info = repo.getData().accountInfo;
        if (info != null && !info.isEmpty()) sb.append("\nDurum: ").append(info);
        tvCurrent.setText(sb.toString());
        boxCurrent.setVisibility(View.VISIBLE);
    }

    private static String hostOf(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return (h == null || h.isEmpty()) ? url : h + "/…";
        } catch (Exception e) {
            return "…";
        }
    }

    private void confirmRemove() {
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Listeyi kaldır")
                .setMessage("Kayıtlı giriş bilgileri ve önbellekteki liste silinecek. Favorileriniz korunur.")
                .setPositiveButton("Kaldır", (dialog, which) -> {
                    repo.clearCache();
                    Account.clear(this);
                    setResult(RESULT_OK);
                    finish();
                })
                .setNegativeButton("Vazgeç", null)
                .create();
        Ui.show(d);
    }
}
