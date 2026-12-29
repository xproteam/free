package com.iptv.oynatici;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;

/**
 * Yalnızca ekran açıkken çalışan küçük yerel form sunucusu. Adres rastgele bir anahtar içerir:
 * ancak TV ekranını (QR kodu) gören kişi form gönderebilir.
 */
final class PhoneInputServer {

    interface Listener {
        void onSubmit(Map<String, String> fields);
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int MAX_BODY = 32 * 1024;

    private final ServerSocket socket;
    private final String path;
    private final boolean xtream;
    private final Listener listener;

    PhoneInputServer(boolean xtream, Listener listener) throws IOException {
        this.xtream = xtream;
        this.listener = listener;
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder("/");
        for (int i = 0; i < 10; i++) sb.append((char) ('a' + r.nextInt(26)));
        path = sb.toString();
        socket = new ServerSocket(0);
        Thread t = new Thread(this::loop, "phone-input");
        t.setDaemon(true);
        t.start();
    }

    String url(String ip) {
        return "http://" + ip + ":" + socket.getLocalPort() + path;
    }

    void stop() {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    private void loop() {
        while (!socket.isClosed()) {
            try (Socket s = socket.accept()) {
                s.setSoTimeout(5000);
                handle(s);
            } catch (Exception ignored) {
                // hatalı istek ya da sunucu kapatıldı
            }
        }
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1 && c != '\n') {
            if (c != '\r') out.write(c);
            if (out.size() > 4096) throw new IOException("uzun satır");
        }
        return new String(out.toByteArray(), UTF8);
    }

    private void handle(Socket s) throws IOException {
        InputStream in = new BufferedInputStream(s.getInputStream());
        String[] first = line(in).split(" ");
        if (first.length < 2) return;
        int length = 0;
        for (int i = 0; i < 60; i++) {
            String h = line(in);
            if (h.isEmpty()) break;
            if (h.toLowerCase(java.util.Locale.ROOT).startsWith("content-length:")) {
                length = Integer.parseInt(h.substring(15).trim());
            }
        }
        if (!first[1].equals(path)) {
            reply(s, "404 Not Found", "Bulunamadı");
            return;
        }
        if (!"POST".equals(first[0])) {
            reply(s, "200 OK", form());
            return;
        }
        if (length <= 0 || length > MAX_BODY) return;
        byte[] body = new byte[length];
        int got = 0;
        while (got < length) {
            int n = in.read(body, got, length - got);
            if (n < 0) return;
            got += n;
        }
        Map<String, String> fields = new HashMap<>();
        for (String pair : new String(body, UTF8).split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                fields.put(pair.substring(0, eq), URLDecoder.decode(pair.substring(eq + 1), "UTF-8").trim());
            }
        }
        reply(s, "200 OK", "<h2>Gönderildi ✓</h2><p>TV ekranına bak.</p>");
        listener.onSubmit(fields);
    }

    private String form() {
        String inputs = xtream
                ? "<input name=host placeholder='Sunucu (http://...:8080)' required>"
                + "<input name=user placeholder='Kullanıcı adı' required>"
                + "<input name=pass placeholder='Şifre' required>"
                : "<input name=url placeholder='M3U adresi (http://...)' required>";
        return "<h2>Kaplan Player</h2><form method=post>" + inputs + "<button>TV'ye gönder</button></form>";
    }

    private void reply(Socket s, String status, String html) throws IOException {
        byte[] body = ("<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'>"
                + "<style>body{font-family:sans-serif;background:#111;color:#eee;padding:20px}"
                + "input,button{width:100%;box-sizing:border-box;padding:14px;margin:6px 0;font-size:16px}</style>"
                + html).getBytes(UTF8);
        OutputStream out = s.getOutputStream();
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                + body.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(UTF8));
        out.write(body);
        out.flush();
    }
}
