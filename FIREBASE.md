# Firebase kurulumu (arkadaş sıralaması)

Arkadaş sıralaması Firebase'i kullanır: Google ile giriş (Authentication) ve veritabanı (Firestore).
Ücretsiz Spark planı bu uygulama için fazlasıyla yeter, kredi kartı gerekmez.

`app/google-services.json` yoksa uygulama yine derlenir ve çalışır; sadece Arkadaşlar
sekmesindeki çevrimiçi sıralama kapalı olur. Paylaşım kartı her durumda çalışır.

## 1. Proje

1. <https://console.firebase.google.com> → **Proje oluştur**.
2. Ad: `Cami Defteri`. Google Analytics: kapalı. **Proje oluştur**.

## 2. Android uygulaması

1. Proje ana sayfasında Android simgesi (**Uygulama ekle → Android**).
2. Android paket adı: `com.camidefteri.app`
3. Uygulama takma adı: `Cami Defteri`
4. Hata ayıklama imzalama sertifikası SHA-1:
   `EB:E6:B9:29:5C:A9:74:82:64:0A:77:CE:90:35:50:59:04:E7:6D:39`
5. **Uygulamayı kaydet**. Yapılandırma dosyasını bu adımda indirmene gerek yok; adım 3'ten sonra indireceğiz.
   Kalan "SDK ekle" adımlarını **İleri** ile geç (kodda hazır).

İsteğe bağlı: **Proje ayarları → Uygulamalarınız → Parmak izi ekle** ile SHA-256 da eklenebilir:
`35:82:9B:8A:4C:97:F9:06:9B:C9:88:73:1B:98:68:FD:23:D0:F5:F8:CF:47:7E:E6:54:32:FA:1C:E8:3A:FC:98`

## 3. Google ile giriş

1. Sol menü **Derleme → Authentication → Başlayın**.
2. **Oturum açma yöntemi** sekmesi → **Google** → **Etkinleştir**.
3. Proje destek e-postasını seç → **Kaydet**.

## 4. Veritabanı

1. Sol menü **Derleme → Firestore Database → Veritabanı oluştur**.
2. Konum: `europe-west3 (Frankfurt)` (Türkiye'ye yakın; sonradan değiştirilemez).
3. **Üretim modunda başlat** → **Oluştur**.
4. **Kurallar** sekmesine geç, oradaki her şeyi sil, bu depodaki
   [`firebase/firestore.rules`](firebase/firestore.rules) dosyasının içeriğini yapıştır → **Yayınla**.

## 5. Yapılandırma dosyası

1. Sol üstte dişli → **Proje ayarları** → **Uygulamalarınız** → Cami Defteri (Android).
2. **google-services.json** indir. (Google girişini açtıktan sonra indirilmeli: dosyada giriş için gereken
   "web client" kimliği ancak o zaman bulunur.)
3. Dosyayı `app/google-services.json` olarak projeye koy (ya da geliştiriciye gönder).

Bu dosya gizli değildir: Firebase'e göre uygulamanın içinde zaten bulunur, güvenliği
Firestore kuralları sağlar. Bu yüzden depoya eklenebilir.

## Neler saklanıyor

- `users/{uid}`: takma ad, arkadaş kodu ve sayılar (cami, Meşhur 50, ilçe, rozet, bu ay).
- `users/{uid}/friends/{uid}`: arkadaşlık (iki taraf için de yazılır).
- `codes/{KOD}`: arkadaş kodundan kullanıcıya.

Ziyaret edilen camiler, saatler, konum, notlar ve fotoğraflar sunucuya **gönderilmez**.
Kurallar kullanıcıların listelenmesini yasaklar; biri ancak kodunu bildiği kişiyi ekleyebilir.
"Hesabı sil" sunucudaki her şeyi ve Google girişini siler; telefondaki defter kalır.

## Play Store'a çıkarken

- Yayın sürümü ayrı ve gizli bir imza anahtarıyla imzalanır; onun SHA-1'i de Firebase'e eklenir.
- Play Store hesap açan uygulamalardan bir gizlilik politikası ve hesap silme yolu ister
  (hesap silme uygulamada var).
