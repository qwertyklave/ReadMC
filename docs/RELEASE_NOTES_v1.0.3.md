# ReadMC v1.0.3 Sürüm Notları

## Öne Çıkan Yenilikler ve İyileştirmeler

1. **Bildirimlerde Kesintisiz Yumuşak Ses Kısma (Smooth Audio Ducking):**
   - Bildirim geldiğinde sesli kitabın aniden kesilmesine neden olan konuşma tipi sert duraklatma davranışı kaldırıldı (`ReadMcAudioFocusController`).
   - Artık bildirim geldiğinde kitap sesi kopmadan yumuşakça kısılır, bildirim bittiğinde ise kademeli olarak eski seviyesine yükselir.

2. **Telefon Çağrısı, Diğer Uygulamalar ve Araç Multimedya (Geri Vites / Bluetooth AVRCP) Uyumu:**
   - Gelen/aktif telefon çağrılarında (telefon sessiz veya titreşim modunda olsa bile ek izin gerektirmeyen `AudioManager` çağrı modu takibi dahil) ve geçici ses odağı kayıplarında kitap anında duraklatılır; çağrı veya uyarı bittiğinde **akıllı geri sarma** ile son cümleden yumuşak geçişle devam eder.
   - Başka bir medya/video uygulaması açıldığında (`AUDIOFOCUS_LOSS`) kitap arka planda konuşmaya devam etmez; anında durur ve konumu kaydeder.
   - Android 13–15 Mainline Bluetooth (`com.google.android.bluetooth`), Samsung Bluetooth/CarLink ve araç multimedya donanım tuşu (`LEGACY_CONTROLLER`) bağlantıları izin listesine eklendi; araç geri vitese geçtiğinde multimedya sisteminin gönderdiği Bluetooth duraklatma/devam ettirme komutları eksiksiz işlenir ve dönüşte akıllı geri sarma uygulanır.

3. **Kulaklık Dostu Güvenli Ses Güçlendirici (`%0` – `+%50`):**
   - Tam ekran oynatıcıda hız butonunun hemen yanına **Ses Güçlendir** (`Kapalı (%0)`, `+%10`, `+%20`, `+%30`, `+%40`, `+%50`) seçeneği eklendi.
   - Özel PCM ses işlemcisi (`SafeVolumeBoostAudioProcessor`) kısık sesli kitap kayıtlarını yükseltirken tepe noktalarını yumuşak sınırlayıcı (*C1 soft-knee tanh limiter*, `-0.26 dBFS` tavan) ile korur; seste çatlama/cızırtı oluşmaz ve kulaklık sürücülerine zarar vermez.

4. **%100 Veri Kalıcılığı ve Sıfır Ek İzin:**
   - Mevcut hiçbir özelliğe veya veritabanı şemasına dokunulmadı; `v1.0.2 -> v1.0.3` doğrudan üstüne kurulumda tüm klasörler, kitaplar, kaldığınız yerler ve ayarlar korunur.

## APK Doğrulama Özeti
- **Dosya:** `ReadMC-v1.0.3-release.apk`
- **Dosya SHA-256:** `80E6E2A57CA106D07EB8C5E51CDF38285CAD6947B95227F813281D9463217A16`
- **İmza Sertifikası SHA-256:** `C0:99:FB:53:C7:25:41:00:D0:98:88:A9:E9:91:A0:33:7E:2E:52:DE:79:8D:8C:DB:E4:3F:81:5B:4A:DD:47:12`
