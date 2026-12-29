package com.iptv.oynatici;

import java.util.ArrayList;
import java.util.List;

/** Oynatıcıya aktarılan kanal / bölüm kuyruğu (kanal değiştirme ve sonraki bölüm için). */
public final class PlaybackQueue {

    private static List<StreamItem> items = new ArrayList<>();
    private static int index = 0;
    private static int prevIndex = -1; // son kanala dönüş için bir önceki sıra

    private PlaybackQueue() {
    }

    public static synchronized void set(List<StreamItem> list, int startIndex) {
        items = list == null ? new ArrayList<StreamItem>() : list;
        index = (startIndex >= 0 && startIndex < items.size()) ? startIndex : 0;
        prevIndex = -1;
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
        int old = index;
        index = ((index + delta) % items.size() + items.size()) % items.size();
        if (index != old) prevIndex = old;
        return true;
    }

    /** Sonraki öğeye sarmadan geçer (otomatik sonraki bölüm için). */
    public static synchronized boolean moveNoWrap() {
        if (index + 1 >= items.size()) return false;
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
        if (i != index) prevIndex = index;
        index = i;
        return true;
    }

    public static synchronized boolean hasPrevious() {
        return prevIndex >= 0 && prevIndex < items.size() && prevIndex != index;
    }

    /** Bir önceki kanala geçer; tekrar çağrılırsa geri döner (iki kanal arasında gidip gelme). */
    public static synchronized boolean backToPrevious() {
        if (!hasPrevious()) return false;
        int old = index;
        index = prevIndex;
        prevIndex = old;
        return true;
    }

    /** Sonda dönmeden bir sonraki öğe var mı? (dizide sonraki bölüm) */
    public static synchronized boolean hasNextNoWrap() {
        return index + 1 < items.size();
    }
}
