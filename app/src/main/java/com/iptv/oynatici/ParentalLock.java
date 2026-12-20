package com.iptv.oynatici;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Yetişkin içerik kilidi: açıkken yetişkin kategorileri her yerde (liste, arama, favori) gizlenir; PIN ile kapatılır. */
public final class ParentalLock {

    private static final String PREF = "iptv_parental";
    private static final String[] WORDS = {"xxx", "adult", "18+", "+18", "yetişkin", "yetiskin", "erotik", "erotic", "porn"};

    private ParentalLock() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static boolean enabled(Context c) {
        return sp(c).getBoolean("on", false) && !sp(c).getString("pin", "").isEmpty();
    }

    public static void enable(Context c, String pin) {
        sp(c).edit().putBoolean("on", true).putString("pin", hash(pin)).apply();
    }

    public static void disable(Context c) {
        sp(c).edit().putBoolean("on", false).remove("pin").apply();
    }

    public static boolean checkPin(Context c, String pin) {
        return hash(pin).equals(sp(c).getString("pin", ""));
    }

    public static boolean isAdultName(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(new java.util.Locale("tr"));
        String n2 = StreamItem.normalize(name);
        for (String w : WORDS) {
            if (n.contains(w) || n2.contains(w)) return true;
        }
        return false;
    }

    /** Kategori listesinden yetişkin olanların kimliklerini toplar. */
    public static Set<String> adultIds(List<CategoryOption> cats) {
        Set<String> out = new HashSet<>();
        for (CategoryOption c : cats) {
            if (isAdultName(c.title)) out.add(c.id);
        }
        return out;
    }

    private static String hash(String pin) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(("kaplan|" + pin).getBytes(Charset.forName("UTF-8")));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return pin;
        }
    }
}
