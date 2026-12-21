package com.iptv.oynatici;

import java.util.ArrayList;
import java.util.List;

/** Oynatıcıya aktarılan kanal / bölüm kuyruğu (kanal değiştirme ve sonraki bölüm için). */
public final class PlaybackQueue {

    private static List<StreamItem> items = new ArrayList<>();
    private static int index = 0;
    private static int previous = -1;

    private PlaybackQueue() {
    }

    public static synchronized void set(List<StreamItem> list, int startIndex) {
        items = list == null ? new ArrayList<StreamItem>() : list;
        index = (startIndex >= 0 && startIndex < items.size()) ? startIndex : 0;
        previous = -1;
    }

    public static synchronized StreamItem current() {
        if (items.isEmpty() || index < 0 || index >= items.size()) return null;
        return items.get(index);
    }

    public static synchronized int size() {
        return items.size();
    }

    public static synchronized boolean hasOthers() {
        return items.size() > 1;
    }

    /** Listede delta kadar ilerler (başa/sona sarar). Başka öğe yoksa false. */
    public static synchronized boolean move(int delta) {
        if (items.size() < 2) return false;
        previous = index;
        index = ((index + delta) % items.size() + items.size()) % items.size();
        return true;
    }

    /** Sonraki öğeye sarmadan geçer (otomatik sonraki bölüm için). */
    public static synchronized boolean moveNoWrap() {
        if (index + 1 >= items.size()) return false;
        previous = index;
        index++;
        return true;
    }

    public static synchronized int index() {
        return index;
    }

    /** Kuyruğun kopyası (panel listeleri için). */
    public static synchronized List<StreamItem> snapshot() {
        return new ArrayList<>(items);
    }

    /** Doğrudan belirli sıraya atlar. */
    public static synchronized boolean jump(int i) {
        if (i < 0 || i >= items.size()) return false;
        if (i != index) previous = index;
        index = i;
        return true;
    }

    public static synchronized boolean hasPrevious() {
        return previous >= 0 && previous < items.size() && previous != index;
    }

    /** Bir önceki izlenen kanala döner (iki kanal arasında gidip gelme). */
    public static synchronized boolean swapLast() {
        if (!hasPrevious()) return false;
        int tmp = index;
        index = previous;
        previous = tmp;
        return true;
    }
}
