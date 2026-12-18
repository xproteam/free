package com.iptv.oynatici;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.util.Locale;

public class M3uLoginActivity extends AppCompatActivity {

    /** Bundan büyük ham metin düzenleme kutusuna yüklenmez (arayüz donmasın). */
    private static final int MAX_PREFILL_CHARS = 200_000;

    private boolean rawKeptUntouched = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_m3u_login);

        Button btnBack = findViewById(R.id.btnBack);
        final EditText etUrl = findViewById(R.id.etM3uUrl);
        final EditText etRaw = findViewById(R.id.etM3uRaw);
        final TextView tvNote = findViewById(R.id.tvRawNote);
        Button btnSave = findViewById(R.id.btnSaveM3u);

        final SharedPreferences sp = getSharedPreferences(Account.PREFS, MODE_PRIVATE);
        etUrl.setText(sp.getString("m3u_url", ""));

        Account acc = Account.load(this);
        if (acc.hasRaw) {
            String raw = Account.readRaw(this, MAX_PREFILL_CHARS);
            if (raw == null) {
                // Çok büyük: kutuya yükleme, kayıtlı kalsın
                rawKeptUntouched = true;
                tvNote.setText("Kayıtlı ham liste çok büyük, burada gösterilmiyor. "
                        + "Değiştirmek için yeni metin yapıştır; silmek için aşağıdaki kutuya bir boşluk yazıp URL ver.");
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
                    Account.writeRaw(this, raw);
                } catch (IOException e) {
                    Toast.makeText(this, "Liste kaydedilemedi: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    return;
                }
            } else if (!keepOldRaw) {
                // Metin boş, URL dolu: eski ham metni sil ki URL kullanılsın
                Account.deleteRaw(this);
            }

            sp.edit()
                    .putString("active_mode", Account.MODE_M3U)
                    .putString("m3u_url", url)
                    .apply();

            setResult(RESULT_OK);
            finish();
        });
    }
}
