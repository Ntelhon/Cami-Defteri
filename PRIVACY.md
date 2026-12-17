# Cami Defteri – Gizlilik Politikası / Privacy Policy

Son güncelleme / Last updated: 18 Aralık 2026 / 18 December 2026

[Türkçe](#türkçe) · [English](#english)

---

## Türkçe

Cami Defteri, İstanbul'daki camileri ziyaret edip işaretlediğin kişisel bir deftertir. Verilerinin
çoğu yalnızca telefonunda kalır.

### Telefonda kalan veriler
- **Ziyaretlerin**: hangi camiye ne zaman gittiğin, notların, fotoğrafların ve kazandığın rozetler.
  Bunlar telefonunda saklanır. Bulut yedeği açmadıkça hiçbir sunucuya gönderilmez.
- **Konumun**: Konum izni verirsen, bir camide olduğunu doğrulamak ve haritada yakındaki camileri
  göstermek için kullanılır. Konumun telefonda işlenir, saklanmaz ve sunucuya gönderilmez.
- **Yedek dosyası**: "Yedeği dışa aktar" ile oluşan dosya senin seçtiğin yere kaydedilir; uygulama
  onu kimseye göndermez.

### Arkadaş sıralaması (isteğe bağlı)
Arkadaşlarınla karşılaştırmak için Google ile giriş yaparsan:
- **Google hesabı**: Giriş, Google Firebase Authentication ile yapılır. Firebase, hesabını tanımak
  için e-posta adresini, adını ve bir kullanıcı kimliğini saklar. Bu bilgiler diğer kullanıcılara
  gösterilmez.
- **Herkese görünen özet**: takma adın (varsayılan olarak adının ilk kelimesi, değiştirebilirsin),
  arkadaş kodun ve sayıların (camide doğrulanan cami sayısı, Meşhur 50 ilerlemesi, tamamlanan
  ilçe sayısı, rozet sayısı, bu ayki cami sayısı). Bu özet Google Firebase Firestore'da saklanır
  ve yalnızca kodunu bilen, giriş yapmış kullanıcılar tarafından görülebilir.
- **Arkadaş listen**: kimi arkadaş olarak eklediğin.
- **Gruplar**: Bir gruba katılırsan grubun adı, kodu ve üye listesi saklanır; grubun üyeleri
  takma adını ve yukarıdaki sayıları görür. Gruptan ayrılınca listeden çıkarsın.
- **Ortak hedefler**: Bir ortak hedefe katılırsan, hedef süresince camide doğrulanmış girişlerin
  arasından hedefe uyan camilerin listesi (ne zaman ya da nerede olduğun değil) hedefin
  üyeleriyle paylaşılır. Hedeften ayrılınca bu liste silinir.
- **Arkadaş bildirimleri**: Açarsan uygulama birkaç saatte bir arkadaşlarının sayılarına bakar ve
  telefonunda bildirim gösterir. Bunun için ek veri gönderilmez.

Hangi camiye ne zaman gittiğin, konumun, notların ve fotoğrafların sıralama için **gönderilmez**.

### Bulut yedek (isteğe bağlı, varsayılan olarak kapalı)
Ayarlar'da "Google hesabıma yedekle"yi açarsan, defterinin bir kopyası Google Firebase
Firestore'da saklanır: hangi camiye ne zaman gittiğin (giriş türü ve vakit dahil), notların,
rozetlerin ve bunların ilgili olduğu camilerin adı ve konumu. **Girişlerin GPS konumu ve
fotoğrafların yedeğe dahil değildir.** Kopyayı yalnızca sen, kendi hesabınla okuyabilirsin;
diğer kullanıcılar ve arkadaşların göremez. Yedeği kapatmak kopyayı silmez; hesabı silmek siler.

### Hesabı ve verileri silme
- Uygulamada **Arkadaşlar → Hesabı sil**: takma adın, arkadaş kodun, arkadaş listen, grup üyeliklerin, sayıların,
  bulut yedeğin, ortak hedeflerdeki katkın ve Google girişin sunucudan hemen silinir. Telefondaki defterin olduğu gibi kalır.
- Uygulamaya erişemiyorsan silme isteğini aşağıdaki iletişim yolundan gönderebilirsin; 30 gün
  içinde silinir.
- Uygulamayı kaldırmak telefondaki tüm verileri siler.

### Diğer hizmetler
- **Harita**: Harita karoları OpenFreeMap'ten yüklenir. Bu sunucu, her istekte olduğu gibi IP
  adresini ve haritada baktığın bölgeyi görür.
- **Cami verisi**: "OpenStreetMap'ten güncelle" OpenStreetMap Overpass sunucularına istek gönderir.
  Bu istek konumunu içermez. (Uygulama İstanbul'un tüm camilerini zaten içinde taşır.)
- Uygulamada reklam, analiz ya da izleme aracı yoktur. Veriler satılmaz ve paylaşılmaz.

### Çocuklar
Uygulama 13 yaşından küçük çocuklara yönelik değildir. Arkadaş sıralaması için Google hesabı gerekir.

### İletişim
Soruların ve silme isteklerin için: <https://github.com/Ntelhon/Cami-Defteri/issues>

---

## English

Cami Defteri is a personal notebook of the mosques you visit in Istanbul. Most of your data never
leaves your phone.

### Data that stays on your phone
- **Your visits**: which mosque you visited and when, your notes, photos and badges. Stored on your
  phone and never sent to a server unless you turn on cloud backup.
- **Your location**: If you allow location access, it is used to confirm that you are at a mosque
  and to show mosques near you. It is processed on the phone, not stored and not sent to a server.
- **Backup file**: "Export backup" saves a file where you choose; the app never sends it anywhere.

### Friends leaderboard (optional)
If you sign in with Google to compare with friends:
- **Google account**: Sign-in uses Google Firebase Authentication, which stores your email address,
  name and a user ID to recognise your account. These are not shown to other users.
- **Public summary**: your nickname (by default the first word of your name; you can change it),
  your friend code and your numbers (mosques verified at the mosque, Famous 50 progress, districts
  complete, badges, mosques this month). Stored in Google Firebase Firestore and visible only to
  signed-in users who know your code.
- **Your friend list**: whom you added as a friend.
- **Groups**: If you join a group, its name, code and member list are stored; the group's members
  see your nickname and the numbers above. Leaving the group removes you from the list.
- **Shared goals**: If you join a shared goal, the list of mosques that count for it (from your
  check-ins verified at the mosque during the goal; not when or where you were) is shared with the
  goal's members. Leaving the goal deletes it.
- **Friend notifications**: If you turn them on, the app checks your friends' numbers every few
  hours and shows notifications on your phone. No extra data is sent for this.

Which mosques you visited and when, your location, notes and photos are **not** sent for the leaderboard.

### Cloud backup (optional, off by default)
If you turn on "Back up to my Google account" in Settings, a copy of your notebook is stored in
Google Firebase Firestore: which mosques you visited and when (including check-in type and prayer),
your notes, badges, and the names and positions of those mosques. **The GPS position of your
check-ins and your photos are not included.** Only you can read the copy with your own account;
other users and friends cannot. Turning the backup off does not delete the copy; deleting your
account does.

### Deleting your account and data
- In the app, **Friends → Delete account** immediately deletes your nickname, friend code, friend
  list, group memberships, numbers, cloud backup, shared goal contributions and Google sign-in from the server. Your notebook on the phone stays.
- If you can't use the app, send a deletion request through the contact below; it is handled
  within 30 days.
- Uninstalling the app deletes all data on the phone.

### Other services
- **Map**: Map tiles load from OpenFreeMap, which, like any web server, sees your IP address and the
  map area you view.
- **Mosque data**: "Update from OpenStreetMap" sends a request to OpenStreetMap Overpass servers.
  It does not include your location. (The app already ships all of Istanbul's mosques.)
- The app has no ads, analytics or tracking. Data is not sold or shared.

### Children
The app is not directed at children under 13. The friends leaderboard requires a Google account.

### Contact
Questions and deletion requests: <https://github.com/Ntelhon/Cami-Defteri/issues>
