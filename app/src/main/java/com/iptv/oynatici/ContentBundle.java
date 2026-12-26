package com.iptv.oynatici;

import java.util.ArrayList;
import java.util.List;

/** Bir kaynaktan (Xtream veya M3U) yüklenen tüm içerik. */
public class ContentBundle {
    public final List<StreamItem> liveItems = new ArrayList<>();
    public final List<StreamItem> vodItems = new ArrayList<>();
    public final List<StreamItem> seriesItems = new ArrayList<>();

    /** Yalnızca M3U: gruplanmış dizilerin bölümleri (seriesItems'ta dizi başına tek kayıt durur). */
    public final List<StreamItem> episodeItems = new ArrayList<>();

    public final List<CategoryOption> liveCategories = new ArrayList<>();
    public final List<CategoryOption> vodCategories = new ArrayList<>();
    public final List<CategoryOption> seriesCategories = new ArrayList<>();

    /** Örn. "Aktif • Bitiş: 31.12.2026 • Bağlantı: 0/2" */
    public String accountInfo = "";
    /** Kısmi hata uyarısı (boşsa sorun yok). */
    public String warning = "";
    /** Bu yüklemede alınamayan bölümler (önbelleğe yazılmaz). */
    public boolean liveFailed, vodFailed, seriesFailed;
    /** Önbelleğe yazıldığı zaman (ms). 0 = ağdan yeni geldi. */
    public long savedAt = 0L;

    public int total() {
        return liveItems.size() + vodItems.size() + seriesItems.size();
    }
}
