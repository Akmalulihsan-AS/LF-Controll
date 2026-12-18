# LF Dashboard

Aplikasi Android untuk Line Follower: kalibrasi sensor, menyusun route, dan
menjalankan robot lewat BLE.

Dibangun dengan Kotlin + Jetpack Compose. APK dirakit oleh GitHub Actions.

## Mendapatkan APK

1. Push folder ini ke repo GitHub.
2. Buka tab **Actions** → run terakhir → **Artifacts** → `lf-dashboard-debug`.
3. Unduh, ekstrak `app-debug.apk`, pindahkan ke HP.
4. Install (izinkan "Install unknown apps" untuk aplikasi file manager).

APK debug ditandatangani dengan debug key, jadi bisa langsung dipasang tanpa
keystore.

## Menyiapkan repo

Folder ini **tidak** punya Gradle wrapper (jar-nya biner). Workflow memakai
Gradle 8.11.1 yang dipasang oleh `gradle/actions/setup-gradle`.

```bash
cd "Robotika/Line Follower/dashboard"
git init
git add .
git commit -m "LF Dashboard: kalibrasi + route lewat BLE"
git branch -M main
git remote add origin https://github.com/<user>/<repo>.git
git push -u origin main
```

## Struktur

```
dashboard/
├── app/src/main/java/id/laprax/linefollower/
│   ├── MainActivity.kt        izin runtime + entry Compose
│   ├── LfViewModel.kt         satu sumber state (StateFlow)
│   ├── ble/LfBle.kt           scan, GATT, antrian tulis, reassembly baris
│   ├── ble/Protocol.kt        bangun perintah + parser balasan
│   └── ui/                    Theme.kt, App.kt (5 tab)
└── .github/workflows/android.yml
```

Tanpa Hilt, tanpa Navigation-Compose, tanpa Room. Satu `ViewModel`, tab
dipilih dengan `when`, state satu `data class`.

## Layar

| Tab | Isi |
|---|---|
| Hubung | cari robot `LF-*`, RSSI, sambung/putus |
| Kalibrasi | 8 bar sensor live, tombol PUTIH / HITAM / simpan, tabel min/max/span |
| Route | tombol ↑ lurus, ← kiri, → kanan, ↓ finish; urutkan, kirim, muat |
| Jalan | START/STOP, state, junction, PWM, bar sensor, log |
| Tuning | slider Kp/Ki/Kd/base PWM |

## Protokol

Teks satu baris, `\n` terminator, dua arah. Service `0xFFE0`,
karakteristik `0xFFE1` (tulis) dan `0xFFE2` (notifikasi).

Perintah dikirim sebagai baris; balasan robot:

```
LF1 2.0
#C n=120,340,... pos=0.12 blk=3 lost=0
#S st=RUN j=3/7 pwm=420,415 base=420 lost=0 blk=2 side=R cal=1
#K ch=1 min=120 max=980 span=860
#K valid=1
#R route=R,S,R,L,S,L,F side=R
#P kp=100.000 ki=0.000 kd=0.150 base=420
OK route / ERR parse route
```

## Kendala BLE yang sudah ditangani

| Masalah | Penanganan |
|---|---|
| Write > MTU−3 ditolak | potong perintah, MTU diminta 185 |
| Write bertumpuk | antrian, chunk berikutnya hanya dari `onCharacteristicWrite` |
| Notifikasi terpotong | akumulasi byte sampai `\n` |
| Status 133 saat connect | tutup GATT, coba sekali lagi |
| Izin API 31+ vs ≤30 | dua daftar, dicek per versi |
| Scan boros | filter service UUID, mode low latency |

## Catatan

- `stream on` dikirim otomatis setelah connect; robot mengirim frame sensor
  20 Hz selama terhubung.
- Perintah `s` (start) ditolak robot kalau SW1 tidak di posisi TUNE.
- Tuning dari tab Tuning **tidak** disimpan ke NVS; setelah robot restart
  nilainya kembali ke `config.h`.