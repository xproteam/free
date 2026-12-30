package com.iptv.oynatici;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Çocuk modu: yalnızca ebeveynin seçtiği kategoriler görünür; Ayarlar ve Listeler PIN ister.
 * Ebeveyn kilidi PIN'ini kullanır. Seçim her kaynak (profil) için ayrı tutulur.
 */
final class ChildMode {

    private static boolean adminOpen = false;

    private ChildMode() {
    }

    static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("iptv_child", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) {
        return ParentalLock.enabled(c) && sp(c).getBoolean("on", false);
    }

    static String key(StreamItem.Kind kind, String categoryId) {
        return kind.name() + "|" + categoryId;
    }

    static Set<String> allowed(Context c, String scope) {
        return new HashSet<>(sp(c).getStringSet("allowed_" + scope, new HashSet<String>()));
    }

    private static String scope(Context c) {
        return Repository.get(c).getAccount().cacheKey();
    }

    static boolean blocks(Context c, StreamItem i) {
        StreamItem.Kind kind = i.id.startsWith(CatchUp.ID_PREFIX) ? StreamItem.Kind.LIVE : i.kind;
        return enabled(c) && !allowed(c, scope(c)).contains(key(kind, i.categoryId));
    }

    /** İzin verilmeyen kategorilerin kimliklerini gizlenecekler kümesine ekler. */
    static void addBlocked(Set<String> allowed, List<StreamItem> items, StreamItem.Kind kind, Set<String> skip) {
        String last = null;
        for (StreamItem i : items) {
            if (i.categoryId.equals(last)) continue;
            last = i.categoryId;
            if (!allowed.contains(key(kind, last))) skip.add(last);
        }
    }

    static void disable(Context c) {
        sp(c).edit().putBoolean("on", false).apply();
    }

    /** Ana ekrana dönünce yönetim ekranları yeniden kilitlenir. */
    static void lockAdmin() {
        adminOpen = false;
    }

    /** Ayarlar / Listeler ekranının girişinde: çocuk modu açıksa PIN sorar. */
    static void gate(final Activity a) {
        if (!enabled(a) || adminOpen) return;
        LockStore.ask(a, () -> adminOpen = true, a::finish);
    }

    /** Ayarlardaki satıra basılınca. */
    static void configure(final Activity a, final Runnable changed) {
        if (!ParentalLock.enabled(a)) {
            Toast.makeText(a, "Önce «Ebeveyn kilidi» ile bir PIN belirle.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!enabled(a)) {
            pick(a, changed);
            return;
        }
        AlertDialog d = new AlertDialog.Builder(a)
                .setTitle("Çocuk modu açık")
                .setItems(new CharSequence[]{"İzinli kategorileri değiştir", "Çocuk modunu kapat"}, (dialog, which) -> {
                    if (which == 0) {
                        pick(a, changed);
                    } else {
                        disable(a);
                        changed.run();
                        Toast.makeText(a, "Çocuk modu kapatıldı.", Toast.LENGTH_SHORT).show();
                    }
                })
                .create();
        Ui.show(d);
    }

    private static void pick(final Activity a, final Runnable changed) {
        ContentBundle data = Repository.get(a).getData();
        final List<CharSequence> labels = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        add(labels, keys, "Canlı", StreamItem.Kind.LIVE, data.liveCategories);
        add(labels, keys, "Film", StreamItem.Kind.VOD, data.vodCategories);
        add(labels, keys, "Dizi", StreamItem.Kind.SERIES, data.seriesCategories);
        if (keys.isEmpty()) {
            Toast.makeText(a, "Kategoriler henüz yüklenmedi.", Toast.LENGTH_SHORT).show();
            return;
        }
        final String scope = scope(a);
        Set<String> saved = allowed(a, scope);
        final boolean[] checked = new boolean[keys.size()];
        for (int i = 0; i < checked.length; i++) checked[i] = saved.contains(keys.get(i));
        AlertDialog d = new AlertDialog.Builder(a)
                .setTitle("Çocuğun görebileceği kategoriler")
                .setMultiChoiceItems(labels.toArray(new CharSequence[0]), checked,
                        (dialog, which, on) -> checked[which] = on)
                .setPositiveButton("Kaydet", (dialog, which) -> {
                    Set<String> out = new HashSet<>();
                    for (int i = 0; i < checked.length; i++) {
                        if (checked[i]) out.add(keys.get(i));
                    }
                    if (out.isEmpty()) {
                        Toast.makeText(a, "En az bir kategori seçmelisin.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    adminOpen = true;
                    sp(a).edit().putBoolean("on", true).putStringSet("allowed_" + scope, out).apply();
                    changed.run();
                    Toast.makeText(a, "Çocuk modu açık: " + out.size() + " kategori.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Vazgeç", null)
                .create();
        Ui.show(d);
    }

    private static void add(List<CharSequence> labels, List<String> keys, String prefix,
                            StreamItem.Kind kind, List<CategoryOption> cats) {
        for (CategoryOption c : cats) {
            if (ParentalLock.isAdultName(c.title)) continue;
            labels.add(prefix + " • " + c.title);
            keys.add(key(kind, c.id));
        }
    }
}
