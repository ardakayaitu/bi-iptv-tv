# Bi'IPTV (Android TV)

Android TV ve Google TV (TCL, Sony, Xiaomi, Nvidia Shield vb.) cihazlar için **Jetpack Compose** ve **Media3 ExoPlayer** ile geliştirilmiş, kumanda odaklı **Xtream Codes / IPTV** oynatıcı.

## Özellikler

- **Canlı TV & EPG:** Kategori filtreleme, favoriler, arama ve kısa yayın akışı (EPG) önizlemesi.
- **Film (VOD) & Dizi Arşivi:** Çoklu dil/kalite sürüm gruplama ve detay ekranında sürüm seçici.
- **IMDb Puanları & Sıralama:** Xtream puanları + ücretsiz Cinemeta önbelleklemesi ile kategori içinde **IMDb ↓** sıralama.
- **Gelişmiş Oynatıcı (Media3 ExoPlayer):**
  - Ses kanalı ve gömülü altyazı seçimi
  - **Stremio (ücretsiz & API anahtarsız)** Türkçe online altyazı arama ve yükleme (`CP1254 → UTF-8` Türkçe karakter desteği)
  - Altyazı gecikme (senkron) ve boyut ayarı
  - **Etkileşimli süre çubuğu:** Kumandayla hızlanan sarma ve fare/dokunmatik ile tıklayıp sürükleme
  - Dizilerde **Netflix tarzı 5 saniye animasyonlu Sonraki Bölüm** otomatik geçişi
- **Son İzlenenler:** Kaldığın yerden devam etme ve kumandada OK tuşuna basılı tutarak açılan seçenek/silme menüsü.
- **QR Kod ile Hızlı Kurulum:** Telefonunuzdan yerel ağdaki kurulum sayfasını (`http://<tv-ip>:8899`) açarak kumandayla şifre yazmadan Xtream aboneliğinizi ekleyin.
- **Uygulama İçi Güncelleme:** GitHub Releases üzerinden tek tuşla yeni sürüm kontrolü, indirme ve kurulum.

## Kurulum

1. [Releases](https://github.com/ardakayaitu/bi-iptv-tv/releases/latest) sayfasından en güncel `.apk` dosyasını indirin.
2. TV'ye USB/dosya yöneticisi ile veya ADB üzerinden yükleyin:
   ```powershell
   adb install -r BiIPTV_vX.Y.Z.apk
   ```
3. Sonraki güncellemeler için TV'de **Ayarlar & QR → Kontrol Et → İndir ve Kur** adımlarını kullanabilirsiniz.

> Kaynak bilgileriniz (sunucu adresi, kullanıcı adı, şifre), favorileriniz ve izleme geçmişiniz yalnızca TV'nizin yerel veritabanında saklanır.

## Geliştirme ve Derleme

Gereksinimler: **JDK 17** ve **Android SDK (API 35)**

```powershell
.\gradlew.bat assembleDebug
```

## Yasal Uyarı

Bi'IPTV yalnızca bir medya oynatıcıdır. Herhangi bir canlı yayın, film, dizi veya medya içeriği barındırmaz, satmaz veya sağlamaz. Uygulamayı kullanan kişiler kendi yasal Xtream / IPTV aboneliklerini ekler.
