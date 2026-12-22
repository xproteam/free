# Kaplan Player v6.7

Android (Java, Media3/ExoPlayer) IPTV oynatıcı. Xtream Codes API ve M3U/M3U8 destekler.

## Görünüm
- Açılışta **«KAPLAN PLAYER» banner'ı** (markalı gradyan + logo + animasyon); bu sırada liste arka planda önbellekten hazırlanır
- Yeni renk kimliği: koyu eflatun-siyah zemin + **amber (kaplan turuncusu)** vurgu; Canlı TV turuncu-kırmızı, Filmler mor-indigo, Diziler turkuaz
- Yenilenmiş uygulama ikonu

## Özellikler
- **Çoklu liste:** istediğin kadar Xtream / M3U listesi kaydet, tek dokunuşla geç
- **Ana ekran:** Canlı TV, Filmler, Diziler, Favoriler, Son izlenenler, Ara, Ayarlar, Listeler
- **Liste ekranı:** kategori paneli (arama + sayaç), kanal kartı / afiş ızgarası, sıralama, genel arama; 200 bin+ öğede bile akıcı (arka planda süzme)
- **Diziler:** sezon/bölüm, «izlendi» ve «kaldığın yer» işaretleri, otomatik sonraki bölüm
- **Oynatıcı:** EPG (Şimdi/Sonra + program rehberi), kanal/bölüm paneli, ses/altyazı/kalite, hız, uyku zamanlayıcı, ekran kilidi, hareketler (çift dokunuş, parlaklık, ses), **küçük pencere (PiP)**, kumanda/TV desteği, otomatik yeniden bağlanma
- **Ayarlar:** yetişkin içerik kilidi (PIN), açılışta otomatik oynat, kalite sınırı, canlı yayın biçimi (TS/HLS), oynatma tamponu
- **Film detay sayfası:** afiş, özet, oyuncu/yönetmen, yıl, süre, puan; Oynat / Devam et / Baştan / Favori / Fragman (Xtream)
- **Yedekleme:** Ayarlar'dan listeler, favoriler, son izlenenler, kaldığın yerler ve ayarlar tek dosyaya; telefon değişince geri yüklenir
- Favoriler, devam et, kaydedilen listeyle anında açılış (önbellek)

## Derleme
Android Studio ile aç ve Run, ya da:

    ./gradlew assembleDebug

APK: `app/build/outputs/apk/debug/app-debug.apk` (JDK 17). GitHub'a yüklersen `.github/workflows/android.yml` APK'yı otomatik derler.

Değişiklik geçmişi ve doğrulama notları: `KONTROL_RAPORU.md`

> Uygulama yalnızca yasal olarak erişim hakkın olan yayınlar içindir.
