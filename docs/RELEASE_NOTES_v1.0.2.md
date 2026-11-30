# ReadMC v1.0.2 Sürüm Notları

## Öne Çıkan Düzeltmeler

1. **Tamamen Yerel Jetpack Compose EPUB Motoru (Sıfır WebView):**
   - `android.webkit.WebView` ve Chromium renderer bileşeni uygulamadan tamamen kaldırıldı (`verifyNoWebViewUsage` Gradle güvenlik kapısı eklendi).
   - EPUB bölümleri doğrudan yerel Kotlin XHTML ayrıştırıcısı (`EpubComposeParser`) ile başlık, kalın/italik/altı çizili biçimlendirme, alıntı bloğu, listeler ve gömülü arşiv içi görsellerle (SVG kapaklar dahil) işlenir; One UI *"WebView güncellemeleri kaldırılsın mı?"* çökmeleri tamamen ortadan kalktı.
   - EPUB 2 OPF/NCX dosyalarındaki `&nbsp;`, `&mdash;` gibi adlandırılmış HTML karakter referansları DOCTYPE temizliğinden sonra güvenle çözümlenir.

2. **Çökme Korumalı PDF Motoru & Net Hata Yönetimi (`SafePdfReader`):**
   - Tüm yerel `PdfRenderer` / `ParcelFileDescriptor` işlemleri tek seri iş parçacığı (`Dispatchers.IO.limitedParallelism(1)`) üzerinde yürütülerek eşzamanlı açma/kapama kaynaklı native çökmeler önlendi.
   - Seek desteklemeyen SAF içerik akışları için önbellekte geçici dosya hazırlama desteği eklendi.
   - Okuyucu oturumu `EbooksViewModel` içine taşınarak Compose yeniden oluşumlarında `"The coroutine scope left the composition"` hatası engellendi; tüm `CancellationException` akışları denetlendi.

3. **Dikey Ortalanmış Sayfa Düzeni ve Çakışmasız Okuma Çubukları:**
   - Üst ve alt okuyucu çubukları açıkken ilk ve son satırların üzerinin kapanması giderildi.
   - Tek sayfa PDF modunda ve görsel kapaklarda sayfa hem barlar açıkken hem barlar gizliyken ekranın dikey ve yatay merkezine ortalandı.
   - Çift dokunma / iki parmak yakınlaştırma görünümü bar sınırları içinde temiz biçimde kırpılır; donanım ve sol üst Geri tuşu doğrudan E-Kitap sekmesine döner.

4. **Veri Kalıcılığı ve Canlı Emülatör Doğrulaması:**
   - Aynı release imzalama anahtarıyla (`versionCode = 3`, `io.github.qwertyklave.readmc`) imzalandı; `v1.0.1 -> v1.0.2` doğrudan üstüne kurulumda tüm klasörler, sesli kitaplar, e-kitaplar ve ilerleme durumları korunur.
   - Android 15 (API 35, `1080x2340`) canlı emülatörde `v1.0.1 -> v1.0.2` yükseltme, sesli kitap oynatma, PDF/EPUB/TXT okuyucu ve zero-error `logcat` testleriyle doğrulandı.

## APK Doğrulama Özeti
- **Dosya:** `ReadMC-v1.0.2-release.apk`
- **Dosya SHA-256:** `222431A058565D6F40101DC7EBE8F722AE06D049EEF6B6E8AD5CFDF3645D9E91`
- **İmza Sertifikası SHA-256:** `C0:99:FB:53:C7:25:41:00:D0:98:88:A9:E9:91:A0:33:7E:2E:52:DE:79:8D:8C:DB:E4:3F:81:5B:4A:DD:47:12`
