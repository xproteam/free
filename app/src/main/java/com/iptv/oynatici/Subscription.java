package com.iptv.oynatici;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Hesap özetindeki «Bitiş: gg.aa.yyyy» tarihinden kalan günü hesaplar. Saf Java. */
final class Subscription {

    static final long UNKNOWN = Long.MAX_VALUE;
    private static final Pattern END = Pattern.compile("Bitiş: (\\d{2})\\.(\\d{2})\\.(\\d{4})");

    private Subscription() {
    }

    /** Bugünden bitiş gününe kalan gün (bugün = 0, geçmiş = negatif); tarih yoksa UNKNOWN. */
    static long daysLeft(String info, Calendar today) {
        Matcher m = END.matcher(info == null ? "" : info);
        if (!m.find()) return UNKNOWN;
        long end = utcDay(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)) - 1,
                Integer.parseInt(m.group(1)));
        long now = utcDay(today.get(Calendar.YEAR), today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH));
        return end - now;
    }

    private static long utcDay(int year, int month, int day) {
        Calendar c = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(year, month, day);
        return c.getTimeInMillis() / 86_400_000L;
    }
}
