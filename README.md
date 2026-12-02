# <img src="docs/screenshots/readmc-icon.svg" width="36" height="36" align="absmiddle" alt="ReadMC İkonu" /> ReadMC

Tamamen çevrimdışı çalışan, gizlilik ve veri kalıcılığı odaklı modern Android **yerel sesli kitap oynatıcısı** ve **e-kitap okuyucusu**.

> **Önemli Kullanım ve Telif Bildirimi:** ReadMC yalnızca bir **medya oynatıcı (player) ve okuyucu** uygulamasıdır. Uygulamanın ve APK dosyasının içinde **hiçbir sesli kitap, e-kitap, kapak görseli veya telifli içerik bulunmaz**. Tüm sesli kitaplar ve e-kitaplar (`MP3, M4A, M4B, EPUB, PDF, TXT` vb.) yalnızca kullanıcının kendi cihazındaki dosyalardan kendisi tarafından eklenir.

- **Paket Kimliği (`applicationId`):** `io.github.qwertyklave.readmc`
- **Minimum Android Sürümü:** Android 8.0 (API 26)
- **Hedef / Derleme SDK:** Android 15 (API 35)
- **Tasarım Sistemi:** Nocturne Audio & Reader (`#092328` zemin, `#12544F` yüzey, `#2A835F` ana vurgu, `#8BBB92` açık vurgu)
- **Gömülü Fontlar:** `Inter` ve `Merriweather` (OFL, APK içine gömülü; indirilebilir font yok)

---

## Ekran Görüntüleri (Nocturne Audio & Reader Tasarımı)

> **Not:** Aşağıdaki görseller yalnızca **arayüz tasarımını göstermek amacıyla hazırlanmış örnek ekran görüntüleridir**. Görsellerde yer alan kitap adları ve kapak tasarımları temsili örneklerdir; uygulamanın içinde yer almaz ve dağıtılmaz.

| Sesli Kitap Ana Ekranı (D1) | Klasör İçi Sıralama (D3) | Tam Ekran Oynatıcı (D5) | E-Kitap Kütüphanesi (D8) |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/d1-audiobooks-home.png" width="210" alt="Sesli Kitap Ana Ekranı" /> | <img src="docs/screenshots/d3-folder-detail.png" width="210" alt="Klasör İçi" /> | <img src="docs/screenshots/d5-full-player.png" width="210" alt="Tam Ekran Oynatıcı" /> | <img src="docs/screenshots/d8-ebooks.png" width="210" alt="E-Kitap Sekmesi" /> |

---

## Telefona Nasıl Kurulur? (Kullanıcılar İçin)

ReadMC Google Play'de değil, doğrudan **GitHub Releases** üzerinden imzalı APK olarak dağıtılır:

1. Her zaman **en güncel sürümü** indirmek için **[Son Sürüm (Latest Release)](https://github.com/qwertyklave/ReadMC/releases/latest)** sayfasına tıklayın (eski sürümler de sürüm geçmişi olarak [Releases](https://github.com/qwertyklave/ReadMC/releases) altında durur).
2. **Assets** altındaki **`ReadMC-v1.0.3-release.apk`** (veya en yeni sürüm APK) dosyasına dokunup telefonunuza indirin.
3. İndirilen `.apk` dosyasına dokunun. Android ilk kez GitHub/tarayıcı üzerinden kurulum yaparken *"Bu kaynaktan bilinmeyen uygulamalara izin ver"* uyarısı gösterirse izin verip **Yükle**'ye basın.
4. *(İsteğe bağlı)* Yeni bir sürüm çıktığında eski uygulamayı **silmeden** doğrudan yeni APK'yı üstüne kurun — tüm klasörleriniz, sıralamalarınız ve kaldığınız yerler korunur.

### Samsung "Otomatik Engelleyici" ve Google Play Protect Uyarıları

Uygulama Google Play dışından (GitHub Releases üzerinden) indirildiği için Samsung ve Android cihazlarda şu iki sistem uyarısı görülebilir:

- **Samsung Otomatik Engelleyici (Auto Blocker):** Samsung One UI, Play Store ve Galaxy Store dışındaki tüm APK kurulumlarını varsayılan olarak engeller. Bu, uygulamanın içinden aşılabilen bir şey değildir; telefonun kendi güvenlik ayarıdır. Kurulum için telefonunuzda **Ayarlar → Güvenlik ve gizlilik → Otomatik Engelleyici** seçeneğini geçici olarak kapatıp APK'yı kurabilir, kurulum bitince tekrar açabilirsiniz.
- **Google Play Protect ("Uygulamayı tarayayım mı?" / "Tanınmayan geliştirici"):** Play Store dışı imzalı bir uygulama ilk kez kurulurken Google Play Protect tarama önerebilir. **"Tara"** (veya *"Ayrıntılar → Yine de yükle"*) seçeneğine basarak güvenle kurabilirsiniz. İndirdiğiniz APK'yı kurmadan önce `aapt2 dump permissions` ve `apksigner verify` komutlarıyla kendiniz de doğrulayabilirsiniz.

---

## Öne Çıkan Özellikler

### Sesli Kitap Motoru (Media3 / ExoPlayer)
- **Klasör → Kitap → Ses Parçaları Hiyerarşisi:** Bütün sesli kitaplar mantıksal klasörler altında düzenlenir. Her klasör kendi kitap sırasını ve kaldığı oynatma konumunu diğer klasörlerden tamamen bağımsız olarak saklar.
- **Çok Parçalı Kitaplar:** SAF üzerinden seçilen birden fazla ses dosyası ayrı kitaplar olarak veya tek bir kitabın sıralı parçaları halinde birleştirilerek eklenebilir (`MP3, M4A, M4B, AAC, WAV, FLAC, OGG, OPUS`).
- **Canlı Sıralama:** Klasör içi kitap sırası sürükle-bırak ile değiştirilir, Room'da kalıcı tutulur ve çalma sırasında Media3 listesi pozisyon bozulmadan güncellenir.
- **Akıllı Pozisyon Kaydı & Kesintisiz Odak Yönetimi:** Bildirim geldiğinde sesi kesmeden yumuşakça kısar (smooth ducking) ve bildirim bitince kademeli artırır; telefon çağrısı, başka medya uygulaması veya araç Bluetooth (AVRCP) duraklatmalarında anında durur ve geri döndüğünde akıllı geri sarma ile kaldığınız cümleden devam eder.
- **Oynatma Kontrolleri & Güvenli Ses Güçlendirici:** `0.5x–3.0x` hız ayarı, kulaklık dostu soft-limiter korumalı `%10–%50` ses güçlendirici, `10/15/30 sn` geri/ileri sarma, `5/10/15/30/45/60 dk` ve `Kitap bitince` uyku zamanlayıcısı, yer imleri, kilit ekranı ve bildirim kontrolleri.

### E-Kitap Okuyucu
- **Desteklenen Formatlar:** `EPUB`, `PDF` (platform `PdfRenderer`), `TXT`.
- **Okuma Seçenekleri (`Aa`):** 4 tema (`Gece Yeşili #092328`, `Siyah #000000`, `Sepya`, `Beyaz`), `Sans (Inter)` / `Serif (Merriweather)`, yazı boyutu, satır aralığı, kenar boşluğu, parlaklık, sayfa sayfa veya sürekli kaydırma, içindekiler ve yer imleri.

---

## Güvenlik Modeli

ReadMC, kullanıcı dosyalarına erişen ve Google Play dışında GitHub Releases üzerinden dağıtılan bir uygulama olarak **en az yetki**, **sıfır ağ** ve **güvenilmez girdi koruması** ilkeleriyle geliştirilmiştir:

### 1. İzin Listesi (Tam ve Kapalı)
Uygulama yalnızca aşağıdaki 4 Android sistem iznini ister:
- `android.permission.FOREGROUND_SERVICE`
- `android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK`
- `android.permission.POST_NOTIFICATIONS`
- `android.permission.WAKE_LOCK`

Ek olarak, `androidx.core` tarafından Android 8–12 (API 26–32) cihazlarda uygulama-içi dinamik broadcast alıcılarını dış uygulamalardan korumak için yalnızca aynı imzaya açık (`protectionLevel="signature"`) özel izin tanımlanır:
- `io.github.qwertyklave.readmc.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`

`INTERNET`, `ACCESS_NETWORK_STATE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`, `READ_MEDIA_AUDIO`, `READ_MEDIA_IMAGES` izinleri **kesinlikle yoktur** ve `INTERNET` / `ACCESS_NETWORK_STATE` derleme sırasında `tools:node="remove"` + otomatik Gradle manifest denetimi (`verifyMergedManifestRelease`) ile engellenir.

### 2. Sıfır Ağ Garantisi
- Hiçbir sunucuya, analitik/telemetri servisine, reklam SDK'sına veya bulut veritabanına bağlanmaz.
- Ağ kodu içeren kütüphane (`OkHttp`, `Retrofit`, `Firebase`, `Coil-network` vb.) içermez (`verifyNoNetworkLibraries` kapısı ile denetlenir).
- `usesCleartextTraffic="false"` ve boş güven çapalı `network_security_config.xml` kullanır.

### 3. Dosya Erişim Modeli
- Yalnızca Android **Storage Access Framework (SAF)** sistem dosya seçicisi (`OpenMultipleDocuments`) ile kullanıcının açıkça seçtiği dosyalara okuma izni (`FLAG_GRANT_READ_URI_PERMISSION`) alır.
- Arka plan taraması veya klasör ağacı (`OpenDocumentTree`) izni kullanılmaz.
- Orijinal kullanıcı dosyaları hiçbir koşulda değiştirilmez veya silinmez.
- İsteğe bağlı *Uygulamaya Kopyala* modu ana thread dışında UUID hedefli dosya adıyla kopyalar (path traversal engelli).

### 4. Güvenilmez Dosya Koruması
- **EPUB (ZIP):** Zip-slip yol geçişi koruması, gerçek açılmış bayt sayımı ile zip-bomb sınırı, DTD/harici varlık kapalı XXE korumalı XML ayrıştırıcı; **WebView / tarayıcı motoru olmadan** tamamen yerel Jetpack Compose metin ve gömülü görsel ayrıştırıcısı (`EpubComposeParser`, `verifyNoWebViewUsage` kapısı ile denetlenir).
- **PDF & TXT:** Tek iş parçacığına serileştirilmiş çökme-korumalı platform `PdfRenderer` ve OOM korumalı sayfa bitmap önbelleği; boyut sınırlı TXT okuyucu.

---

## Güncellemede Veri Kalıcılığı

- Tüm release sürümleri aynı `applicationId` (`io.github.qwertyklave.readmc`) ve aynı release imzalama anahtarıyla üretilir.
- Room veritabanında `exportSchema=true` zorunludur (`app/schemas/` altında saklanır); `fallbackToDestructiveMigration` derleme kapısı (`verifyNoDestructiveMigration`) tarafından engellenir.
- Her migration öncesinde son 2 veritabanı anlık yedeği otomatik alınır ve hata durumunda sessiz sıfırlama yerine yedekten kurtarma yapılır.
- **Kullanıcı Kontrollü Yedek:** *Ayarlar → Kitaplığı Yedekle / Yedekten Geri Yükle / Eksik Dosyaları Yeniden Bağla* ile SAF üzerinden doğrulanmış JSON yedeği alınabilir.

> **Önemli Not:** Uygulamayı cihazdan **kaldırırsanız** uygulama içi kayıtlar silinir. Yeni sürüm APK'yı eskisinin **üstüne kurduğunuzda** tüm klasörler, kitap sıraları, kaldığınız yerler ve ayarlar korunur.

---

## Kurulum ve APK Doğrulama

[GitHub Releases](https://github.com/qwertyklave/ReadMC/releases) sayfasından `ReadMC-v1.0.3-release.apk` dosyasını indirip kurmadan önce izinlerini, dosya bütünlüğünü ve imzasını doğrulayabilirsiniz:

### İzin Kontrolü
```bash
aapt2 dump permissions ReadMC-v1.0.3-release.apk
```

### İmza Doğrulama
```bash
apksigner verify --verbose --print-certs ReadMC-v1.0.3-release.apk
```

Resmî ReadMC release imzası **SHA-256** sertifika parmak izi:
```text
C0:99:FB:53:C7:25:41:00:D0:98:88:A9:E9:91:A0:33:7E:2E:52:DE:79:8D:8C:DB:E4:3F:81:5B:4A:DD:47:12
```

`ReadMC-v1.0.3-release.apk` dosya **SHA-256** özeti:
```text
80E6E2A57CA106D07EB8C5E51CDF38285CAD6947B95227F813281D9463217A16
```

---

## Derleme ve Test Komutları

```bash
./gradlew :app:testDebugUnitTest :app:verifyMergedManifestDebug :app:verifyNoDestructiveMigration :app:verifyNoNetworkLibraries
```

Güvenlik ve sürüm süreci belgeleri için [SECURITY.md](SECURITY.md) ve [docs/RELEASE.md](docs/RELEASE.md) dosyalarına bakın.
