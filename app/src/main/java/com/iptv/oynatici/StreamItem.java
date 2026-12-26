package com.iptv.oynatici;

import java.io.UnsupportedEncodingException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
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
    /** Sıralama için önceden ayrıştırılmış puan (yoksa 0). */
    public final float ratingValue;
    /** Sunucuya eklenme / güncellenme zamanı (Unix sn); bilinmiyorsa 0. */
    public long added;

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
        this.ratingValue = parseRating(this.rating);
    }

    private static float parseRating(String r) {
        if (r.isEmpty()) return 0f;
        try {
            return Float.parseFloat(r.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return 0f;
        }
    }

    /** Favori / izleme kaydı için kararlı anahtar. */
    public String favKey() {
        if (!directUrl.isEmpty()) {
            return "u|" + directUrl;
        }
        return kind.name() + "|" + id;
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

    /** Latin + Türkçe aralığı için önceden hesaplanmış dönüşüm tablosu (switch ve toLowerCase'den çok daha hızlı). */
    private static final char[] NORM = buildTable();

    private static char[] buildTable() {
        char[] t = new char[0x250];
        for (int i = 0; i < t.length; i++) {
            t[i] = slowNorm((char) i);
        }
        return t;
    }

    private static char slowNorm(char c) {
        switch (c) {
            case '\u0130': // İ
            case '\u0131': // ı
            case 'I':
                return 'i';
            case '\u015e': // Ş
            case '\u015f': // ş
                return 's';
            case '\u011e': // Ğ
            case '\u011f': // ğ
                return 'g';
            case '\u00dc': // Ü
            case '\u00fc': // ü
                return 'u';
            case '\u00d6': // Ö
            case '\u00f6': // ö
                return 'o';
            case '\u00c7': // Ç
            case '\u00e7': // ç
                return 'c';
            default:
                return Character.toLowerCase(c);
        }
    }

    /** Tek karakteri küçük harfe çevirir ve Türkçe karakterleri (ı, İ, ş, ğ, ü, ö, ç) sadeleştirir. */
    public static char normChar(char c) {
        return c < NORM.length ? NORM[c] : Character.toLowerCase(c);
    }

    public static String normalize(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            sb.append(normChar(s.charAt(i)));
        }
        return sb.toString();
    }

    /**
     * Ad, normalize edilmiş sorguyu içeriyor mu? Her öğe için yeni metin üretmez (bellek ve GC dostu);
     * yüz binlerce öğede arama bu sayede akıcı kalır.
     */
    public boolean matches(String normalizedQuery) {
        int m = normalizedQuery.length();
        if (m == 0) return true;
        int n = name.length();
        if (m > n) return false;
        char first = normalizedQuery.charAt(0);
        outer:
        for (int i = 0; i <= n - m; i++) {
            if (normChar(name.charAt(i)) != first) continue;
            for (int j = 1; j < m; j++) {
                if (normChar(name.charAt(i + j)) != normalizedQuery.charAt(j)) continue outer;
            }
            return true;
        }
        return false;
    }

    /** Türkçe harfleri sadeleştirerek (ç=c, ş=s...) ada göre sıralar; yeni metin üretmez. */
    public static int compareNames(StreamItem a, StreamItem b) {
        String x = a.name;
        String y = b.name;
        int n = Math.min(x.length(), y.length());
        for (int i = 0; i < n; i++) {
            char cx = normChar(x.charAt(i));
            char cy = normChar(y.charAt(i));
            if (cx != cy) return cx < cy ? -1 : 1;
        }
        if (x.length() != y.length()) return x.length() < y.length() ? -1 : 1;
        return x.compareTo(y);
    }

    /**
     * Ada göre sıralar (Türkçe harfler sadeleştirilmiş). Her öğenin anahtarı bir kez üretilir ve
     * String.compareTo ile karşılaştırılır; yüz binlerce öğede karşılaştırmada harf harf dönüşümden birkaç kat hızlıdır.
     * Yalnızca arka plan iş parçacığında çağrılmalıdır.
     */
    public static void sortByName(List<StreamItem> list, final boolean descending) {
        int n = list.size();
        if (n < 2) return;
        final SortKey[] arr = new SortKey[n];
        for (int i = 0; i < n; i++) {
            StreamItem it = list.get(i);
            arr[i] = new SortKey(normalize(it.name), it);
        }
        Arrays.sort(arr, new Comparator<SortKey>() {
            @Override
            public int compare(SortKey a, SortKey b) {
                int c = a.key.compareTo(b.key);
                if (c == 0) c = a.item.name.compareTo(b.item.name);
                return descending ? -c : c;
            }
        });
        for (int i = 0; i < n; i++) {
            list.set(i, arr[i].item);
        }
    }

    private static final class SortKey {
        final String key;
        final StreamItem item;

        SortKey(String key, StreamItem item) {
            this.key = key;
            this.item = item;
        }
    }
}
