package com.iptv.oynatici;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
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
    private static int activate(Context c, String key) {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(c.getString(R.string.license_server) + "/api/activate").openConnection();
            con.setConnectTimeout(10_000);
            con.setReadTimeout(10_000);
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", "application/json");
            String device = Secure.getString(c.getContentResolver(), Secure.ANDROID_ID);
            con.getOutputStream().write(new JSONObject().put("key", key).put("device", device)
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
            sp(c).edit().putString("key", key).apply();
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

    /** Açılışta: iptal edilen ya da süresi dolan lisansın panelini kaldırır. */
    static void revalidate(Context context) {
        final Context c = context.getApplicationContext();
        final String key = sp(c).getString("key", "");
        if (key.isEmpty()) return;
        new Thread(() -> {
            if (activate(c, key) == 403) {
                ProfileStore.remove(c, ID);
                sp(c).edit().clear().apply();
            }
        }, "license").start();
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
                        final int code = activate(a.getApplicationContext(), key);
                        a.runOnUiThread(() -> {
                            String msg = code == 200 ? "Premium etkinleştirildi."
                                    : code == 403 ? "Lisans geçersiz, süresi dolmuş ya da başka cihazda."
                                    : code == 429 ? "Çok fazla deneme. Bir saat sonra tekrar dene."
                                    : "Lisans sunucusuna ulaşılamadı.";
                            Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                            if (code != 200 || a.isFinishing()) return;
                            ProfileStore.setActive(a, ID);
                            a.startActivity(new android.content.Intent(a, MainActivity.class)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
                                            | android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                        });
                    }).start();
                }).create());
    }
}
