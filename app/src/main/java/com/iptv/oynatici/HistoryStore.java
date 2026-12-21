package com.iptv.oynatici;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Son izlenenler (kaynağa göre ayrı): en yeni başta, en fazla {@link #MAX} kayıt.
 * Kayıt, yayını tek başına oynatmaya yetecek bilgiyi taşır; bu yüzden dizi bölümleri de «Devam et»
 * ile açılabilir ve liste yeniden indirilse bile geçmiş bozulmaz.
 */
public final class HistoryStore {

    private static final String PREF = "iptv_history";
    private static final int MAX = 40;

    private HistoryStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static synchronized List<StreamItem> list(Context c, String scope) {
        List<StreamItem> out = new ArrayList<>();
        String raw = sp(c).getString(scope, "");
        if (raw == null || raw.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                StreamItem it = o == null ? null : fromJson(o);
                if (it != null) out.add(it);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    public static synchronized void add(Context c, String scope, StreamItem item) {
        List<StreamItem> cur = list(c, scope);
        String key = item.favKey();
        List<StreamItem> next = new ArrayList<>();
        next.add(item);
        for (StreamItem it : cur) {
            if (!it.favKey().equals(key) && next.size() < MAX) next.add(it);
        }
        save(c, scope, next);
    }

    public static synchronized void clear(Context c, String scope) {
        sp(c).edit().remove(scope).apply();
    }

    private static void save(Context c, String scope, List<StreamItem> items) {
        JSONArray arr = new JSONArray();
        for (StreamItem it : items) {
            arr.put(toJson(it));
        }
        sp(c).edit().putString(scope, arr.toString()).apply();
    }

    private static JSONObject toJson(StreamItem it) {
        JSONObject o = new JSONObject();
        try {
            o.put("k", it.kind.name());
            o.put("i", it.id);
            o.put("n", it.name);
            o.put("ci", it.categoryId);
            o.put("cn", it.categoryName);
            o.put("ic", it.icon);
            o.put("e", it.ext);
            o.put("r", it.rating);
            o.put("u", it.directUrl);
        } catch (JSONException ignored) {
        }
        return o;
    }

    private static StreamItem fromJson(JSONObject o) {
        StreamItem.Kind kind;
        try {
            kind = StreamItem.Kind.valueOf(o.optString("k", "LIVE"));
        } catch (IllegalArgumentException e) {
            return null;
        }
        String id = o.optString("i", "");
        String url = o.optString("u", "");
        if (id.isEmpty() && url.isEmpty()) return null;
        return new StreamItem(kind, id, o.optString("n", ""), o.optString("ci", ""), o.optString("cn", ""),
                o.optString("ic", ""), o.optString("e", ""), o.optString("r", ""), url);
    }
}
