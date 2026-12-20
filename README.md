# Iqro' PDF

Aplikasi Android pembaca PDF tanpa iklan. Tidak meminta izin apa pun (termasuk internet) dan tidak memakai pustaka pihak ketiga.

Setelah terpasang, Iqro' PDF muncul di menu "Buka dengan" setiap kali Anda membuka file PDF dari pengelola file, WhatsApp, Telegram, atau browser.

## Fitur
- Muncul di pilihan "Buka dengan" untuk file PDF
- Gulir halaman, cubit untuk zoom, ketuk dua kali untuk zoom cepat
- Ketuk penanda halaman di bawah untuk lompat ke halaman tertentu
- Mode malam
- Mengingat halaman terakhir yang dibaca untuk tiap file

Belum ada: PDF berkata sandi, pencarian teks, seleksi teks.

## Cara membuat APK

### Cara 1: lewat GitHub (tanpa Android Studio, cukup dari HP/laptop)
1. Buat akun di github.com, lalu buat repositori baru (Private juga bisa).
2. Unggah seluruh isi folder ini ke repositori itu (tombol **Add file > Upload files**, lalu seret semua isi folder).
   Folder `.github` kadang tidak ikut terseret. Jika di repositori tidak ada folder `.github`, pilih **Add file > Create new file**, ketik nama `.github/workflows/build.yml`, lalu tempel isi file `build.yml` dari zip ini dan klik **Commit changes**.
3. Buka tab **Actions**, pilih **Bangun APK**, tunggu sampai selesai (sekitar 3-5 menit).
4. Buka hasil proses itu, unduh **IqroPDF-apk**, ekstrak, lalu pasang `app-debug.apk` di HP.
5. Jika HP menolak, aktifkan "Izinkan dari sumber ini" untuk aplikasi yang Anda pakai membuka file APK.

### Cara 2: lewat Android Studio
1. Pasang Android Studio, pilih **Open**, lalu arahkan ke folder ini.
2. Tunggu sinkronisasi Gradle selesai.
3. Menu **Build > Build APK(s)**. Hasilnya ada di `app/build/outputs/apk/debug/`.

## Menjadikan aplikasi bawaan untuk PDF
Buka sebuah file PDF, pilih **Iqro' PDF**, lalu ketuk **Selalu**.

## Untuk dipasang di Play Store
APK debug cukup untuk dipakai sendiri. Untuk Play Store, buat build rilis bertanda tangan sendiri (Build > Generate Signed Bundle / APK).
