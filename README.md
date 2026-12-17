# Cami Defteri 🕌

Collect the mosques of Istanbul. Every mosque is a pin on the map. Check in when you
visit or pray there, complete districts, and unlock achievements.
The app is available in Turkish and English.

## Features (v1.2)

- **Map** of Istanbul mosques. Uses free OpenStreetMap data with OpenFreeMap vector tiles, so no API key is needed.
  - Pins are clustered, and their colour shows status: grey = not visited, green = visited, gold = prayed. Famous mosques have larger pins.
  - Filters: all / not visited / collected. A "my location" button centres the map on you.
  - **Goal counter** (top left): tap it to choose what you're collecting. Choices: Meşhur 50 (default), İstanbul'un İncileri (10), Mimar Sinan, Selâtin, any district, or all of Istanbul. The choice is remembered.
- **Find mosques**: search by name or district, sorted nearest first, with an "only not visited" filter.
- **Mosque details**: history, year and architect for curated mosques, today's prayer times, check-in history and a directions button.
- **Check-ins**:
  - *Ziyaret / Visit* and *Namaz kıldım / I prayed here*. These are GPS-verified when you're within 100 m (allowing for up to 50 m of GPS error). The prayer is detected from the time (Sabah, Öğle, Cuma, İkindi, Akşam, Yatsı).
  - *Manual check-in*: if GPS can't confirm the visit (too far, no signal, no permission), you can check in manually.
  - *Past visit*: an earlier visit with a date you pick.
  - Manual check-ins and past visits fill the collection but don't count toward achievements.
  - Check-ins can be deleted. Achievements you already unlocked stay unlocked.
- **Photos and notes** for each mosque. Take a photo or pick one from the gallery. Photos are stored privately and downscaled.
- **Friends**: a share card (an image of your numbers for WhatsApp or Instagram; works offline) and a friends leaderboard (Google sign-in, friend codes; total, this week, this month, Famous 50, districts), friend notifications (new badges, a friend passing you; checked on the phone every few hours) and shared goals (a district, the Famous 50 or N mosques, together, within a time limit). Only check-ins made at the mosque count, and only a summary is uploaded. The leaderboard needs Firebase: see [FIREBASE.md](FIREBASE.md).
- **Cloud backup** (optional): check-ins, notes and badges in the user's Google account (Firestore, readable only by them; no positions, no photos). Each sync merges the cloud copy first, so two phones converge, deletions included.
- **Backup**: export or import a JSON file with check-ins, notes, achievements and the downloaded mosque list, so a restore works offline. Photos are not included.
- **Collection**: overall %, special collections (famous, Mimar Sinan, selâtin) and progress for each of the 39 districts.
- **Achievements** (defined as data in `assets/achievements.json`):
  - totals: 1 / 10 / 50 / 100 / 500 / 1000
  - Pearls of Istanbul (all 10 famous mosques), Sinan's works, selâtin mosques
  - Fatih Fatihi, plus an automatic "District complete" badge for every district
  - two continents in one day
  - Fajr in 10 mosques, 20 Friday prayers, five prayers in five mosques in one day, Tarawih in 30 mosques during Ramadan
  - weekly streaks
- **Prayer times** are calculated offline with Adhan, using Diyanet-like parameters.
- **Language**: system / Türkçe / English, switchable in Settings.

## Data

The app ships with `assets/osm_mosques.json`: all 2,772 named mosques in Istanbul from OpenStreetMap (taken 16 Dec 2026, about 65 KB compressed), so the first launch needs no download. "Update from OpenStreetMap" in Settings refreshes it. Without the bundled file, the app loads in two stages:
1. **Nearby first**: the mosques within 3 km of you. This takes seconds, and the map centres on you.
2. **All of Istanbul in the background**, in one query that takes the server a few minutes. (v0.4 tried one query per district; that was far slower in practice and was reverted.)
   - Before each attempt the app asks the server's `/api/status` when its next query slot opens, and waits for it.
   - This runs as a WorkManager job, so it continues if the app is closed, waits for a connection, and retries with backoff.
   - While retries remain, the app shows a calm "retrying automatically" note instead of an error.

The data comes from the OpenStreetMap Overpass API. It merges them with the curated list in
`app/src/main/assets/seed_mosques.json`, which holds the **Meşhur 50**: the 50 best-known mosques, with history. Curated mosques keep stable ids, so refreshing the data never breaks your
check-ins. When an app update adds curated mosques, existing data is merged and check-ins move along.

To improve the data:
- Add or fix mosques on [openstreetmap.org](https://www.openstreetmap.org). Use `amenity=place_of_worship` + `religion=muslim` + `name`.
- Add curated details (year, architect, description, tags) in `seed_mosques.json`.

## Build

Requirements: JDK 17+ and the Android SDK (platform 35). Android Studio has both.

```bash
./gradlew assembleDebug        # APKs → app/build/outputs/apk/debug/ (arm64-v8a fits most phones; universal works everywhere)
./gradlew testDebugUnitTest    # unit + Robolectric tests (parser, merger, achievements, DB migration, repository, backup)
```

Stack: Kotlin, Jetpack Compose (Material 3), Room, MapLibre Android, Fused Location, Adhan,
OkHttp and kotlinx.serialization.

## Project layout

```
app/src/main/
├── assets/                 seed_mosques.json, achievements.json
├── java/com/camidefteri/app/
│   ├── data/               Room DB, Overpass client, merger, repository, location
│   ├── domain/             prayer times, achievement engine, models
│   └── ui/                 map, detail, collection, achievements, settings
└── res/values(-tr)/        English / Turkish strings
```

## Data model and future sync

The app is local-only for now and keeps the path open for accounts and sync:
- Every check-in and photo has a random `uid`.
- Deletions are soft (`deletedAt`), so a future sync can propagate them.
- Mosques carry a `city` field (currently always `istanbul`), so more cities can be added without a schema change.
- Database migrations are tested (`MigrationTest`).

## Roadmap

- **Next**
  - district overlay on the map (colour by % complete)
  - prayer-time notifications
  - Qibla compass
- **Later**
  - account and cloud backup/sync
  - friends and leaderboards
  - suggested walking routes (Sinan route, Historic Peninsula)
  - Kandil-night badges
  - more cities: Bursa, Edirne, Konya
- **Release**
  - App Bundle for Play (per-CPU APKs are already set up)
  - signing
  - Play Store listing

## Data licence

Mosque locations and names © OpenStreetMap contributors, available under the Open Database Licence (ODbL).

## Release

Play Store steps, signing keys and listing texts: [RELEASE.md](RELEASE.md), [store/listing.md](store/listing.md), [PRIVACY.md](PRIVACY.md).
