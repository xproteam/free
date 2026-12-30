package com.iptv.oynatici;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import java.util.HashSet;
import java.util.Set;

/**
 * Kanal / film / dizi / kategori kilidi. Ebeveyn kilidi PIN'i kullanılır; PIN kapalıyken kilitler uyur.
 * Açılan kilit ana ekrana dönülene kadar açık kalır.
 */
final class LockStore {

    private static final Set<String> OPEN = new HashSet<>();

    private LockStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("iptv_locks", Context.MODE_PRIVATE);
    }

    private static Set<String> all(Context c) {
        return new HashSet<>(sp(c).getStringSet("keys", new HashSet<String>()));
    }

    /** Yalnızca okuma: her liste satırında kopya oluşturmaz. */
    private static Set<String> view(Context c) {
        return sp(c).getStringSet("keys", java.util.Collections.<String>emptySet());
    }

    static String itemKey(StreamItem i) {
        return i.directUrl.isEmpty() ? "i|" + i.kind.name() + "|" + i.id : "u|" + i.directUrl;
    }

    static String categoryKey(StreamItem.Kind kind, String categoryId) {
        return "c|" + kind.name() + "|" + categoryId;
    }

    static boolean has(Context c, String key) {
        return view(c).contains(key);
    }

    static void set(Context c, String key, boolean locked) {
        Set<String> s = all(c);
        if (locked) s.add(key);
        else s.remove(key);
        OPEN.remove(key);
        sp(c).edit().putStringSet("keys", s).apply();
    }

    /** Kilit işareti gösterilsin mi? */
    static boolean marked(Context c, StreamItem i) {
        if (!ParentalLock.enabled(c)) return false;
        Set<String> s = view(c);
        return s.contains(itemKey(i)) || s.contains(categoryKey(i.kind, i.categoryId));
    }

    /** Açmadan önce PIN gerekiyor mu? */
    static boolean blocked(Context c, StreamItem i) {
        if (!ParentalLock.enabled(c)) return false;
        Set<String> s = view(c);
        String item = itemKey(i);
        String cat = categoryKey(i.kind, i.categoryId);
        String parent = sp(c).getString("p" + i.favKey().hashCode(), null);
        return (s.contains(item) && !OPEN.contains(item)) || (s.contains(cat) && !OPEN.contains(cat))
                || (parent != null && s.contains(parent) && !OPEN.contains(parent));
    }

    static void unlock(Context c, StreamItem i) {
        String parent = sp(c).getString("p" + i.favKey().hashCode(), null);
        if (parent != null) OPEN.add(parent);
        OPEN.add(itemKey(i));
        OPEN.add(categoryKey(i.kind, i.categoryId));
    }

    /** Bölümleri ait oldukları diziye bağlar: dizi kilitliyse geçmişten açarken de PIN istenir. */
    static void link(Context c, java.util.List<StreamItem> episodes, String seriesId) {
        if (seriesId == null) return;
        String series = "i|" + StreamItem.Kind.SERIES.name() + "|" + seriesId;
        SharedPreferences.Editor e = sp(c).edit();
        for (StreamItem ep : episodes) e.putString("p" + ep.favKey().hashCode(), series);
        e.apply();
    }

    static void lockAll() {
        OPEN.clear();
    }

    /** PIN sorar. Dönen pencere ekran kapanırken kapatılabilir; PIN kapalıysa hemen onOk çalışır. */
    static AlertDialog ask(final Activity a, final Runnable onOk, final Runnable onCancel) {
        final EditText et = new EditText(a);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        et.setHint("PIN");
        final boolean[] done = {false};
        AlertDialog d = new AlertDialog.Builder(a)
                .setTitle("🔒 Kilitli içerik")
                .setView(et)
                .setPositiveButton("Aç", (dialog, which) -> {
                    if (ParentalLock.checkPin(a, et.getText().toString())) {
                        done[0] = true;
                        onOk.run();
                    } else {
                        Toast.makeText(a, ParentalLock.lockedOutMs(a) > 0
                                ? "Çok fazla deneme. Biraz bekle." : "PIN yanlış.", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Vazgeç", null)
                .create();
        d.setOnDismissListener(x -> {
            if (!done[0] && onCancel != null) onCancel.run();
        });
        Ui.show(d);
        return d;
    }
}
