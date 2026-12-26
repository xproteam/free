package com.iptv.oynatici;

/** Xtream arşiv (catch-up) adresi. Saf Java. */
final class CatchUp {

    static final String ID_PREFIX = "arsiv:";

    /** Arşivde bulunan bitmiş bir program. */
    static final class Program {
        final long start;
        final long end;
        /** Sunucu saatine göre başlangıç: "yyyy-MM-dd HH:mm:ss". */
        final String serverStart;
        final String title;

        Program(long start, long end, String serverStart, String title) {
            this.start = start;
            this.end = end;
            this.serverStart = serverStart;
            this.title = title;
        }
    }

    private CatchUp() {
    }

    /** host/timeshift/kullanıcı/şifre/dakika/yyyy-MM-dd:HH-mm/kanal.ts ; bilgi eksikse "". */
    static String url(String host, String user, String pass, String streamId, Program p) {
        String s = p.serverStart;
        if (s == null || s.length() < 16 || p.end <= p.start) return "";
        String when = s.substring(0, 10) + ":" + s.substring(11, 13) + "-" + s.substring(14, 16);
        long minutes = (p.end - p.start + 59) / 60;
        return host + "/timeshift/" + StreamItem.enc(user) + "/" + StreamItem.enc(pass) + "/"
                + minutes + "/" + when + "/" + streamId + ".ts";
    }
}
