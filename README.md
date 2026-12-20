# Kaplan Player v6.1

IPTV Smarters Pro tarzı Android IPTV oynatıcı (Java, Media3/ExoPlayer). Xtream Codes API ve M3U/M3U8 destekler.

## Arayüz (IPTV Smarters Pro tarzı, yatay)
- **Ana ekran:** üstte logo, saat/tarih ve yuvarlak ikonlar (ara, favoriler, hesap, yenile); solda tam boy renk geçişli *Canlı TV* kutusu, sağda *Filmler* ve *Diziler*, altında *Favoriler / Ayarlar / Listeler*; en altta aktif liste ve hesap bitiş bilgisi
- **Canlı TV:** solda kategori paneli (kategori arama kutusu, yayın sayıları, Tümü / Favoriler), sağda logolu kanal kartları ızgarası
- **Filmler / Diziler:** afiş ızgarası, puan rozeti, kalp ile favori
- **Kaynak ekle / Hesap / Ayarlar:** gri diyalog yerine uygulama içi tam ekran sayfalar; koyu lacivert tema, tek vurgu rengi
- **Tam ekran:** çentik/kamera deliği alanı dahil, kenarlarda siyah şerit yok
- Genel arama (üstteki büyüteç), dizi sezon/bölüm ekranı, otomatik sonraki bölüm, açılışta önbellekten anında liste

## 4K / performans
- Donanım çözücü öncelikli, yazılım çözücü yalnızca yedek
- OkHttp ile akış (bağlantı havuzu, HTTP/2) – büyük film dosyalarında daha kararlı
- Canlı ve film/dizi için ayrı tampon profili; 4K'da bellek taşmasını önleyen boyut sınırı
- Uyarlanabilir yayınlarda çözünürlüğü ekrana göre sınırlama (Ayarlar'dan kapatılabilir)
- Kare atlama algılanırsa «Video kalitesi» menüsünü öneren uyarı
- Afiş ızgarasında düşük bellekli görüntü formatı ve küçük önbellek boyutları

## Oynatıcı
Kanal değiştirme (◀ ▶, kumanda CH+/CH-, ↑/↓), ses/altyazı/kalite seçimi, en-boy modu, kaldığın yerden devam, canlıda otomatik yeniden bağlanma ve `.ts`→`.m3u8` yedeği, Xtream EPG (Şimdi/Sonra), Android TV kumanda desteği.

## Derleme
Android Studio ile aç ve Run, ya da:

    ./gradlew assembleDebug

APK: `app/build/outputs/apk/debug/app-debug.apk` (JDK 17). GitHub'a yüklersen `.github/workflows/android.yml` APK'yı otomatik derler.

> Uygulama yalnızca yasal olarak erişim hakkın olan yayınlar içindir.
