# Panduan Lengkap Migrasi & Deployment PC Server Cafe — Project Kyfein

Panduan ini disusun khusus berdasarkan arsitektur aktual **Project-Kyfein** (`KyfeinBackend` FastAPI + MySQL `db_kyfein` + `KyfeinFrontend` Flutter Android/Web) untuk memindahkan sistem dari **laptop pengembangan** ke **PC Server lokal di cafe** agar:
1. Berjalan stabil 24/7 (otomatis menyala saat PC restart/mati lampu).
2. Bisa diakses dari **jaringan luar (4G/5G)** — sehingga **customer cukup scan QR meja tanpa harus connect Wi-Fi cafe**, dan **Owner/Admin bisa memantau laporan & audit dari mana saja**.
3. Hemat biaya operasional (tanpa sewa VPS bulanan dan tanpa IP Public Static mahal dari ISP).

---

## Daftar Isi
1. [Arsitektur Sistem Setelah Migrasi](#1-arsitektur-sistem-setelah-migrasi)
2. [Audit Layanan Cloud: Firebase & Supabase (Apa yang Diubah / Diganti)](#2-audit-layanan-cloud-firebase--supabase)
3. [Rekomendasi Domain, Akses Luar & Estimasi Biaya](#3-rekomendasi-domain-akses-luar--estimasi-biaya)
4. [Daftar Aplikasi yang Wajib Diinstal di PC Server](#4-daftar-aplikasi-yang-wajib-diinstal-di-pc-server)
5. [Ketentuan & Spesifikasi PC Server Cafe](#5-ketentuan--spesifikasi-pc-server-cafe)
6. [Langkah Migrasi dari Awal sampai Akhir](#6-langkah-migrasi-dari-awal-sampai-akhir)
   - [Tahap 1: Backup & Export dari Laptop Lama](#tahap-1-backup--export-dari-laptop-lama)
   - [Tahap 2: Instalasi & Setting Awal PC Server](#tahap-2-instalasi--setting-awal-pc-server)
   - [Tahap 3: Setup Database MySQL & Backend FastAPI](#tahap-3-setup-database-mysql--backend-fastapi)
   - [Tahap 4: Sewa Domain & Setup Cloudflare Tunnel (HTTPS & WebSocket)](#tahap-4-sewa-domain--setup-cloudflare-tunnel-https--websocket)
   - [Tahap 5: Auto-Start Windows Service (NSSM) & Auto-Backup Harian](#tahap-5-auto-start-windows-service-nssm--auto-backup-harian)
   - [Tahap 6: Konfigurasi Frontend Flutter, Firebase Release & Cetak QR Meja](#tahap-6-konfigurasi-frontend-flutter-firebase-release--cetak-qr-meja)
   - [Tahap 7: Checklist Uji Go-Live](#tahap-7-checklist-uji-go-live)
7. [Penanganan Masalah Umum (Troubleshooting)](#7-penanganan-masalah-umum-troubleshooting)

---

## 1. Arsitektur Sistem Setelah Migrasi

```mermaid
flowchart LR
    C["Customer di Meja<br/>(HP 4G/5G, Scan QR)"] -->|"HTTPS /order?meja=01"| CF["Cloudflare Edge<br/>(Domain + SSL Gratis + Proteksi)"]
    O["Owner / Admin di Luar Cafe<br/>(HP Android / Browser)"] -->|"HTTPS API & Web"| CF
    K["Kasir / Bar / Kitchen di Cafe<br/>(HP / Tablet / PC)"] -->|"HTTPS API & WSS Realtime"| CF
    CF <-->|"Cloudflare Tunnel<br/>(Terenkripsi, Tanpa Port Forwarding)"| CD["cloudflared Service<br/>di PC Server Cafe"]
    CD -->|"http://127.0.0.1:8000"| API["FastAPI Backend<br/>(Windows Service via NSSM)"]
    API --> DB["MySQL 8 (Laragon)<br/>db_kyfein"]
    API --> UP["Folder uploads/<br/>(Foto Menu & Absensi)"]
    API -->|"Push Notif"| FCM["Firebase Cloud Messaging"]
    DB -.->|"Backup Harian .sql"| GD["Google Drive<br/>(Auto-Sync Cloud)"]
    UP -.->|"Backup Otomatis"| GD
```

**Kenapa memakai Cloudflare Tunnel?**
- Mayoritas Wi-Fi/ISP cafe (IndiHome, Biznet, MyRepublic, FirstMedia, Starlink) menggunakan **CGNAT / IP Dinamis** (tidak punya IP Public Static).
- Dengan **Cloudflare Tunnel**, PC server membuka koneksi terenkripsi keluar ke jaringan Cloudflare:
  - **Gratis 100%** (tanpa batas bandwidth wajar cafe).
  - **Tidak perlu IP Public Static** dan **tidak perlu setting port-forwarding router**.
  - **Otomatis HTTPS (SSL gembok hijau)** dan mendukung **WebSocket (`wss://`)** untuk Checker Kitchen & notifikasi pesanan meja realtime.

---

## 2. Audit Layanan Cloud: Firebase & Supabase

### A. Firebase — Dipakai untuk Apa & Apa yang Harus Diubah?

Berdasarkan kode Project-Kyfein saat ini, Firebase digunakan untuk **2 fitur**:
1. **Push Notification (FCM — Firebase Cloud Messaging)**
   - **Backend** (`KyfeinBackend/app/core/firebase_config.py`): membaca file `KyfeinBackend/firebase-adminsdk.json` untuk mengirim notifikasi ke HP karyawan/admin (pesanan masuk, izin, tukar shift).
   - **Frontend Android** (`lib/core/services/firebase_messaging_service.dart`, `lib/firebase_options.dart`, `android/app/google-services.json`): menerima token perangkat dan push notification.
2. **Login dengan Google (`google_sign_in`)**
   - **Frontend** (`lib/features/auth/providers/auth_provider.dart`): mengambil Google ID Token.
   - **Backend** (`app/api/v1/endpoints/auth.py`): memverifikasi ID Token ke `https://oauth2.googleapis.com/tokeninfo` lalu mencocokkan email di tabel `karyawan`.

**Apa yang harus dilakukan saat pindah ke PC Server?**
- **File `KyfeinBackend/firebase-adminsdk.json`**: **WAJIB ikut dicopy** ke PC server pada folder `KyfeinBackend/`. (Jangan pernah upload file ini ke GitHub publik!)
- **Apakah harus buat project Firebase baru?**
  - Jika akun Firebase sekarang (`projectId: pml07-df81c`) sudah milik Anda/cafe sendiri → **tidak perlu ganti**, cukup copy `firebase-adminsdk.json` ke PC server.
  - Jika akun sekarang masih akun kampus/pribadi sementara → **sangat disarankan membuat project Firebase baru atas nama email resmi cafe**, lalu:
    1. Download Service Account baru → simpan sebagai `KyfeinBackend/firebase-adminsdk.json`.
    2. Download `google-services.json` baru → timpa di `KyfeinFrontend/android/app/google-services.json`.
    3. Jalankan `flutterfire configure` di `KyfeinFrontend/` untuk memperbarui `lib/firebase_options.dart` (sekalian aktifkan platform Web bila ingin push notif di browser).
- **WAJIB saat build APK Release (Produksi)**:
  - Google Sign-In di APK Release akan gagal bila sidik jari **SHA-1 & SHA-256 Release Keystore** belum didaftarkan di **Firebase Console → Project Settings → Your Apps (Android) → Add Fingerprint**, lalu download ulang `google-services.json` sebelum build APK final.
- **Biaya Firebase**: **Rp 0 (Gratis / Spark Plan)** untuk FCM & Auth.

---

### B. Supabase — Kenapa Sering Bermasalah & Rekomendasi Penggantinya

**Fakta dari Kode Project-Kyfein:**
- Supabase **TIDAK digunakan** untuk database transaksi/master data (database utama 100% di **MySQL `db_kyfein`**) dan **TIDAK digunakan** untuk login (login 100% memakai **JWT FastAPI**).
- Supabase saat ini **HANYA dipakai untuk penyimpanan foto cadangan** (foto menu & foto absensi) di bucket `Storage` (`app/core/supabase_storage.py`, `app/api/v1/endpoints/foto.py`, dan `lib/features/master_data/providers/master_data_provider.dart`).

**Kenapa Supabase Free sering "logout / data foto tidak keload"?**
- Pada **Supabase Free Plan**, project akan **otomatis di-PAUSE** jika tidak ada aktivitas dashboard/database selama 7 hari, atau terkendala timeout jaringan/policy. Begitu di-pause, semua URL foto Supabase tidak bisa dimuat.

**Bolehkah Supabase dilepas/diganti?**
**YA, SANGAT BOLEH — BAHKAN DIREKOMENDASIKAN.**

Berikut perbandingan 3 opsi penyimpanan foto untuk PC Server Cafe:

| Opsi | Layanan | Biaya | Risiko Auto-Pause | Rekomendasi |
| :--- | :--- | :--- | :--- | :--- |
| **Opsi 1 (Terbaik)** | **Penyimpanan Lokal PC Server (`uploads/`) + Domain HTTPS Cloudflare + Auto-Backup Google Drive** | **Rp 0 / selamanya** | **Tidak ada (0%)** | **Sangat Direkomendasikan** untuk 1 PC server cafe |
| **Opsi 2** | **Cloudflare R2** (Object Storage S3-compatible) | **Rp 0** (gratis 10 GB/bln, bandwidth download gratis tanpa batas) | **Tidak ada (0%)** | Terbaik jika ke depan punya banyak cabang |
| **Opsi 3** | Supabase Pro Plan | ~$25/bln (~Rp 400.000/bln) | Tidak ada | **Tidak direkomendasikan** (terlalu mahal hanya untuk foto) |

**Cara Mematikan Ketergantungan Supabase (Opsi 1 — Lokal PC Server):**
1. Backend `app/api/v1/endpoints/foto.py` **sudah menyimpan semua file foto ke folder lokal `KyfeinBackend/uploads/`** dan menyajikannya lewat endpoint publik/terproteksi `https://domain-anda/api/v1/foto/{id}`.
2. Di file `KyfeinBackend/.env` pada PC server, cukup tambahkan:
   ```env
   SUPABASE_SYNC_ENABLED=false
   UPLOAD_DIR=uploads
   ```
3. Pastikan seluruh isi folder `KyfeinBackend/uploads/` dari laptop dicopy ke PC server.
4. *(Tindak lanjut kode opsional sebelum produksi)*:
   - Jika ada foto menu lama yang `foto.supabase_url`-nya masih menunjuk ke `supabase.co`, download semua foto menu tersebut ke `uploads/` lalu kosongkan kolom `supabase_url` di tabel `foto` agar 100% disajikan dari PC server sendiri (`https://domain-anda/api/v1/foto/{id}`).
   - Pada `KyfeinFrontend/lib/features/master_data/providers/master_data_provider.dart` (fungsi `uploadImage` baris 324) dan `lib/main.dart` (baris 26 `Supabase.initialize`), dapat dibersihkan/diarahkan ke endpoint `POST /api/v1/foto` (jenis `menu`) agar aplikasi tidak lagi menyentuh server Supabase sama sekali.

---

## 3. Rekomendasi Domain, Akses Luar & Estimasi Biaya

### A. Perbandingan Ekstensi & Registrar Domain (Estimasi 2025–2026)

> **Tips Penting:** Beli domain saja (tanpa perlu beli paket hosting), lalu arahkan **Nameserver (DNS)** ke **Cloudflare Free Plan (Rp 0)** agar mendapatkan SSL HTTPS otomatis + Cloudflare Tunnel gratis!

| Ekstensi | Cocok Untuk | Estimasi Harga Tahun 1 | Estimasi Perpanjangan / Tahun | Tempat Beli Disarankan |
| :--- | :--- | :--- | :--- | :--- |
| **`.id`** | **Paling profesional untuk cafe di Indonesia** (cth: `kyfein.id`) | **Rp 190.000 – Rp 219.000** | **Rp 219.000** (stabil) | Rumahweb, DomaiNesia, IDCloudHost (bayar QRIS/VA) |
| **`.com`** | Umum & mudah diingat (cth: `kyfeincafe.com`) | **Rp 137.000 – Rp 199.000** | **Rp 199.000 – Rp 219.000** (lokal) / **~$10–$11 (~Rp 165rb–180rb)** di Cloudflare | Rumahweb / Cloudflare Registrar (butuh kartu Visa/Mastercard) |
| **`.my.id`** | **Paling hemat** untuk uji coba / operasional awal (cth: `kyfein.my.id`) | **Rp 10.000 – Rp 15.000** | **Rp 25.000 – Rp 35.000** | Rumahweb, DomaiNesia, IDCloudHost |
| **`.cafe`** | Unik/tematik F&B (cth: `kyfein.cafe`) | **Rp 300.000 – Rp 470.000** | **Rp 450.000 – Rp 700.000+** | Cloudflare Registrar / Rumahweb |

**Rekomendasi Terbaik:**
- Jika ingin tampilan elegan & dipercaya pelanggan saat scan QR: pilih **`.id`** atau **`.com`** di **Rumahweb / IDCloudHost / DomaiNesia** (pembayaran mudah via QRIS/Transfer Bank).
- Jika ingin sangat hemat dulu untuk 1 tahun pertama: pilih **`.my.id`** (hanya ~Rp 15.000/tahun).

### B. Skema Subdomain yang Rapi (Dari 1 Domain Saja!)

Dengan menyewa **1 domain** (misal `kyfeincafe.id`), Anda bisa membuat banyak subdomain **GRATIS** di Cloudflare:
- `https://kasir.kyfeincafe.id` → Mengarah ke **FastAPI Backend (`127.0.0.1:8000`)**
  - API POS/Android: `https://kasir.kyfeincafe.id/api/v1`
  - WebSocket Checker/Kasir: `wss://kasir.kyfeincafe.id/api/v1/kds/ws`
  - **Halaman Menu QR Customer**: `https://kasir.kyfeincafe.id/order?meja=01`
- `https://app.kyfeincafe.id` *(Opsional)* → **Flutter Web App** untuk Owner/Admin cek laporan & audit dari browser HP/laptop luar cafe (bisa di-host **GRATIS** di **Cloudflare Pages** atau dilayani langsung oleh Nginx/Apache di Laragon PC server!).

### C. Ringkasan Total Biaya Operasional

| Komponen | Biaya Rutin | Keterangan |
| :--- | :--- | :--- |
| Sewa Domain (`.id` / `.com`) | **Rp 165.000 – Rp 219.000 / tahun** *(atau Rp 15rb–35rb/thn untuk `.my.id`)* | Satu-satunya biaya rutin software/cloud! |
| Cloudflare DNS + SSL HTTPS + Tunnel | **Rp 0 (Gratis)** | Unlimited tunnel & HTTPS untuk skala cafe |
| Cloudflare Pages (Host Flutter Web Opsional) | **Rp 0 (Gratis)** | Akses web admin/owner cepat dari mana saja |
| Firebase (FCM Push Notif & Google Auth) | **Rp 0 (Gratis)** | Spark Plan |
| Penyimpanan Foto Lokal + Backup Google Drive | **Rp 0 (Gratis)** | Kuota gratis Google Drive 15 GB |
| **Total Biaya Cloud Bulanan** | **~Rp 3.000 – Rp 18.000 / bulan** *(dibayar tahunan)* | Jauh lebih hemat vs VPS + IP Static (~Rp 300rb–500rb/bln) |

**Estimasi Investasi Hardware Pendukung Sekali Beli (Sangat Disarankan):**
- **UPS (Uninterruptible Power Supply) 600VA–1200VA**: **Rp 550.000 – Rp 950.000** (mencegah database MySQL rusak saat listrik cafe mendadak padam).
- **Printer Thermal Bill 58mm / 80mm (USB / LAN / Bluetooth)**: **Rp 250.000 – Rp 650.000** (untuk Bill Customer & Checker Kitchen; aplikasi sudah mendukung 58mm & 80mm).
- **Modem / Orbit / HP Cadangan (Opsional)**: sebagai backup internet bila Wi-Fi utama ISP gangguan.

---

## 4. Daftar Aplikasi yang Wajib Diinstal di PC Server

| No | Aplikasi | Fungsi di PC Server | Link Resmi / Catatan |
| :---: | :--- | :--- | :--- |
| 1 | **Laragon Full (Windows)** | Menyediakan **MySQL 8**, **HeidiSQL** (kelola database visual), dan Nginx/Apache bila perlu serve Flutter Web. | `laragon.org` — Pilih versi dengan **MySQL 8.0+** (bukan MySQL 5.7 karena tabel memakai collation `utf8mb4_0900_ai_ci`). |
| 2 | **Python 3.10 atau 3.11 (64-bit)** | Menjalankan backend **FastAPI (`KyfeinBackend`)**. | `python.org` — **WAJIB centang** *"Add Python to PATH"* saat instalasi! |
| 3 | **Git for Windows** | Memudahkan update kode dari laptop dev / repository tanpa copy-paste manual berulang. | `git-scm.com` |
| 4 | **Cloudflared (`cloudflared-windows-amd64.msi`)** | Menghubungkan PC server ke domain publik HTTPS lewat **Cloudflare Tunnel** sebagai Windows Service. | `github.com/cloudflare/cloudflared/releases` |
| 5 | **NSSM (Non-Sucking Service Manager)** | Mengubah backend `uvicorn` menjadi **Windows Service** agar menyala otomatis saat Windows hidup & auto-restart jika crash. | `nssm.cc` — Cukup ekstrak `nssm.exe` (64-bit) ke `C:\Tools\nssm\`. |
| 6 | **Google Drive for Desktop** | Auto-sync folder backup database `.sql` & folder `uploads/` ke cloud secara otomatis setiap hari. | `google.com/drive/download` |
| 7 | **RustDesk atau AnyDesk** *(Opsional tapi sangat berguna)* | Remote desktop PC server cafe dari rumah untuk maintenance atau cek kendala. | `rustdesk.com` (gratis) / `anydesk.com` |
| 8 | **Driver Printer Thermal** | Agar PC kasir/server bisa langsung print Bill Customer & Checker Kitchen via dialog cetak Windows. | Sesuai merek printer (Epson, Xprinter, Codeshop, Panda, dll.) |

> **Catatan:** **Flutter SDK & Android Studio TIDAK WAJIB diinstal di PC server.** Build file APK Android & Flutter Web cukup dilakukan di laptop pengembangan Anda, lalu hasilnya saja yang dibagikan/dipasang.

---

## 5. Ketentuan & Spesifikasi PC Server Cafe

### Spesifikasi Minimal PC Server (Sangat Ringan)
- **OS**: Windows 10 / Windows 11 (64-bit)
- **CPU**: Intel Core i3 / AMD Ryzen 3 (atau Intel N100 Mini PC — hemat listrik ~15W!)
- **RAM**: Minimal **8 GB** (rekomendasi 8–16 GB agar nyaman multitasking kasir + server)
- **Storage**: **SSD minimal 256 GB** (wajib SSD agar MySQL cepat & awet)
- **Jaringan**: **Wajib kabel LAN (Ethernet)** ke router cafe — jangan pakai Wi-Fi untuk PC server agar koneksi stabil dan latensi rendah.

### Ketentuan Wajib Setting Windows PC Server
1. **Matikan Sleep & Hibernate**:
   - *Settings → System → Power & battery → Screen and sleep*: Set **Put my device to sleep = Never**.
   - *Control Panel → Power Options → Change plan settings*: Turn off hard disk = **Never**.
2. **Atur IP LAN Statis** di PC Server (misal `192.168.1.50`) lewat pengaturan router (DHCP Reservation) atau Windows Network Settings.
3. **Sinkronisasi Jam & Zona Waktu (Sangat Penting!)**:
   - Pastikan **Time Zone = `(UTC+07:00) Bangkok, Hanoi, Jakarta` (WIB)** dan **Set time automatically = ON**.
   - Jam yang meleset akan merusak validasi shift, keterlambatan absensi, laporan harian, dan sertifikat SSL!
4. **Windows Firewall**:
   - Jika pakai Cloudflare Tunnel, port 8000 **TIDAK perlu dibuka ke internet publik** (lebih aman!).
   - Jika perangkat di dalam Wi-Fi lokal juga ingin akses langsung via IP LAN, buka Inbound Rule TCP Port `8000` hanya untuk profil **Private Network**.
5. **Pasang UPS**: Wajib dihubungkan ke UPS agar saat mati lampu PC bisa shutdown normal (tidak merusak tabel InnoDB MySQL).

---

## 6. Langkah Migrasi dari Awal sampai Akhir

### Tahap 1: Backup & Export dari Laptop Lama

1. **Export Database MySQL `db_kyfein` dari Laptop Lama**:
   - Buka **Laragon → Terminal** (atau HeidiSQL → Tools → Export database as SQL), atau jalankan di PowerShell:
     ```powershell
     mysqldump -u root --routines --triggers --single-transaction --default-character-set=utf8mb4 db_kyfein > D:\backup_db_kyfein.sql
     ```
   - Pastikan ukuran file `D:\backup_db_kyfein.sql` tidak 0 KB.
2. **Kumpulkan File yang Harus Dipindahkan ke PC Server** (via Flashdisk / Harddisk Eksternal / Git):
   - Folder `d:\Project-Kyfein\KyfeinBackend` (kecuali folder `venv/` dan `__pycache__/`)
   - File `d:\Project-Kyfein\KyfeinBackend\firebase-adminsdk.json` *(rahasia — copy manual via flashdisk)*
   - Folder `d:\Project-Kyfein\KyfeinBackend\uploads\` *(berisi semua foto menu & absensi lokal)*
   - File `D:\backup_db_kyfein.sql`

---

### Tahap 2: Instalasi & Setting Awal PC Server

1. Instal **Laragon Full (MySQL 8)** → aktifkan di *Laragon Preferences*:
   - Centang **Run Laragon when Windows starts**
   - Centang **Start All automatically**
   - Pastikan **MySQL** aktif di port `3306` (Apache/Nginx opsional jika hanya pakai FastAPI).
2. Instal **Python 3.10 atau 3.11 (64-bit)** (centang *Add Python to PATH*). Cek di PowerShell:
   ```powershell
   python --version
   ```
3. Instal **Git for Windows**, **Google Drive for Desktop**, dan ekstrak **NSSM** (`nssm.exe` 64-bit) ke `C:\Tools\nssm\nssm.exe`.
4. Copy folder project ke lokasi tetap di PC Server, misalnya:
   ```
   C:\KyfeinServer\KyfeinBackend\
   ```
   Pastikan `firebase-adminsdk.json` dan folder `uploads\` sudah ada di dalam `C:\KyfeinServer\KyfeinBackend\`.

---

### Tahap 3: Setup Database MySQL & Backend FastAPI

1. **Buat Database & User MySQL Khusus Produksi** (buka HeidiSQL atau MySQL CLI di Laragon):
   ```sql
   CREATE DATABASE IF NOT EXISTS db_kyfein
     CHARACTER SET utf8mb4
     COLLATE utf8mb4_0900_ai_ci;

   CREATE USER IF NOT EXISTS 'kyfein_app'@'127.0.0.1' IDENTIFIED BY 'GANTI_PASSWORD_KUAT_DISINI';
   GRANT ALL PRIVILEGES ON db_kyfein.* TO 'kyfein_app'@'127.0.0.1';
   FLUSH PRIVILEGES;
   ```
2. **Import Dump Database dari Laptop Lama**:
   ```powershell
   mysql -u root db_kyfein < D:\backup_db_kyfein.sql
   ```
   *(Opsional, aman & idempotent)* Jalankan skrip migrasi terbaru untuk memastikan seluruh kolom & tabel v2 sudah lengkap:
   ```powershell
   Set-Location C:\KyfeinServer\KyfeinBackend
   ```
3. **Buat Virtual Environment & Instal Seluruh Library Python**:
   > **Penting:** Saat ini `requirements.txt` belum mencantumkan beberapa library tambahan (`firebase-admin`, `pillow`, `httpx`, `python-dotenv`), jadi instal paket lengkap berikut:
   ```powershell
   Set-Location C:\KyfeinServer\KyfeinBackend
   python -m venv venv
   .\venv\Scripts\Activate.ps1
   pip install --upgrade pip
   pip install -r requirements.txt
   pip install firebase-admin pillow httpx python-dotenv
   ```
4. **Buat File Konfigurasi Produksi `C:\KyfeinServer\KyfeinBackend\.env`**:
   - Pertama, buat `SECRET_KEY` acak yang aman:
     ```powershell
     python -c "import secrets; print(secrets.token_hex(32))"
     ```
   - Buat file `.env` di `C:\KyfeinServer\KyfeinBackend\.env`:
     ```env
     PROJECT_NAME="Kyfein Cafe POS API"
     API_V1_STR="/api/v1"

     # Database MySQL PC Server (Laragon)
     DB_HOST=127.0.0.1
     DB_PORT=3306
     DB_USER=kyfein_app
     DB_PASSWORD=GANTI_PASSWORD_KUAT_DISINI
     DB_NAME=db_kyfein

     # Keamanan JWT (Ganti dengan hasil generate acak 64 karakter di atas)
     SECRET_KEY=TEMPEL_SECRET_KEY_ACAK_DISINI
     ALGORITHM=HS256
     ACCESS_TOKEN_EXPIRE_MINUTES=480

     # Toleransi Shift (Jam)
     SHIFT_TOLERANSI_JAM=3

     # Penyimpanan Foto (Rekomendasi: Lokal PC Server, matikan Supabase agar tidak kena auto-pause)
     UPLOAD_DIR=uploads
     SUPABASE_SYNC_ENABLED=false

     # CORS (Masukkan domain cafe Anda)
     BACKEND_CORS_ORIGINS=["https://kasir.kyfeincafe.id","https://app.kyfeincafe.id","http://localhost:8000"]
     ```
5. **Jalankan Skrip Migrasi & Tes Nyalakan Server Secara Manual Dulu**:
   ```powershell
   .\venv\Scripts\python.exe scripts\migrate_cafe_ops_v2.py
   .\venv\Scripts\uvicorn.exe app.main:app --host 0.0.0.0 --port 8000
   ```
   - Buka browser di PC server:
     - `http://127.0.0.1:8000/docs` → harus tampil halaman Swagger API.
     - `http://127.0.0.1:8000/order?meja=01` → harus tampil halaman menu QR customer.
   - Jika sudah sukses, tekan `Ctrl + C` untuk lanjut ke pemasangan Service & Domain.

---

### Tahap 4: Sewa Domain & Setup Cloudflare Tunnel (HTTPS & WebSocket)

1. **Beli Domain** (contoh: `kyfeincafe.id` di Rumahweb / DomaiNesia / IDCloudHost, atau `.com` di Cloudflare Registrar).
2. **Daftar Akun Cloudflare Gratis** di `dash.cloudflare.com`:
   - Klik **Add a Site** → masukkan domain Anda (mis. `kyfeincafe.id`) → pilih paket **Free ($0)**.
   - Cloudflare akan memberikan 2 alamat **Nameserver** (contoh: `ada.ns.cloudflare.com` & `bob.ns.cloudflare.com`).
   - Masuk ke panel registrar tempat Anda beli domain (mis. Rumahweb) → ubah Nameserver domain ke 2 Nameserver Cloudflare tersebut → tunggu propagasi (biasanya 10–60 menit sampai status di Cloudflare menjadi **Active**).
3. **Buat Cloudflare Tunnel (Zero Trust — Gratis)**:
   - Di Dashboard Cloudflare, masuk ke **Zero Trust** (`one.dash.cloudflare.com`) → pilih paket Free (bisa diminta verifikasi metode bayar $0 atau PayPal/Debit, tidak dipotong biaya).
   - Masuk menu **Networks → Tunnels → Create a tunnel**.
   - Pilih tipe **Cloudflared** → beri nama `kyfein-pc-server` → klik **Save tunnel**.
   - Pilih **Windows (64-bit)** → download & instal `cloudflared-windows-amd64.msi`.
   - Salin perintah instalasi service yang ditampilkan Cloudflare dan jalankan di **PowerShell (Run as Administrator)**:
     ```powershell
     cloudflared.exe service install <TOKEN_TUNNEL_DARI_CLOUDFLARE>
     ```
   - Status connector di dashboard Cloudflare akan berubah menjadi **HEALTHY (Hijau)**.
4. **Hubungkan Subdomain ke FastAPI (`127.0.0.1:8000`)**:
   - Di tab **Public Hostname** pada tunnel tersebut → klik **Add a public hostname**:
     - **Subdomain**: `kasir` *(hasilnya: `https://kasir.kyfeincafe.id`)*
     - **Domain**: `kyfeincafe.id`
     - **Service Type**: `HTTP`
     - **URL**: `127.0.0.1:8000`
   - Klik **Save hostname**.
5. **Pengaturan SSL & WebSocket Cloudflare**:
   - Di Dashboard Cloudflare (menu **SSL/TLS**) → pastikan SSL mode **Full**.
   - Di menu **Network** → pastikan **WebSockets = ON** (default sudah ON) agar Checker Kitchen realtime (`wss://`) berjalan lancar.
6. **Uji Akses dari HP Memakai Paket Data 4G/5G (Matikan Wi-Fi!)**:
   - Buka `https://kasir.kyfeincafe.id/order?meja=01` di browser HP.
   - Jika halaman menu muncul dengan ikon gembok HTTPS, artinya server PC cafe Anda **sudah online secara global dengan aman!**

---

### Tahap 5: Auto-Start Windows Service (NSSM) & Auto-Backup Harian

#### A. Pasang FastAPI sebagai Windows Service (Auto-Start saat PC Nyala)

Buka **PowerShell (Run as Administrator)** dan jalankan:
```powershell
C:\Tools\nssm\nssm.exe install KyfeinBackend "C:\KyfeinServer\KyfeinBackend\venv\Scripts\uvicorn.exe" "app.main:app --host 0.0.0.0 --port 8000 --workers 1"
C:\Tools\nssm\nssm.exe set KyfeinBackend AppDirectory "C:\KyfeinServer\KyfeinBackend"
C:\Tools\nssm\nssm.exe set KyfeinBackend AppStdout "C:\KyfeinServer\logs\backend_out.log"
C:\Tools\nssm\nssm.exe set KyfeinBackend AppStderr "C:\KyfeinServer\logs\backend_err.log"
C:\Tools\nssm\nssm.exe set KyfeinBackend AppRotateFiles 1
C:\Tools\nssm\nssm.exe set KyfeinBackend AppRotateBytes 10485760
C:\Tools\nssm\nssm.exe set KyfeinBackend Start SERVICE_AUTO_START
New-Item -ItemType Directory -Force -Path "C:\KyfeinServer\logs"
C:\Tools\nssm\nssm.exe start KyfeinBackend
```

> **Kenapa `--workers 1`?** Modul WebSocket Checker Kitchen (`kds_manager`) menyimpan koneksi realtime di memori proses. Memakai `--workers 1` memastikan broadcast pesanan baru ke Checker Kitchen & Kasir tidak terpecah antar proses (sudah lebih dari cukup untuk ratusan request/detik di cafe).

#### B. Setup Auto-Backup Harian ke Google Drive

1. Login **Google Drive for Desktop** di PC server, buat folder misal `G:\My Drive\Backup_Kyfein\` (atau folder lokal yang disinkronkan ke Google Drive, mis. `C:\KyfeinServer\Backups\`).
2. Buat file `C:\KyfeinServer\backup_harian.bat`:
   ```bat
   @echo off
   setlocal
   for /f %%i in ('powershell -NoProfile -Command "Get-Date -Format yyyy-MM-dd_HHmm"') do set TGL=%%i
   set BACKUP_DIR=C:\KyfeinServer\Backups
   if not exist "%BACKUP_DIR%\db" mkdir "%BACKUP_DIR%\db"
   if not exist "%BACKUP_DIR%\uploads" mkdir "%BACKUP_DIR%\uploads"

   REM 1. Backup Database MySQL (sesuaikan path mysqldump Laragon Anda)
   "C:\laragon\bin\mysql\mysql-8.0.30-winx64\bin\mysqldump.exe" -u kyfein_app -pGANTI_PASSWORD_KUAT_DISINI --single-transaction --routines --triggers --default-character-set=utf8mb4 db_kyfein > "%BACKUP_DIR%\db\db_kyfein_%TGL%.sql"

   REM 2. Sinkronisasi Foto Uploads
   robocopy "C:\KyfeinServer\KyfeinBackend\uploads" "%BACKUP_DIR%\uploads" /MIR /R:2 /W:5 > nul

   REM 3. Hapus backup SQL lebih dari 30 hari agar disk tidak penuh
   forfiles /p "%BACKUP_DIR%\db" /m *.sql /d -30 /c "cmd /c del @path" 2>nul
   ```
3. Tambahkan folder `C:\KyfeinServer\Backups` ke **Google Drive for Desktop → Preferences → My Computer → Add folder**.
4. Daftarkan `backup_harian.bat` di **Windows Task Scheduler**:
   - Trigger: **Daily jam 23:30** (setelah closing cafe).
   - Action: Start a program `C:\KyfeinServer\backup_harian.bat`.
   - Centang *"Run whether user is logged on or not"* & *"Run task as soon as possible after a scheduled start is missed"*.

---

### Tahap 6: Konfigurasi Frontend Flutter, Firebase Release & Cetak QR Meja

1. **Ubah Konfigurasi API Produksi di Laptop Developer**:
   - Buka `KyfeinFrontend/lib/core/constants/api_endpoints.dart`:
     - Ubah baris 21 & 23 (sesuaikan domain Anda):
       ```dart
       static const String _envBaseUrl = String.fromEnvironment('API_BASE_URL',
           defaultValue: 'https://kasir.kyfeincafe.id/api/v1');
       static const String _envWsUrl = String.fromEnvironment('WS_BASE_URL',
           defaultValue: 'wss://kasir.kyfeincafe.id/api/v1/kds/ws');
       ```
     - Ubah baris 37 dari `true` menjadi **`false`**:
       ```dart
       static const bool _useLocalConfig = false;
       ```
2. **Daftarkan SHA-1 & SHA-256 Release Keystore ke Firebase (Jika Pakai Login Google)**:
   - Buat keystore Android release (`keytool -genkey ...`) dan cek fingerprint-nya (`keytool -list -v -keystore ...`).
   - Masukkan SHA-1 & SHA-256 ke Firebase Console → download ulang `google-services.json` ke `KyfeinFrontend/android/app/google-services.json`.
3. **Build Aplikasi Android (APK Release)** untuk Kasir, Bar, Kitchen, & Owner:
   ```powershell
   Set-Location d:\Project-Kyfein\KyfeinFrontend
   flutter build apk --release
   ```
   File siap install ada di: `build/app/outputs/flutter-apk/app-release.apk`.
4. **(Opsional) Deploy Flutter Web untuk Akses Browser Owner/Admin dari Luar**:
   ```powershell
   flutter build web --release
   ```
   - Upload folder `build/web` ke **Cloudflare Pages** (Gratis, cukup drag-and-drop folder `build/web` lalu hubungkan custom domain `app.kyfeincafe.id`).
   - Owner/Admin kini bisa membuka `https://app.kyfeincafe.id` dari laptop/HP mana saja di luar cafe!
5. **Update & Cetak Ulang Stiker QR Meja**:
   - Login sebagai Admin di aplikasi Kyfein → buka menu **QR Statis Menu Meja**.
   - Isi kolom **Alamat Server Menu** dengan domain HTTPS Anda:
     ```
     https://kasir.kyfeincafe.id
     ```
   - Klik **Cetak Semua QR Meja** → cetak & laminating untuk setiap meja cafe.

---

### Tahap 7: Checklist Uji Go-Live

Lakukan seluruh tes berikut **sebelum operasional hari pertama**:

- [ ] **Tes Auto-Start Reboot**: Restart PC Server → tunggu 2 menit tanpa membuka CMD/aplikasi apa pun → cek dari HP apakah `https://kasir.kyfeincafe.id/` merespons `"status": "online"`.
- [ ] **Tes QR Meja Pakai Paket Data (4G/5G)**: Matikan Wi-Fi HP → scan QR Meja 01 → pilih minuman + add-on (`Extra Shot` / `Less Sugar`) & makanan (`Tambah Nasi`) → kirim pesanan → pastikan muncul di **POS Kasir**.
- [ ] **Tes Checkout + Print Thermal**: Klik chip Meja 01 di POS → bayar (Cash / QRIS / Debit) → cetak **Bill Customer** dan **Checker Kitchen** di printer thermal (58mm/80mm).
- [ ] **Tes Akses Owner dari Luar**: Matikan Wi-Fi HP Owner (pakai 4G/5G) → buka aplikasi → cek **Laporan Keuangan (Laba Rugi)**, **Laporan Stok (Riwayat Masuk & Keluar)**, dan **Laporan Absensi**.
- [ ] **Tes Foto Menu & Absensi**: Pastikan semua foto menu muncul di QR Web & POS, dan foto absensi tersimpan di `C:\KyfeinServer\KyfeinBackend\uploads\`.
- [ ] **Tes Backup Harian**: Jalankan manual `C:\KyfeinServer\backup_harian.bat` → pastikan file `.sql` baru terbentuk dan muncul di Google Drive.

---

## 7. Penanganan Masalah Umum (Troubleshooting)

| Masalah | Penyebab Umum | Solusi Cepat |
| :--- | :--- | :--- |
| Domain menampilkan `502 Bad Gateway` | Service `KyfeinBackend` belum jalan atau port 8000 bentrok | Buka *Services (`services.msc`)* → cek status `KyfeinBackend` → klik *Restart*, cek log di `C:\KyfeinServer\logs\backend_err.log`. |
| Error `Access denied for user` / koneksi DB gagal | MySQL Laragon belum menyala atau password `.env` tidak cocok | Pastikan Laragon auto-start aktif & MySQL menyala di port 3306; cocokkan `DB_USER` & `DB_PASSWORD` di `.env`. |
| Checker Kitchen berstatus `POLLING` (bukan `REALTIME LIVE`) | WebSocket belum aktif atau URL masih `ws://` bukan `wss://` | Pastikan di `api_endpoints.dart` memakai `wss://kasir.domainanda.id/api/v1/kds/ws` dan **WebSockets = ON** di Cloudflare. |
| Login Google gagal di APK Release | SHA-1 / SHA-256 keystore release belum didaftarkan di Firebase | Tambahkan SHA-1 & SHA-256 release di Firebase Console → download ulang `google-services.json` → build ulang APK. |
| Foto menu tidak muncul di HP customer | Foto lama masih memakai URL Supabase yang sedang *paused* | Copy semua foto ke `uploads/`, set `SUPABASE_SYNC_ENABLED=false` di `.env`, dan kosongkan kolom `supabase_url` lama di tabel `foto`. |
| Listrik / Internet cafe padam | PC server lokal tidak dapat dijangkau dari luar selama mati | Pasang **UPS** untuk mencegah korup DB; saat internet ISP mati, sambungkan PC server sementara ke tethering/modem 4G (Cloudflare Tunnel otomatis reconnect dalam <10 detik!). |
