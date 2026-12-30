package com.iptv.oynatici;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;

/** Gizli kategoriler, hız testi ve oynatıcı kimliği. */
final class Extras {

    private static final String[] UA_NAMES = {"VLC (önerilen)", "Tarayıcı", "IPTV Smarters"};
    private static final String[] UA = {Http.USER_AGENT,
            "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120.0 Safari/537.36",
            "IPTVSmartersPlayer"};
    private static boolean testing = false;

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("iptv_extras", Context.MODE_PRIVATE);
    }

    private static int uaIndex(Context c) {
        return Math.max(0, Math.min(UA.length - 1, sp(c).getInt("ua", 0)));
    }

    static void applyUserAgent(Context c) {
        Http.userAgent = UA[uaIndex(c)];
    }

    /** Gizlenen ve yetişkin kategorilerinin birleşimi. */
    static Set<String> skip(Context c, String scope, StreamItem.Kind kind, Set<String> adult) {
        Set<String> out = new HashSet<>(adult);
        out.addAll(sp(c).getStringSet("hide|" + scope + "|" + kind.name(), new HashSet<String>()));
        return out;
    }

    static void hide(Context c, String scope, StreamItem.Kind kind, String id) {
        String key = "hide|" + scope + "|" + kind.name();
        Set<String> s = new HashSet<>(sp(c).getStringSet(key, new HashSet<String>()));
        s.add(id);
        sp(c).edit().putStringSet(key, s).apply();
    }

    static void addSettingsRows(final Activity a) {
        View anchor = a.findViewById(R.id.rowUpdate);
        if (anchor == null) return;
        ViewGroup parent = (ViewGroup) anchor.getParent();
        row(a, parent, "Kayıtlar").setOnClickListener(v -> Recorder.showList(a));
        row(a, parent, "İnternet hız testi").setOnClickListener(v -> speedTest(a));
        final TextView ua = row(a, parent, "Oynatıcı kimliği: " + UA_NAMES[uaIndex(a)]);
        ua.setOnClickListener(v -> {
            sp(a).edit().putInt("ua", (uaIndex(a) + 1) % UA.length).apply();
            applyUserAgent(a);
            ua.setText("Oynatıcı kimliği: " + UA_NAMES[uaIndex(a)]);
        });
        row(a, parent, "İzleme geçmişini temizle").setOnClickListener(v ->
                Ui.show(new AlertDialog.Builder(a).setTitle("Geçmiş silinsin mi?")
                        .setMessage("Bu listenin «Son izlenenler» kayıtları silinir.")
                        .setPositiveButton("Sil", (d, w) -> {
                            HistoryStore.clear(a, Account.load(a).cacheKey());
                            Toast.makeText(a, "Geçmiş temizlendi.", Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("Vazgeç", null).create()));
        row(a, parent, "Kumanda tuşları").setOnClickListener(v -> info(a, "Kumanda tuşları",
                "CH+ / CH−: kanal değiştir\nRakamlar: kanal numarasına git\nSon kanal: önceki kanala dön\n"
                        + "Canlı yayında yukarı / aşağı: kanal değiştir\n"
                        + "Film ve dizide sol / sağ: geri ve ileri sar\nKanala basılı tut: favori, kayıt, çoklu ekran"));
        row(a, parent, "Uygulamayı paylaş").setOnClickListener(v -> {
            android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_TEXT, "Kaplan Player: https://github.com/"
                            + a.getString(R.string.update_repo) + "/releases/latest");
            try {
                a.startActivity(android.content.Intent.createChooser(send, "Paylaş"));
            } catch (android.content.ActivityNotFoundException e) {
                Toast.makeText(a, "Paylaşılacak uygulama yok.", Toast.LENGTH_SHORT).show();
            }
        });
        row(a, parent, "Destek / iletişim").setOnClickListener(v -> info(a, "Destek",
                Notice.support(a).isEmpty() ? "Henüz destek bilgisi eklenmemiş." : Notice.support(a)));
        row(a, parent, "Hakkında").setOnClickListener(v -> info(a, "Kaplan Player",
                "Sürüm: " + Updater.version(a) + "\nAndroid: " + android.os.Build.VERSION.RELEASE
                        + "\nCihaz: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                        + "\n\nBu uygulama bir oynatıcıdır; yayın listesi içermez."));
        row(a, parent, "Gizlenen kategorileri geri getir").setOnClickListener(v -> {
            // Kilitli kategoriler ayrı tutulur; yalnızca gizlenenler açılır
            SharedPreferences.Editor e = sp(a).edit();
            for (String k : sp(a).getAll().keySet()) if (k.startsWith("hide|")) e.remove(k);
            e.apply();
            Toast.makeText(a, "Tüm kategoriler görünür.", Toast.LENGTH_SHORT).show();
        });
    }

    private static void info(Activity a, String title, String text) {
        Ui.show(new AlertDialog.Builder(a).setTitle(title).setMessage(text)
                .setPositiveButton("Tamam", null).create());
    }

    private static TextView row(Activity a, ViewGroup parent, String title) {
        float dp = a.getResources().getDisplayMetrics().density;
        TextView t = new TextView(a);
        t.setText(title);
        t.setTextSize(14f);
        t.setTextColor(a.getResources().getColor(R.color.text_primary));
        t.setBackgroundResource(R.drawable.bg_button_soft);
        int p = (int) (14 * dp);
        t.setPadding(p, p, p, p);
        t.setClickable(true);
        t.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = (int) (6 * dp);
        parent.addView(t, lp);
        return t;
    }

    private static void speedTest(final Activity a) {
        if (testing) return;
        testing = true;
        Toast.makeText(a, "Hız ölçülüyor, en fazla 10 saniye...", Toast.LENGTH_LONG).show();
        new Thread(() -> {
            double mbps = 0;
            HttpURLConnection con = null;
            try {
                con = (HttpURLConnection) new URL("https://speed.cloudflare.com/__down?bytes=25000000").openConnection();
                con.setConnectTimeout(8000);
                con.setReadTimeout(8000);
                try (InputStream in = con.getInputStream()) {
                    byte[] buf = new byte[32768];
                    long total = 0;
                    long start = System.nanoTime();
                    int n;
                    while ((n = in.read(buf)) > 0 && System.nanoTime() - start < 10_000_000_000L) total += n;
                    mbps = total * 8 / 1e6 / Math.max(0.001, (System.nanoTime() - start) / 1e9);
                }
            } catch (Exception ignored) {
                mbps = 0;
            } finally {
                if (con != null) con.disconnect();
            }
            final double r = mbps;
            a.runOnUiThread(() -> {
                testing = false;
                if (a.isFinishing() || a.isDestroyed()) return;
                String text = r <= 0 ? "Ölçülemedi. İnternet bağlantını kontrol et."
                        : String.format(java.util.Locale.US, "%.1f Mbps\n", r)
                        + (r < 5 ? "SD yayın için uygun." : r < 10 ? "HD yayın için uygun."
                        : r < 25 ? "Full HD için uygun." : "4K için uygun.");
                Ui.show(new AlertDialog.Builder(a).setTitle("Hız testi").setMessage(text)
                        .setPositiveButton("Tamam", null).create());
            });
        }, "speed-test").start();
    }
}
