# Release & Keystore Management — ReadMC

## KRİTİK UYARI: İmza Anahtarı (Keystore) Kalıcılığı

ReadMC kullanıcıları yeni APK sürümlerini mevcut uygulamanın **üstüne** (`adb install -r` veya elle kurulum) kurar. Android, paket imzası değişirse güncellemeyi **reddeder**; kullanıcının eski uygulamayı kaldırması gerekir ve **tüm kitaplığı, sıralamaları ve kaldığı yerler silinir**.

Bu nedenle:
1. İlk sürümde üretilen release keystore **ASLA kaybedilmemeli** ve **ASLA değiştirilmemelidir**.
2. Keystore dosyası, parolalar ve alias bilgileri **ASLA GitHub deposuna, README'ye veya kaynak koduna konmamalıdır**.
3. Keystore dosyasını (`readmc-release.jks`) şifreli bir bulut kasasında / çevrimdışı yedek sürücüde, parolaları ise ayrı bir parola yöneticisinde saklayın.

---

## Yerel Derleme Yapılandırması (Repo Dışı)

Gradle release imzalaması iki yöntemden birini kullanır:

1. **Ortam değişkenleri (CI / GitHub Actions Secrets için önerilen):**
   - `READMC_KEYSTORE_PATH`
   - `READMC_KEYSTORE_PASSWORD`
   - `READMC_KEY_ALIAS`
   - `READMC_KEY_PASSWORD`
2. **Kullanıcı ev dizinindeki repo dışı dosya:**
   - `%USERPROFILE%\.readmc-keystore\keystore.properties` (`.gitignore` kapsamında değildir çünkü depo dışındadır).

---

## Sürüm Yükseltme Kuralları

Her yeni release öncesinde `app/build.gradle.kts` içinde:
- `applicationId` (`io.github.qwertyklave.readmc`) **SABİT** kalır.
- `versionCode` her sürümde kesinlikle **+1** (veya daha yüksek bir tam sayıya) artırılır.
- `versionName` SemVer (`MAJOR.MINOR.PATCH`) formatında güncellenir.
- Room şeması değiştiyse `app/schemas/` altına yeni şema dosyası eklenir, açık `Migration` yazılır ve `MigrationTestHelper` testi geçirilir.

---

## Release Doğrulama Komutları

```powershell
.\gradlew.bat clean :app:testDebugUnitTest :app:verifyNoDestructiveMigration :app:verifyNoNetworkLibraries :app:assembleRelease :app:verifyMergedManifestRelease
aapt2 dump permissions app\build\outputs\apk\release\app-release.apk
apksigner verify --verbose --print-certs app\build\outputs\apk\release\app-release.apk
```

---

## Güncellemede Veri Kalıcılığı Kabul Testi (`N -> N+1`)

1. Sürüm N (`versionCode = 1`) APK'sını cihaza kurun.
2. Birden fazla klasör oluşturun, sesli kitaplar (tekli ve çok parçalı) ekleyin, kitap sıralarını değiştirin ve farklı klasörlerde farklı dakikalarda durdurun.
3. E-kitap ekleyip belirli bir sayfada bırakın ve oynatma/okuyucu ayarlarını değiştirin.
4. Sürüm N+1 (`versionCode = 2`, aynı `applicationId`, aynı keystore) APK'sını üstüne kurun:
   ```powershell
   adb install -r ReadMC-v1.1.0-release.apk
   ```
5. Tüm klasörlerin, kitap sıralarının, bağımsız klasör konumlarının, e-kitap sayfalarının ve ayarların birebir korunduğunu doğrulayın.
