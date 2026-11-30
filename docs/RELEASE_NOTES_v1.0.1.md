# ReadMC v1.0.1 — E-Kitap Okuyucu ve EPUB İyileştirmeleri

> **Güncelleme Notu:** `v1.0.0` sürümünü cihazınızdan **silmeden** doğrudan `ReadMC-v1.0.1-release.apk` dosyasını üstüne kurabilirsiniz. Aynı `applicationId` ve aynı imza kullanıldığı için tüm sesli kitap klasörleriniz, sıralamalarınız, kaldığınız yerler, e-kitaplarınız ve ayarlarınız birebir korunur.

## Neler Düzeldi / Yenilendi?
- **EPUB Uyumluluğu:** Android ART üzerinde bazı EPUB2/EPUB3 dosyalarında görülen `This parser does not support specification "Unknown" version "0.0"` hatası düzeltildi; `<!ENTITY>` tabanlı XXE koruması korunarak tüm geçerli EPUB arşivlerinin açılması sağlandı.
- **EPUB Kapakları ve Kitap İçi Görseller:** EPUB ve PDF kitap kapakları içe aktarma sırasında (ve önceki sürümden yükseltilen kitaplarda otomatik olarak) çıkarılır; EPUB içindeki görseller ağ erişimi olmadan güvenle görüntülenir.
- **Geri Tuşu ve Sekme Koruma:** E-kitap okuyucuda telefonun geri tuşuna basıldığında veya sol üst geri okuna dokunulduğunda uygulamadan çıkmadan ya da Sesli Kitap sekmesine atlamadan doğrudan **E-Kitap** sekmesine dönülür.
- **Tam Ekran Okuma Modu:** Okuma ekranında metne/sayfaya dokunulduğunda üst ve alt araç çubukları gizlenir; tekrar dokunulduğunda geri gelir.
- **Parmakla Yakınlaştırma (Pinch-to-Zoom):** EPUB, PDF ve TXT okuyucuların tamamında iki parmakla yakınlaştırma/uzaklaştırma desteği eklendi.

## Doğrulama Bilgileri
- **APK SHA-256:** `463866430D627F458F0BBDEFC6FB40B63ED2487B14C4E882BD642882672B1084`
- **İmza Sertifikası SHA-256:** `C0:99:FB:53:C7:25:41:00:D0:98:88:A9:E9:91:A0:33:7E:2E:52:DE:79:8D:8C:DB:E4:3F:81:5B:4A:DD:47:12`
- **İzin Denetimi:** `aapt2 dump permissions ReadMC-v1.0.1-release.apk`
