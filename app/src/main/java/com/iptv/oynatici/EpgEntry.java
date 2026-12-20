package com.iptv.oynatici;

/** Tek bir program (saniye cinsinden Unix zamanı). */
public final class EpgEntry {
    public final long start;
    public final long end;
    public final String title;
    public final String desc;

    public EpgEntry(long start, long end, String title, String desc) {
        this.start = start;
        this.end = end;
        this.title = title;
        this.desc = desc;
    }

    public boolean isNow(long nowSec) {
        return start > 0 && end > start && nowSec >= start && nowSec < end;
    }

    /** 0..1000 arası ilerleme (ProgressBar için). */
    public int progress(long nowSec) {
        if (end <= start) return 0;
        long p = (nowSec - start) * 1000L / (end - start);
        return (int) Math.max(0, Math.min(1000, p));
    }
}
