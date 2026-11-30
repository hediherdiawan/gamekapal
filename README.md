# Skyshift Arena

**Skyshift Arena** adalah game Android native bergenre arcade pesawat 2D pandangan atas (*top-down*) dengan gerak bebas 360°, 10 arena luas dengan pencahayaan & refleksi dinamis, sistem drop senjata & perlengkapan (termasuk *Tambahan Nyawa*), transformasi anomali, event **Musuh Semesta** bersama di Room, latihan offline melawan bot, serta multiplayer LAN melalui Wi-Fi lokal atau hotspot tanpa memerlukan koneksi internet.

## Fitur Utama

- **5 Pesawat Orisinal** (terbuka sejak awal di Hanggar):
  - **Kestrel** — seimbang, kemampuan *Burst Dash*.
  - **Garuda VX** — tahan serangan, kemampuan *Guard Wing* (pelindung frontal).
  - **Sembilu** — paling lincah, kemampuan *Phase Turn* (balik arah instan).
  - **Karang** — amfibi stabil, kemampuan *Supply Pulse* (menarik drop biasa).
  - **Komodo** — unggul di jarak dekat, kemampuan *Overdrive* (laju tembak tinggi).
- **4 Transformasi Anomali**: **Perahu Jet** (15d), **UFO** (12d), **Ikan Terbang** (10d), dan **Balon Tempur** (12d). HP tetap dipertahankan saat berubah bentuk, dan timer senjata drop dijeda lalu dilanjutkan setelah kembali ke pesawat.
- **10 Latar Arena Peperangan**: **Kepulauan Prisma**, **Kota Tergenang**, **Laguna Gravitasi**, **Gunung Berapi**, **Gurun Pasir**, **Padang Salju**, **Padang Rumput**, **Luar Angkasa**, **Puncak Pegunungan**, dan **Samudra Bergerak** dengan pegunungan berlapis, ombak dinamis, serta refleksi cahaya tembakan.
- **Grafik "Ultra Realistik"**: Opsi di Pengaturan untuk glare peluru dramatis, refleksi cahaya ke daratan & permukaan air, serta detail efek partikel dan alam.
- **Event Musuh Semesta di Room & Drop Tambahan Nyawa**: Musuh raksasa bernyawa besar dapat muncul sewaktu-waktu dengan teks berjalan *"Musuh semesta terdeteksi"*, memicu gencatan senjata PvP sementara hingga musuh bersama dikalahkan. Tersedia pula drop acak **Tambahan Nyawa** yang memulihkan pesawat saat HP habis.
- **4 Mode**: **Bebas** (FFA), **Tim** (Biru vs Merah), **Buru Inti** (rebut inti & bawa ke zona skor), dan **Latihan** (offline vs bot acak Mudah–Sedang dan Sulit yang sangat jarang).
- **Multiplayer LAN TCP (1 HP Host + hingga 8 peserta)**:
  - Host menjalankan simulasi otoritatif **30 tick/detik** dan mengirim snapshot **15 kali/detik** (dapat diatur di Pengaturan).
  - Bergabung melalui **NSD Otomatis**, **Pindai QR** (CameraX + ZXing offline), atau **IP & Port Manual** dengan kode room 4 digit.
  - Mendukung **Pemanasan** di lobi (reset penuh saat pertandingan resmi dimulai) dan **Overtime** hingga 45 detik saat skor teratas seri.

---

## Cara Membuka Proyek di Android Studio

1. Pastikan Anda menggunakan **Android Studio** versi terbaru yang mendukung Android Gradle Plugin 9.x dan JDK 17+.
2. Buka Android Studio, pilih **File > Open...**, lalu arahkan ke folder root proyek `Skyshift Arena`.
3. Tunggu proses **Gradle Sync** selesai. Tidak diperlukan kunci API atau konfigurasi `local.properties` tambahan.

## Cara Membangun & Memasang APK Debug

Melalui terminal di root proyek (gunakan `gradle` atau `./gradlew` di Android Studio):

```bash
gradle :app:assembleDebug
```

File APK debug akan dihasilkan di:
`app/build/outputs/apk/debug/app-debug.apk`

Untuk memasang langsung ke dua HP melalui USB debugging:

```bash
adb -s <SERIAL_HP_A> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <SERIAL_HP_B> install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Langkah Uji Dua HP (Wi-Fi Lokal & Hotspot)

### Skenario A: Menggunakan Hotspot HP (Disarankan untuk latensi terendah)
1. Di **HP A (Host)**, aktifkan **Hotspot Seluler**. Matikan data seluler jika ingin menguji mode tanpa internet.
2. Di **HP B (Klien)**, hubungkan Wi-Fi ke hotspot HP A.
3. Buka **Skyshift Arena** di HP A, ketuk **Buat Room**. Layar lobi akan menampilkan **IP lokal**, **Port** (default `27888`), **Kode Room 4 digit**, dan **Kode QR**.
4. Buka **Skyshift Arena** di HP B, ketuk **Gabung Room**:
   - Pilih tab **Pindai QR** dan arahkan kamera ke QR di HP A (izinkan akses kamera saat diminta), **atau**
   - Pilih tab **Temukan Otomatis** untuk melihat room NSD, **atau**
   - Pilih tab **IP Manual** dan masukkan IP, port, dan kode room dari layar HP A.
5. Di HP A, host dapat menekan **Pemanasan** untuk menguji kontrol, target dummy, Perahu Jet, dan UFO bersama klien, lalu menekan **Mulai Pertandingan Resmi** untuk mereset posisi, HP, skor, dan memulai pertandingan.

### Skenario B: Menggunakan Router Wi-Fi Bersama (Tanpa Internet)
1. Hubungkan HP A dan HP B ke SSID Wi-Fi yang sama (router boleh tanpa kabel WAN/internet).
2. Ikuti langkah 3–5 di atas.
3. Jika koneksi gagal dengan pesan *Waktu Koneksi Habis*, kemungkinan router mengaktifkan fitur **AP / Client Isolation**; gunakan **Hotspot HP** (Skenario A) sebagai gantinya.

### Uji Kondisi Lanjutan
- **Perebutan Drop**: Arahkan pesawat HP A dan HP B ke satu item drop bersamaan — hanya satu pemain yang menerima item tersebut.
- **Putus & Masuk Ulang**: Matikan Wi-Fi HP B sebentar saat di arena, nyalakan lagi, lalu tekan **Masuk Ulang ke Slot** untuk kembali ke slot semula.
- **Host Keluar**: Jika HP A keluar dari room, HP B akan menerima pesan jelas bahwa host menutup room.
- **Latihan Offline**: Aktifkan Mode Pesawat di salah satu HP, buka **Latihan**, dan pastikan pertandingan melawan bot berjalan normal.
