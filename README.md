# Kaplan Player v6.10

Android (Java, Media3/ExoPlayer) IPTV oynatıcı. Xtream Codes API ve M3U/M3U8 destekler.

## Görünüm
- Açılışta **«KAPLAN PLAYER» banner'ı** (markalı gradyan + logo + animasyon); bu sırada liste arka planda önbellekten hazırlanır
- Yeni renk kimliği: koyu eflatun-siyah zemin + **amber (kaplan turuncusu)** vurgu; Canlı TV turuncu-kırmızı, Filmler mor-indigo, Diziler turkuaz
- Yenilenmiş uygulama ikonu

## Telefon ve TV (otomatik algılama)
- **Telefon / tablet:** dikey (portre) ve yatay kullanılır; sistemin otomatik döndürme ayarına uyar. Dikeyde ana ekran, liste, film detayı, giriş ve listeler ekranları dikeye uygun düzenlenir; kategoriler «☰ Kategoriler» penceresinden seçilir; Canlı TV'de üstte mini oynatıcı görünür
- **Android TV / Google TV:** uygulama TV'yi kendisi algılar ve hep **yatay** kalır (dikey yoktur)
- Oynatıcı her cihazda yatay açılır

## Android TV / Google TV
- TV başlatıcısında **afişli** (banner) giriş; kumanda ile tam gezinme: seçili öğe amber çerçeveyle belirir, TV kenar boşlukları (overscan) korunur
- **Canlı TV bölünmüş görünüm:** solda kategoriler, ortada kanal listesi, **köşede küçük oynatıcı** (önizleme + program bilgisi). Kanala OK = önizle, tekrar OK = tam ekran; tam ekrandan **Geri** ile bu görünüme dönülür ve yayın köşede sürer
- Geri tuşu: içerikte → kategori paneline, panelde → çıkış; oynatıcıda → önce denetimler gizlenir, sonra listeye dönülür
- Uzun OK = favori ekle/çıkar; CH+/CH-, sayı tuşları, D-pad ile kanal değiştirme

## Özellikler
- **Çoklu liste:** istediğin kadar Xtream / M3U listesi kaydet, tek dokunuşla geç
- **Ana ekran:** Canlı TV, Filmler, Diziler, Favoriler, Son izlenenler, Ara, Ayarlar, Listeler
- **Liste ekranı:** kategori paneli (arama + sayaç), kanal kartı / afiş ızgarası, sıralama, genel arama; 200 bin+ öğede bile akıcı (arka planda süzme)
- **Diziler:** sezon/bölüm, «izlendi» ve «kaldığın yer» işaretleri, otomatik sonraki bölüm
- **Oynatıcı:** EPG (Şimdi/Sonra + program rehberi), kanal/bölüm paneli, ses/altyazı/kalite, hız, uyku zamanlayıcı, ekran kilidi, hareketler (çift dokunuş, parlaklık, ses), **küçük pencere (PiP)**, kumanda/TV desteği, otomatik yeniden bağlanma
- **Ayarlar:** yetişkin içerik kilidi (PIN), açılışta otomatik oynat, kalite sınırı, canlı yayın biçimi (TS/HLS), oynatma tamponu
- **Film detay sayfası:** afiş, özet, oyuncu/yönetmen, yıl, süre, puan; Oynat / Devam et / Baştan / Favori / Fragman (Xtream)
- **Yedekleme:** Ayarlar'dan listeler, favoriler, son izlenenler, kaldığın yerler ve ayarlar tek dosyaya; telefon değişince geri yüklenir
- **Film/dizi oynatıcı:** hızlı sarma (anahtar kare), ayarlanabilir sarma adımı (10/15/30/60 sn), art arda dokunuşla ve **yana kaydırarak** sarma, **«Girişi atla» / «Sonraki bölüm»** düğmesi, **harici altyazı dosyası (.srt/.vtt/.ass)** ve altyazı boyutu, **yalnızca ses modu**
- **Telefonla gir:** TV'de adres+kod gösterilir; telefonun tarayıcısından Xtream/M3U bilgileri gönderilir (aynı Wi-Fi)
- **Son kanala dön** (kumandada LAST tuşu / oynatıcıda düğme), **açılış sayfası** seçimi, çevrimdışı göstergesi, her ekran için sıralamayı hatırlama
- Favoriler, devam et, kaydedilen listeyle anında açılış (önbellek)

## Derleme
Android Studio ile aç ve Run, ya da:

    ./gradlew assembleDebug

APK: `app/build/outputs/apk/debug/app-debug.apk` (JDK 17). GitHub'a yüklersen `.github/workflows/android.yml` APK'yı otomatik derler.

Değişiklik geçmişi ve doğrulama notları: `KONTROL_RAPORU.md`

> Uygulama yalnızca yasal olarak erişim hakkın olan yayınlar içindir.
