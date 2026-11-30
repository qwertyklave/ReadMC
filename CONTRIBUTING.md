# Katkıda Bulunma Rehberi (Contributing)

ReadMC deposunun `main` dalı korumalıdır; kimse doğrudan ana kodunuzu değiştiremez veya silemez. İyileştirme önermek veya geliştirme sürümü paylaşmak isteyen geliştiriciler şu adımları izler:

1. Sağ üstten depoyu kendi hesabınıza **Fork**'layın.
2. Kendi fork'unuzda yeni bir dal (branch) açın: `git checkout -b fix/ozellik-adi`
3. Değişikliklerinizi yapıp güvenlik ve test kapılarını çalıştırın:
   ```bash
   ./gradlew :app:testDebugUnitTest :app:verifyMergedManifestDebug :app:verifyNoDestructiveMigration :app:verifyNoNetworkLibraries
   ```
4. Değişikliklerinizi kendi fork'unuza gönderip **Pull Request (PR)** açın.
5. Yalnızca proje sahibinin (`qwertyklave`) inceleyip onayladığı PR'lar `main` dalına birleştirilir.

> **Not:** `INTERNET` izni, otomatik dosya taraması veya ağ kütüphanesi ekleyen değişiklikler güvenlik politikamız gereği kabul edilmez.
