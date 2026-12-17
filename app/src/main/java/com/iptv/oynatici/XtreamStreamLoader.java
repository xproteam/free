package com.iptv.oynatici;

import android.util.JsonReader;
import android.util.JsonToken;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class XtreamStreamLoader {

    public static class XtreamBundle {
        public final List<MediaItem> liveItems = new ArrayList<>();
        public final List<MediaItem> vodItems = new ArrayList<>();
        public final List<MediaItem> seriesItems = new ArrayList<>();

        public final List<CategoryOption> liveCategories = new ArrayList<>();
        public final List<CategoryOption> vodCategories = new ArrayList<>();
        public final List<CategoryOption> seriesCategories = new ArrayList<>();
    }

    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 35_000;
    private static final Pattern GROUP_TITLE_PATTERN = Pattern.compile("group-title=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern TVG_LOGO_PATTERN = Pattern.compile("tvg-logo=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE);

    public static String normalizeBaseHost(String rawHost) {
        if (rawHost == null) return "";
        String cleaned = rawHost.trim();
        while (cleaned.endsWith("/")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        if (!cleaned.isEmpty()
                && !cleaned.startsWith("http://")
                && !cleaned.startsWith("https://")) {
            cleaned = "http://" + cleaned;
        }
        return cleaned;
    }

    public static String buildApiUrl(String baseHost, String username, String password, String action) {
        String u = URLEncoder.encode(username.trim(), StandardCharsets.UTF_8);
        String p = URLEncoder.encode(password.trim(), StandardCharsets.UTF_8);
        return baseHost + "/player_api.php?username=" + u + "&password=" + p + "&action=" + action;
    }

    public static XtreamBundle loadXtreamAll(String baseHost, String username, String password) {
        XtreamBundle bundle = new XtreamBundle();

        Map<String, String> liveCatMap = safeFetchCategoryMap(
                buildApiUrl(baseHost, username, password, "get_live_categories"),
                bundle.liveCategories
        );
        Map<String, String> vodCatMap = safeFetchCategoryMap(
                buildApiUrl(baseHost, username, password, "get_vod_categories"),
                bundle.vodCategories
        );
        Map<String, String> seriesCatMap = safeFetchCategoryMap(
                buildApiUrl(baseHost, username, password, "get_series_categories"),
                bundle.seriesCategories
        );

        safeFetchStreamList(
                buildApiUrl(baseHost, username, password, "get_live_streams"),
                MediaItem.Kind.LIVE,
                liveCatMap,
                bundle.liveItems
        );
        safeFetchStreamList(
                buildApiUrl(baseHost, username, password, "get_vod_streams"),
                MediaItem.Kind.VOD,
                vodCatMap,
                bundle.vodItems
        );
        safeFetchStreamList(
                buildApiUrl(baseHost, username, password, "get_series"),
                MediaItem.Kind.SERIES,
                seriesCatMap,
                bundle.seriesItems
        );

        return bundle;
    }

    private static Map<String, String> safeFetchCategoryMap(String urlStr, List<CategoryOption> outOptions) {
        Map<String, String> map = new HashMap<>();
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Connection", "close");

            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return map;
            }

            try (InputStream in = new BufferedInputStream(conn.getInputStream(), 16 * 1024);
                 InputStreamReader isr = new InputStreamReader(in, StandardCharsets.UTF_8);
                 JsonReader reader = new JsonReader(isr)) {
                reader.setLenient(true);
                if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                    reader.beginArray();
                    while (reader.hasNext()) {
                        if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                            String id = "";
                            String name = "";
                            reader.beginObject();
                            while (reader.hasNext()) {
                                String key = reader.nextName();
                                if ("category_id".equals(key)) {
                                    id = readScalar(reader);
                                } else if ("category_name".equals(key)) {
                                    name = readScalar(reader);
                                } else {
                                    reader.skipValue();
                                }
                            }
                            reader.endObject();
                            if (!id.isEmpty() || !name.isEmpty()) {
                                String display = name.isEmpty() ? ("Kategori " + id) : name;
                                map.put(id, display);
                                outOptions.add(new CategoryOption(id, display));
                            }
                        } else {
                            reader.skipValue();
                        }
                    }
                    reader.endArray();
                } else {
                    reader.skipValue();
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return map;
    }

    private static void safeFetchStreamList(
            String urlStr,
            MediaItem.Kind kind,
            Map<String, String> catMap,
            List<MediaItem> outList
    ) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Connection", "close");

            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return;
            }

            try (InputStream in = new BufferedInputStream(conn.getInputStream(), 32 * 1024);
                 InputStreamReader isr = new InputStreamReader(in, StandardCharsets.UTF_8);
                 JsonReader reader = new JsonReader(isr)) {
                reader.setLenient(true);
                if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                    reader.beginArray();
                    while (reader.hasNext()) {
                        MediaItem item = readStreamItem(reader, kind, catMap);
                        if (item != null) {
                            outList.add(item);
                        }
                    }
                    reader.endArray();
                } else if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                    reader.beginObject();
                    while (reader.hasNext()) {
                        String field = reader.nextName();
                        if (("vod_streams".equals(field) || "live_streams".equals(field) || "streams".equals(field) || "data".equals(field))
                                && reader.peek() == JsonToken.BEGIN_ARRAY) {
                            reader.beginArray();
                            while (reader.hasNext()) {
                                MediaItem item = readStreamItem(reader, kind, catMap);
                                if (item != null) {
                                    outList.add(item);
                                }
                            }
                            reader.endArray();
                        } else {
                            reader.skipValue();
                        }
                    }
                    reader.endObject();
                } else {
                    reader.skipValue();
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static MediaItem readStreamItem(JsonReader reader, MediaItem.Kind kind, Map<String, String> catMap) throws IOException {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            reader.skipValue();
            return null;
        }

        String streamId = "";
        String seriesId = "";
        String name = "";
        String title = "";
        String icon = "";
        String cover = "";
        String catId = "";
        String ext = "";
        String rating = "";

        reader.beginObject();
        while (reader.hasNext()) {
            String key = reader.nextName();
            if (reader.peek() == JsonToken.NULL) {
                reader.nextNull();
                continue;
            }
            switch (key) {
                case "stream_id":
                    streamId = readScalar(reader);
                    break;
                case "series_id":
                    seriesId = readScalar(reader);
                    break;
                case "name":
                    name = readScalar(reader);
                    break;
                case "title":
                    title = readScalar(reader);
                    break;
                case "stream_icon":
                    icon = readScalar(reader);
                    break;
                case "cover":
                    cover = readScalar(reader);
                    break;
                case "category_id":
                    catId = readScalar(reader);
                    break;
                case "container_extension":
                    ext = readScalar(reader);
                    break;
                case "rating":
                    rating = readScalar(reader);
                    break;
                default:
                    reader.skipValue();
                    break;
            }
        }
        reader.endObject();

        String finalId = !streamId.isEmpty() ? streamId : seriesId;
        String finalName = !name.isEmpty() ? name : title;
        if (finalId.isEmpty() && finalName.isEmpty()) {
            return null;
        }
        String finalIcon = !icon.isEmpty() ? icon : cover;
        String catTitle = catMap.containsKey(catId) ? catMap.get(catId) : (catId.isEmpty() ? "Genel" : "Grup " + catId);

        return new MediaItem(
                kind,
                finalId,
                finalName.isEmpty() ? ("İçerik #" + finalId) : finalName,
                catId,
                catTitle,
                finalIcon,
                ext,
                rating,
                ""
        );
    }

    public static XtreamBundle loadM3u(String m3uUrl, String rawText) throws IOException {
        XtreamBundle bundle = new XtreamBundle();
        Map<String, CategoryOption> groupMap = new LinkedHashMap<>();

        if (rawText != null && !rawText.trim().isEmpty()) {
            parseM3uReader(new BufferedReader(new StringReader(rawText)), bundle, groupMap);
        } else {
            String cleanedUrl = m3uUrl != null ? m3uUrl.trim() : "";
            if (cleanedUrl.isEmpty()) {
                throw new IOException("M3U URL veya M3U içeriği girilmedi.");
            }
            if (!cleanedUrl.startsWith("http://") && !cleanedUrl.startsWith("https://")) {
                cleanedUrl = "http://" + cleanedUrl;
            }

            HttpURLConnection conn = null;
            try {
                URL url = new URL(cleanedUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setRequestProperty("Connection", "close");

                int code = conn.getResponseCode();
                if (code != HttpURLConnection.HTTP_OK) {
                    throw new IOException("M3U HTTP kodu: " + code);
                }

                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(new BufferedInputStream(conn.getInputStream(), 32 * 1024), StandardCharsets.UTF_8))) {
                    parseM3uReader(br, bundle, groupMap);
                }
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }

        bundle.liveCategories.addAll(groupMap.values());
        bundle.vodCategories.addAll(groupMap.values());
        bundle.seriesCategories.addAll(groupMap.values());
        return bundle;
    }

    private static void parseM3uReader(BufferedReader br, XtreamBundle bundle, Map<String, CategoryOption> groupMap) throws IOException {
        String line;
        String pendingTitle = "";
        String pendingGroup = "Genel";
        String pendingLogo = "";
        int counter = 1;

        while ((line = br.readLine()) != null) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;

            if (trimmed.startsWith("#EXTINF:")) {
                Matcher gm = GROUP_TITLE_PATTERN.matcher(trimmed);
                if (gm.find() && !gm.group(1).trim().isEmpty()) {
                    pendingGroup = gm.group(1).trim();
                } else {
                    pendingGroup = "Genel";
                }

                Matcher lm = TVG_LOGO_PATTERN.matcher(trimmed);
                pendingLogo = lm.find() ? lm.group(1).trim() : "";

                int commaIdx = trimmed.lastIndexOf(',');
                if (commaIdx >= 0 && commaIdx + 1 < trimmed.length()) {
                    pendingTitle = trimmed.substring(commaIdx + 1).trim();
                } else {
                    pendingTitle = "Yayın #" + counter;
                }
            } else if (!trimmed.startsWith("#")) {
                String streamUrl = trimmed;
                String title = pendingTitle.isEmpty() ? ("Yayın #" + counter) : pendingTitle;
                String groupId = pendingGroup;

                if (!groupMap.containsKey(groupId)) {
                    groupMap.put(groupId, new CategoryOption(groupId, pendingGroup));
                }

                MediaItem.Kind kind = detectKindFromUrlAndGroup(streamUrl, pendingGroup);
                MediaItem item = new MediaItem(
                        kind,
                        String.valueOf(counter++),
                        title,
                        groupId,
                        pendingGroup,
                        pendingLogo,
                        "",
                        "",
                        streamUrl
                );

                if (kind == MediaItem.Kind.VOD) {
                    bundle.vodItems.add(item);
                } else if (kind == MediaItem.Kind.SERIES) {
                    bundle.seriesItems.add(item);
                } else {
                    bundle.liveItems.add(item);
                }

                pendingTitle = "";
                pendingGroup = "Genel";
                pendingLogo = "";
            }
        }
    }

    private static MediaItem.Kind detectKindFromUrlAndGroup(String url, String group) {
        String u = url.toLowerCase(Locale.ROOT);
        String g = group.toLowerCase(Locale.ROOT);
        if (u.contains("/series/") || g.contains("dizi") || g.contains("series")) {
            return MediaItem.Kind.SERIES;
        }
        if (u.contains("/movie/") || u.endsWith(".mp4") || u.endsWith(".mkv") || u.endsWith(".avi")
                || g.contains("film") || g.contains("movie") || g.contains("vod") || g.contains("sinema")) {
            return MediaItem.Kind.VOD;
        }
        return MediaItem.Kind.LIVE;
    }

    private static String readScalar(JsonReader reader) throws IOException {
        JsonToken token = reader.peek();
        if (token == JsonToken.STRING || token == JsonToken.NUMBER || token == JsonToken.BOOLEAN) {
            return reader.nextString();
        }
        reader.skipValue();
        return "";
    }
}
