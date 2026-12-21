package com.iptv.oynatici;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/** Canlı kanal, film, dizi veya dizi bölümü. Saf Java (Android bağımlılığı yok). */
public class StreamItem {

    public enum Kind {
        LIVE,
        VOD,
        SERIES
    }

    public final Kind kind;
    public final String id;
    public final String name;
    public final String categoryId;
    public final String categoryName;
    public final String icon;
    public final String ext;
    public final String rating;
    /** Doğrudan oynatma adresi (M3U öğeleri ve dizi bölümleri). Xtream liste öğelerinde boştur. */
    public final String directUrl;
    /** Aramada kullanılan, küçük harfli ve Türkçe karakterleri sadeleştirilmiş ad. */
    public final String searchKey;
    private final String favKeyCache;
    /** Sıralama için sayısal puan (yoksa 0). */
    public final float ratingNum;

    public StreamItem(Kind kind, String id, String name, String categoryId, String categoryName,
                      String icon, String ext, String rating, String directUrl) {
        this.kind = kind;
        this.id = id == null ? "" : id;
        this.name = name == null ? "" : name;
        this.categoryId = categoryId == null ? "" : categoryId;
        this.categoryName = categoryName == null ? "" : categoryName;
        this.icon = icon == null ? "" : icon;
        this.ext = ext == null ? "" : ext;
        this.rating = rating == null ? "" : rating;
        this.directUrl = directUrl == null ? "" : directUrl;
        this.searchKey = normalize(this.name);
        this.favKeyCache = this.directUrl.isEmpty() ? (kind.name() + "|" + this.id) : ("u|" + this.directUrl);
        float r = 0f;
        try {
            r = Float.parseFloat(this.rating.trim().replace(',', '.'));
        } catch (Exception ignored) {
        }
        this.ratingNum = r;
    }

    /** Favori / izleme kaydı için kararlı anahtar. */
    public String favKey() {
        return favKeyCache;
    }

    public boolean hasDirectUrl() {
        return !directUrl.trim().isEmpty();
    }

    /** Dizi ana kaydı (bölüm listesi gerektirir) mi? */
    public boolean isSeriesContainer() {
        return kind == Kind.SERIES && !hasDirectUrl();
    }

    public String resolvePlayUrl(String host, String user, String pass) {
        if (hasDirectUrl()) {
            return directUrl.trim();
        }
        if (host == null || host.isEmpty() || user == null || user.isEmpty()
                || pass == null || pass.isEmpty()) {
            return "";
        }
        String u = enc(user);
        String p = enc(pass);
        if (kind == Kind.LIVE) {
            return host + "/live/" + u + "/" + p + "/" + id + ".ts";
        }
        if (kind == Kind.VOD) {
            String e = ext.trim().isEmpty() ? "mp4" : ext.trim();
            return host + "/movie/" + u + "/" + p + "/" + id + "." + e;
        }
        return "";
    }

    public static String enc(String s) {
        try {
            return URLEncoder.encode(s.trim(), "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return s.trim();
        }
    }

    /** Küçük harfe çevirir ve Türkçe karakterleri (ı, İ, ş, ğ, ü, ö, ç) sadeleştirir. */
    public static String normalize(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\u0130': // İ
                case '\u0131': // ı
                case 'I':
                    c = 'i';
                    break;
                case '\u015e': // Ş
                case '\u015f': // ş
                    c = 's';
                    break;
                case '\u011e': // Ğ
                case '\u011f': // ğ
                    c = 'g';
                    break;
                case '\u00dc': // Ü
                case '\u00fc': // ü
                    c = 'u';
                    break;
                case '\u00d6': // Ö
                case '\u00f6': // ö
                    c = 'o';
                    break;
                case '\u00c7': // Ç
                case '\u00e7': // ç
                    c = 'c';
                    break;
                default:
                    c = Character.toLowerCase(c);
                    break;
            }
            sb.append(c);
        }
        return sb.toString();
    }
}
