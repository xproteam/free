package com.iptv.oynatici;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Yedekleme / geri yükleme: listeler (giriş bilgileri ve yapıştırılmış M3U dahil), favoriler, son izlenenler,
 * kaldığın yerler, ayarlar ve yetişkin kilidi tek JSON dosyasına yazılır.
 * Önbellek yedeklenmez (listeler geri yüklemeden sonra yeniden indirilir).
 */
public final class BackupManager {

    private static final String APP = "kaplan-player";
    private static final int VERSION = 1;
    private static final int MAX_RAW = 40_000_000;

    private BackupManager() {
    }

    public static final class Summary {
        public int profiles;
        public int favorites;
    }

    private static SharedPreferences prefs(Context c, String name) {
        return c.getApplicationContext().getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------ dışa aktar

    public static String export(Context c) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("app", APP);
        root.put("version", VERSION);
        root.put("created", System.currentTimeMillis());
        ProfileStore.Profile active = ProfileStore.active(c);
        root.put("active", active == null ? "" : active.id);

        Map<String, ?> resumeAll = prefs(c, "iptv_resume").getAll();
        SharedPreferences hist = prefs(c, "iptv_history");

        JSONArray profs = new JSONArray();
        for (ProfileStore.Profile p : ProfileStore.all(c)) {
            if (License.ID.equals(p.id)) continue; // premium kaynak yedekle paylaşılmasın
            JSONObject o = new JSONObject();
            o.put("id", p.id);
            o.put("name", p.name);
            o.put("mode", p.mode);
            o.put("host", p.host);
            o.put("user", p.user);
            o.put("pass", p.pass);
            o.put("m3u", p.m3uUrl);

            String scope = Account.cacheKeyFor(c, p);

            String raw = Account.readRaw(c, p.id, MAX_RAW);
            if (raw != null && !raw.isEmpty()) o.put("raw", raw);

            JSONArray fav = new JSONArray();
            Set<String> fk = prefs(c, "iptv_favorites_" + scope).getStringSet("keys", null);
            if (fk != null) {
                for (String k : fk) fav.put(k);
            }
            o.put("fav", fav);
            o.put("favOrder", prefs(c, "iptv_favorites_" + scope).getString("order", ""));
            JSONArray child = new JSONArray();
            for (String k : ChildMode.allowed(c, scope)) child.put(k);
            o.put("child", child);

            String h = hist.getString(scope, "");
            if (h != null && !h.isEmpty()) o.put("hist", h);

            // Kaldığın yerler, kaynağa özgü önek çıkarılarak saklanır (M3U metni değişince anahtar değişebilir)
            JSONObject rs = new JSONObject();
            String pre = scope + "|";
            for (Map.Entry<String, ?> e : resumeAll.entrySet()) {
                String k = e.getKey();
                if (k.startsWith(pre) && e.getValue() instanceof Long) {
                    rs.put(k.substring(pre.length()), ((Long) e.getValue()).longValue());
                }
            }
            o.put("resume", rs);
            profs.put(o);
        }
        root.put("profiles", profs);
        root.put("settings", prefsToJson(prefs(c, "iptv_settings")));

        SharedPreferences ps = prefs(c, "iptv_parental");
        JSONObject par = new JSONObject();
        par.put("on", ps.getBoolean("on", false));
        par.put("pin", ps.getString("pin", ""));
        root.put("parental", par);
        JSONObject locks = new JSONObject();
        for (Map.Entry<String, ?> e : prefs(c, "iptv_locks").getAll().entrySet()) {
            Object v = e.getValue();
            if (v instanceof Set) {
                JSONArray a = new JSONArray();
                for (Object k : (Set<?>) v) a.put(String.valueOf(k));
                locks.put(e.getKey(), a);
            } else if (v instanceof String) {
                locks.put(e.getKey(), v);
            }
        }
        root.put("locks", locks);
        root.put("childOn", ChildMode.sp(c).getBoolean("on", false));
        return root.toString();
    }

    private static JSONObject prefsToJson(SharedPreferences sp) throws JSONException {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, ?> e : sp.getAll().entrySet()) {
            Object v = e.getValue();
            if (v instanceof Boolean || v instanceof Integer || v instanceof Long || v instanceof String) {
                o.put(e.getKey(), v);
            } else if (v instanceof Float) {
                o.put(e.getKey(), ((Float) v).doubleValue());
            }
        }
        return o;
    }

    // ------------------------------------------------------------ içe aktar

    /** Dosyanın geçerli bir yedek olduğunu doğrular; değilse IOException. */
    public static JSONObject parse(String json) throws IOException {
        try {
            JSONObject root = new JSONObject(json);
            if (!APP.equals(root.optString("app"))) {
                throw new IOException("Bu dosya bir Kaplan Player yedeği değil.");
            }
            if (root.optInt("version", 0) > VERSION) {
                throw new IOException("Yedek daha yeni bir sürümden; uygulamayı güncelle.");
            }
            if (root.optJSONArray("profiles") == null) {
                throw new IOException("Yedek dosyası bozuk (liste bilgisi yok).");
            }
            return root;
        } catch (JSONException e) {
            throw new IOException("Dosya okunamadı: geçerli bir yedek değil.");
        }
    }

    /** Mevcut listelerin, favorilerin ve ayarların YERİNE yedektekileri yazar. */
    public static Summary restore(Context c, JSONObject root) throws IOException {
        try {
            JSONArray profs = root.getJSONArray("profiles");
            List<ProfileStore.Profile> list = new ArrayList<>();
            for (int i = 0; i < profs.length(); i++) {
                JSONObject o = profs.getJSONObject(i);
                String id = o.optString("id", "");
                if (id.isEmpty()) continue;
                list.add(new ProfileStore.Profile(id, o.optString("name", ""), o.optString("mode", ""),
                        o.optString("host", ""), o.optString("user", ""), o.optString("pass", ""),
                        o.optString("m3u", "")));
                if (o.has("raw")) {
                    Account.writeRaw(c, id, o.getString("raw"));
                } else {
                    Account.deleteRaw(c, id);
                }
            }
            ProfileStore.restoreAll(c, list, root.optString("active", ""));

            Summary sum = new Summary();
            sum.profiles = list.size();

            // Kapsam anahtarı, ham M3U dosyası yazıldıktan SONRA hesaplanmalı
            for (int i = 0; i < profs.length(); i++) {
                JSONObject o = profs.getJSONObject(i);
                String id = o.optString("id", "");
                ProfileStore.Profile p = ProfileStore.get(c, id);
                if (p == null) continue;
                String scope = Account.cacheKeyFor(c, p);

                Set<String> keys = new HashSet<>();
                JSONArray fav = o.optJSONArray("fav");
                if (fav != null) {
                    for (int k = 0; k < fav.length(); k++) keys.add(fav.getString(k));
                }
                prefs(c, "iptv_favorites_" + scope).edit().putStringSet("keys", keys).apply();
                sum.favorites += keys.size();
                String order = o.optString("favOrder", "");
                if (!order.isEmpty()) prefs(c, "iptv_favorites_" + scope).edit().putString("order", order).apply();
                JSONArray child = o.optJSONArray("child");
                // Cihazda çocuk modu açıksa izinli liste yedekle genişletilemez
                if (child != null && child.length() > 0 && !ChildMode.enabled(c)) {
                    Set<String> ok = new HashSet<>();
                    for (int k = 0; k < child.length(); k++) ok.add(child.getString(k));
                    ChildMode.sp(c).edit().putStringSet("allowed_" + scope, ok).apply();
                }

                String hist = o.optString("hist", "");
                if (!hist.isEmpty()) prefs(c, "iptv_history").edit().putString(scope, hist).apply();

                JSONObject rs = o.optJSONObject("resume");
                if (rs != null) {
                    Iterator<String> it = rs.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        long v = rs.optLong(k, 0L);
                        String full = scope + "|" + k;
                        if (v == -1L) ResumeStore.markDone(c, full);
                        else if (v > 0L) ResumeStore.put(c, full, v);
                    }
                }
            }

            JSONObject st = root.optJSONObject("settings");
            if (st != null) {
                SharedPreferences.Editor e = prefs(c, "iptv_settings").edit();
                Iterator<String> it = st.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    Object v = st.get(k);
                    if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
                    else if (v instanceof Integer) e.putInt(k, (Integer) v);
                    else if (v instanceof Long) e.putLong(k, (Long) v);
                    else if (v instanceof Double) e.putFloat(k, ((Double) v).floatValue());
                    else if (v instanceof String) e.putString(k, (String) v);
                }
                e.apply();
            }

            // Kilitler eklenir, cihazdaki mevcut kilitler silinmez
            JSONObject locks = root.optJSONObject("locks");
            if (locks != null) {
                SharedPreferences lp = prefs(c, "iptv_locks");
                SharedPreferences.Editor le = lp.edit();
                Iterator<String> it = locks.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    JSONArray a = locks.optJSONArray(k);
                    if (a != null) {
                        Set<String> merged = new HashSet<>(lp.getStringSet(k, new HashSet<String>()));
                        for (int j = 0; j < a.length(); j++) merged.add(a.getString(j));
                        le.putStringSet(k, merged);
                    } else {
                        le.putString(k, locks.optString(k, ""));
                    }
                }
                le.apply();
            }
            if (root.optBoolean("childOn", false)) ChildMode.sp(c).edit().putBoolean("on", true).apply();

            JSONObject par = root.optJSONObject("parental");
            // Cihazda kilit açıksa korunur: kilitsiz bir yedek yükleyerek PIN atlatılamasın
            if (par != null && !ParentalLock.enabled(c)) {
                prefs(c, "iptv_parental").edit()
                        .putBoolean("on", par.optBoolean("on", false))
                        .putString("pin", par.optString("pin", ""))
                        .apply();
            }
            return sum;
        } catch (JSONException e) {
            throw new IOException("Yedek dosyası bozuk: " + e.getMessage());
        }
    }
}
