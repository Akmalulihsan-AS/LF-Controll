# LF Tuner v1.6 (Android Kotlin BLE)

Aplikasi Android native (Kotlin) untuk menyetel robot Line Follower ESP32 lewat Bluetooth LE (Nordic UART Service), sinkron dengan `lf_tuner_8.html` (21 parameter, timer per simpang, indikator waktu, dan bingkai simpang aktif).

## Perubahan v1.6
- Menambahkan parameter **`ofs`** di bagian **Sensor**: *Titik tengah garis (sensor, minus = kiri)* (`-2` sampai `2`, step `0.05`, nilai awal UI `0`).
- Menambahkan parameter **`verif`** di bagian **Misi**: *Cek cabang sebelum belok* (`Mati` / `Aktif`, tepat di atas **Mode**).
- Perbaikan tampilan `-0` di `formatVal` saat nilai float mendekati nol (berguna untuk slider `ofs` dan `trim`).
- Versi APK dinaikkan ke `v1.6` (`versionCode = 7`).
- Log awal: `LF Tuner v1.6 siap (21 parameter, offset tengah & cek cabang).`

## Cara Build / Deploy Ulang di GitHub Actions
1. Ekstrak file ZIP ini.
2. Pada repo `Akmalulihsan-AS/LF-Controll`, cukup timpa **2 file** yang berubah di dalam folder **`app`**:
   - `app/build.gradle.kts`
   - `app/src/main/java/com/lftuner/app/MainActivity.kt`
3. Tunggu workflow **Build LF Tuner APK** di tab **Actions** selesai centang hijau, lalu unduh **LF-Tuner-APK** dari bagian **Artifacts**.
