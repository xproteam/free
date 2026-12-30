package com.iptv.oynatici;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** GitHub «Releases» sayfasındaki son APK'yı denetler, indirir ve kurulum ekranını açar. */
final class Updater {

    private static final String FILE = "kaplan-guncelleme.apk";
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private static boolean downloading = false;

    private Updater() {
    }

    static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    static boolean newer(String remote, String local) {
        String[] a = remote.replaceAll("[^0-9.]", "").split("\\.");
        String[] b = local.replaceAll("[^0-9.]", "").split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length && !a[i].isEmpty() ? Integer.parseInt(a[i]) : 0;
            int y = i < b.length && !b[i].isEmpty() ? Integer.parseInt(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    static void check(final Activity a) {
        if (downloading) {
            toast(a, "Güncelleme zaten iniyor...");
            return;
        }
        toast(a, "Güncelleme denetleniyor...");
        new Thread(() -> {
            try {
                HttpURLConnection con = (HttpURLConnection) new URL("https://api.github.com/repos/"
                        + a.getString(R.string.update_repo) + "/releases/latest").openConnection();
                con.setConnectTimeout(10_000);
                con.setReadTimeout(10_000);
                con.setRequestProperty("Accept", "application/vnd.github+json");
                if (con.getResponseCode() != 200) {
                    post(a, () -> toast(a, "Sürüm bilgisi alınamadı. Biraz sonra tekrar dene."));
                    return;
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = con.getInputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0 && out.size() < 1_000_000) out.write(buf, 0, n);
                }
                JSONObject release = new JSONObject(out.toString("UTF-8"));
                String tag = release.optString("tag_name");
                JSONArray assets = release.optJSONArray("assets");
                String url = "";
                for (int i = 0; assets != null && i < assets.length(); i++) {
                    JSONObject asset = assets.getJSONObject(i);
                    if (asset.optString("name").endsWith(".apk")) url = asset.optString("browser_download_url");
                }
                final String link = url;
                post(a, () -> offer(a, tag, link));
            } catch (Exception e) {
                post(a, () -> toast(a, "Güncelleme denetlenemedi. İnterneti kontrol et."));
            }
        }, "update-check").start();
    }

    private static void offer(Activity a, String tag, String url) {
        if (!url.startsWith("https://") || !newer(tag, version(a))) {
            toast(a, "Uygulama güncel (" + version(a) + ").");
            return;
        }
        AlertDialog d = new AlertDialog.Builder(a)
                .setTitle("Yeni sürüm: " + tag)
                .setMessage("İndirilip kurulsun mu?")
                .setPositiveButton("İndir", (dialog, which) -> download(a, url))
                .setNegativeButton("Sonra", null)
                .create();
        Ui.show(d);
    }

    private static void download(Activity a, String url) {
        if (downloading) return;
        final Context app = a.getApplicationContext();
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            toast(a, "Bu uygulamaya yükleme izni ver, sonra tekrar denetle.");
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName())));
            } catch (Exception e) {
                toast(a, "Ayarlar > Güvenlik bölümünden bilinmeyen uygulama iznini aç.");
            }
            return;
        }
        try {
            File dir = a.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            final File file = new File(dir, FILE);
            if (file.exists() && !file.delete()) throw new IllegalStateException("eski dosya silinemedi");
            final DownloadManager dm = (DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
            final long id = dm.enqueue(new DownloadManager.Request(Uri.parse(url))
                    .setTitle("Kaplan Player güncellemesi")
                    .setDestinationInExternalFilesDir(a, Environment.DIRECTORY_DOWNLOADS, FILE));
            downloading = true;
            toast(a, "İndiriliyor... Bitince kurulum ekranı açılır.");
            UI.postDelayed(new Runnable() {
                @Override
                public void run() {
                    int status = DownloadManager.STATUS_FAILED;
                    try (Cursor c = dm.query(new DownloadManager.Query().setFilterById(id))) {
                        if (c != null && c.moveToFirst()) {
                            status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                        }
                    }
                    if (status == DownloadManager.STATUS_SUCCESSFUL) {
                        downloading = false;
                        install(app, Build.VERSION.SDK_INT >= 24 ? dm.getUriForDownloadedFile(id) : Uri.fromFile(file));
                    } else if (status == DownloadManager.STATUS_FAILED) {
                        downloading = false;
                        toast(app, "İndirme başarısız.");
                    } else {
                        UI.postDelayed(this, 1000L);
                    }
                }
            }, 1000L);
        } catch (Exception e) {
            toast(a, "İndirme başlatılamadı: " + e.getClass().getSimpleName());
        }
    }

    private static void install(Context a, Uri uri) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            toast(a, "Kurulum ekranı açılamadı.");
        }
    }

    private static void post(Activity a, Runnable r) {
        UI.post(() -> {
            if (!a.isFinishing() && !a.isDestroyed()) r.run();
        });
    }

    private static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_LONG).show();
    }
}
