package com.iptv.oynatici;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

import androidx.appcompat.app.AlertDialog;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.Locale;

/** Sunucu yanıt süresini, örnek bir yayını ve indirme hızını ölçer. */
final class ConnectionTest {

    private static final int MAX_BYTES = 6 * 1024 * 1024;
    private static final long MAX_MS = 6000L;

    private volatile boolean cancelled = false;

    private ConnectionTest() {
    }

    static void show(final Activity a) {
        final Repository repo = Repository.get(a);
        final Account acc = repo.getAccount();
        if (!acc.hasSource()) {
            android.widget.Toast.makeText(a, "Önce bir liste ekle.", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        final ContentBundle data = repo.getData();
        final StreamItem live = data.liveItems.isEmpty() ? null : data.liveItems.get(0);
        final StreamItem vod = data.vodItems.isEmpty() ? null : data.vodItems.get(0);
        final ConnectionTest test = new ConnectionTest();
        final AlertDialog d = new AlertDialog.Builder(a)
                .setTitle("Bağlantı testi")
                .setMessage("Ölçülüyor…")
                .setNegativeButton("Kapat", null)
                .create();
        d.setOnDismissListener(x -> test.cancelled = true);
        Ui.show(d);
        final Handler main = new Handler(Looper.getMainLooper());
        final boolean online = Ui.isOnline(a);
        new Thread(() -> {
            final StringBuilder out = new StringBuilder();
            Runnable publish = () -> {
                final String text = out.toString();
                main.post(() -> {
                    if (!test.cancelled && !a.isFinishing()) d.setMessage(text);
                });
            };
            out.append("İnternet: ").append(online ? "bağlı" : "bağlantı yok");
            if (acc.isXtream()) {
                out.append("\n\nSunucu: ").append(test.ping(
                        XtreamApi.apiUrl(acc.host, acc.user, acc.pass, "", ""), acc));
                publish.run();
            }
            if (live != null && !test.cancelled) {
                out.append("\n\nÖrnek kanal: ").append(test.ping(
                        live.resolvePlayUrl(acc.host, acc.user, acc.pass), acc));
                publish.run();
            }
            if (vod != null && !test.cancelled) {
                out.append("\n\nİndirme hızı: ").append(test.speed(
                        vod.resolvePlayUrl(acc.host, acc.user, acc.pass), acc));
            }
            out.append("\n\nNot: Tek bağlantılı aboneliklerde başka cihazda yayın açıksa test başarısız olabilir.");
            publish.run();
        }, "connection-test").start();
    }

    /** İlk yanıta kadar geçen süre. */
    private String ping(String url, Account acc) {
        long start = System.nanoTime();
        HttpURLConnection c = null;
        try {
            c = Http.open(url, 8000, 8000);
            long ms = (System.nanoTime() - start) / 1_000_000L;
            return "çalışıyor, " + ms + " ms" + (ms > 2000 ? " (yavaş)" : "");
        } catch (IOException | RuntimeException e) {
            return "başarısız — " + Http.friendly(e, acc.user, acc.pass);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Bir film dosyasının başından birkaç MB indirip hızı hesaplar (canlı yayın hızı ölçüm için uygun değil). */
    private String speed(String url, Account acc) {
        HttpURLConnection c = null;
        try {
            c = Http.open(url, 8000, 8000);
            long start = System.nanoTime();
            long total = 0;
            byte[] buf = new byte[32 * 1024];
            try (InputStream in = c.getInputStream()) {
                int n;
                while (!cancelled && total < MAX_BYTES && (System.nanoTime() - start) / 1_000_000L < MAX_MS
                        && (n = in.read(buf)) != -1) {
                    total += n;
                }
            }
            long ms = Math.max(1L, (System.nanoTime() - start) / 1_000_000L);
            if (total < 256 * 1024) return "ölçülemedi (yeterli veri gelmedi)";
            double mbit = total * 8.0 / 1000.0 / ms;
            String verdict = mbit >= 25 ? "4K için yeterli" : mbit >= 8 ? "Full HD için yeterli"
                    : mbit >= 4 ? "HD için yeterli" : "düşük; donma yaşanabilir";
            return String.format(Locale.ROOT, "%.1f Mbit/sn — %s", mbit, verdict);
        } catch (IOException | RuntimeException e) {
            return "ölçülemedi — " + Http.friendly(e, acc.user, acc.pass);
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
