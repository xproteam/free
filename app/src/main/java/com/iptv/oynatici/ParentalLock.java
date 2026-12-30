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

    private static final int MAX_TRIES = 5;
    private static final long LOCKOUT_MS = 30_000L;

    /** Kaba kuvvet denemesine karşı: art arda 5 yanlıştan sonra 30 sn kilitlenir. Kalan süreyi (ms) verir. */
    public static long lockedOutMs(Context c) {
        long until = sp(c).getLong("lock_until", 0L);
        long left = until - System.currentTimeMillis();
        return left > 0 ? left : 0L;
    }

    public static boolean checkPin(Context c, String pin) {
        if (lockedOutMs(c) > 0) return false;
        boolean ok = hash(pin).equals(sp(c).getString("pin", ""));
        SharedPreferences.Editor e = sp(c).edit();
        if (ok) {
            e.remove("tries").remove("lock_until");
        } else {
            int tries = sp(c).getInt("tries", 0) + 1;
            if (tries >= MAX_TRIES) {
                e.putInt("tries", 0).putLong("lock_until", System.currentTimeMillis() + LOCKOUT_MS);
            } else {
                e.putInt("tries", tries);
            }
        }
        e.apply();
        return ok;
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

    /** Kilit açıkken bu kayıt (geçmiş, «Devam et», önizleme) gizlenmeli mi? */
    public static boolean hides(Context c, StreamItem item) {
        return enabled(c) && (isAdultName(item.categoryName) || ChildMode.blocks(c, item));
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
