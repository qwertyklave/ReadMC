# Security Policy — ReadMC

## Güvenlik İlkeleri

ReadMC aşağıdaki değiştirilemez güvenlik garantilerini sağlar:

1. **İnternetsiz Çalışma:** Uygulama `INTERNET` ve `ACCESS_NETWORK_STATE` izinlerini talep etmez ve birleşmiş manifestte bulundurmaz.
2. **En Az Yetki & SAF:** Kullanıcı dosyalarına yalnızca Storage Access Framework üzerinden kullanıcının seçtiği tekil belgelerle salt-okunur erişilir.
3. **Bileşen Sertleştirme:** `allowBackup="false"`, `ContentProvider` / `FileProvider` yok, `PendingIntent` bayrakları `FLAG_IMMUTABLE`, `MainActivity` ve `MediaSessionService` dışında dışa açık bileşen yok.
4. **Güvenilmez Girdi Koruması:** EPUB (ZIP) dosyalarında zip-slip, zip-bomb ve XXE koruması; ağsız sertleştirilmiş okuyucu; PDF dosyalarında platform `PdfRenderer`; bozuk dosyalarda çökme olmadan hata yönetimi.
5. **Log Hijyeni:** Release derlemelerinde R8 ile `android.util.Log` çağrıları silinir; kullanıcı dosya yolları ve URI'ler loglanmaz.

## Güvenlik Açığı Bildirimi

Bir güvenlik açığı tespit ederseniz lütfen herkese açık issue açmak yerine GitHub Security Advisories üzerinden özel olarak bildirin.
