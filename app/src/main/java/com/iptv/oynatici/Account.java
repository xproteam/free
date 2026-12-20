package com.iptv.oynatici;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.Charset;

/** Kayıtlı kaynak bilgileri (Xtream veya M3U). */
public final class Account {

    public static final String PREFS = "iptv_v4_prefs";
    public static final String MODE_XTREAM = "xtream";
    public static final String MODE_M3U = "m3u";

    private static final String RAW_FILE = "m3u_raw.txt";
    private static final Charset UTF8 = Charset.forName("UTF-8");

    public final String mode;
    public final String host;
    public final String user;
    public final String pass;
    public final String m3uUrl;
    public final boolean hasRaw;
    /** Yapıştırılan M3U metni değişince önbellek anahtarı da değişsin diye (boyut + tarih). */
    private final String rawStamp;

    private Account(String mode, String host, String user, String pass, String m3uUrl, boolean hasRaw,
                    String rawStamp) {
        this.mode = mode;
        this.host = host;
        this.user = user;
        this.pass = pass;
        this.m3uUrl = m3uUrl;
        this.hasRaw = hasRaw;
        this.rawStamp = rawStamp;
    }

    public static Account load(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        // Eski sürümde ham M3U metni SharedPreferences içinde tutuluyordu; dosyaya taşı.
        String legacyRaw = sp.getString("m3u_raw", "");
        if (legacyRaw != null && !legacyRaw.trim().isEmpty() && !rawFile(ctx).exists()) {
            try {
                writeRaw(ctx, legacyRaw);
            } catch (IOException ignored) {
            }
        }
        if (sp.contains("m3u_raw")) {
            sp.edit().remove("m3u_raw").apply();
        }

        String mode = sp.getString("active_mode", "");
        return new Account(
                mode == null ? "" : mode,
                sp.getString("host", ""),
                sp.getString("user", ""),
                sp.getString("pass", ""),
                sp.getString("m3u_url", ""),
                rawFile(ctx).exists() && rawFile(ctx).length() > 0,
                rawFile(ctx).exists() ? (rawFile(ctx).length() + ":" + rawFile(ctx).lastModified()) : ""
        );
    }

    public boolean isXtream() {
        return MODE_XTREAM.equals(mode);
    }

    public boolean isM3u() {
        return MODE_M3U.equals(mode);
    }

    public boolean hasSource() {
        return isXtream() ? hasXtreamCredentials() : (isM3u() && (hasRaw || !m3uUrl.isEmpty()));
    }

    public boolean hasXtreamCredentials() {
        return !host.isEmpty() && !user.isEmpty() && !pass.isEmpty();
    }

    /** Önbellek dosyasını bu kaynağa özgü yapan anahtar. */
    public String cacheKey() {
        String raw = isXtream() ? ("x|" + host + "|" + user) : ("m|" + m3uUrl + "|" + (hasRaw ? rawStamp : ""));
        return Integer.toHexString(raw.hashCode());
    }

    /** Kayıtlı kaynağı ve kimlik bilgilerini tamamen siler. */
    public static void clear(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove("active_mode").remove("host").remove("user").remove("pass").remove("m3u_url")
                .apply();
        deleteRaw(ctx);
    }

    // ---- Ham M3U dosyası ----

    public static File rawFile(Context ctx) {
        return new File(ctx.getFilesDir(), RAW_FILE);
    }

    public static void writeRaw(Context ctx, String text) throws IOException {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(rawFile(ctx)), UTF8)) {
            w.write(text);
        }
    }

    public static void deleteRaw(Context ctx) {
        File f = rawFile(ctx);
        if (f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    public static String readRaw(Context ctx, int maxChars) {
        File f = rawFile(ctx);
        if (!f.exists()) return "";
        try (Reader r = new InputStreamReader(new FileInputStream(f), UTF8)) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) != -1) {
                sb.append(buf, 0, n);
                if (sb.length() > maxChars) return null; // çok büyük
            }
            return sb.toString();
        } catch (IOException e) {
            return "";
        }
    }
}
