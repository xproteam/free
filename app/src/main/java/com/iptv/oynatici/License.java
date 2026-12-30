package com.iptv.oynatici;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings.Secure;
import android.text.InputFilter;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** 6 haneli lisansla premium kaynak. Kaynak bilgisi APK'da değil, lisans sunucusunda durur. */
final class License {

    static final String ID = "premium";

    /** @return HTTP kodu; 200 ise profil kaydedildi. 0 = sunucuya ulaşılamadı. */
    private static int activate(Context c, String key, boolean renew) {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(c.getString(R.string.license_server) + "/api/activate").openConnection();
            con.setConnectTimeout(10_000);
            con.setReadTimeout(10_000);
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", "application/json");
            String device = Secure.getString(c.getContentResolver(), Secure.ANDROID_ID);
            con.getOutputStream().write(new JSONObject().put("key", key).put("device", device).put("renew", renew)
                    .toString().getBytes("UTF-8"));
            int code = con.getResponseCode();
            if (code != 200) return code;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = con.getInputStream()) {
                byte[] b = new byte[4096];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
            }
            JSONObject o = new JSONObject(out.toString("UTF-8"));
            String active = null;
            ProfileStore.Profile before = ProfileStore.active(c);
            if (before != null) active = before.id;
            ProfileStore.upsert(c, new ProfileStore.Profile(ID, "⭐ Premium", o.getString("mode"),
                    o.optString("host"), o.optString("user"), o.optString("pass"), o.optString("url")));
            sp(c).edit().putString("key", key).putLong("expires", o.optLong("expires"))
                    .putLong("ok", System.currentTimeMillis()).apply();
            // Arka plan yenilemesi kullanıcının seçili kaynağını değiştirmesin
            if (active != null) ProfileStore.setActive(c, active);
            return 200;
        } catch (Exception e) {
            return 0;
        } finally {
            if (con != null) con.disconnect();
        }
    }

    private static android.content.SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("iptv_license", Context.MODE_PRIVATE);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long OFFLINE_LIMIT = 3 * 24 * 60 * 60_000L;
    private static long lastCheck = 0;
    private static boolean checking = false;
    private static Context app;

    private static final Runnable TICK = new Runnable() {
        @Override
        public void run() {
            check();
            MAIN.postDelayed(this, 2 * 60_000L);
        }
    };

    /** Uygulama ekrandayken lisans denetlenir: her öne gelişte ve 2 dakikada bir. */
    static void resumed(Context c) {
        app = c.getApplicationContext();
        MAIN.removeCallbacks(TICK);
        MAIN.post(TICK);
    }

    static void paused() {
        MAIN.removeCallbacks(TICK);
    }

    private static void check() {
        final Context c = app;
        final String key = sp(c).getString("key", "");
        if (checking || key.isEmpty() || SystemClock.elapsedRealtime() - lastCheck < 30_000L && lastCheck > 0) return;
        final ProfileStore.Profile before = ProfileStore.get(c, ID);
        if (before == null) {
            // Kullanıcı premium kaynağı sildiyse ya da yedek yüklediyse kendiliğinden geri gelmesin
            sp(c).edit().clear().apply();
            return;
        }
        checking = true;
        lastCheck = SystemClock.elapsedRealtime();
        final boolean wasActive = isActive(c);
        final String oldCache = Account.cacheKeyFor(c, before);
        new Thread(() -> {
            final int code = activate(c, key, true);
            MAIN.post(() -> {
                checking = false;
                long now = System.currentTimeMillis();
                long expires = sp(c).getLong("expires", 0);
                long lastOk = sp(c).getLong("ok", 0);
                if (lastOk == 0) sp(c).edit().putLong("ok", lastOk = now).apply();
                boolean dead = code == 403
                        || code != 200 && (expires > 0 && now > expires || now - lastOk > OFFLINE_LIMIT);
                ProfileStore.Profile after = ProfileStore.get(c, ID);
                if (dead) {
                    ProfileStore.remove(c, ID);
                    sp(c).edit().clear().apply();
                    GridActivity.PICKED.clear();
                    Recorder.stopRecording();
                    if (wasActive) restart(c, "Premium lisans sona erdi.");
                } else if (after != null && (!oldCache.equals(Account.cacheKeyFor(c, after))
                        || !before.pass.equals(after.pass))) {
                    CacheStore.clear(c, oldCache); // eski panelin kanalları kalmasın
                    GridActivity.PICKED.clear();
                    if (wasActive) restart(c, "Premium yayın listesi güncellendi.");
                }
            });
        }, "license").start();
    }

    private static boolean isActive(Context c) {
        ProfileStore.Profile p = ProfileStore.active(c);
        return p != null && ID.equals(p.id);
    }

    /** Bellekteki kanalları ve açık ekranları bırakıp ana ekrandan yeniden başlar. */
    private static void restart(Context c, String message) {
        Repository.get(c).reloadAccount();
        Toast.makeText(c, message, Toast.LENGTH_LONG).show();
        c.startActivity(new android.content.Intent(c, MainActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
                        | android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    static void addButton(final Activity a) {
        android.view.View anchor = a.findViewById(R.id.optM3u);
        if (anchor == null) return;
        ViewGroup parent = (ViewGroup) anchor.getParent();
        if (parent instanceof LinearLayout && ((LinearLayout) parent).getOrientation() == LinearLayout.HORIZONTAL) {
            anchor = parent;
            parent = (ViewGroup) parent.getParent();
        }
        float dp = a.getResources().getDisplayMetrics().density;
        TextView t = new TextView(a);
        t.setText("⭐  Premium lisans gir");
        t.setTextSize(17f);
        t.setTextColor(0xFFFFFFFF);
        t.setGravity(android.view.Gravity.CENTER);
        t.setBackgroundResource(R.drawable.bg_tilelive);
        int p = (int) (16 * dp);
        t.setPadding(p, p, p, p);
        t.setClickable(true);
        t.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = (int) (12 * dp);
        parent.addView(t, parent.indexOfChild(anchor) + 1, lp);
        t.setOnClickListener(v -> ask(a));
    }

    private static void ask(final Activity a) {
        if (a.getString(R.string.license_server).isEmpty()) {
            Toast.makeText(a, "Lisans sunucusu henüz ayarlanmamış.", Toast.LENGTH_LONG).show();
            return;
        }
        final EditText input = new EditText(a);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        input.setHint("6 haneli lisans");
        Ui.show(new AlertDialog.Builder(a).setTitle("Premium").setView(input)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Etkinleştir", (d, w) -> {
                    final String key = input.getText().toString().trim();
                    if (key.length() != 6) {
                        Toast.makeText(a, "Lisans 6 haneli olmalı.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    new Thread(() -> {
                        final int code = activate(a.getApplicationContext(), key, false);
                        a.runOnUiThread(() -> {
                            String msg = code == 200 ? "Premium etkinleştirildi."
                                    : code == 403 ? "Lisans geçersiz, süresi dolmuş ya da başka cihazda."
                                    : code == 429 ? "Çok fazla deneme. Bir saat sonra tekrar dene."
                                    : "Lisans sunucusuna ulaşılamadı.";
                            Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                            if (code != 200 || a.isFinishing()) return;
                            ProfileStore.setActive(a, ID);
                            Repository.get(a).reloadAccount();
                            a.startActivity(new android.content.Intent(a, MainActivity.class)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
                                            | android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                        });
                    }).start();
                }).create());
    }
}
