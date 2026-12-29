package com.iptv.oynatici;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Telefonla giriş: TV (veya telefon) kısa süreli yerel bir web sayfası sunar. Aynı Wi-Fi'deki telefonun
 * tarayıcısından adres açılır, tek kullanımlık kod girilip form gönderilir; bilgiler uygulamaya aktarılır.
 * Yalnızca pencere açıkken çalışır. 5 yanlış kodda kendini kilitler.
 */
public final class LanSetupServer {

    public interface Callback {
        /** type: "xtream" veya "m3u". Arka plan iş parçacığından çağrılır. */
        void onSubmit(String type, String host, String user, String pass, String m3uUrl);
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int FIRST_PORT = 8765;
    private static final int MAX_BODY = 8 * 1024;
    private static final int MAX_WRONG_CODES = 5;

    private final Callback callback;
    private final String code;
    private ServerSocket server;
    private Thread thread;
    private volatile boolean running = false;
    private int wrongCodes = 0;

    public LanSetupServer(Callback callback) {
        this.callback = callback;
        this.code = String.format(Locale.ROOT, "%04d", new SecureRandom().nextInt(10000));
    }

    public String code() {
        return code;
    }

    public int port() {
        return server == null ? -1 : server.getLocalPort();
    }

    /** Yerel ağ (Wi-Fi/Ethernet) IPv4 adresi; yoksa null. */
    public static String localIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public boolean start() {
        for (int p = FIRST_PORT; p < FIRST_PORT + 10; p++) {
            try {
                server = new ServerSocket(p);
                break;
            } catch (IOException busy) {
                server = null;
            }
        }
        if (server == null) return false;
        running = true;
        thread = new Thread(this::loop, "lan-setup");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    public void stop() {
        running = false;
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
    }

    private void loop() {
        while (running) {
            try (Socket s = server.accept()) {
                s.setSoTimeout(5000);
                handle(s);
            } catch (IOException e) {
                if (!running) return;
            } catch (RuntimeException ignored) {
                // bozuk istek sunucuyu durdurmasın
            }
        }
    }

    private void handle(Socket s) throws IOException {
        InputStream in = new BufferedInputStream(s.getInputStream());
        String requestLine = readLine(in);
        if (requestLine == null) return;
        String[] parts = requestLine.split(" ");
        if (parts.length < 2) return;
        String method = parts[0];
        String path = parts[1];
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);

        int contentLength = 0;
        String line;
        while ((line = readLine(in)) != null && !line.isEmpty()) {
            int c = line.indexOf(':');
            if (c > 0 && line.substring(0, c).trim().equalsIgnoreCase("Content-Length")) {
                try {
                    contentLength = Integer.parseInt(line.substring(c + 1).trim());
                } catch (NumberFormatException ignored) {
                }
            }
        }
        OutputStream out = s.getOutputStream();

        if ("GET".equals(method) && ("/".equals(path) || "/index.html".equals(path))) {
            respond(out, 200, formPage(null));
        } else if ("POST".equals(method) && "/save".equals(path)) {
            if (contentLength <= 0 || contentLength > MAX_BODY) {
                respond(out, 413, simplePage("İstek geçersiz veya çok büyük."));
                return;
            }
            byte[] body = new byte[contentLength];
            int read = 0;
            while (read < contentLength) {
                int n = in.read(body, read, contentLength - read);
                if (n < 0) break;
                read += n;
            }
            Map<String, String> f = parseForm(new String(body, 0, read, UTF8));
            onSave(out, f);
        } else {
            respond(out, 404, simplePage("Sayfa bulunamadı."));
        }
    }

    private void onSave(OutputStream out, Map<String, String> f) throws IOException {
        synchronized (this) {
            if (wrongCodes >= MAX_WRONG_CODES) {
                respond(out, 403, simplePage("Çok fazla yanlış kod. Güvenlik için kapatıldı; TV'de pencereyi kapatıp yeniden aç."));
                return;
            }
            if (!code.equals(f.get("code"))) {
                wrongCodes++;
                respond(out, 403, formPage("Kod yanlış. TV ekranındaki 4 haneli kodu gir."));
                return;
            }
        }
        String type = "m3u".equals(f.get("type")) ? "m3u" : "xtream";
        String host = field(f, "host");
        String user = field(f, "user");
        String pass = field(f, "pass");
        String m3u = field(f, "m3u");
        boolean ok = "m3u".equals(type) ? !m3u.isEmpty() : (!host.isEmpty() && !user.isEmpty() && !pass.isEmpty());
        if (!ok) {
            respond(out, 400, formPage("Gerekli alanlar boş. Lütfen doldur."));
            return;
        }
        respond(out, 200, simplePage("Gönderildi ✓ Bilgiler TV'ye aktarıldı. Bu sayfayı kapatabilirsin."));
        callback.onSubmit(type, host, user, pass, m3u);
    }

    // ------------------------------------------------------------ yardımcılar

    /** Map.getOrDefault Android 7+ gerektirir (uygulama Android 5'ten başlıyor): yerine bu. */
    private static String field(Map<String, String> f, String key) {
        String v = f.get(key);
        return v == null ? "" : v.trim();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(128);
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 4096) throw new IOException("satır çok uzun");
        }
        if (c == -1 && b.size() == 0) return null;
        return b.toString("UTF-8");
    }

    static Map<String, String> parseForm(String body) {
        Map<String, String> m = new HashMap<>();
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            try {
                m.put(URLDecoder.decode(pair.substring(0, eq), "UTF-8"),
                        URLDecoder.decode(pair.substring(eq + 1), "UTF-8"));
            } catch (Exception ignored) {
            }
        }
        return m;
    }

    private static void respond(OutputStream out, int status, String html) throws IOException {
        byte[] body = html.getBytes(UTF8);
        String reason = status == 200 ? "OK" : (status == 403 ? "Forbidden" : (status == 404 ? "Not Found" : "Bad Request"));
        String head = "HTTP/1.1 " + status + " " + reason + "\r\n"
                + "Content-Type: text/html; charset=utf-8\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(UTF8));
        out.write(body);
        out.flush();
    }

    private static final String STYLE = "<meta name='viewport' content='width=device-width,initial-scale=1'>"
            + "<style>body{font-family:sans-serif;background:#0B0A10;color:#F4EFE8;margin:0;padding:20px}"
            + "h1{font-size:20px;color:#FF9F1C}label{display:block;margin:14px 0 4px;font-size:13px;color:#A39BB0}"
            + "input,select{width:100%;box-sizing:border-box;padding:12px;font-size:16px;border-radius:8px;border:1px solid #2F2A40;background:#16141F;color:#F4EFE8}"
            + "button{margin-top:22px;width:100%;padding:14px;font-size:16px;font-weight:bold;border:0;border-radius:10px;background:#FF9F1C;color:#1A1206}"
            + ".err{background:#3B0A1E;color:#FFD6DE;padding:10px;border-radius:8px;margin-top:10px}</style>";

    private static String simplePage(String msg) {
        return "<!doctype html><html lang='tr'><head><meta charset='utf-8'><title>Kaplan Player</title>" + STYLE
                + "</head><body><h1>Kaplan Player</h1><p>" + msg + "</p></body></html>";
    }

    private static String formPage(String error) {
        return "<!doctype html><html lang='tr'><head><meta charset='utf-8'><title>Kaplan Player</title>" + STYLE
                + "</head><body><h1>Kaplan Player – Liste ekle</h1>"
                + (error == null ? "" : "<div class='err'>" + error + "</div>")
                + "<form method='post' action='/save' accept-charset='utf-8'>"
                + "<label>TV'deki 4 haneli kod</label><input name='code' inputmode='numeric' maxlength='4' required>"
                + "<label>Liste türü</label><select name='type'><option value='xtream'>Xtream API</option>"
                + "<option value='m3u'>M3U / M3U8 adresi</option></select>"
                + "<label>Sunucu (Xtream) — örn. http://adres.com:8080</label><input name='host' autocapitalize='off' autocorrect='off'>"
                + "<label>Kullanıcı adı (Xtream)</label><input name='user' autocapitalize='off' autocorrect='off'>"
                + "<label>Şifre (Xtream)</label><input name='pass' type='password' autocapitalize='off' autocorrect='off'>"
                + "<label>M3U adresi (M3U seçtiysen)</label><input name='m3u' autocapitalize='off' autocorrect='off'>"
                + "<button type='submit'>TV'ye gönder</button></form></body></html>";
    }
}
