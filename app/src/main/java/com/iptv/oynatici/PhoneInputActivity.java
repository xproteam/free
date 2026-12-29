package com.iptv.oynatici;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.Map;

/** QR kod gösterir; telefonda doldurulan bilgiler giriş ekranına döner. */
public class PhoneInputActivity extends BaseActivity {

    static final String EXTRA_XTREAM = "xtream";

    private PhoneInputServer server;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        float d = getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(getResources().getColor(R.color.bg_deep));
        ImageView qr = new ImageView(this);
        TextView text = new TextView(this);
        text.setTextColor(Color.WHITE);
        text.setTextSize(15f);
        text.setGravity(Gravity.CENTER);
        text.setPadding((int) (16 * d), (int) (16 * d), (int) (16 * d), 0);
        int size = (int) (220 * d);
        root.addView(qr, new LinearLayout.LayoutParams(size, size));
        root.addView(text);
        setContentView(root);

        String ip = localIp();
        if (ip == null) {
            text.setText("Yerel ağ bulunamadı. TV'yi Wi-Fi veya kabloyla ağa bağla.\nGeri tuşuyla dön.");
            return;
        }
        try {
            server = new PhoneInputServer(getIntent().getBooleanExtra(EXTRA_XTREAM, true), this::onFields);
            String url = server.url(ip);
            BitMatrix m = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 400, 400);
            Bitmap b = Bitmap.createBitmap(m.getWidth(), m.getHeight(), Bitmap.Config.RGB_565);
            for (int x = 0; x < m.getWidth(); x++) {
                for (int y = 0; y < m.getHeight(); y++) b.setPixel(x, y, m.get(x, y) ? Color.BLACK : Color.WHITE);
            }
            qr.setImageBitmap(b);
            text.setText("Telefonu aynı ağa bağla ve kodu okut\nya da tarayıcıya yaz:\n\n" + url);
        } catch (Exception e) {
            text.setText("Telefondan giriş başlatılamadı: " + e.getClass().getSimpleName());
        }
    }

    private void onFields(Map<String, String> f) {
        runOnUiThread(() -> {
            if (isFinishing()) return;
            Intent out = new Intent();
            for (Map.Entry<String, String> e : f.entrySet()) out.putExtra(e.getKey(), e.getValue());
            setResult(RESULT_OK, out);
            finish();
        });
    }

    private static String localIp() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                String name = n.getName();
                if (!name.startsWith("wlan") && !name.startsWith("eth") && !name.startsWith("ap")) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (server != null) server.stop();
    }
}
