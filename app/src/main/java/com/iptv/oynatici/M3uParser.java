package com.iptv.oynatici;

import java.io.IOException;
import java.io.BufferedReader;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** M3U / M3U8 oynatma listesi ayrıştırıcı. Saf Java. */
public final class M3uParser {

    private static final Pattern ATTR = Pattern.compile("([A-Za-z0-9_\\-]+)=\"([^\"]*)\"");

    private M3uParser() {
    }

    public static ContentBundle parse(BufferedReader br) throws IOException {
        ContentBundle bundle = new ContentBundle();
        Map<String, CategoryOption> liveGroups = new LinkedHashMap<>();
        Map<String, CategoryOption> vodGroups = new LinkedHashMap<>();
        Map<String, CategoryOption> seriesGroups = new LinkedHashMap<>();

        String line;
        boolean first = true;
        String pendingTitle = "";
        String pendingGroup = "";
        String pendingLogo = "";
        String pendingExtGrp = "";
        boolean hasInfo = false;
        int counter = 1;

        while ((line = br.readLine()) != null) {
            if (first) {
                first = false;
                if (!line.isEmpty() && line.charAt(0) == '\uFEFF') {
                    line = line.substring(1);
                }
            }
            String t = line.trim();
            if (t.isEmpty()) continue;

            if (t.regionMatches(true, 0, "#EXTM3U", 0, 7)) {
                continue;
            }

            if (t.regionMatches(true, 0, "#EXTINF", 0, 7)) {
                hasInfo = true;
                String group = "";
                String logo = "";
                String tvgName = "";
                Matcher m = ATTR.matcher(t);
                int attrEnd = 0;
                while (m.find()) {
                    attrEnd = m.end();
                    String key = m.group(1).toLowerCase(Locale.ROOT);
                    String val = m.group(2).trim();
                    if ("group-title".equals(key)) group = val;
                    else if ("tvg-logo".equals(key)) logo = val;
                    else if ("tvg-name".equals(key)) tvgName = val;
                }
                // Başlık: son öznitelikten sonraki ilk virgülün arkası
                // (öznitelik içindeki virgüller ve başlıktaki tırnaklar bozmasın)
                int comma = t.indexOf(',', attrEnd);
                String title = comma >= 0 ? t.substring(comma + 1).trim() : "";
                if (title.isEmpty()) title = tvgName;
                pendingTitle = title;
                pendingGroup = group;
                pendingLogo = logo;
                continue;
            }

            if (t.regionMatches(true, 0, "#EXTGRP:", 0, 8)) {
                pendingExtGrp = t.substring(8).trim();
                continue;
            }

            if (t.charAt(0) == '#') {
                continue; // #EXTVLCOPT vb.
            }

            // Adres satırı
            String url = t;
            int pipe = url.indexOf('|');
            if (pipe > 0) {
                url = url.substring(0, pipe).trim();
            }
            if (!url.contains("://")) {
                // Geçersiz satır: bekleyen bilgiyi sıfırla
                pendingTitle = "";
                pendingGroup = "";
                pendingLogo = "";
                pendingExtGrp = "";
                hasInfo = false;
                continue;
            }

            String group = !pendingGroup.isEmpty() ? pendingGroup
                    : (!pendingExtGrp.isEmpty() ? pendingExtGrp : "Genel");
            String title = pendingTitle.isEmpty() ? ("Yayın #" + counter) : pendingTitle;

            StreamItem.Kind kind = detectKind(url, group);
            String lowerUrl = url.toLowerCase(Locale.ROOT);
            // «Dizi Adı S01E02» biçimindeki kayıtlar .mp4 olsa da dizidir
            if (!lowerUrl.contains("/live/") && !lowerUrl.contains("/movie/")
                    && SeriesGrouper.parse(title) != null) {
                kind = StreamItem.Kind.SERIES;
            }
            StreamItem item = new StreamItem(kind, String.valueOf(counter++), title,
                    group, group, pendingLogo, "", "", url);

            if (kind == StreamItem.Kind.VOD) {
                bundle.vodItems.add(item);
                if (!vodGroups.containsKey(group)) vodGroups.put(group, new CategoryOption(group, group));
            } else if (kind == StreamItem.Kind.SERIES) {
                bundle.seriesItems.add(item);
                if (!seriesGroups.containsKey(group)) seriesGroups.put(group, new CategoryOption(group, group));
            } else {
                bundle.liveItems.add(item);
                if (!liveGroups.containsKey(group)) liveGroups.put(group, new CategoryOption(group, group));
            }

            pendingTitle = "";
            pendingGroup = "";
            pendingLogo = "";
            pendingExtGrp = "";
            hasInfo = false;
        }

        if (counter == 1) {
            throw new IOException("Listede oynatılabilir yayın bulunamadı. "
                    + "#EXTINF satırlarını ve adresleri kontrol et.");
        }

        bundle.liveCategories.addAll(liveGroups.values());
        bundle.vodCategories.addAll(vodGroups.values());
        bundle.seriesCategories.addAll(seriesGroups.values());
        SeriesGrouper.group(bundle);
        return bundle;
    }

    static StreamItem.Kind detectKind(String url, String group) {
        String u = url.toLowerCase(Locale.ROOT);
        int q = u.indexOf('?');
        String path = q >= 0 ? u.substring(0, q) : u;
        String g = group.toLowerCase(Locale.ROOT);

        if (path.contains("/live/")) return StreamItem.Kind.LIVE;
        if (path.contains("/series/")) return StreamItem.Kind.SERIES;
        if (path.contains("/movie/")) return StreamItem.Kind.VOD;
        if (path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".avi")
                || path.endsWith(".mov") || path.endsWith(".wmv") || path.endsWith(".flv")) {
            return StreamItem.Kind.VOD;
        }
        if (path.endsWith(".m3u8") || path.endsWith(".ts")) {
            // Canlı yayın formatı; yalnızca grup adı açıkça dizi/film diyorsa ona bak
            if (g.contains("dizi") || g.contains("series")) return StreamItem.Kind.SERIES;
            if (g.contains("film") || g.contains("movie") || g.contains("vod") || g.contains("sinema")) {
                return StreamItem.Kind.VOD;
            }
            return StreamItem.Kind.LIVE;
        }
        if (g.contains("dizi") || g.contains("series")) return StreamItem.Kind.SERIES;
        if (g.contains("film") || g.contains("movie") || g.contains("vod") || g.contains("sinema")) {
            return StreamItem.Kind.VOD;
        }
        return StreamItem.Kind.LIVE;
    }
}
