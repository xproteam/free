package com.iptv.oynatici;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.Charset;

import javax.net.ssl.SSLException;

/** Yönlendirme takibi, zaman aşımı ve anlaşılır hata mesajları sağlayan küçük HTTP yardımcısı. */
public final class Http {

    /** Çoğu IPTV paneli tarafından kabul edilen kullanıcı aracısı. */
    public static final String USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20";
    private static volatile String userAgent = USER_AGENT;

    public static String userAgent() {
        return userAgent;
    }

    public static void setUserAgent(String ua) {
        userAgent = (ua == null || ua.isEmpty()) ? USER_AGENT : ua;
    }

    private static final int MAX_REDIRECTS = 6;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private Http() {
    }

    public static HttpURLConnection open(String urlStr, int connectMs, int readMs) throws IOException {
        String current = urlStr;
        for (int i = 0; i < MAX_REDIRECTS; i++) {
            URL url = new URL(current);
            HttpURLConnection c = (HttpURLConnection) url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(connectMs);
            c.setReadTimeout(readMs);
            c.setRequestProperty("User-Agent", userAgent);
            c.setRequestProperty("Accept", "*/*");

            int code;
            try {
                code = c.getResponseCode();
            } catch (IOException e) {
                c.disconnect();
                throw e;
            }

            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null || loc.isEmpty()) {
                    throw new IOException("Sunucu yönlendirme adresi vermedi.");
                }
                current = new URL(url, loc).toString();
                continue;
            }
            if (code == 200) {
                return c;
            }
            c.disconnect();
            if (code == 401 || code == 403) {
                throw new IOException("Sunucu erişimi reddetti (HTTP " + code + "). Bilgileri kontrol et.");
            }
            if (code == 404) {
                throw new IOException("Adres bulunamadı (HTTP 404).");
            }
            throw new IOException("Sunucu HTTP " + code + " döndürdü.");
        }
        throw new IOException("Çok fazla yönlendirme.");
    }

    public static String readString(HttpURLConnection c, int maxChars) throws IOException {
        try (InputStream in = new BufferedInputStream(c.getInputStream(), 32 * 1024);
             Reader r = new InputStreamReader(in, UTF8)) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) != -1) {
                sb.append(buf, 0, n);
                if (sb.length() > maxChars) {
                    throw new IOException("Sunucu yanıtı beklenenden çok büyük.");
                }
            }
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    /** Hata mesajını kullanıcıya gösterilebilir hale getirir ve gizli bilgileri maskeler. */
    public static String friendly(Throwable e, String... secrets) {
        String msg;
        if (e instanceof UnknownHostException) {
            msg = "Sunucu adresi bulunamadı. Adresi ve internet bağlantını kontrol et.";
        } else if (e instanceof SocketTimeoutException) {
            msg = "Sunucu zaman aşımına uğradı.";
        } else if (e instanceof ConnectException) {
            msg = "Sunucuya bağlanılamadı. Adres ve port doğru mu?";
        } else if (e instanceof SSLException) {
            msg = "Güvenli bağlantı (SSL) hatası. Adresi http:// ile dene.";
        } else if (e instanceof java.net.MalformedURLException) {
            msg = "Adres biçimi geçersiz.";
        } else {
            msg = e.getMessage();
            if (msg == null || msg.isEmpty()) {
                msg = e.getClass().getSimpleName();
            }
        }
        return mask(msg, secrets);
    }

    public static String mask(String msg, String... secrets) {
        if (msg == null) return "";
        String out = msg;
        if (secrets != null) {
            for (String s : secrets) {
                if (s != null && s.length() >= 3) {
                    out = out.replace(s, "***");
                }
            }
        }
        return out;
    }
}
