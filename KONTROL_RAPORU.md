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
