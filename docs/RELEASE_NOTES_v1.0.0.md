# ReadMC v1.0.0 — İlk Kararlı Sürüm

**ReadMC**, tamamen çevrimdışı çalışan, gizlilik ve güncelleme veri kalıcılığı odaklı Android **yerel sesli kitap oynatıcısı ve e-kitap okuyucusudur** (`minSdk 26` / Android 8.0+, `targetSdk 35`).

> **Kullanım Amacı ve İçerik Bildirimi:** ReadMC yalnızca bir **oynatıcı (player) ve okuyucu** aracıdır. APK içerisinde hiçbir kitap, ses dosyası veya telifli içerik bulunmaz; tüm dosyalar kullanıcı tarafından kendi cihazından seçilerek eklenir.

## Öne Çıkanlar
- **Klasör Bazlı Sesli Kitap Kütüphanesi:** `Klasörler → Klasör İçindeki Kitaplar → Kitabın Ses Parçaları` hiyerarşisi. Her klasör kendi kitap sırasını ve kaldığı oynatma konumunu diğer klasörlerden bağımsız korur.
- **Media3 (ExoPlayer) Oynatma Motoru:** Çok parçalı kitap desteği, sürükle-bırak canlı playlist sıralama, `0.5x–3.0x` hız, `10/15/30 sn` atlama, uyku zamanlayıcısı (`5–60 dk` ve `Kitap bitince`), yer imleri, kilit ekranı ve bildirim medya kontrolleri.
- **E-Kitap Okuyucu:** `EPUB`, `PDF` (platform `PdfRenderer`) ve `TXT` desteği; 4 okuma teması (`Gece Yeşili`, `Siyah`, `Sepya`, `Beyaz`), gömülü `Inter` ve `Merriweather` yazı tipleri, içindekiler ve yer imleri.
- **Veri Kalıcılığı ve Yedekleme:** Sürüm yükseltmede açık Room migration + otomatik ön-yedekleme, ayrıca Ayarlar üzerinden JSON kitaplık yedekleme / geri yükleme ve eksik dosyaları yeniden bağlama.
- **Sıfır Ağ ve En Az Yetki:** `INTERNET` izni yok, otomatik dosya taraması yok; yalnızca kullanıcının SAF ile seçtiği dosyalara salt-okunur erişim.

## Kurulum & Doğrulama
1. Aşağıdaki `ReadMC-v1.0.0-release.apk` dosyasını indirip Android cihazınıza kurun.
2. İsteğe bağlı olarak kurulumdan önce doğrulayın:
   - **APK SHA-256:** `FF1509F80C4BDD542C199503D00456031E37194B93A8E5BCCCEA45CBD736A1ED`
   - **İmza Sertifikası SHA-256:** `C0:99:FB:53:C7:25:41:00:D0:98:88:A9:E9:91:A0:33:7E:2E:52:DE:79:8D:8C:DB:E4:3F:81:5B:4A:DD:47:12`
   - **İzin Denetimi:** `aapt2 dump permissions ReadMC-v1.0.0-release.apk`

> **Veri Uyarısı:** Uygulamayı kaldırırsanız uygulama içi kayıtlarınız silinir. Yeni sürüm APK'yı doğrudan eskisinin üzerine kurduğunuzda kitaplığınız, sıralamalarınız ve kaldığınız yerler korunur.
