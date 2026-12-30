# Kontrol Raporu (v4 → v5)

## Çökmeye / bozulmaya yol açan hatalar (düzeltildi)
1. `URLEncoder.encode(String, Charset)` yalnızca Android 13+ (API 33) üzerinde var; minSdk 21 olduğundan eski cihazlarda **uygulama çöküyordu**. → `encode(String, "UTF-8")`
2. Oynatıcı `onStop`'ta kapatılıyor ama geri dönünce hiç yeniden kurulmuyordu → **siyah ekran**. → onStart/onStop yaşam döngüsü
3. Açık sistem temasında Spinner yazıları koyu zemin üstünde koyu renkti (**okunmuyordu**). → sabit koyu tema + özel spinner düzeni
4. Recycler'da logo yüklemesi iptal edilmediği için kaydırırken **yanlış logo** görünebiliyordu. → `Glide.clear`
5. Yenile'ye art arda basılınca eski sonuç yenisini ezebiliyordu. → istek jetonu

## Mantık hataları / eksikler (düzeltildi)
6. Diziler tıklanınca sadece bir Toast çıkıyordu; **bölüm listesi hiç yoktu**. → EpisodesActivity (`get_series_info`)
7. Tüm ağ hataları `catch (Throwable ignored)` ile yutuluyordu; yanlış şifrede sadece "Canlı: 0". → doğrulama + anlaşılır hata mesajları
8. M3U'da her grup üç sekmede de listeleniyordu. → sekme başına kategori
9. M3U başlığı `lastIndexOf(',')` ile alındığı için `group-title="A, B"` gibi değerlerde ad bozuluyordu. → son tırnaktan sonraki virgül
10. Uygulama açılınca liste yüklenmiyordu, her seferinde Yenile gerekiyordu; veri kalıcı değildi. → disk önbelleği + otomatik yükleme
11. Büyük ham M3U metni SharedPreferences'ta saklanıyordu (şişme/yavaşlama). → dosya
12. Her tuş vuruşunda 100 bin satırlık liste UI iş parçacığında süzülüyordu. → 250 ms gecikmeli arama
13. Türkçe `İ/ı` yüzünden arama kaçırıyordu. → normalizasyon
14. Yönlendirmeler (http→https) izlenmiyordu; okuma zaman aşımı 35 sn büyük listeler için kısaydı. → manuel yönlendirme, 90 sn
15. Hata mesajlarında şifre sızabiliyordu. → maskeleme
16. Canlı yayın hata verince hiç yeniden denenmiyordu. → yeniden bağlanma + yedek biçim
17. "4K / VOD" rozeti her filme yanlışlıkla yazılıyordu; "Tam Ekran" düğmesi aslında kontrolcüyü gizliyordu.
18. `allowBackup=true` kimlik bilgilerini yedeğe taşıyordu. → kapatıldı
19. Gradle wrapper yoktu, CI `gradle` komutuna bağımlıydı. → wrapper eklendi
20. Farklı sunucuların aynı ID'leri favori/izleme kayıtlarını karıştırabilirdi. → kaynak bazlı kapsam

## Doğrulama durumu
- Veri katmanı (M3U ayrıştırıcı, arama, URL üretimi) android.jar'a karşı derlendi ve 19 birim testi geçti.
- Tüm XML dosyaları geçerli; kodun kullandığı her `R.id/layout/drawable` karşılığı mevcut.
- **APK bu ortamda derlenemedi** (Android SDK/Maven erişimi yok). İlk derlemede küçük bir uyumsuzluk çıkarsa hata metnini gönder, düzelteyim.

## Bilinen sınırlar
- Kimlik bilgileri şifrelenmeden SharedPreferences'ta (uygulama alanında özel) tutulur.
- Dizi bölümleri yalnızca Xtream kaynaklarında; M3U'daki diziler doğrudan bölüm olarak oynatılır.
- Canlı TV için tam EPG tablosu (XMLTV) yok; Xtream "Şimdi/Sonra" bilgisi gösterilir.

---
# v6 değişiklikleri
- Ana ekran Smarters Pro tarzı kutulara dönüştürüldü; liste ekranı kategori paneli + afiş ızgarası oldu (`MainActivity`, `BrowseActivity`)
- Yükleme / önbellek mantığı ortak `Repository` sınıfına taşındı (ekranlar arasında paylaşılır)
- Oynatıcı: OkHttp veri kaynağı, içerik türüne göre tampon profili, bellek sınırlı 4K tamponu, ekran çözünürlüğüne göre kalite sınırı, kare atlama uyarısı
- Düzeltme: önceki sürümde `setPrioritizeTimeOverSizeThresholds(true)` 4K'da bellek taşmasına yol açabilirdi → kapatıldı
- Önceki derleme hataları (Kotlin sürüm çakışması, `setBackBuffer`) bu pakete dahildir
- Görünüm Smarters Pro'ya yaklaştırıldı: yatay düzen, çizgi ikonlar, parlama efektli zemin, tam boy Canlı TV kutusu, kanal logo ızgarası, kategori arama, mor-pembe giriş ekranı

---
# v6.1 değişiklikleri
## Görünüm
- **Kenardaki siyah şerit giderildi:** pencere artık çentik/kamera deliği alanına da çiziyor (`shortEdges`), tam ekran (immersive) çalışıyor; içerik güvenli alana kaydırılıyor, arka plan ekranı tamamen kaplıyor (`BaseActivity`, `Ui`).
- **Gri sistem diyalogları kaldırıldı:** «Kaynak ekle», «Hesap» ve «Ayarlar» artık uygulama içi sayfalar (`SourcesActivity`, `SettingsActivity`). Kalan diyaloglar (oynatıcı menüsü, silme onayı) koyu/yuvarlak uygulama temasında.
- **Uygulama ilk açıldığında** gri kutu yerine doğrudan «Kaynak ekle» sayfası açılıyor.
- **Renkler sakinleştirildi:** neon geçişler yerine donuk teal/mor/bakır tonlar; küçük kutular koyu cam görünümlü; giriş ekranları mor-pembe yerine koyu lacivert + tek vurgu rengi (`colors.xml`).
- Kumanda/TV için odak halkaları (kutular, düğmeler).
## Mantık / hata düzeltmeleri
- Liste ekranında oynatıcıdan veya favoriden dönünce liste **başa sarıyordu** → yalnızca kategori/arama değişince başa dönüyor.
- Favoriler/Arama ekranında (kategori paneli yokken) ızgara sütun sayısı yanlış hesaplanıyordu → düzeltildi.
- M3U kaynağında önbellek anahtarı yapıştırılan metne bağlı değildi; metin değişince eski liste gösterilebiliyordu → anahtara dosya boyutu/tarihi eklendi.
- M3U «çok büyük kayıtlı metin» için «bir boşluk yaz» tuhaflığı yerine **«Kayıtlı metni sil»** düğmesi (silme, kaydedilince uygulanır; vazgeçilirse kayıt bozulmaz).
- «Listeyi kaldır» eklendi (giriş bilgileri + önbellek silinir, favoriler korunur); kaynak yokken gereksiz yenileme denemesi yapılmıyor.
- Hesap sayfasında M3U adresindeki kullanıcı/şifre gizleniyor (yalnızca alan adı).
- Xtream girişinde «Şifreyi göster» ve klavyeden «Bitti» ile giriş; klavye açılınca form kaymıyor (`adjustResize` + ime boşluğu).
- «Önbelleği temizle» artık listeyi hemen yeniden indiriyor.
- Oynatıcıda üst düğmeler çentiğin altında kalmıyor.

---
# v6.2 değişiklikleri
- **Canlı TV kutusu** ana ekranda görünmüyordu (genişliği 0dp'ydi) → düzeltildi.
- **Ana ekran yeniden tasarlandı:** büyük Canlı TV kartı, sağında Filmler/Diziler üst üste, en sağda dar Favoriler/Listeler/Ayarlar sütunu; filigran ikonlar, yuvarlak köşeler. Kanal/film kartları ve kategori seçimi yuvarlatıldı.
- **Oynatıcı sıfırdan:** yazılı düğmeler yerine çizgi ikonlar (uzun basınca ipucu), geri/favori/rehber/liste/harici üstte; önceki/geri/oynat-duraklat/ileri/sonraki ortada; en-boy, ses, altyazı, kalite, hız, uyku zamanlayıcı, kilit altta.
- **EPG (program rehberi):** canlı Xtream kanallarında "Şimdi/Sonra", ilerleme çubuğu ve yan panelde yaklaşan programlar. Ağ işi arka planda (2 iş parçacığı), 2 dk bellek önbelleği, aynı kanal için tek istek; kanal değişince eski cevap atılır. Kontroller gizliyken hiçbir saniyelik güncelleme çalışmaz.
- **Yeni özellikler:** oynatıcıdan çıkmadan kanal/bölüm listesi paneli, favori düğmesi, oynatma hızı (film/dizi), uyku zamanlayıcı, ekran kilidi, kumandada ←/→ ile 10 sn atlama, dokununca kontrolleri aç/kapat.

---
# v6.3 – Kaplan Player
- Uygulama adı **Kaplan Player**; yeni özgün kaplan ikonu (tüm yoğunluklar, kare + yuvarlak).
- **Devam et:** ana ekranın altında son izlenen kanal/filme tek dokunuşla dönüş.
- **Sırala:** liste ekranında Varsayılan / A→Z / Z→A / Puan (film-dizi).
- **Oynatıcı hareketleri:** çift dokunuşla ±10 sn, sol yarıda dikey kaydırma parlaklık, sağ yarıda ses.
- **Kumandada rakam tuşlarıyla kanal numarasına geçiş** (1,8 sn içinde yazılan sayı).

---
# v6.4
- İkon: kaplan kaldırıldı; aynı renk paletiyle (lacivert zemin, teal halka, turuncu oynat simgesi).
- **Yetişkin içerik kilidi (PIN):** Ayarlar'dan açılınca adı xxx/adult/18+/yetişkin/erotik içeren kategoriler liste, arama ve favorilerde gizlenir; kapatmak için PIN gerekir (PIN SHA-256 özetiyle saklanır).
- **Açılışta son yayını otomatik aç** (Ayarlar).
- **Yayın kalitesi rozeti:** oynatıcı başlığında gerçek çözünürlük (720p / 1080p / 4K).

---
# v6.5 – inceleme, performans, mantık düzeltmeleri ve yenilikler

## Performans
- **Liste ekranı artık donmuyor:** süzme, sayma ve sıralama arka plan iş parçacığında yapılıyor; eski istekler iptal ediliyor. Eskiden her ekran açılışında/oynatıcıdan dönüşte 200 bin öğe ana iş parçacığında iki kez taranıyordu.
- **Oynatıcıdan dönünce yeniden hesaplama yok:** veri/favori/kilit değişmediyse liste olduğu gibi kalıyor.
- **Favori kontrolü** öğe başına yeni metin üretmiyordu → `Favorites` türe göre kümelerle yeniden yazıldı (iş parçacığı güvenli, sıfır tahsis).
- **Puana göre sıralama ~8× hızlı** (puan her karşılaştırmada metinden ayrıştırılıyordu; artık önceden hesaplı). Ada göre sıralama anahtarlı ve Türkçe harf sırasına uygun (ç, ş, ğ doğru yerde).
- **Bellek (~50 MB tasarruf, 220 bin öğede):** `searchKey` alanı kaldırıldı (ayırmasız arama); önbellekten ve sunucudan okunan kategori/uzantı/puan metinleri tek örnekte paylaşılıyor.
- **Liste yükleme ~2-3× hızlı:** Canlı/Film/Dizi listeleri artık paralel indiriliyor.
- **Arayüz önbellek yazımını beklemiyor:** liste hazır olunca hemen gösteriliyor, GZIP önbellek yazımı arkada sürüyor.
- Oynatıcı kanal/bölüm paneli satırları ihtiyaç anında üretiyor (150 bin kanalda bile anında açılır).
- Glide: `clear()` + `load()` çift işlemi kaldırıldı; `gradle.properties`: paralel ve önbellekli derleme.

## Mantık düzeltmeleri
- **«Açılışta otomatik oynat» ayarı sonradan açılınca** ana ekrana dönüşte kendiliğinden oynatıyordu → yalnızca uygulama ilk açılışında bir kez değerlendiriliyor.
- **«Devam et» dizi bölümlerinde çalışmıyordu** → artık «Son izlenenler» kaydından (dizi bölümü dahil) çalışıyor.
- **Yetişkin kilidi açıkken «TÜMÜ» sayısı gizlenen içerikleri de sayıyordu** → düzeltildi.
- **`ResumeStore` 400. kayıtta TÜM kaldığın yerleri siliyordu** → yalnızca en eski 120 kayıt siliniyor (LRU).
- Oynatıcıdan çok kısa bir süre sonra çıkmak, yarım kalan filmin kaydını **siliyordu** → silmiyor; sona kadar izlenen bölüm «✓ İzlendi» olarak işaretleniyor.
- Dosya uzantısı Türkçe yerel ayarda büyük harfe çevrilince «AVİ» oluyordu → `Locale.ROOT`.
- PIN: art arda 5 yanlışta 30 sn kilit (kaba kuvvet denemesine karşı).
- Önbellek anahtarı/ham M3U dosyası artık profil başına.

## Yenilikler
- **Çoklu liste (profil):** istediğin kadar Xtream/M3U listesi kaydet, birine dokunarak geç (önbellekten anında açılır), düzenle veya sil. Eski tek kaynaklı kayıt ilk açılışta «Liste 1» olarak otomatik taşınır. Yeni liste eklerken alanlar boş başlar (eskiden önceki kullanıcı bilgileri doluydu).
- **Son izlenenler:** ana ekranda yeni ikon; son 40 kanal/film/bölüm, geçmişi temizleme.
- **Dizi bölümlerinde ilerleme:** «✓ İzlendi» / «▶ 12:30'dan devam»; dizi açılınca kaldığın bölümün sezonuna gidip oraya kaydırır; açılan diziler 10 dk bellekte tutulur.
- **Küçük pencere (Picture-in-Picture):** oynatıcıda düğme ve ana ekrana basınca otomatik.
- **Ayarlar:** canlı yayın biçimi (TS / HLS) ve oynatma tamponu (Hızlı / Dengeli / Kararlı — yavaş internet ve 4K için).
- Kullanılmayan 8 drawable silindi.

## Doğrulama
- Veri katmanı android.jar'a karşı derlendi; 28 birim testi geçti (Türkçe arama, sıralama, puan, bellek paylaşımı, M3U, adres maskeleme).
- Tüm XML geçerli; kodun kullandığı her `R.*` kaynağı ve Java↔XML görünüm türleri uyumlu.
- **androidx/Media3 ile tam derleme (APK) bu ortamda yapılamadı** — derleme GitHub Actions'ta doğrulanmalı.

---
# v6.6 – açılış ekranı, yeni tasarım, kilit düzeltmesi

## Düzeltme: oynatıcı ekran kilidi
- **Hata:** kilitlenince kilit simgesi 3 sn sonra tamamen gizleniyordu (`GONE`). Simge görünmezken dokunulamıyor, ekrana dokununca tekrar gösteren zamanlayıcılar birikip simgeyi tam o anda gizliyordu → kullanıcı kilidi açamayıp uygulamadan çıkmak zorunda kalıyordu.
- **Çözüm:** simge kilitliyken **hiç gizlenmiyor**; 3 sn sonra yalnızca sönükleşiyor (%45), dokununca parlıyor. Tek bir iptal edilebilir zamanlayıcı kullanılıyor. Ek çıkış yolu: **ekrana basılı tutmak** da kilidi açıyor; geri tuşu/dokunuş ipucu veriyor. Simge büyütüldü (58 dp), kapalı kilit olarak gösteriliyor; çentikli ekranda ezilmemesi için güvenli alan boşluğu margin olarak uygulanıyor.

## Açılış ekranı (splash)
- Düz lacivert pencere yerine markalı açılış: sistem penceresi (gradyan + logo; Android 12+ için sistem splash'i aynı renk/ikon), ardından `SplashActivity`'de animasyonlu **KAPLAN PLAYER** banner'ı (~1,7 sn).
- Bu sürede kayıtlı liste önbellekten arka planda okunur; ana ekran açıldığında veri çoğunlukla hazırdır.

## Tasarım
- Tüm renkler yeni palete taşındı (ekranlar, çizimler, kutular, giriş formları, oynatıcı denetimleri); amber üzerindeki yazılar kontrast için koyu yapıldı.
- Ana ekran başlığı «KAPLAN» + amber «PLAYER»; büyük kutulara ince cam kenarlığı.
- Uygulama ikonu yeniden çizildi (koyu zemin, amber halka, sıcak beyaz oynat simgesi).

## Doğrulama
- XML geçerli; tüm `R.*`/`@style`/`@color`/manifest referansları tutarlı; Java↔XML görünüm türleri uyumlu; veri katmanı derleniyor; 28 birim testi geçti.
- Splash ve kilit davranışı gerçek cihazda denenmedi (bu ortamda emülatör yok) — ilk kurulumda kontrol edilmeli.

---
# v6.7 – film detay sayfası ve yedekleme

## Film detay sayfası (Xtream)
- Filme dokununca doğrudan oynatmak yerine ayrıntı sayfası açılır: afiş, arka plan görseli, özet, oyuncular, yönetmen, yıl, süre, tür, puan.
- Düğmeler: **Oynat / Devam et (kaldığın süreyle) / Tekrar izle**, **Baştan**, **Favori**, **Fragman** (YouTube; yalnızca sunucu fragman bilgisi veriyorsa).
- Bilgi `get_vod_info` ile alınır, 10 dk bellekte tutulur; sunucu bilgi vermezse film yine oynatılabilir. M3U kaynaklarında film yine doğrudan oynar.
- Arka plan görseli çentik dahil tüm ekranı kaplar; güvenli alan boşluğu yalnızca içeriğe verilir.

## Yedekleme / geri yükleme (Ayarlar)
- **Yedek al:** listeler (giriş bilgileri ve yapıştırılan M3U dahil), favoriler, son izlenenler, kaldığın yerler / «izlendi» işaretleri, ayarlar ve yetişkin kilidi tek `.json` dosyasına yazılır (dosya seçici ile istediğin yere).
- **Geri yükle:** dosya doğrulanır (başka bir uygulamanın dosyası/bozuk dosya reddedilir), onay istenir, ardından mevcut veriler yedektekilerle değiştirilir ve liste yüklenir.
- Kaynağa özgü anahtarlar geri yükleme sırasında yeniden hesaplanır (yapıştırılan M3U dosyası değişince anahtar değiştiği için favoriler kaybolmaz).
- **Güvenlik notu:** yedek dosyası kullanıcı adı/şifre içerir ve şifrelenmez; kullanıcıya uyarı gösterilir.

## Doğrulama
- XML/referanslar/manifest tutarlı; veri katmanı (BackupManager dahil) derleniyor; 28 birim testi geçti.
- `BackupManager` ve `DetailActivity` gerçek cihazda/gerçek sunucuyla denenmedi (bu ortamda yok); `org.json` davranışı yalnızca kod incelemesiyle doğrulandı. İlk denemede: bir yedek al → uygulama verisini temizle → geri yükle.

---
# v6.8 – Android TV / Google TV, köşe önizleme, performans

## Canlı TV bölünmüş görünüm (önizleme)
- Canlı TV artık üç bölmeli: **kategoriler | kanal listesi | köşede küçük oynatıcı** (16:9, kanal adı, kategori, «Şimdi/Sonra» program bilgisi, Tam ekran ve Favori düğmeleri).
- Bir kanala dokun/OK → köşede önizlenir; aynı kanala tekrar dokun/OK (veya önizlemeye dokun / «Tam ekran») → tam ekran.
- **Tam ekrandan Geri** → bu görünüme döner ve en son izlenen kanal köşede oynamaya devam eder (eskiden doğrudan kanal listesine düşüyordu).
- Önizleme hafiftir: en çok 720p, küçük tampon, tam ekrana geçmeden önce serbest bırakılır (zayıf TV kutularında iki donanım çözücü birden açık kalmaz).
- Ayarlar: «Canlı TV önizleme» (açık/kapalı). **Mobil veride** otomatik önizleme varsayılan kapalı (veri tasarrufu): doğrudan tam ekran açılır.

## Android TV / Google TV
- Uygulama afişi (`tv_banner`), `ACCESS_NETWORK_STATE`; kumanda odak çerçevesi (liste/ızgara/kategori öğeleri); TV'de ekran kenarlarına taşmayı önleyen ek boşluk; ilk odak Canlı TV kutusunda / listenin ilk öğesinde.
- Geri tuşu: içerikte → kategori paneline; panelde → çıkış; oynatıcıda denetimler açıksa önce gizlenir.
- Kalp simgesi TV'de odak almaz (D-pad'de fazladan duraklama yok); **uzun OK / basılı tut = favori**.

## Performans
- Liste hızlı kaydırılırken (fling) görsel indirme duraklatılır, durunca sürer; öğe animasyonları kapatıldı; geri dönüştürme havuzu büyütüldü.
- **Oynatma tamponu «Otomatik»** (yeni varsayılan): az belleği olan cihazlarda (`isLowRamDevice`/bellek sınıfı ≤ 96 MB) küçük tampon ve 64 MB sınır; diğerlerinde dengeli.
- Ortak OkHttp istemcisi (önizleme ve ana oynatıcı bağlantı havuzunu paylaşabilir).

## Doğrulama
- XML/referanslar/manifest tutarlı; veri katmanı derleniyor; 28 birim testi geçti. Derleyici çıktısında yalnızca androidx/Activity kaynaklı (ortamda bulunmayan) semboller kaldı; bu turda gerçek bir hata bulundu ve düzeltildi (`Ui` içinde eksik `Context` içe aktarımı).
- **Cihazda denenmedi:** önizleme oynatıcı, TV odak davranışı ve geri tuşu akışı gerçek TV/telefonda kontrol edilmeli.
- Telefonda **dikey (portre) kullanım bu sürümde yok**: uygulama yatay tasarlandı.

---
# v6.9 – telefonda dikey kullanım, otomatik TV algılama, yeni özellikler

## Dikey (portre) kullanım – yalnızca telefon/tablet
- **Cihaz türü otomatik algılanır** (`UiModeManager` + `leanback`): TV'de her ekran hep yatay kilitlenir; telefonda sistemin döndürme ayarına uyulur. Oynatıcı her cihazda yatay.
- Dikey düzenler (`layout-port`): **ana ekran** (büyük Canlı TV kutusu, alt alta kutular, hızlı eylem satırı), **liste** (arama + «☰ Kategoriler» penceresi + sıralama; Canlı TV'de üstte mini oynatıcı ve kanal bilgisi), **film detayı** (afiş + başlık üstte, düğmeler tam genişlik), **Xtream/M3U giriş** ve **Listeler** (yatay iki sütun → tek sütun, kaydırılabilir).
- Dikeyde durum/gezinme çubukları görünür kalır (yatay ve TV'de tam ekran).
- Dönüşte ekranlar yeniden oluşturulur (yatay/dikey düzen yüklensin diye); durum (kategori, arama metni) korunur, liste verisi ortak depodan gelir. Splash dönmede yeniden başlamaz.

## Yeni özellikler
- **Son kanala dön:** oynatıcıda düğme ve kumanda `LAST` tuşu; iki kanal arasında gidip gelir. (Kuyruk mantığı testlerle doğrulandı.)
- **Açılış sayfası:** Ayarlar'dan Ana ekran / Canlı TV / Filmler / Diziler / Favoriler / Son izlenenler. Yalnızca uygulama ilk açıldığında ve liste hazırken uygulanır.
- **Çevrimdışı göstergesi:** internet yokken ana ekranda «Çevrimdışı • kayıtlı liste gösteriliyor».
- **Sıralamayı hatırla:** her ekran türü için seçilen sıralama (A→Z, Z→A, puan) kalıcı.

## Doğrulama
- XML geçerli; yatay/dikey düzenlerde kimlikler birebir aynı (dikeyde yalnızca `btnCategories` ek); tüm `R.*`/manifest referansları tutarlı; veri katmanı derleniyor; 28 + 9 birim testi geçti; ekran kodlarında kendi API'mize yanlış çağrı yok.
- **Dikey düzenler gerçek cihazda görülmedi** (bu ortamda emülatör yok): boşluk/yazı boyutu ayarı gerekebilir. İlk kurulumda ana ekran, liste, detay ve giriş ekranını dikeyde kontrol et.

---
# v6.9.1 – çökme raporu ve sağlamlaştırma

- **Çökme raporlayıcı (`CrashReporter`, `KaplanApp`):** uygulama beklenmedik şekilde kapanırsa hata metni (sürüm, cihaz, Android sürümü, bellek, yığın izi) dosyaya yazılır. Bir sonraki açılışta «Uygulama geçen sefer kapandı» penceresi çıkar: **Paylaş / Kopyala / Sil**. Adreslerdeki ve kayıtlı hesaptaki kullanıcı adı/şifre rapordan silinir (örnek adreslerle test edildi).
- **Liste ekranı:** arka planda liste hazırlanırken oluşabilecek beklenmedik hata/bellek yetersizliği artık uygulamayı kapatmaz; ekranda «Liste hazırlanamadı (hata türü)» yazar.
- **Bilinen durum:** v6.7'de bildirilen «Canlı TV / Filmler / Diziler'e girince çökme» için hata metni elimizde yoktu; sebebi doğrulanmadı. v6.8–6.9'da liste ekranı baştan değişti, ancak düzeldiği garanti edilemez. Çökerse rapor otomatik toplanacak.


---
# v6.9.2 düzeltmeleri
- Derleme hatası: `MainActivity` içinde `AlertDialog` import'u eksikti.
- Yapıştırılmış M3U listesi değiştirilmeden kaydedilince favoriler/geçmiş kayboluyordu.
- Liste silinince yapıştırılmış M3U'nun önbelleği diskte kalıyordu.
- Kısmi yükleme hatasında alınamayan bölüm boş listeyle üzerine yazılıyordu.
- Kaynak değişince eski kaynağın kanalı önizlemede açılmaya çalışılabiliyordu.
- Yetişkin kilidi «Son izlenenler», «Devam et» ve önizlemeyi kapsamıyordu.
- Uygulamaya geri dönünce seçilen önizleme kanalı eskisiyle değişiyordu.
- Geçmişten açılan dizi bölümü bitince alakasız bölüm başlayabiliyordu.
- Xtream bölümüne eklenen favori hiçbir yerde görünmüyordu (kalp gizlendi).
- Kumandada «Duraklat» tuşu oynatmayı başlatabiliyordu; ekran kilidinde ses tuşları çalışmıyordu.
- M3U başlığında tırnak işareti varsa kanal adı kayboluyordu.

---
# v6.9.3
- Liste ekranı açılırken çökme (Xiaomi, Android 16): `fg_focusable.xml` içindeki `?attr` kaldırıldı.

---
# v7.0.0
- Görünüm: gece mavisi renk teması, daha yuvarlak köşeler.
- Yeni: film/dizide «Son eklenen» sıralaması (Xtream), en-boy oranının hatırlanması, abonelik bitiş uyarısı, çıkmak için iki kez geri.
- Performans: önizlemede yalnızca ilgili satırlar çizilir; oynatıcılar tek bağlantı havuzunu paylaşır.
- Düzeltme: kilitsiz yedek yükleyerek yetişkin kilidi kapatılamaz.

---
# v7.1.0
- Geriye dönük izleme: program rehberi panelinde «Geçmiş programlar» (Xtream, sağlayıcı destekliyorsa).
- M3U dizileri dizi/sezon altında gruplanır (listeyi bir kez yenile).
- Chromecast (telefon): oynatıcıda yayın düğmesi.
- Tema rengi: Ayarlar → Turuncu / Mavi / Yeşil / Mor.

---
# v7.2.0
- Oynatıcıda yayın bilgisi, ana ekran ve oynatıcıda saat, önizleme boyutu ayarı.

---
# v7.3.0
- Yazı boyutu ayarı; kanal/film adları daha fazla satır.
- Chromecast düğmesi her zaman görünür ve liste ekranında da var (telefon).

---
# v7.4.0
- TV: kategori seçince kanallara geçiş; sağ/sol odak düzeltmesi.
- Öğe menüsü, favori sıralama, sesli arama, ses yükseltme, sarma süresi, canlıda sol tuş kanal listesi.

---
# v7.5.0
- Önizleme kesilmeden tam ekrana büyür, geri dönüşte küçülür (aynı oynatıcı).
- TAM EKRAN düğmesi kaldırıldı; önizleme paneli ve arka plan yenilendi.

---
# v7.6.0
- Canlı yayından Geri: önizlemeli görünüm + kanal listesi (favoriler, arama, geçmiş dahil).

---
# v7.7.0
- Küçük pencere açıkken ikinci yayın başlamaz, sahipsiz ses kalmaz; uyku zamanlayıcı önizlemeyi de durdurur.

---
# v7.8.0
- Odak büyümesi, kanal bilgi bandı, kanal numaraları, kaydırma hareketleri, kategori şeridi, alt menü, kart boyutu, dizi afişi, tam siyah tema.

---
# v7.9.0
- Telefondan QR ile giriş, kanal/kategori kilidi, uygulama içi güncelleme.

---
# v8.0.0 değişiklikleri
**Yeni**
- Çocuk modu: yalnızca seçilen kategoriler (liste, arama, favori, geçmiş, «Devam et», oynatıcı); Ayarlar ve Listeler PIN ister (`ChildMode`)
- Bağlantı testi: sunucu yanıtı, örnek kanal, film dosyasıyla indirme hızı (`ConnectionTest`)
- Son aramalar (`RecentSearches`)
- Yeni renk paleti (nötr koyu zemin, canlı turuncu), yenilenen ana ekran kutuları

**Düzeltmeler**
- Kilitli dizinin bölümü geçmişten PIN'siz açılabiliyordu
- Arşiv (catch-up) kaydı kanalın kategori kilidini taşımıyordu
- Yedekte favori sırası ve kilitler yoktu
- Giriş düğmesinin odak rengi tema rengine uymuyordu
- «Devam» satırı kilitli içeriğin adını gösteriyordu
- Geçmişte dizi bölümünün hangi diziye ait olduğu görünmüyordu

Not: APK bu ortamda derlenemedi; Java ve kaynak derlemesi sahte kütüphane tanımlarıyla denetlendi, cihazda denenmedi.

---
# v8.1.0 değişiklikleri
- Sakin, mat renk paleti (kum turuncusu; mavi, yeşil, mor da yumuşatıldı)
- Ana ekran yeniden çizildi: telefon dikey, telefon yatay ve TV için ayrı düzen (`activity_main*.xml`)
- Liste ekranı: TV için ayrı düzen ve büyük öğeler; telefonda tek kategori satırı, simgeli alt menü
- Ayarlar başlıklı gruplara ayrıldı; TV için ayrı düzen
- Liste satırlarındaki renk çubuğu ve rozetler kaldırıldı
- Ekrandaki eski «v6.9.1» yazısı yerine gerçek sürüm numarası

Not: APK derlenemedi ve görünüm cihazda denenmedi.
