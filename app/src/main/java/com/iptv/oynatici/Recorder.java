package com.iptv.oynatici;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.widget.Toast;
import java.io.*;
import java.net.HttpURLConnection;
import java.util.*;

/** Canlı kanalı (MPEG-TS) arka planda dosyaya yazar. Aynı anda tek kayıt. */
public class Recorder extends Service {

    static volatile boolean active = false;
    private static volatile boolean stop = false;

    static void stopRecording() {
        stop = true;
    }

    static void ask(Activity a, String name, String url) {
        if (active) {
            Toast.makeText(a, "Zaten bir kayıt sürüyor.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33) a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
        final int[] minutes = {30, 60, 120};
        Ui.show(new AlertDialog.Builder(a).setTitle("Kayıt süresi")
                .setItems(new String[]{"30 dakika", "1 saat", "2 saat"}, (d, w) -> {
                    Intent i = new Intent(a, Recorder.class).putExtra("name", name)
                            .putExtra("url", url).putExtra("min", minutes[w]);
                    active = true;
                    if (Build.VERSION.SDK_INT >= 26) a.startForegroundService(i);
                    else a.startService(i);
                }).create());
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        if (i == null || i.hasExtra("stop")) {
            stop = true;
            return START_NOT_STICKY;
        }
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel("rec", "Kayıt", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, "rec");
        } else {
            b = new Notification.Builder(this);
        }
        PendingIntent p = PendingIntent.getService(this, 1, new Intent(this, Recorder.class).putExtra("stop", true),
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification n = b.setSmallIcon(R.drawable.ic_live_tv).setContentTitle("Kaydediliyor")
                .setContentText(i.getStringExtra("name")).addAction(R.drawable.ic_close, "Durdur", p).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(9, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(9, n);
        stop = false;
        final String name = i.getStringExtra("name").replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
        final String url = i.getStringExtra("url");
        final long end = SystemClock.elapsedRealtime() + i.getIntExtra("min", 30) * 60_000L;
        new Thread(() -> record(name, url, end), "recorder").start();
        return START_NOT_STICKY;
    }

    private void record(String name, String url, long end) {
        PowerManager.WakeLock wake = ((PowerManager) getSystemService(POWER_SERVICE))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kaplan:rec");
        wake.acquire(3 * 60 * 60_000L);
        File file = new File(dir(this), name + "_" + System.currentTimeMillis() / 1000 + ".ts");
        long total = 0;
        int failures = 0;
        try (OutputStream out = new FileOutputStream(file)) {
            byte[] buf = new byte[64 * 1024];
            while (!stop && failures < 5 && SystemClock.elapsedRealtime() < end) {
                HttpURLConnection c = null;
                try {
                    c = Http.open(url, 10_000, 15_000);
                    try (InputStream in = c.getInputStream()) {
                        int r;
                        while (!stop && SystemClock.elapsedRealtime() < end && (r = in.read(buf)) > 0) {
                            // Oynatma listesi (HLS) video değildir: kaydetme
                            if (total == 0 && r > 6 && new String(buf, 0, 7).equals("#EXTM3U")) {
                                failures = 5;
                                break;
                            }
                            out.write(buf, 0, r);
                            total += r;
                            if (file.getUsableSpace() < 500L * 1024 * 1024) stop = true;
                        }
                    }
                } catch (IOException e) {
                    // bağlantı koptu: aşağıda yeniden denenir
                } finally {
                    if (c != null) c.disconnect();
                }
                if (!stop && SystemClock.elapsedRealtime() < end) {
                    failures++;
                    SystemClock.sleep(2000);
                }
            }
        } catch (IOException ignored) {
        }
        final boolean ok = total > 0;
        if (!ok) file.delete();
        if (wake.isHeld()) wake.release();
        new Handler(Looper.getMainLooper()).post(() -> {
            active = false;
            Toast.makeText(getApplicationContext(), ok ? "Kayıt tamamlandı." : "Bu kanal kaydedilemedi.",
                    Toast.LENGTH_LONG).show();
            stopForeground(true);
            stopSelf();
        });
    }

    private static File dir(Context c) {
        File d = c.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
        return d != null ? d : c.getFilesDir();
    }

    static void showList(Activity a) {
        File[] files = dir(a).listFiles((d, n) -> n.endsWith(".ts"));
        if (files == null || files.length == 0) {
            Toast.makeText(a, "Henüz kayıt yok.", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[files.length];
        for (int k = 0; k < files.length; k++) names[k] = files[k].getName() + "  (" + files[k].length() / 1048576 + " MB)";
        Ui.show(new AlertDialog.Builder(a).setTitle("Kayıtlar").setItems(names, (d, w) ->
                Ui.show(new AlertDialog.Builder(a).setTitle(names[w])
                        .setPositiveButton("Oynat", (x, y) -> GridActivity.open(a,
                                new ArrayList<>(Collections.singletonList(Uri.fromFile(files[w]).toString()))))
                        .setNegativeButton("Sil", (x, y) -> files[w].delete())
                        .create())).create());
    }
}
