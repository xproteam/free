package com.iptv.oynatici;

import android.util.Base64;
import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Callable;

/** Xtream Codes API ve M3U yükleme işlemleri. Tüm metotlar arka plan iş parçacığında çağrılmalıdır. */
public final class XtreamApi {

    private static final int CONNECT_MS = 15_000;
    private static final int READ_MS = 90_000;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private XtreamApi() {
    }

    // ------------------------------------------------------------------ yardımcılar

    public static String normalizeBaseHost(String rawHost) {
        if (rawHost == null) return "";
        String cleaned = rawHost.trim();
        if (cleaned.isEmpty()) return "";

        int q = cleaned.indexOf('?');
        if (q >= 0) cleaned = cleaned.substring(0, q);

        String[] endings = {"/player_api.php", "/get.php", "/panel_api.php", "/xmltv.php", "/enigma2.php"};
        for (String e : endings) {
            int idx = cleaned.toLowerCase(Locale.ROOT).indexOf(e);
            if (idx >= 0) {
                cleaned = cleaned.substring(0, idx);
                break;
            }
        }
        while (cleaned.endsWith("/")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        if (cleaned.toLowerCase(Locale.ROOT).endsWith("/c")) {
            cleaned = cleaned.substring(0, cleaned.length() - 2);
        }
        if (!cleaned.isEmpty()
                && !cleaned.toLowerCase(Locale.ROOT).startsWith("http://")
                && !cleaned.toLowerCase(Locale.ROOT).startsWith("https://")) {
            cleaned = "http://" + cleaned;
        }
        return cleaned;
    }

    private static String urlEncode(String s) {
        try {
            return URLEncoder.encode(s.trim(), "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return s.trim();
        }
    }

    static String apiUrl(String host, String user, String pass, String action, String extra) {
        StringBuilder sb = new StringBuilder(host)
                .append("/player_api.php?username=").append(urlEncode(user))
                .append("&password=").append(urlEncode(pass));
        if (action != null && !action.isEmpty()) {
            sb.append("&action=").append(action);
        }
        if (extra != null && !extra.isEmpty()) {
            sb.append('&').append(extra);
        }
        return sb.toString();
    }

    private static String readScalar(JsonReader reader) throws IOException {
        JsonToken token = reader.peek();
        if (token == JsonToken.STRING || token == JsonToken.NUMBER || token == JsonToken.BOOLEAN) {
            return reader.nextString();
        }
        reader.skipValue();
        return "";
    }

    // ------------------------------------------------------------------ giriş doğrulama

    public static final class AuthInfo {
        public final String summary;

        AuthInfo(String summary) {
            this.summary = summary;
        }
    }

    /** Kullanıcı bilgilerini doğrular. Hata varsa anlaşılır mesajlı IOException fırlatır. */
    public static AuthInfo authenticate(String host, String user, String pass) throws IOException {
        try {
            HttpURLConnection c = Http.open(apiUrl(host, user, pass, null, null), CONNECT_MS, READ_MS);
            String body = Http.readString(c, 2_000_000).trim();

            JSONObject root;
            try {
                root = new JSONObject(body);
            } catch (JSONException e) {
                throw new IOException("Sunucu geçerli bir Xtream API yanıtı vermedi. "
                        + "Adresi (http://alanadi:port) kontrol et.");
            }
            JSONObject ui = root.optJSONObject("user_info");
            if (ui == null) {
                throw new IOException("Sunucu kullanıcı bilgisi döndürmedi. Kullanıcı adı veya şifre hatalı olabilir.");
            }

            String auth = cleanStr(ui.optString("auth", "1"));
            if ("0".equals(auth) || "false".equalsIgnoreCase(auth)) {
                throw new IOException("Kullanıcı adı veya şifre hatalı.");
            }
            String status = cleanStr(ui.optString("status", ""));
            if (!status.isEmpty()) {
                String s = status.toLowerCase(Locale.ROOT);
                if (s.contains("expired")) throw new IOException("Abonelik süresi dolmuş.");
                if (s.contains("disabled")) throw new IOException("Hesap devre dışı.");
                if (s.contains("banned")) throw new IOException("Hesap engellenmiş.");
            }

            StringBuilder sb = new StringBuilder();
            sb.append(status.isEmpty() ? "Aktif" : status);

            String exp = cleanStr(ui.optString("exp_date", ""));
            if (exp.isEmpty()) {
                sb.append(" • Süresiz");
            } else {
                try {
                    long ts = Long.parseLong(exp);
                    sb.append(" • Bitiş: ").append(new SimpleDateFormat("dd.MM.yyyy", new Locale("tr"))
                            .format(new Date(ts * 1000L)));
                } catch (NumberFormatException ignored) {
                }
            }
            String max = cleanStr(ui.optString("max_connections", ""));
            String act = cleanStr(ui.optString("active_cons", ""));
            if (!max.isEmpty()) {
                sb.append(" • Bağlantı: ").append(act.isEmpty() ? "0" : act).append("/").append(max);
            }
            return new AuthInfo(sb.toString());
        } catch (IOException e) {
            throw new IOException(Http.friendly(e, user, pass));
        }
    }

    private static String cleanStr(String s) {
        if (s == null) return "";
        String t = s.trim();
        return "null".equalsIgnoreCase(t) ? "" : t;
    }

    // ------------------------------------------------------------------ liste yükleme

    public static ContentBundle loadAll(String host, String user, String pass) throws IOException {
        AuthInfo auth = authenticate(host, user, pass);

        final ContentBundle bundle = new ContentBundle();
        bundle.accountInfo = auth.summary;

        final String h = host;
        final String u = user;
        final String pw = pass;
        final boolean[] ok = new boolean[3];
        final String[] errs = new String[]{"", "", ""};

        // Canlı, film ve dizi listeleri birbirinden bağımsızdır: paralel indirilir (toplam süre ~3 kat kısalır).
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            tasks.add(() -> {
                String[] e = new String[1];
                ok[0] = loadSection(h, u, pw, StreamItem.Kind.LIVE, "get_live_categories", "get_live_streams",
                        bundle.liveCategories, bundle.liveItems, e);
                errs[0] = e[0];
                return null;
            });
            tasks.add(() -> {
                String[] e = new String[1];
                ok[1] = loadSection(h, u, pw, StreamItem.Kind.VOD, "get_vod_categories", "get_vod_streams",
                        bundle.vodCategories, bundle.vodItems, e);
                errs[1] = e[0];
                return null;
            });
            tasks.add(() -> {
                String[] e = new String[1];
                ok[2] = loadSection(h, u, pw, StreamItem.Kind.SERIES, "get_series_categories", "get_series",
                        bundle.seriesCategories, bundle.seriesItems, e);
                errs[2] = e[0];
                return null;
            });
            pool.invokeAll(tasks);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("Yükleme iptal edildi.");
        } finally {
            pool.shutdown();
        }

        if (!ok[0] && !ok[1] && !ok[2]) {
            String first = "";
            for (String e : errs) {
                if (e != null && !e.isEmpty()) {
                    first = e;
                    break;
                }
            }
            throw new IOException(first.isEmpty() ? "Listeler alınamadı." : first);
        }
        bundle.liveFailed = !ok[0];
        bundle.vodFailed = !ok[1];
        bundle.seriesFailed = !ok[2];
        List<String> failed = new ArrayList<>();
        if (!ok[0]) failed.add("Canlı TV");
        if (!ok[1]) failed.add("Filmler");
        if (!ok[2]) failed.add("Diziler");
        if (!failed.isEmpty()) {
            StringBuilder w = new StringBuilder("Alınamayan liste: ");
            for (int i = 0; i < failed.size(); i++) {
                if (i > 0) w.append(", ");
                w.append(failed.get(i));
            }
            bundle.warning = w.toString();
        }
        return bundle;
    }

    private static boolean loadSection(String host, String user, String pass, StreamItem.Kind kind,
                                       String catAction, String streamAction,
                                       List<CategoryOption> outCats, List<StreamItem> outItems,
                                       String[] errOut) {
        errOut[0] = "";
        Map<String, String> catMap = new HashMap<>();
        // Kategori hatası ölümcül değil: öğeler "Grup N" adıyla görünür.
        try {
            fetchCategories(apiUrl(host, user, pass, catAction, null), outCats, catMap);
        } catch (IOException ignored) {
        }
        try {
            fetchStreams(apiUrl(host, user, pass, streamAction, null), kind, catMap, outItems);
            return true;
        } catch (IOException e) {
            errOut[0] = Http.friendly(e, user, pass);
            return false;
        }
    }

    private static void fetchCategories(String urlStr, List<CategoryOption> out, Map<String, String> map)
            throws IOException {
        HttpURLConnection conn = Http.open(urlStr, CONNECT_MS, READ_MS);
        try (InputStream in = new BufferedInputStream(conn.getInputStream(), 16 * 1024);
             JsonReader reader = new JsonReader(new InputStreamReader(in, UTF8))) {
            reader.setLenient(true);
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                reader.skipValue();
                return;
            }
            reader.beginArray();
            while (reader.hasNext()) {
                if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                    reader.skipValue();
                    continue;
                }
                String id = "";
                String name = "";
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if ("category_id".equals(key)) id = readScalar(reader);
                    else if ("category_name".equals(key)) name = readScalar(reader);
                    else reader.skipValue();
                }
                reader.endObject();
                if (!id.isEmpty() || !name.isEmpty()) {
                    String display = name.isEmpty() ? ("Kategori " + id) : name;
                    map.put(id, display);
                    out.add(new CategoryOption(id, display));
                }
            }
            reader.endArray();
        } catch (IllegalStateException | NumberFormatException e) {
            throw new IOException("Kategori yanıtı çözümlenemedi.");
        } finally {
            conn.disconnect();
        }
    }

    private static void fetchStreams(String urlStr, StreamItem.Kind kind, Map<String, String> catMap,
                                     List<StreamItem> out) throws IOException {
        final Map<String, String> pool = new HashMap<>(1024); // tekrarlayan kategori/uzantı/puan metinlerini paylaşır
        HttpURLConnection conn = Http.open(urlStr, CONNECT_MS, READ_MS);
        try (InputStream in = new BufferedInputStream(conn.getInputStream(), 64 * 1024);
             JsonReader reader = new JsonReader(new InputStreamReader(in, UTF8))) {
            reader.setLenient(true);
            JsonToken first = reader.peek();
            if (first == JsonToken.BEGIN_ARRAY) {
                readStreamArray(reader, kind, catMap, pool, out);
            } else if (first == JsonToken.BEGIN_OBJECT) {
                reader.beginObject();
                while (reader.hasNext()) {
                    String field = reader.nextName();
                    if (reader.peek() == JsonToken.BEGIN_ARRAY
                            && ("vod_streams".equals(field) || "live_streams".equals(field)
                            || "streams".equals(field) || "data".equals(field) || "series".equals(field))) {
                        readStreamArray(reader, kind, catMap, pool, out);
                    } else {
                        reader.skipValue();
                    }
                }
                reader.endObject();
            } else {
                reader.skipValue();
            }
        } catch (IllegalStateException | NumberFormatException e) {
            throw new IOException("Sunucu yanıtı çözümlenemedi (JSON değil).");
        } finally {
            conn.disconnect();
        }
    }

    private static void readStreamArray(JsonReader reader, StreamItem.Kind kind,
                                        Map<String, String> catMap, Map<String, String> pool,
                                        List<StreamItem> out) throws IOException {
        reader.beginArray();
        while (reader.hasNext()) {
            StreamItem item = readStreamItem(reader, kind, catMap, pool);
            if (item != null) out.add(item);
        }
        reader.endArray();
    }

    private static StreamItem readStreamItem(JsonReader reader, StreamItem.Kind kind,
                                             Map<String, String> catMap, Map<String, String> pool)
            throws IOException {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            reader.skipValue();
            return null;
        }
        String streamId = "", seriesId = "", name = "", title = "", icon = "", cover = "";
        String catId = "", ext = "", rating = "", rating5 = "";
        String added = "", modified = "";

        reader.beginObject();
        while (reader.hasNext()) {
            String key = reader.nextName();
            if (reader.peek() == JsonToken.NULL) {
                reader.nextNull();
                continue;
            }
            switch (key) {
                case "stream_id": streamId = readScalar(reader); break;
                case "series_id": seriesId = readScalar(reader); break;
                case "name": name = readScalar(reader); break;
                case "title": title = readScalar(reader); break;
                case "stream_icon": icon = readScalar(reader); break;
                case "cover": cover = readScalar(reader); break;
                case "category_id": catId = readScalar(reader); break;
                case "container_extension": ext = readScalar(reader); break;
                case "rating": rating = readScalar(reader); break;
                case "rating_5based": rating5 = readScalar(reader); break;
                case "added": added = readScalar(reader); break;
                case "last_modified": modified = readScalar(reader); break;
                default: reader.skipValue(); break;
            }
        }
        reader.endObject();

        String id = !streamId.isEmpty() ? streamId : seriesId;
        String finalName = !name.isEmpty() ? name : title;
        if (id.isEmpty()) {
            return null; // oynatılamayan kayıt
        }
        String finalIcon = !icon.isEmpty() ? icon : cover;
        String finalRating = !rating.isEmpty() ? rating : rating5;
        String catTitle = catMap.containsKey(catId) ? catMap.get(catId)
                : (catId.isEmpty() ? "Genel" : "Grup " + catId);

        StreamItem item = new StreamItem(kind, id,
                finalName.isEmpty() ? ("İçerik #" + id) : finalName,
                CacheStore.share(pool, catId), catTitle, finalIcon,
                CacheStore.share(pool, ext), CacheStore.share(pool, finalRating), "");
        item.added = parseLongSafe((!modified.isEmpty() ? modified : added).trim());
        return item;
    }

    // ------------------------------------------------------------------ M3U

    public static ContentBundle loadM3uUrl(String m3uUrl) throws IOException {
        String cleaned = m3uUrl == null ? "" : m3uUrl.trim();
        if (cleaned.isEmpty()) {
            throw new IOException("M3U adresi girilmedi.");
        }
        if (!cleaned.toLowerCase(Locale.ROOT).startsWith("http://")
                && !cleaned.toLowerCase(Locale.ROOT).startsWith("https://")) {
            cleaned = "http://" + cleaned;
        }
        try {
            HttpURLConnection conn = Http.open(cleaned, CONNECT_MS, READ_MS);
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(new BufferedInputStream(conn.getInputStream(), 64 * 1024), UTF8))) {
                return M3uParser.parse(br);
            } finally {
                conn.disconnect();
            }
        } catch (IOException e) {
            throw new IOException(Http.friendly(e));
        }
    }

    public static ContentBundle loadM3uFile(File file) throws IOException {
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new BufferedInputStream(new FileInputStream(file), 64 * 1024), UTF8))) {
            return M3uParser.parse(br);
        }
    }

    public static ContentBundle loadM3uText(String text) throws IOException {
        return M3uParser.parse(new BufferedReader(new StringReader(text)));
    }

    // ------------------------------------------------------------------ dizi bölümleri

    // ------------------------------------------------------------------ film ayrıntısı

    /** Filmin özet, oyuncu, yıl gibi ayrıntıları (sunucu hangisini sunuyorsa o dolu gelir). */
    public static final class VodInfo {
        public String plot = "";
        public String cast = "";
        public String director = "";
        public String genre = "";
        public String year = "";
        public String duration = "";
        public String rating = "";
        public String poster = "";
        public String backdrop = "";
        public String trailer = "";
        public String ext = "";
    }

    private static String firstNonEmpty(JSONObject o, String... keys) {
        for (String k : keys) {
            String v = cleanStr(o.optString(k, ""));
            if (!v.isEmpty() && !"[]".equals(v)) return v;
        }
        return "";
    }

    public static VodInfo fetchVodInfo(String host, String user, String pass, String vodId) throws IOException {
        try {
            HttpURLConnection c = Http.open(
                    apiUrl(host, user, pass, "get_vod_info", "vod_id=" + urlEncode(vodId)),
                    CONNECT_MS, READ_MS);
            String body = Http.readString(c, 4_000_000).trim();

            JSONObject root;
            try {
                root = new JSONObject(body);
            } catch (JSONException e) {
                throw new IOException("Film bilgisi çözümlenemedi.");
            }

            VodInfo v = new VodInfo();
            JSONObject info = root.optJSONObject("info"); // bilgi yoksa sunucu [] döndürebilir
            if (info != null) {
                v.plot = firstNonEmpty(info, "plot", "description");
                v.cast = firstNonEmpty(info, "cast", "actors");
                v.director = firstNonEmpty(info, "director");
                v.genre = firstNonEmpty(info, "genre");
                v.rating = firstNonEmpty(info, "rating", "rating_5based");
                v.poster = firstNonEmpty(info, "movie_image", "cover_big", "cover");

                String rd = firstNonEmpty(info, "releasedate", "release_date", "releaseDate", "year");
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(19|20)\\d{2}").matcher(rd);
                if (m.find()) v.year = m.group();

                long secs = parseLongSafe(cleanStr(info.optString("duration_secs", "")));
                if (secs > 0) {
                    long h = secs / 3600L;
                    long min = (secs % 3600L) / 60L;
                    v.duration = h > 0 ? (h + " sa " + min + " dk") : (min + " dk");
                } else {
                    v.duration = firstNonEmpty(info, "duration");
                }

                Object bd = info.opt("backdrop_path");
                if (bd instanceof JSONArray && ((JSONArray) bd).length() > 0) {
                    v.backdrop = cleanStr(((JSONArray) bd).optString(0, ""));
                } else if (bd instanceof String) {
                    v.backdrop = cleanStr((String) bd);
                }

                String yt = firstNonEmpty(info, "youtube_trailer");
                if (!yt.isEmpty()) {
                    v.trailer = yt.startsWith("http") ? yt : "https://www.youtube.com/watch?v=" + yt;
                }
            }
            JSONObject md = root.optJSONObject("movie_data");
            if (md != null) v.ext = cleanStr(md.optString("container_extension", ""));
            return v;
        } catch (IOException e) {
            throw new IOException(Http.friendly(e, user, pass));
        }
    }

    public static final class SeriesDetail {
        public String plot = "";
        public final List<StreamItem> episodes = new ArrayList<>();
    }

    private static final class Ep {
        final int season;
        final int num;
        final StreamItem item;

        Ep(int season, int num, StreamItem item) {
            this.season = season;
            this.num = num;
            this.item = item;
        }
    }

    public static SeriesDetail fetchSeries(String host, String user, String pass, String seriesId,
                                           String fallbackIcon) throws IOException {
        try {
            HttpURLConnection c = Http.open(
                    apiUrl(host, user, pass, "get_series_info", "series_id=" + urlEncode(seriesId)),
                    CONNECT_MS, READ_MS);
            String body = Http.readString(c, 12_000_000).trim();

            JSONObject root;
            try {
                root = new JSONObject(body);
            } catch (JSONException e) {
                throw new IOException("Dizi bilgisi çözümlenemedi.");
            }

            SeriesDetail detail = new SeriesDetail();
            JSONObject info = root.optJSONObject("info");
            if (info != null) {
                detail.plot = cleanStr(info.optString("plot", ""));
            }

            List<Ep> eps = new ArrayList<>();
            Object raw = root.opt("episodes");
            if (raw instanceof JSONObject) {
                JSONObject map = (JSONObject) raw;
                Iterator<String> keys = map.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    JSONArray arr = map.optJSONArray(key);
                    if (arr != null) {
                        addEpisodes(arr, parseIntSafe(key, 1), host, user, pass, fallbackIcon, eps);
                    }
                }
            } else if (raw instanceof JSONArray) {
                JSONArray outer = (JSONArray) raw;
                for (int i = 0; i < outer.length(); i++) {
                    Object o = outer.opt(i);
                    if (o instanceof JSONArray) {
                        addEpisodes((JSONArray) o, i + 1, host, user, pass, fallbackIcon, eps);
                    } else if (o instanceof JSONObject) {
                        addEpisode((JSONObject) o, 1, host, user, pass, fallbackIcon, eps);
                    }
                }
            }

            Collections.sort(eps, new Comparator<Ep>() {
                @Override
                public int compare(Ep a, Ep b) {
                    if (a.season != b.season) return a.season < b.season ? -1 : 1;
                    if (a.num != b.num) return a.num < b.num ? -1 : 1;
                    return 0;
                }
            });
            for (Ep e : eps) {
                detail.episodes.add(e.item);
            }
            if (detail.episodes.isEmpty()) {
                throw new IOException("Bu dizi için bölüm bulunamadı.");
            }
            return detail;
        } catch (IOException e) {
            throw new IOException(Http.friendly(e, user, pass));
        }
    }

    private static void addEpisodes(JSONArray arr, int seasonFallback, String host, String user, String pass,
                                    String fallbackIcon, List<Ep> out) {
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) addEpisode(o, seasonFallback, host, user, pass, fallbackIcon, out);
        }
    }

    private static void addEpisode(JSONObject o, int seasonFallback, String host, String user, String pass,
                                   String fallbackIcon, List<Ep> out) {
        String id = cleanStr(o.optString("id", ""));
        if (id.isEmpty()) return;
        int season = parseIntSafe(cleanStr(o.optString("season", "")), seasonFallback);
        int num = parseIntSafe(cleanStr(o.optString("episode_num", "")), out.size() + 1);
        String ext = cleanStr(o.optString("container_extension", ""));
        if (ext.isEmpty()) ext = "mp4";
        String title = cleanStr(o.optString("title", ""));

        String icon = fallbackIcon == null ? "" : fallbackIcon;
        String duration = "";
        JSONObject info = o.optJSONObject("info");
        if (info != null) {
            String img = cleanStr(info.optString("movie_image", ""));
            if (!img.isEmpty()) icon = img;
            duration = cleanStr(info.optString("duration", ""));
        }

        String url = host + "/series/" + StreamItem.enc(user) + "/" + StreamItem.enc(pass)
                + "/" + id + "." + ext;
        String label = String.format(Locale.ROOT, "S%02d E%02d", season, num)
                + (title.isEmpty() ? "" : " • " + title);
        String seasonName = "Sezon " + season;
        String meta = duration.isEmpty() ? seasonName : seasonName + " • " + duration;

        out.add(new Ep(season, num, new StreamItem(StreamItem.Kind.SERIES, id, label,
                String.valueOf(season), meta, icon, ext, "", url)));
    }

    private static int parseIntSafe(String s, int fallback) {
        if (s == null) return fallback;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // ------------------------------------------------------------------ EPG

    /** Canlı yayın için "Şimdi / Sonra" özetini döndürür; bilgi yoksa boş metin. */
    public static String fetchEpgSummary(String host, String user, String pass, String streamId) {
        try {
            HttpURLConnection c = Http.open(
                    apiUrl(host, user, pass, "get_short_epg", "stream_id=" + urlEncode(streamId) + "&limit=3"),
                    8_000, 15_000);
            String body = Http.readString(c, 2_000_000).trim();
            JSONObject root = new JSONObject(body);
            JSONArray list = root.optJSONArray("epg_listings");
            if (list == null || list.length() == 0) return "";

            long now = System.currentTimeMillis() / 1000L;
            SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.ROOT);
            String current = "";
            String next = "";
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.optJSONObject(i);
                if (o == null) continue;
                long start = parseLongSafe(cleanStr(o.optString("start_timestamp", "")));
                long end = parseLongSafe(cleanStr(o.optString("stop_timestamp", "")));
                String title = decodeEpgText(cleanStr(o.optString("title", "")));
                if (title.isEmpty()) continue;
                String span = (start > 0 && end > 0)
                        ? " (" + hm.format(new Date(start * 1000L)) + "–" + hm.format(new Date(end * 1000L)) + ")"
                        : "";
                if (start > 0 && end > 0 && now >= start && now < end && current.isEmpty()) {
                    current = "Şimdi: " + title + span;
                } else if (start > now && next.isEmpty()) {
                    next = "Sonra: " + title + span;
                }
            }
            if (current.isEmpty() && !next.isEmpty()) {
                return next;
            }
            if (!current.isEmpty() && !next.isEmpty()) {
                return current + "   " + next;
            }
            return current;
        } catch (Exception e) {
            return "";
        }
    }

    /** Bir canlı kanalın yaklaşan programları (başlangıca göre sıralı, bitmiş olanlar çıkarılır). */
    public static List<EpgEntry> fetchEpgList(String host, String user, String pass, String streamId, int limit)
            throws IOException {
        HttpURLConnection c = Http.open(
                apiUrl(host, user, pass, "get_short_epg",
                        "stream_id=" + urlEncode(streamId) + "&limit=" + limit),
                8_000, 15_000);
        List<EpgEntry> out = new ArrayList<>();
        try {
            String body = Http.readString(c, 2_000_000).trim();
            JSONObject root = new JSONObject(body);
            JSONArray list = root.optJSONArray("epg_listings");
            if (list == null) return out;
            long now = System.currentTimeMillis() / 1000L;
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.optJSONObject(i);
                if (o == null) continue;
                long start = parseLongSafe(cleanStr(o.optString("start_timestamp", "")));
                long end = parseLongSafe(cleanStr(o.optString("stop_timestamp", "")));
                String title = decodeEpgText(cleanStr(o.optString("title", "")));
                String desc = decodeEpgText(cleanStr(o.optString("description", "")));
                if (title.isEmpty() || start <= 0 || end <= start || end <= now) continue;
                out.add(new EpgEntry(start, end, title, desc));
            }
            java.util.Collections.sort(out, (a, b) -> Long.compare(a.start, b.start));
        } catch (org.json.JSONException e) {
            throw new IOException("EPG verisi okunamadı");
        } finally {
            c.disconnect();
        }
        return out;
    }

    /** Kanalın arşivden izlenebilen geçmiş programları, en yeni başta. */
    static List<CatchUp.Program> fetchArchive(String host, String user, String pass, String streamId)
            throws IOException {
        HttpURLConnection c = Http.open(
                apiUrl(host, user, pass, "get_simple_data_table", "stream_id=" + urlEncode(streamId)),
                CONNECT_MS, 30_000);
        List<CatchUp.Program> out = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(Http.readString(c, 12_000_000).trim());
            JSONArray list = root.optJSONArray("epg_listings");
            if (list == null) return out;
            long now = System.currentTimeMillis() / 1000L;
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.optJSONObject(i);
                if (o == null || !"1".equals(o.optString("has_archive"))) continue;
                long start = parseLongSafe(cleanStr(o.optString("start_timestamp", "")));
                long end = parseLongSafe(cleanStr(o.optString("stop_timestamp", "")));
                String title = decodeEpgText(cleanStr(o.optString("title", "")));
                if (title.isEmpty() || start <= 0 || end <= start || end > now) continue;
                out.add(new CatchUp.Program(start, end, cleanStr(o.optString("start", "")), title));
            }
        } catch (JSONException e) {
            throw new IOException("Arşiv bilgisi okunamadı.");
        }
        java.util.Collections.sort(out, (a, b) -> Long.compare(b.start, a.start));
        return out.size() > 300 ? new ArrayList<>(out.subList(0, 300)) : out;
    }

    private static long parseLongSafe(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static String decodeEpgText(String s) {
        if (s.isEmpty()) return "";
        try {
            byte[] raw = Base64.decode(s, Base64.DEFAULT);
            String decoded = new String(raw, UTF8).trim();
            return decoded.isEmpty() ? s : decoded;
        } catch (IllegalArgumentException e) {
            return s;
        }
    }
}
