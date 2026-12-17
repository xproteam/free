# IPTV Oynatıcı (OutOfMemoryError Çözümlü)

Bu proje, büyük Xtream VOD (`get_vod_streams`) JSON yanıtlarında oluşan `java.lang.OutOfMemoryError` hatasını önlemek için `InputStream` + `android.util.JsonReader` tabanlı akış (streaming) okuma yapısıyla güncellenmiştir.

## Dosya Yapısı
- `build.gradle`, `gradle.properties`, `settings.gradle`: Proje kök Gradle ayarları
- `.gitignore`: Android Studio ve derleme çıktıları için ignore dosyası
- `app/build.gradle`: Uygulama modülü Gradle yapılandırması
- `app/src/main/java/com/iptv/oynatici/VodMovie.java`: Hafif film veri modeli
- `app/src/main/java/com/iptv/oynatici/XtreamVodLoader.java`: Akış (streaming) JSON okuyucu
- `app/src/main/java/com/iptv/oynatici/MainActivity.java`: Arka plan thread'inde güvenli yükleme örneği
- `.github/workflows/android.yml`: GitHub Actions ile otomatik APK derleme iş akışı
