package com.iptv.oynatici;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Kayıtlı listeler (profiller). Birden çok Xtream / M3U listesi saklanır, biri aktiftir.
 * Eski sürümlerdeki tek kaynaklı kayıt ilk açılışta otomatik olarak «Liste 1» profiline taşınır.
 */
public final class ProfileStore {

    private static final String PREF = "iptv_profiles";
    private static final String KEY_LIST = "list";
    private static final String KEY_ACTIVE = "active";

    private ProfileStore() {
    }

    public static final class Profile {
        public final String id;
        public final String name;
        public final String mode;
        public final String host;
        public final String user;
        public final String pass;
        public final String m3uUrl;

        public Profile(String id, String name, String mode, String host, String user, String pass, String m3uUrl) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.mode = mode == null ? "" : mode;
            this.host = host == null ? "" : host;
            this.user = user == null ? "" : user;
            this.pass = pass == null ? "" : pass;
            this.m3uUrl = m3uUrl == null ? "" : m3uUrl;
        }

        public boolean isXtream() {
            return Account.MODE_XTREAM.equals(mode);
        }
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static String newId() {
        return "p" + UUID.randomUUID().toString().substring(0, 8);
    }

    // ------------------------------------------------------------ okuma

    public static synchronized List<Profile> all(Context c) {
        migrateLegacyIfNeeded(c);
        List<Profile> out = new ArrayList<>();
        String raw = sp(c).getString(KEY_LIST, "");
        if (raw == null || raw.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (id.isEmpty()) continue;
                out.add(new Profile(id, o.optString("name", ""), o.optString("mode", ""),
                        o.optString("host", ""), o.optString("user", ""), o.optString("pass", ""),
                        o.optString("m3u", "")));
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    public static synchronized Profile get(Context c, String id) {
        if (id == null) return null;
        for (Profile p : all(c)) {
            if (p.id.equals(id)) return p;
        }
        return null;
    }

    public static synchronized Profile active(Context c) {
        List<Profile> list = all(c);
        if (list.isEmpty()) return null;
        String id = sp(c).getString(KEY_ACTIVE, "");
        for (Profile p : list) {
            if (p.id.equals(id)) return p;
        }
        return list.get(0);
    }

    // ------------------------------------------------------------ yazma

    public static synchronized void setActive(Context c, String id) {
        sp(c).edit().putString(KEY_ACTIVE, id).apply();
    }

    /** Aynı kimlikli profil varsa günceller, yoksa ekler; her durumda aktif yapar. */
    public static synchronized void upsert(Context c, Profile p) {
        List<Profile> list = all(c);
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(p.id)) {
                list.set(i, p);
                replaced = true;
                break;
            }
        }
        if (!replaced) list.add(p);
        save(c, list, p.id);
    }

    /** Yedekten geri yükleme: tüm profil listesini ve aktif profili olduğu gibi yazar. */
    public static synchronized void restoreAll(Context c, List<Profile> list, String activeId) {
        save(c, list, activeId == null ? "" : activeId);
    }

    /** Profili, ham M3U dosyasını ve önbelleğini siler. Aktif silinirse ilk kalan aktif olur. */
    public static synchronized void remove(Context c, String id) {
        List<Profile> list = all(c);
        Profile removed = null;
        List<Profile> keep = new ArrayList<>();
        for (Profile p : list) {
            if (p.id.equals(id)) removed = p;
            else keep.add(p);
        }
        if (removed == null) return;
        // Anahtar ham M3U dosyasından hesaplanır: önce önbellek, sonra dosya silinmeli
        CacheStore.clear(c, Account.cacheKeyFor(c, removed));
        Account.deleteRaw(c, id);
        String active = sp(c).getString(KEY_ACTIVE, "");
        String nextActive = active.equals(id) ? (keep.isEmpty() ? "" : keep.get(0).id) : active;
        save(c, keep, nextActive);
    }

    private static void save(Context c, List<Profile> list, String activeId) {
        JSONArray arr = new JSONArray();
        for (Profile p : list) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", p.id);
                o.put("name", p.name);
                o.put("mode", p.mode);
                o.put("host", p.host);
                o.put("user", p.user);
                o.put("pass", p.pass);
                o.put("m3u", p.m3uUrl);
            } catch (JSONException ignored) {
            }
            arr.put(o);
        }
        sp(c).edit().putString(KEY_LIST, arr.toString()).putString(KEY_ACTIVE, activeId).apply();
    }

    // ------------------------------------------------------------ eski sürümden taşıma

    private static void migrateLegacyIfNeeded(Context c) {
        SharedPreferences sp = sp(c);
        if (sp.contains(KEY_LIST) || sp.getBoolean("migrated", false)) return;

        SharedPreferences legacy = c.getApplicationContext().getSharedPreferences(Account.PREFS, Context.MODE_PRIVATE);
        String mode = legacy.getString("active_mode", "");
        List<Profile> list = new ArrayList<>();
        String activeId = "";
        if (mode != null && !mode.isEmpty()) {
            String id = "p1";
            String host = legacy.getString("host", "");
            String url = legacy.getString("m3u_url", "");
            String name = Account.MODE_XTREAM.equals(mode)
                    ? (host.isEmpty() ? "Xtream listesi" : Account.hostOnly(host))
                    : (url.isEmpty() ? "M3U listesi" : Account.hostOnly(url));
            list.add(new Profile(id, name, mode, host, legacy.getString("user", ""),
                    legacy.getString("pass", ""), url));
            activeId = id;

            // Eski tek ham M3U dosyasını yeni profil dosyasına taşı; eski çok büyük SharedPreferences metni de
            File old = new File(c.getFilesDir(), "m3u_raw.txt");
            if (old.exists()) {
                //noinspection ResultOfMethodCallIgnored
                old.renameTo(Account.rawFile(c, id));
            } else {
                String legacyRaw = legacy.getString("m3u_raw", "");
                if (legacyRaw != null && !legacyRaw.trim().isEmpty()) {
                    try {
                        Account.writeRaw(c, id, legacyRaw);
                    } catch (java.io.IOException ignored) {
                    }
                }
            }
        }
        legacy.edit().clear().apply();
        JSONArray arr = new JSONArray();
        for (Profile p : list) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", p.id).put("name", p.name).put("mode", p.mode).put("host", p.host)
                        .put("user", p.user).put("pass", p.pass).put("m3u", p.m3uUrl);
            } catch (JSONException ignored) {
            }
            arr.put(o);
        }
        sp.edit().putString(KEY_LIST, arr.toString()).putString(KEY_ACTIVE, activeId)
                .putBoolean("migrated", true).apply();
    }
}
