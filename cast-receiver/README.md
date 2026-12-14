# Loopin Google Cast TV Web Receiver

Halaman Web Receiver resmi (CAF v3) untuk menampilkan UI Loopin di TV/Chromecast saat melakukan Cast dari aplikasi Android (`gms` flavor):

- **Loading / Connecting:** animasi logo startup Loopin (menggunakan path SVG dan palet warna yang sama dengan `LoopinIntroOverlay.kt`).
- **Lagu dengan lirik *synced* / karaoke:** sisi kiri menampilkan lirik *auto-scroll* sinkron, sisi kanan menampilkan sampul lagu, judul, artis, album, dan *progress bar* tipis.
- **Lagu dengan lirik polos (*unsynced*) atau tanpa lirik:** panel lirik kiri otomatis disembunyikan dan tampilan berpindah halus ke mode **Cover + Info** simetris.
- **Keamanan layar TV:** proteksi *OLED pixel shift* berkala dan kontrol tombol media fisik remote TV bawaan Cast CAF.

## Cara Mengaktifkan Custom Receiver (Opsional)

Selama `LOOPIN_CAST_APP_ID` belum diisi, aplikasi Android otomatis fallback aman ke **Google Default Media Receiver**.

1. **Host folder `cast-receiver/` lewat HTTPS publik** (misalnya GitHub Pages, Cloudflare Pages, atau Vercel) sehingga `index.html` dapat diakses via `https://.../cast-receiver/index.html`.
2. **Daftar di Google Cast SDK Developer Console** (https://cast.google.com/publish — registrasi developer Google sekali bayar \$5), buat aplikasi tipe **Custom Receiver**, lalu masukkan URL HTTPS di atas untuk memperoleh **Application ID** (8 karakter, mis. `A1B2C3D4`).
3. **Pasang App ID di proyek Android:**
   Tambahkan ke `local.properties` (atau environment variable CI):
   ```properties
   LOOPIN_CAST_APP_ID=A1B2C3D4
   ```
4. Build ulang APK varian `gms` (`assembleUniversalGmsDebug` / `release`).
