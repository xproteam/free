package com.iptv.oynatici;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** M3U listelerindeki tek tek bölümleri dizi ve sezon altında toplar. Saf Java. */
final class SeriesGrouper {

    static final String ID_PREFIX = "m3u:";

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern[] PATTERNS = {
            Pattern.compile("^(.*?)(?<![\\p{L}\\d])S ?(\\d{1,2})[ ._-]*EP? ?(\\d{1,4})(?!\\d)", FLAGS),
            Pattern.compile("^(.*?)\\b(\\d{1,2})x(\\d{2,3})\\b", FLAGS),
            Pattern.compile("^(.*?)\\b(\\d{1,2}) *\\.? *Sezon *[-:]? *(\\d{1,4}) *\\.? *Bölüm", FLAGS),
            Pattern.compile("^(.*?)\\bSezon *(\\d{1,2}) *[-:]? *Bölüm *(\\d{1,4})", FLAGS)
    };

    static final class Info {
        final String show;
        final int season;
        final int episode;

        Info(String show, int season, int episode) {
            this.show = show;
            this.season = season;
            this.episode = episode;
        }
    }

    private SeriesGrouper() {
    }

    /** Ad bir dizi bölümüne benziyorsa dizi adı, sezon ve bölüm; yoksa null. */
    static Info parse(String name) {
        for (Pattern p : PATTERNS) {
            Matcher m = p.matcher(name);
            if (!m.find()) continue;
            String show = m.group(1).replaceAll("[\\s._|:\\[(-]+$", "").trim();
            if (show.isEmpty()) return null;
            return new Info(show, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        }
        return null;
    }

    /** Bölümleri episodeItems listesine taşır; seriesItems'ta her dizi için tek kayıt bırakır. */
    static void group(ContentBundle b) {
        List<StreamItem> shows = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (StreamItem it : b.seriesItems) {
            Info info = parse(it.name);
            if (info == null) {
                shows.add(it);
                continue;
            }
            String key = ID_PREFIX + StreamItem.normalize(info.show) + "|" + it.categoryId;
            if (seen.add(key)) {
                shows.add(new StreamItem(StreamItem.Kind.SERIES, key, info.show, it.categoryId,
                        it.categoryName, it.icon, "", "", ""));
            }
            // Bölüm kaydı: categoryId = dizi, ext = sezon, rating = bölüm numarası
            b.episodeItems.add(new StreamItem(StreamItem.Kind.SERIES, it.id, info.show, key,
                    it.categoryName, it.icon, String.valueOf(info.season), String.valueOf(info.episode),
                    it.directUrl));
        }
        b.seriesItems.clear();
        b.seriesItems.addAll(shows);
    }

    /** Bir dizinin bölümleri, sezon ve bölüm sırasıyla (bölüm ekranının beklediği biçimde). */
    static List<StreamItem> episodes(ContentBundle b, String seriesId) {
        List<StreamItem> raw = new ArrayList<>();
        for (StreamItem e : b.episodeItems) {
            if (e.categoryId.equals(seriesId)) raw.add(e);
        }
        Collections.sort(raw, (x, y) -> {
            int c = Integer.compare(Integer.parseInt(x.ext), Integer.parseInt(y.ext));
            return c != 0 ? c : Float.compare(x.ratingValue, y.ratingValue);
        });
        List<StreamItem> out = new ArrayList<>();
        for (StreamItem e : raw) {
            int season = Integer.parseInt(e.ext);
            String label = String.format(Locale.ROOT, "%s • S%02d E%02d", e.name, season,
                    Integer.parseInt(e.rating));
            out.add(new StreamItem(StreamItem.Kind.SERIES, "ep:" + e.id, label, e.ext,
                    e.categoryName + " • Sezon " + season, e.icon, "", "", e.directUrl));
        }
        return out;
    }
}
