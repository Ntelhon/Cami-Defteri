# Google Play'e yayın

## İmza anahtarları

| Anahtar | Nerede | Ne için |
|---|---|---|
| Test (debug) | `app/debug.keystore` (depoda, gizli değil) | Test APK'ları ve `staging` |
| Yükleme (upload) | `release/upload-keystore.jks` + `release/keystore.properties` (**depoda değil**) | Play'e yüklenen AAB |
| Uygulama imzalama | Google'da (Play App Signing) | Kullanıcılara giden uygulama |

Yükleme anahtarını ve şifresini güvenli bir yerde sakla (şifre yöneticisi + yedek). Kaybolursa
Play Console → Uygulama bütünlüğü üzerinden yenisini isteyebilirsin; uygulama yine güncellenebilir.

Derleme makinesinde `release/` klasörü yoksa yayın paketi imzasız çıkar. Anahtarı
`release/upload-keystore.jks`, şifre dosyasını `release/keystore.properties` olarak koy:

```
storeFile=../release/upload-keystore.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

SHA-1 parmak izleri (Firebase → Proje ayarları → Android uygulaması → Parmak izi ekle):
- Test: `EB:E6:B9:29:5C:A9:74:82:64:0A:77:CE:90:35:50:59:04:E7:6D:39` (ekli)
- Yükleme: `0E:F7:D4:AA:97:D7:25:AF:C6:87:CD:70:2D:C2:96:C7:58:EA:2F:30`
- Uygulama imzalama: ilk yüklemeden sonra Play Console → **Test ve yayın → Uygulama bütünlüğü →
  Uygulama imzalama** sayfasında görünür. **Bunu eklemeden Play'den inen uygulamada Google ile
  giriş çalışmaz.**

## Derleme

```
./gradlew assembleStaging   # yayın sürümünün aynısı, test anahtarıyla: telefonda önce bunu dene
./gradlew bundleRelease     # Play'e yüklenecek: app/build/outputs/bundle/release/app-release.aab
```

Her yeni yüklemede `app/build.gradle.kts` içindeki `versionCode` bir artırılmalı.

## Play Console adımları

1. **Geliştirici hesabı**: <https://play.google.com/console> (bir kerelik 25 $, kimlik doğrulaması).
   Kişisel hesap seçersen yeni uygulamalar için **kapalı test** zorunlu: en az **12 test kullanıcısı**
   **14 gün** boyunca uygulamayı yüklü tutmalı, sonra üretime başvurulabilir.
2. **Uygulama oluştur**: ad "Cami Defteri: İstanbul Camileri", varsayılan dil Türkçe, Uygulama,
   Ücretsiz.
3. **Uygulamayı ayarla** listesi (metinler ve cevaplar `store/listing.md` içinde):
   gizlilik politikası, uygulama erişimi (giriş isteğe bağlı: "Tüm işlevler kısıtlama olmadan
   kullanılabilir" değil; sıralama Google girişi ister, test için talimat: "Arkadaşlar sekmesi →
   Google ile giriş yap, herhangi bir Google hesabı"), reklamlar (yok), içerik derecelendirmesi,
   hedef kitle (13+), veri güvenliği, devlet uygulaması (hayır), finansal özellikler (yok),
   sağlık (yok), mağaza kaydı (metinler, simge, tanıtım görseli, ekran görüntüleri).
4. **Test ve yayın → Test → Kapalı test**: bir kanal oluştur, test kullanıcılarının e-postalarını
   ya da bir Google Grubu ekle, `app-release.aab` yükle, sürüm notu yaz, incelemeye gönder.
5. İlk yüklemeden sonra **uygulama imzalama SHA-1**'ini Firebase'e ekle (yukarıda).
6. 14 gün sonra **Üretim** için başvur.
