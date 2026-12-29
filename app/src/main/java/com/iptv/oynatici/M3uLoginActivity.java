package com.iptv.oynatici;

import android.os.Bundle;
import android.view.ViewGroup;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;


import java.io.IOException;
import java.util.Locale;

public class M3uLoginActivity extends BaseActivity {

    /** Bundan büyük ham metin düzenleme kutusuna yüklenmez (arayüz donmasın). */
    private static final int MAX_PREFILL_CHARS = 200_000;

    public static final String EXTRA_PROFILE_ID = "profile_id";

    private boolean rawKeptUntouched = false;
    private String profileId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_m3u_login);
        addPhoneButton();

        Button btnBack = findViewById(R.id.btnBack);
        final EditText etUrl = findViewById(R.id.etM3uUrl);
        final EditText etRaw = findViewById(R.id.etM3uRaw);
        final TextView tvNote = findViewById(R.id.tvRawNote);
        Button btnSave = findViewById(R.id.btnSaveM3u);

        String editId = getIntent().getStringExtra(EXTRA_PROFILE_ID);
        ProfileStore.Profile editing = ProfileStore.get(this, editId);
        if (editing == null || editing.isXtream()) {
            editing = null;
            editId = null; // yeni liste: alanlar boş başlar
        }
        profileId = editId != null ? editId : ProfileStore.newId();
        if (editing != null) etUrl.setText(editing.m3uUrl);

        java.io.File existingRaw = Account.rawFile(this, profileId);
        if (editing != null && existingRaw.exists() && existingRaw.length() > 0) {
            String raw = Account.readRaw(this, profileId, MAX_PREFILL_CHARS);
            if (raw == null) {
                // Çok büyük: kutuya yükleme, kayıtlı kalsın
                rawKeptUntouched = true;
                tvNote.setText("Kayıtlı ham liste çok büyük, burada gösterilmiyor. "
                        + "Değiştirmek için yeni metin yapıştır ya da silip yalnızca URL kullan.");
                final Button btnDeleteRaw = findViewById(R.id.btnDeleteRaw);
                btnDeleteRaw.setVisibility(View.VISIBLE);
                btnDeleteRaw.setOnClickListener(v -> {
                    rawKeptUntouched = false; // silme, «Liste ekle» ile kaydedilince yapılır (vazgeçilirse kayıt bozulmaz)
                    btnDeleteRaw.setVisibility(View.GONE);
                    tvNote.setText("Kayıtlı metin kaldırılacak. URL gir veya yeni metin yapıştır, sonra «Liste ekle».");
                });
            } else {
                etRaw.setText(raw);
            }
        }

        btnBack.setOnClickListener(v -> finish());

        btnSave.setOnClickListener(v -> {
            String url = etUrl.getText().toString().trim();
            String raw = etRaw.getText().toString();
            boolean rawTyped = !raw.trim().isEmpty();
            boolean keepOldRaw = rawKeptUntouched && raw.isEmpty();

            if (url.isEmpty() && !rawTyped && !keepOldRaw) {
                Toast.makeText(this, "M3U URL veya #EXTM3U metni gir.", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!url.isEmpty()) {
                String l = url.toLowerCase(Locale.ROOT);
                if (!l.startsWith("http://") && !l.startsWith("https://") && l.contains("://")) {
                    Toast.makeText(this, "Yalnızca http:// veya https:// adresleri desteklenir.",
                            Toast.LENGTH_LONG).show();
                    return;
                }
            }
            if (rawTyped) {
                String head = raw.toLowerCase(Locale.ROOT);
                if (!head.contains("#extm3u") && !head.contains("#extinf")) {
                    Toast.makeText(this, "Metin geçerli bir M3U değil (#EXTM3U / #EXTINF yok).",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                try {
                    // Metin değişmediyse dosyaya dokunma: dosya tarihi değişirse favoriler ve geçmiş kaybolur
                    if (!raw.equals(Account.readRaw(this, profileId, MAX_PREFILL_CHARS))) {
                        Account.writeRaw(this, profileId, raw);
                    }
                } catch (IOException e) {
                    Toast.makeText(this, "Liste kaydedilemedi: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    return;
                }
            } else if (!keepOldRaw) {
                // Metin boş, URL dolu: eski ham metni sil ki URL kullanılsın
                Account.deleteRaw(this, profileId);
            }

            String label = !url.isEmpty() ? Account.hostOnly(url) : "Yapıştırılan liste";
            ProfileStore.upsert(this, new ProfileStore.Profile(profileId, label, Account.MODE_M3U,
                    "", "", "", url));
            setResult(RESULT_OK, new android.content.Intent().putExtra("refresh", true));
            finish();
        });
    }

    private static final int REQ_PHONE = 51;

    private void addPhoneButton() {
        View save = findViewById(R.id.btnSaveM3u);
        ViewGroup parent = (ViewGroup) save.getParent();
        Button phone = new Button(this);
        phone.setText("📱 Telefondan gir (QR)");
        phone.setAllCaps(false);
        phone.setOnClickListener(v -> startActivityForResult(
                new android.content.Intent(this, PhoneInputActivity.class)
                        .putExtra(PhoneInputActivity.EXTRA_XTREAM, false), REQ_PHONE));
        parent.addView(phone, parent.indexOfChild(save), new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PHONE || resultCode != RESULT_OK || data == null) return;
        ((android.widget.EditText) findViewById(R.id.etM3uUrl)).setText(data.getStringExtra("url"));
        ((android.widget.EditText) findViewById(R.id.etM3uRaw)).setText("");
        findViewById(R.id.btnSaveM3u).requestFocus();
        Toast.makeText(this, "Bilgiler geldi. Kontrol edip kaydet.", Toast.LENGTH_LONG).show();
    }

}
