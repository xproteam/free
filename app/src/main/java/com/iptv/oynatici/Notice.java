package com.iptv.oynatici;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/** Panelden gönderilen duyuru, destek bilgisi ve lisans bitiş uyarısı. */
final class Notice {

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("iptv_notice", Context.MODE_PRIVATE);
    }

    static String support(Context c) {
        return sp(c).getString("support", "");
    }

    static void check(final Activity a) {
        warnExpiry(a);
        final String server = a.getString(R.string.license_server);
        if (server.isEmpty()) return;
        new Thread(() -> {
            HttpURLConnection con = null;
            try {
                con = (HttpURLConnection) new URL(server + "/api/notice").openConnection();
                con.setConnectTimeout(8000);
                con.setReadTimeout(8000);
                if (con.getResponseCode() != 200) return;
                StringBuilder body = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(con.getInputStream(), "UTF-8"))) {
                    String line;
                    while ((line = r.readLine()) != null && body.length() < 20_000) body.append(line).append('\n');
                }
                JSONObject o = new JSONObject(body.toString());
                final String text = o.optString("text", "").trim();
                sp(a).edit().putString("support", o.optString("support", "").trim()).apply();
                // Aynı duyuru yalnızca bir kez gösterilir
                if (text.isEmpty() || text.equals(sp(a).getString("seen", ""))) return;
                a.runOnUiThread(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    sp(a).edit().putString("seen", text).apply();
                    show(a, "Duyuru", text);
                });
            } catch (Exception ignored) {
                // Duyuru alınamazsa uygulama normal çalışır
            } finally {
                if (con != null) con.disconnect();
            }
        }, "notice").start();
    }

    private static void warnExpiry(Activity a) {
        if (ProfileStore.get(a, "premium") == null) return;
        long expires = a.getSharedPreferences("iptv_license", Context.MODE_PRIVATE).getLong("expires", 0);
        long left = expires - System.currentTimeMillis();
        long today = System.currentTimeMillis() / 86_400_000L;
        if (expires <= 0 || left <= 0 || left > 5 * 86_400_000L || sp(a).getLong("warned", 0) == today) return;
        sp(a).edit().putLong("warned", today).apply();
        long days = (left + 86_399_999L) / 86_400_000L;
        show(a, "Premium süren bitiyor", days + " gün kaldı. Yenilemek için satıcınla iletişime geç."
                + (support(a).isEmpty() ? "" : "\n\n" + support(a)));
    }

    private static void show(Activity a, String title, String text) {
        Ui.show(new AlertDialog.Builder(a).setTitle(title).setMessage(text)
                .setPositiveButton("Tamam", null).create());
    }
}
