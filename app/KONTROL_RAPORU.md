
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
# v6.5 – performans, kararlılık, yeni özellikler
## Performans
- Liste süzme/sıralama **arka plan iş parçacığında** (yüzbinlik listede yazı yazarken/kategori değiştirirken takılma yok); eski sonuç yeni sonucu ezmez.
- Kategori sayıları yalnızca veri değişince hesaplanıyor (her ekran dönüşünde 100 binlik tarama yok).
- Favori anahtarı her öğede bir kez hesaplanıyor (önceden her süzmede yeniden metin üretiliyordu); puan sıralaması sayısal alanla.
- Hızlı kaydırmada görsel indirme duraklatılıp durunca sürdürülüyor.
- Oynatıcı: IPTV .ts akışları için hızlı açılış ayarları (non-IDR / access-unit algılama), canlı için 3 tampon profili (Ayarlar).
## Mantık / kararlılık
- Canlı yayın 20 sn tamponda kalırsa **otomatik yeniden bağlanma**, olmazsa farklı biçim denemesi.
- Sunucu 408/429/5xx verirse (geçici meşgul) vazgeçmeden yeniden deneme.
- İzleme konumları: 400'ü aşınca **hepsi silinmiyor**, yalnızca en eskiler temizleniyor.
- Dizi bölüm ekranında sezon listesi iki kez yükleniyordu → düzeltildi.
- Favoriler iş parçacığı güvenli.
## Yeni özellikler
- **Küçük pencere (PiP):** düğmeyle veya ana ekrana basınca yayın küçük pencerede sürer (harici oynatıcıya geçerken devreye girmez).
- **Önceki kanala dön** düğmesi (kumandada 0 tuşu): iki kanal arasında gidip gelme.
- Ayarlar: **canlı yayın tamponu** (Hızlı / Dengeli / Kararlı) ve **bağlantı kimliği (User-Agent)** seçimi.
