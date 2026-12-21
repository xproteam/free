package com.iptv.oynatici;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.Charset;

/** Aktif kaynağın (profilin) anlık görüntüsü: Xtream veya M3U. */
public final class Account {

    /** Eski (tek kaynaklı) sürümün tercih dosyası; yalnızca taşıma için kullanılır. */
    public static final String PREFS = "iptv_v4_prefs";
    public static final String MODE_XTREAM = "xtream";
    public static final String MODE_M3U = "m3u";

    private static final Charset UTF8 = Charset.forName("UTF-8");

    public final String profileId;
    public final String profileName;
    public final String mode;
    public final String host;
    public final String user;
    public final String pass;
    public final String m3uUrl;
    public final boolean hasRaw;
    /** Yapıştırılan M3U metni değişince önbellek anahtarı da değişsin diye (boyut + tarih). */
    private final String rawStamp;

    private Account(String profileId, String profileName, String mode, String host, String user, String pass,
                    String m3uUrl, boolean hasRaw, String rawStamp) {
        this.profileId = profileId;
        this.profileName = profileName;
        this.mode = mode;
        this.host = host;
        this.user = user;
        this.pass = pass;
        this.m3uUrl = m3uUrl;
        this.hasRaw = hasRaw;
        this.rawStamp = rawStamp;
    }

    public static Account load(Context ctx) {
        ProfileStore.Profile p = ProfileStore.active(ctx);
        if (p == null) {
            return new Account("", "", "", "", "", "", "", false, "");
        }
        File raw = rawFile(ctx, p.id);
        boolean has = raw.exists() && raw.length() > 0;
        return new Account(p.id, p.name, p.mode, p.host, p.user, p.pass, p.m3uUrl, has,
                raw.exists() ? (raw.length() + ":" + raw.lastModified()) : "");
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

    /** Önbellek / favori / geçmiş dosyalarını bu kaynağa özgü yapan anahtar. */
    public String cacheKey() {
        String raw = isXtream() ? ("x|" + host + "|" + user) : ("m|" + m3uUrl + "|" + (hasRaw ? rawStamp : ""));
        return Integer.toHexString(raw.hashCode());
    }

    /** Profil nesnesinden aynı anahtarı üretir (silinecek profilin önbelleğini temizlemek için). */
    static String cacheKeyFor(Context ctx, ProfileStore.Profile p) {
        File raw = rawFile(ctx, p.id);
        boolean has = raw.exists() && raw.length() > 0;
        String stamp = raw.exists() ? (raw.length() + ":" + raw.lastModified()) : "";
        String s = p.isXtream() ? ("x|" + p.host + "|" + p.user) : ("m|" + p.m3uUrl + "|" + (has ? stamp : ""));
        return Integer.toHexString(s.hashCode());
    }

    /** Ekranda göstermek için: adresteki kullanıcı/şifre görünmesin, yalnızca alan adı. */
    public static String hostOnly(String url) {
        if (url == null) return "";
        String u = url.trim();
        int scheme = u.indexOf("://");
        if (scheme >= 0) u = u.substring(scheme + 3);
        int cut = u.length();
        for (char c : new char[]{'/', '?', '#'}) {
            int i = u.indexOf(c);
            if (i >= 0 && i < cut) cut = i;
        }
        u = u.substring(0, cut);
        int at = u.lastIndexOf('@');
        if (at >= 0) u = u.substring(at + 1);
        return u;
    }

    // ---- Profile ait ham M3U dosyası

    public static File rawFile(Context ctx, String profileId) {
        return new File(ctx.getFilesDir(), "m3u_raw_" + profileId + ".txt");
    }

    public static void writeRaw(Context ctx, String profileId, String text) throws IOException {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(rawFile(ctx, profileId)), UTF8)) {
            w.write(text);
        }
    }

    public static void deleteRaw(Context ctx, String profileId) {
        File f = rawFile(ctx, profileId);
        if (f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /** @return metin; dosya yoksa ""; çok büyükse null (arayüz donmasın diye düzenleme kutusuna yüklenmez). */
    public static String readRaw(Context ctx, String profileId, int maxChars) {
        File f = rawFile(ctx, profileId);
        if (!f.exists()) return "";
        try (Reader r = new InputStreamReader(new FileInputStream(f), UTF8)) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) != -1) {
                sb.append(buf, 0, n);
                if (sb.length() > maxChars) return null;
            }
            return sb.toString();
        } catch (IOException e) {
            return "";
        }
    }
}
