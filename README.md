# Velora IPTV Pro v5.0

Android (Java, Media3/ExoPlayer) IPTV oynatıcı. Xtream Codes API ve M3U/M3U8 destekler.

## Özellikler
- Xtream girişi önce sunucuda **doğrulanır** (hatalı şifre, süresi dolmuş hesap açıkça bildirilir); hesap bitiş tarihi ve bağlantı sayısı gösterilir
- M3U URL veya ham metin; kategoriler Canlı / Film / Dizi sekmelerine ayrı ayrı dağıtılır
- **Diziler**: sezon seçimi, bölüm listesi, bölüm bitince otomatik sonraki bölüm
- **Favoriler** (yıldız), Türkçe karakterden bağımsız arama (`cocuk` → `Çocuk`)
- Açılışta **önbellekten anında** liste, 12 saatten eskiyse arka planda yenileme
- Oynatıcı: kanal değiştirme (◀ ▶, kumanda CH+/CH-, ↑/↓), ses/altyazı/kalite seçimi, en-boy modu, film/bölümde kaldığın yerden devam
- Canlıda otomatik yeniden bağlanma ve `.ts` → `.m3u8` yedek denemesi, Xtream EPG (Şimdi/Sonra)
- Android TV / kumanda desteği

## Derleme
Android Studio ile aç ve Run, ya da:

    ./gradlew assembleDebug

APK: `app/build/outputs/apk/debug/app-debug.apk`  (JDK 17 gerekir)

GitHub'a yüklersen `.github/workflows/android.yml` APK'yı otomatik derler.

> Uygulama yalnızca senin yasal olarak erişim hakkın olan yayınlar içindir.
