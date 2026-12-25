# BandNav OSM — Navigasi OpenStreetMap untuk Huawei Band 6

Aplikasi Android **100% gratis, tanpa login, tanpa iklan, tanpa paywall, dan tanpa ketergantungan Google Play Services** yang mengirim navigasi turn-by-turn **OpenStreetMap** langsung ke **Huawei Band 6** (plus mode HUD layar penuh di HP!).

## Kenapa Desain Ini Khusus untuk Huawei Band 6?
Huawei Band 6 menjalankan **LiteOS** (bukan HarmonyOS Watch GT/Fit dengan AppGallery), sehingga **tidak memungkinkan** menginstall aplikasi pihak ketiga langsung ke gelang. Banyak app kompetitor hanya menargetkan Watch GT/Fit atau mengirim notifikasi standar yang sering diabaikan oleh Huawei Health.

**BandNav OSM** memaksimalkan seluruh kapabilitas Huawei Band 6 melalui:
1. **Dual-Channel Notification Engine**:
   - `nav_foreground_channel`: notifikasi hening `ongoing=true` untuk menjaga GPS tetap hidup saat layar HP mati.
   - `band6_alert_channel`: notifikasi `CATEGORY_MESSAGE`, `PRIORITY_HIGH`, **non-ongoing**, menggunakan teknik **cancel + jeda singkat + repost** agar Huawei Health selalu membangunkan layar dan menggetarkan pergelangan tangan di setiap checkpoint belokan.
2. **5 Preset Tampilan Layar AMOLED 194×368**:
   - **ASCII Aman** (`[KIRI] 120m`, `[KANAN] 50m`, `[BUNDARAN 2]`) — bebas karakter kotak `□` di semua firmware Band 6.
   - **Panah Unicode** (`← 120m KIRI`, `→ 50m KANAN`, `↻`, `★`).
   - **Ringkas Motor** — 1 lirikan super cepat saat berkendara.
   - **Lengkap + ETA** — jarak, instruksi jalan, sisa rute, ETA, arah kompas, & kecepatan.
   - **Template Kustom** — dukung token `{icon}`, `{uicon}`, `{action}`, `{dist}`, `{street}`, `{next}`, `{eta}`, `{rem}`, `{speed}`, `{limit}`, `{bearing}`, `{step}`.
3. **Live Huawei Band 6 Simulator** langsung di dalam aplikasi (proporsional 194×368).

## Fitur Lengkap vs `com.gnavigation.mobile`
- **Routing Multi-Provider OpenStreetMap**:
  - **Valhalla (`valhalla1.openstreetmap.de`)** dengan profil **Sepeda Motor (`motorcycle`) asli**, **Mobil**, **Sepeda**, **Jalan Kaki**, instruksi Bahasa Indonesia otomatis, opsi **Hindari Tol / Hindari Feri**, dan **rute alternatif**!
  - Fallback otomatis ke **OSRM (`router.project-osrm.org` / `routing.openstreetmap.de`)**.
  - Fallback **Kompas Lurus Offline** saat benar-benar tanpa sinyal.
- **Pencarian & Geocoding Bebas API Key**:
  - Autocomplete cepat via **Photon (Komoot OSM)** + fallback & reverse geocoding **Nominatim**.
  - Mendukung paste koordinat `lat, lon`, link `geo:`, atau **Share langsung link lokasi dari Google Maps** ke BandNav OSM!
- **4 Gaya Peta OpenStreetMap + Cache Offline**:
  - **Voyager**, **Malam AMOLED**, **OSM Standar**, **OpenTopoMap** + **tombol simpan area/rute offline** (cache 250 MB).
- **POI Terdekat (Overpass API)**:
  - SPBU, EV Charging, Parkir, Masjid, Bengkel, RS/Apotek, ATM/Bank, Makan/Toko. Ketuk pin langsung jadikan tujuan.
- **Peringatan Kecepatan & Kamera Kecepatan (OSM Overpass)**:
  - Mengambil tag `maxspeed`, `highway=speed_camera`, dan `enforcement=maxspeed` di koridor rute, lalu memperingatkan via Band 6 + suara + HUD.
- **Auto-Reroute & Panduan Suara (TTS `id-ID`)**:
  - Tetap jalan walau layar HP mati (Foreground Service + Partial WakeLock).
- **Impor & Ekspor GPX**:
  - Impor file `.gpx` untuk touring/sepeda dengan deteksi belokan otomatis dari sudut lintasan, dan ekspor riwayat trip ke `.gpx`.
- **Mode Simulasi / Demo Ride (`1× / 2× / 5× / 10×`)**:
  - Uji seluruh alur notifikasi Huawei Band 6 & suara langsung dari rumah sebelum berangkat!
- **Mode HUD Speedometer AMOLED + Mirror Mode**:
  - Untuk dipasang di windshield mobil atau stang motor.
- **Bridge Opsional (100% Lokal)**:
  - Teruskan navigasi **Google Maps / Waze / OsmAnd / Petal Maps** ke Band 6.
  - Teruskan notifikasi panggilan VoIP **WhatsApp, Telegram, Messenger, Zalo, Viber, LINE, Signal** ke Band 6.

## Build dari Source
```bash
gradle testDebugUnitTest assembleDebug
```
Hasil APK debug tersedia di: `app/build/outputs/apk/debug/app-debug.apk`.

## Setup di HP & Huawei Band 6
1. Install APK `BandNav OSM` dan izinkan **Lokasi** serta **Notifikasi**.
2. Buka **Huawei Health → Perangkat → Huawei Band 6 → Notifikasi**, aktifkan **Notifikasi**, lalu centang **BandNav OSM**.
3. Di Pengaturan Baterai HP (Huawei/Xiaomi/Samsung/Oppo/Vivo), matikan optimasi baterai (*Kelola manual / Izinkan latar belakang*) untuk **BandNav OSM** dan **Huawei Health**.
4. Buka tab **Band 6** di app → tekan **Test Band 6**. Jika panah Unicode muncul kotak `□`, gunakan preset **ASCII Aman**.
5. (Opsional) Untuk bridge Google Maps/panggilan WA, aktifkan **Akses Notif** di tab **Band 6**.
