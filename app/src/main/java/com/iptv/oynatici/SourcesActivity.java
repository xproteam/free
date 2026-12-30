package com.iptv.oynatici;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;

import java.util.List;

/**
 * «Listeler» sayfası (IPTV Smarters'taki kullanıcı listesi gibi): kayıtlı Xtream / M3U listelerini gösterir;
 * birine dokununca aktif olur, düzenlenebilir veya silinebilir, yenisi eklenebilir.
 * Sonuç: RESULT_OK + "refresh" (true = ağdan yeniden indir, false = önbellekten aç).
 */
public class SourcesActivity extends BaseActivity {

    private TextView tvTitle;
    private TextView tvHint;
    private TextView tvSavedLabel;
    private LinearLayout llProfiles;

    private final ActivityResultLauncher<Intent> loginLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK, new Intent().putExtra("refresh", true));
                    finish();
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sources);
        ChildMode.gate(this);

        tvTitle = findViewById(R.id.tvSourcesTitle);
        tvHint = findViewById(R.id.tvSourcesHint);
        tvSavedLabel = findViewById(R.id.tvSavedLabel);
        llProfiles = findViewById(R.id.llProfiles);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        License.addButton(this);
        findViewById(R.id.optXtream).setOnClickListener(v ->
                loginLauncher.launch(new Intent(this, XtreamLoginActivity.class)));
        findViewById(R.id.optM3u).setOnClickListener(v ->
                loginLauncher.launch(new Intent(this, M3uLoginActivity.class)));

        showProfiles();
    }

    private void showProfiles() {
        llProfiles.removeAllViews();
        List<ProfileStore.Profile> list = ProfileStore.all(this);
        ProfileStore.Profile active = ProfileStore.active(this);

        if (list.isEmpty()) {
            tvSavedLabel.setVisibility(View.GONE);
            tvTitle.setText("Liste ekle");
            tvHint.setText("Yayın listenizi nasıl ekleyeceğinizi seçin.");
            return;
        }
        tvSavedLabel.setVisibility(View.VISIBLE);
        tvTitle.setText("Listeler");
        tvHint.setText("Kullanmak için bir listeye dokun. İstediğin kadar liste ekleyebilirsin.");

        LayoutInflater inf = LayoutInflater.from(this);
        for (final ProfileStore.Profile p : list) {
            View row = inf.inflate(R.layout.item_profile, llProfiles, false);
            ((TextView) row.findViewById(R.id.tvProfName)).setText(p.name.isEmpty() ? "Liste" : p.name);
            boolean isActive = active != null && active.id.equals(p.id);
            row.findViewById(R.id.tvProfActive).setVisibility(isActive ? View.VISIBLE : View.GONE);
            String sub = p.isXtream()
                    ? "Xtream  •  " + p.user + "  •  " + Account.hostOnly(p.host)
                    : "M3U / M3U8  •  " + (p.m3uUrl.isEmpty() ? "yapıştırılan metin" : Account.hostOnly(p.m3uUrl));
            ((TextView) row.findViewById(R.id.tvProfSub)).setText(sub);
            // Premium kaynağın sunucu bilgileri gösterilmez ve düzenlenmez
            if (License.ID.equals(p.id)) {
                ((TextView) row.findViewById(R.id.tvProfSub)).setText("Lisanslı premium yayınlar");
                row.findViewById(R.id.btnProfEdit).setVisibility(View.GONE);
            }

            row.setOnClickListener(v -> {
                ProfileStore.setActive(this, p.id);
                // Seçilen liste daha önce indirildiyse önbellekten hemen açılır
                setResult(RESULT_OK, new Intent().putExtra("refresh", false));
                finish();
            });
            row.findViewById(R.id.btnProfEdit).setOnClickListener(v -> {
                Intent i = new Intent(this, p.isXtream() ? XtreamLoginActivity.class : M3uLoginActivity.class);
                i.putExtra("profile_id", p.id);
                loginLauncher.launch(i);
            });
            row.findViewById(R.id.btnProfDelete).setOnClickListener(v -> confirmRemove(p));
            llProfiles.addView(row);
        }
    }

    private void confirmRemove(final ProfileStore.Profile p) {
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Listeyi sil")
                .setMessage("«" + p.name + "» silinecek: giriş bilgileri ve önbellekteki liste kaldırılır. "
                        + "Favorileriniz korunur.")
                .setPositiveButton("Sil", (dialog, which) -> {
                    ProfileStore.Profile before = ProfileStore.active(this);
                    boolean wasActive = before != null && before.id.equals(p.id);
                    ProfileStore.remove(this, p.id);
                    if (wasActive) {
                        // Aktif liste silindi: ana ekran yeni aktif listeyi (varsa) yükler
                        setResult(RESULT_OK, new Intent().putExtra("refresh", false));
                        finish();
                    } else {
                        showProfiles();
                    }
                })
                .setNegativeButton("Vazgeç", null)
                .create();
        Ui.show(d);
    }
}
