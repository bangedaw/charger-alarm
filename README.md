# Charger Alarm

App Android yang membunyikan alarm kencang saat charger dicabut dari HP yang sedang dijaga. Alarm baru berhenti setelah kunci HP dibuka.

Berguna saat HP di-charge di tempat umum, dan saat kabel longgar atau listrik mati tanpa Anda sadari.

## Cara memakai

1. Pasang charger, buka app, lalu tekan **JAGA**.
2. Kunci HP dan tinggalkan.
3. Untuk mengambil HP: **buka kunci dulu, baru cabut charger**. Alarm tidak akan berbunyi.

Kalau charger dicabut saat HP terkunci, alarm berbunyi sekitar 1 detik kemudian dan terus berbunyi sampai kunci dibuka. Mencolokkan charger lagi tidak menghentikannya.

**Agar bisa diandalkan:**

- Aktifkan kunci layar, dan setel HP agar **langsung terkunci saat layar mati**.
- Ikuti peringatan yang muncul di layar utama, terutama soal penghemat baterai. Xiaomi, Oppo, Vivo, Realme, dan Huawei sering mematikan app di background.
- Coba dulu di rumah sebelum mengandalkannya di tempat umum.

**Tombol Quick Settings:** geser turun panel notifikasi sampai penuh, tekan ikon pensil, lalu seret "Jaga charger" ke panel.

**Pengingat baterai penuh:** nyalakan "Ingatkan saat baterai penuh". Selama menjaga, nada alarm HP berbunyi paling lama 30 detik saat baterai mencapai 100%. Geser notifikasinya untuk menghentikan, tanpa perlu membuka kunci.

**Matikan alarm dari layar kunci:** nyalakan "Matikan alarm tanpa buka kunci". Perlu diingat, siapa pun yang memegang HP juga bisa mematikan alarmnya. Penjagaan yang belum berbunyi tetap hanya bisa dihentikan setelah kunci dibuka.

**Suara sendiri:** tekan "Suara alarm" lalu "Pilih file audio". File disalin ke app, jadi aslinya boleh dihapus.

## Memasang ke HP

Butuh Android 8.0 ke atas, JDK 21, dan Android SDK.

Linux:

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk ANDROID_HOME=$HOME/Android/Sdk
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Windows (PowerShell, dengan `JAVA_HOME` sudah mengarah ke JDK 21):

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat :app:assembleRelease
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r app\build\outputs\apk\release\app-release.apk
```

Di HP, aktifkan dulu **Opsi pengembang > USB debugging**. APK ditandatangani dengan kunci debug, jadi hanya cocok untuk pemakaian pribadi.

## Batas yang perlu diketahui

- App tidak bisa mencegah HP dimatikan, di-restart, atau app dihentikan paksa. Penjagaan tidak dilanjutkan setelah restart.
- Kalau HP disetel mengunci beberapa saat setelah layar mati, orang lain bisa menghentikan alarm dalam rentang itu.
- App tidak bisa membedakan charger dicabut, kabel longgar, dan listrik mati.
- Perilaku tiap merek berbeda. Hasil uji di HP asli dicatat di [docs/uji-hp-asli.md](docs/uji-hp-asli.md).

## Pengembangan

```bash
./gradlew :app:testDebugUnitTest           # aturan inti, tanpa emulator
./gradlew :app:connectedDebugAndroidTest   # butuh emulator yang menyala
tools/verify-kill.sh                       # proses app dimatikan paksa saat menjaga
tools/make-siren.sh                        # membuat ulang sirene bawaan
```

Uji emulator dan `verify-kill.sh` mengubah PIN dan status baterai perangkat, jadi keduanya menolak berjalan di HP asli.
