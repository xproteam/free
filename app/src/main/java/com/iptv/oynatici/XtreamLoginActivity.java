package com.iptv.oynatici;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;


import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class XtreamLoginActivity extends BaseActivity {

    /** Doluysa o profil düzenlenir; boşsa yeni liste eklenir. */
    public static final String EXTRA_PROFILE_ID = "profile_id";
    private String editId;
    private LanSetupServer lan;
    private androidx.appcompat.app.AlertDialog lanDialog;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private EditText etHost;
    private EditText etUser;
    private EditText etPass;
    private Button btnSave;
    private Button btnSaveAnyway;
    private TextView tvError;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_xtream_login);

        Button btnBack = findViewById(R.id.btnBack);
        etHost = findViewById(R.id.etHost);
        etUser = findViewById(R.id.etUser);
        etPass = findViewById(R.id.etPass);
        btnSave = findViewById(R.id.btnSaveXtream);
        btnSaveAnyway = findViewById(R.id.btnSaveAnyway);
        tvError = findViewById(R.id.tvError);

        editId = getIntent().getStringExtra(EXTRA_PROFILE_ID);
        ProfileStore.Profile editing = ProfileStore.get(this, editId);
        if (editing != null && editing.isXtream()) {
            etHost.setText(editing.host);
            etUser.setText(editing.user);
            etPass.setText(editing.pass);
        } else {
            editId = null; // yeni liste: alanlar boş başlar
        }

        btnBack.setOnClickListener(v -> finish());
        CheckBox cbShow = findViewById(R.id.cbShowPass);
        cbShow.setOnCheckedChangeListener((b, checked) -> {
            etPass.setInputType(InputType.TYPE_CLASS_TEXT | (checked
                    ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    : InputType.TYPE_TEXT_VARIATION_PASSWORD));
            etPass.setSelection(etPass.getText().length());
        });
        etPass.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE && btnSave.isEnabled()) {
                verifyAndSave();
                return true;
            }
            return false;
        });
        btnSave.setOnClickListener(v -> verifyAndSave());
        findViewById(R.id.btnPhoneSetup).setOnClickListener(v -> startPhoneSetup());
        btnSaveAnyway.setOnClickListener(v -> {
            String[] f = readFields();
            if (f != null) saveAndFinish(f[0], f[1], f[2]);
        });
    }

    /** Alanları okur; get.php?username=..&password=.. biçiminde yapıştırılmış bağlantıyı da çözer. */
    private String[] readFields() {
        String rawHost = etHost.getText().toString().trim();
        String user = etUser.getText().toString().trim();
        String pass = etPass.getText().toString().trim();

        if (rawHost.contains("username=") && rawHost.contains("password=")) {
            try {
                Uri uri = Uri.parse(rawHost);
                String u = uri.getQueryParameter("username");
                String p = uri.getQueryParameter("password");
                if (u != null && !u.isEmpty() && user.isEmpty()) user = u;
                if (p != null && !p.isEmpty() && pass.isEmpty()) pass = p;
            } catch (Exception ignored) {
            }
        }

        String host = XtreamApi.normalizeBaseHost(rawHost);
        if (host.isEmpty() || user.isEmpty() || pass.isEmpty()) {
            Toast.makeText(this, "Sunucu, kullanıcı adı ve şifre gerekli.", Toast.LENGTH_SHORT).show();
            return null;
        }
        return new String[]{host, user, pass};
    }

    private void verifyAndSave() {
        final String[] f = readFields();
        if (f == null) return;

        tvError.setVisibility(View.GONE);
        btnSaveAnyway.setVisibility(View.GONE);
        btnSave.setEnabled(false);
        btnSave.setText("Doğrulanıyor...");

        io.execute(() -> {
            String error = null;
            try {
                XtreamApi.authenticate(f[0], f[1], f[2]);
            } catch (Throwable t) {
                error = Http.friendly(t, f[1], f[2]);
            }
            final String err = error;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                btnSave.setEnabled(true);
                btnSave.setText("Kaydet ve Yükle");
                if (err == null) {
                    saveAndFinish(f[0], f[1], f[2]);
                } else {
                    tvError.setText(err);
                    tvError.setVisibility(View.VISIBLE);
                    btnSaveAnyway.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    private void saveAndFinish(String host, String user, String pass) {
        String id = editId != null ? editId : ProfileStore.newId();
        ProfileStore.upsert(this, new ProfileStore.Profile(id, Account.hostOnly(host),
                Account.MODE_XTREAM, host, user, pass, ""));
        setResult(RESULT_OK, new android.content.Intent().putExtra("refresh", true));
        finish();
    }

    // ------------------------------------------------------------ telefonla giriş

    private void startPhoneSetup() {
        String ip = LanSetupServer.localIp();
        if (ip == null) {
            Toast.makeText(this, "Wi-Fi bağlantısı bulunamadı. Telefon ve bu cihaz aynı Wi-Fi'de olmalı.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        stopPhoneSetup();
        lan = new LanSetupServer((type, host, user, pass, m3u) ->
                mainHandler.post(() -> onPhoneData(type, host, user, pass, m3u)));
        if (!lan.start()) {
            lan = null;
            Toast.makeText(this, "Yerel sunucu başlatılamadı.", Toast.LENGTH_LONG).show();
            return;
        }
        String msg = "Telefonun bu cihazla aynı Wi-Fi'ye bağlıyken tarayıcıdan şu adresi aç:\n\nhttp://" + ip + ":"
                + lan.port() + "\n\nKod: " + lan.code()
                + "\n\nFormu doldurup gönderince bilgiler buraya otomatik gelir. İşin bitince pencereyi kapat.";
        lanDialog = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Telefonla gir")
                .setMessage(msg)
                .setNegativeButton("Kapat", (d, w) -> stopPhoneSetup())
                .setOnCancelListener(d -> stopPhoneSetup())
                .create();
        Ui.show(lanDialog);
    }

    private void stopPhoneSetup() {
        if (lan != null) {
            lan.stop();
            lan = null;
        }
        if (lanDialog != null) {
            try {
                lanDialog.dismiss();
            } catch (RuntimeException ignored) {
            }
            lanDialog = null;
        }
    }

    private void onPhoneData(String type, String host, String user, String pass, String m3u) {
        if (isFinishing() || isDestroyed()) return;
        stopPhoneSetup();
        if ("m3u".equals(type)) {
            ProfileStore.upsert(this, new ProfileStore.Profile(ProfileStore.newId(), Account.hostOnly(m3u),
                    Account.MODE_M3U, "", "", "", m3u));
            setResult(RESULT_OK, new android.content.Intent().putExtra("refresh", true));
            finish();
            return;
        }
        etHost.setText(host);
        etUser.setText(user);
        etPass.setText(pass);
        Toast.makeText(this, "Bilgiler telefondan alındı, doğrulanıyor...", Toast.LENGTH_SHORT).show();
        verifyAndSave();
    }

    @Override
    protected void onDestroy() {
        stopPhoneSetup();
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        io.shutdownNow();
    }
}
