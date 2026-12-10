# Kyfein — Native Android Kotlin POS & Cafe Operations System (Branch `firebase`)

Branch `firebase` adalah versi **100% Native Android Kotlin (Jetpack Compose + Material 3)** dari sistem operasional **Kyfein Cafe**, bermigrasi penuh dari Flutter + FastAPI/MySQL ke arsitektur serverless **Firebase Realtime Database + Firebase Auth/FCM + Supabase Storage**.

> Branch `main` (Flutter + FastAPI/MySQL) tetap utuh dan tidak berubah.

---

## 🏗️ Arsitektur & Tech Stack

- **Aplikasi Android (`KyfeinAndroid/`):** 100% Kotlin + Jetpack Compose + Material 3 (AGP `9.1.0`, Gradle `9.3.1`, minSdk `24`, targetSdk `35`).
- **Database & Realtime:** Firebase Realtime Database (`https://pml07-df81c-default-rtdb.asia-southeast1.firebasedatabase.app`) untuk seluruh data transaksi, KDS Checker realtime, Pesanan Meja QR realtime, stok/opname, jadwal/absensi, master data, dan pelaporan keuangan.
- **Autentikasi & Messaging:** Firebase Auth (Email/Password + Google Sign-In, dengan fallback verifikasi BCrypt & plaintext RTDB), Firebase Cloud Messaging (FCM), dan Firebase In-App Messaging (FIAM).
- **Penyimpanan Foto & Kamera:** Supabase Storage (bucket `Storage`, folder `menu/` untuk foto menu dan `absensi/` untuk selfie absensi, bukti izin, & bukti QRIS) + **Jetpack CameraX** in-app live preview, switch kamera, dan kontrol flash.
- **Keamanan & Konkurensi:** Enkripsi/Dekripsi **AES-256-GCM** (`AesCryptoHelper`) pada data sensitif master & transaksi di Firebase RTDB, serta **Kotlin Coroutines (`Dispatchers.IO`/`Default`, `async/await` paralel, & `Mutex`)** untuk seluruh operasi CRUD.
- **Peta, Geofencing & Routing:** OpenStreetMap (`osmdroid`) + Nominatim search + Marker + Polygon radius geofence + Polyline rute jalan (OSRM) + FusedLocationProviderClient + validasi jarak Haversine.
- **Aplikasi Web Terintegrasi & WebView:** Web Self-Order Customer (`web_order/index.html` & `assets/web_order.html`) terhubung langsung ke Firebase RTDB (`/menu`, `/kategori_menu`, `/pesanan_meja`) serta dapat diakses melalui **Android WebView** bawaan aplikasi.
- **AI On-Device & LLM:** **TensorFlow Lite** (`assets/kyfein_stock_risk_model.tflite`) untuk prediksi risiko stok/restock bahan baku secara on-device, serta **Gemini AI (LLM)** asisten analitik bisnis berbasis data live Firebase RTDB.
- **Printing & QR:** Native Android `PdfDocument` + `PrintManager` (58mm/80mm Bill Customer, Checker Kitchen, dan A4 4-up QR Meja) + ZXing QR generator.

---

## 📁 Struktur Repository (`firebase`)

```text
kyfein-cafe-firebase/
├── KyfeinAndroid/                      # Project Android Studio murni Kotlin + Jetpack Compose
│   ├── app/
│   │   ├── build.gradle.kts
│   │   ├── google-services.json        # (lokal, di-ignore git)
│   │   └── src/
│   │       ├── main/assets/
│   │       │   ├── kyfein_stock_risk_model.tflite  # Model AI TensorFlow Lite prediksi risiko stok
│   │       │   └── web_order.html                  # Web Self-Order Customer live Firebase RTDB
│   │       ├── main/java/com/example/kyfein_frontend/
│   │       │   ├── data/model/         # Core, POS/KDS, Stok/Opname, Reporting models
│   │       │   ├── data/remote/        # RtdbClient (Firebase RTDB + Coroutines) & SupabaseStorageClient
│   │       │   ├── data/local/         # SessionManager (EncryptedSharedPreferences) & FCM
│   │       │   ├── data/repository/    # Auth, MasterData, Attendance, Pos, Stok, Reporting (AES + Mutex)
│   │       │   ├── domain/             # BusinessMath & AesCryptoHelper (AES-256-GCM)
│   │       │   ├── service/            # ThermalPrint, Location, OsmRouting, TfliteStockPredictor, GeminiAi
│   │       │   ├── viewmodel/          # AppContainer & AppViewModel
│   │       │   └── ui/                 # Theme, OnDutyGuard, CameraXCaptureDialog, BillChecker, MapPicker,
│   │       │                           # Login, Dashboard, POS, Transaksi, QR Meja, KDS, Stok, Opname,
│   │       │                           # Absensi, Jadwal, Master Data, Reporting, AI Assistant, WebView, Notif
│   │       └── test/java/com/example/kyfein_frontend/
│   │           └── BusinessMathTest.kt # Unit tests logika bisnis, AES-256-GCM & fitur TFLite
│   ├── build.gradle.kts
│   └── settings.gradle.kts
├── web_order/index.html                # Aplikasi Web Self-Order Customer terintegrasi Firebase RTDB
├── firebase_rtdb_rules.json            # Firebase RTDB Security & Index rules
├── firebase_rtdb_full_kyfein.json      # Export/seed lengkap RTDB
└── Desian_sistem/                      # Diagram desain sistem (PlantUML)
```

---

## 🚀 Cara Membuka & Build

1. Pastikan file `KyfeinAndroid/app/google-services.json` tersedia (untuk project Firebase `pml07-df81c`, package `com.example.kyfein_frontend`).
2. Buka folder **`KyfeinAndroid/`** di **Android Studio**, atau jalankan lewat terminal:
   ```powershell
   cd KyfeinAndroid
   .\gradlew.bat testDebugUnitTest assembleDebug
   ```
3. Output APK debug berada di `KyfeinAndroid/app/build/outputs/apk/debug/app-debug.apk`.
4. Deploy `firebase_rtdb_rules.json` ke Firebase Realtime Database Console untuk memastikan seluruh index query aktif.

---

## ✅ Modul Lengkap yang Dimigrasi

1. **Auth & Keamanan:** Login Email/Password (BCrypt + FirebaseAuth), Google Sign-In, Auto-Login sesi terenkripsi, `OnDutyGuard` (4 status blokir operasional karyawan), dan FCM Push Notifications.
2. **Dashboard:** Mode Admin/Owner (Filter periode, 4 KPI + delta, Arus Kas & Aset Stok, Grafik Penjualan & Profit interaktif, Approval Menunggu, Stok Menipis, Kedisiplinan Tim, Manajemen Role Owner) dan Mode Karyawan (Shift Card, Aksi Cepat, Laporan Shift Aktif / Ruang Kerja Bar & Kitchen).
3. **POS, Transaksi & QR Meja:** Katalog + BOM preview, Pesanan Meja QR realtime, Varian & Add-on Minuman/Makanan, Diskon Nominal/Persen, Tunai/QRIS Statis (+ opsional bukti foto Supabase)/Debit EDC, Cetak Bill & Checker 58mm/80mm, Riwayat Transaksi + Rekap Menu & Perkiraan BOM + Void/Batal, Manajemen & Cetak A4 QR Meja.
4. **KDS / Checker Kitchen & Bar:** Stream realtime Firebase RTDB, filter area (Admin), 4 tab status (`Menunggu`, `Diproses`, `Selesai`, `Semua`), kartu tiket per transaksi, transisi status & cetak checker.
5. **Stok & Opname:** Stok Gudang + Valuasi AVG + BOM preview + Edit Stok, Barang Masuk (Moving Weighted Average HPP), Barang Keluar (Bar/Kitchen/Eksternal dengan pemecahan kemasan presisi), Rekap Masuk & Riwayat Keluar, Stok Titik read-only, Catat Opname 2-Tab (Awal/Akhir Shift + kalkulator multi-bagian + Carry Forward + Revisi), Rekap Stok Harian & Audit BOM vs Fisik + Perbandingan Handover Shift 1 vs Shift 2.
6. **Jadwal & Absensi:** Absensi GPS Haversine + Selfie Supabase (`absensi/`), Jadwal Karyawan, Request Off, Tukar Shift 2-Tahap (Konfirmasi Rekan -> Approval Admin + swap otomatis), Izin Terlambat & Tidak Masuk (+ bukti foto Supabase), Admin Penugasan Shift, Template Shift CRUD, Approval Center, Monitoring Absensi, dan Map Lokasi Picker OSMDroid.
7. **Master Data:** Menu & Resep BOM (+ upload foto Supabase `menu/`), Kategori Menu, Master Bahan Baku (auto-init gudang & titik), Kelola Karyawan.
8. **Reporting & Pengeluaran Internal:** Laba Rugi (Akrual) & Arus Kas Riil & Valuasi Stok, Proporsi Pengeluaran, Laporan Stok & Opname, Laporan Absensi & Perilaku, Catat Pengeluaran Operasional (Bulanan pro-rata & Mendadak + virtual Belanja Bahan), Kategori Biaya, HPP & Margin Menu + Monitor Harga AVG Bahan, serta Pengeluaran Internal (Menu Resmi & Racikan Custom BOM).
9. **AI, WebView & Keamanan:** Asisten Gemini AI (LLM) dengan konteks bisnis live dari RTDB, Prediksi Risiko Stok On-Device dengan TensorFlow Lite, Web Self-Order Customer (`web_order/index.html`) + Android WebView terintegrasi, CameraX live capture, OpenStreetMaps Marker + Polygon + Routing Polyline, Enkripsi/Dekripsi AES-256-GCM Inspector, serta Firebase In-App Messaging.
