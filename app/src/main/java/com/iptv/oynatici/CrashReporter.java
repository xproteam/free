package com.iptv.oynatici;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Uygulama beklenmedik şekilde kapanırsa hata metnini dosyaya yazar; bir sonraki açılışta kullanıcıya
 * «Paylaş / Kopyala» sunulur. Kullanıcı adı ve şifre rapordan silinir.
 */
public final class CrashReporter {

    private static final String TAG = "CrashReporter";
    private static final String FILE = "crash_last.txt";
    private static final int MAX_CHARS = 24_000;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private CrashReporter() {
    }

    public static void install(final Context app) {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                write(app, thread, error);
            } catch (Throwable ignored) {
                // rapor yazılamasa bile uygulama normal akışla kapansın
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            } else {
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        });
    }

    private static void write(Context c, Thread t, Throwable e) throws IOException {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("Kaplan Player ").append(versionOf(c)).append('\n');
        sb.append("Cihaz: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" | Android ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("Zaman: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date())).append('\n');
        sb.append("İş parçacığı: ").append(t == null ? "?" : t.getName()).append('\n');
        Runtime rt = Runtime.getRuntime();
        sb.append("Bellek (MB): kullanılan ").append((rt.totalMemory() - rt.freeMemory()) >> 20)
                .append(" / üst sınır ").append(rt.maxMemory() >> 20).append("\n\n");
        sb.append(Log.getStackTraceString(e));

        String text = sanitize(c, sb.toString());
        if (text.length() > MAX_CHARS) text = text.substring(0, MAX_CHARS) + "\n... (kısaltıldı)";
        try (Writer w = new OutputStreamWriter(new FileOutputStream(new File(c.getFilesDir(), FILE)), UTF8)) {
            w.write(text);
        }
    }

    /** Adreslerdeki ve kayıtlı hesaptaki kullanıcı adı / şifre bilgilerini siler. */
    static String sanitize(Context c, String text) {
        String s = text;
        s = s.replaceAll("(?i)(password|pass|pwd|username|user)=[^&\\s\"']+", "$1=***");
        s = s.replaceAll("(?i)/(live|movie|series|timeshift)/[^/\\s]+/[^/\\s]+/", "/$1/***/***/");
        try {
            Account a = Account.load(c);
            s = Http.mask(s, a.user, a.pass);
        } catch (Throwable ignored) {
        }
        return s;
    }

    private static String versionOf(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName + " (kod " + pi.versionCode + ")";
        } catch (Throwable e) {
            return "?";
        }
    }

    /** Bekleyen rapor varsa metnini, yoksa null döndürür. */
    public static String pending(Context c) {
        File f = new File(c.getFilesDir(), FILE);
        if (!f.exists() || f.length() == 0) return null;
        try (Reader r = new InputStreamReader(new FileInputStream(f), UTF8)) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) != -1) sb.append(buf, 0, n);
            return sb.toString();
        } catch (IOException e) {
            return null;
        }
    }

    public static void clear(Context c) {
        File f = new File(c.getFilesDir(), FILE);
        if (f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
