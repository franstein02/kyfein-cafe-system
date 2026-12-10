package com.example.kyfein_frontend.data.repository

import com.example.kyfein_frontend.data.model.CartItem
import com.example.kyfein_frontend.data.model.CheckerTicketGroup
import com.example.kyfein_frontend.data.model.JadwalShift
import com.example.kyfein_frontend.data.model.Karyawan
import com.example.kyfein_frontend.data.model.PesananMeja
import com.example.kyfein_frontend.data.model.PesananMejaDetail
import com.example.kyfein_frontend.data.model.ShiftAktif
import com.example.kyfein_frontend.data.model.ShiftLaporanAktif
import com.example.kyfein_frontend.data.model.Transaksi
import com.example.kyfein_frontend.data.model.TransaksiDetail
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.domain.AesCryptoHelper
import com.example.kyfein_frontend.domain.BusinessMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

class PosRepository(
    private val attendanceRepo: AttendanceRepository,
    private val masterDataRepo: MasterDataRepository
) {
    private val compactDateFmt = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val trxMutex = Mutex()

    // ── Shift Lock Check (`is_transaksi_locked`) ────────────────────────────

    suspend fun isTransaksiLocked(shift: JadwalShift): Boolean {
        val allJadwal = RtdbClient.getList("jadwal_shift")
        val prodShifts = allJadwal.filter {
            RtdbClient.str(it, "tanggal") == shift.tanggal &&
                RtdbClient.str(it, "shift") == shift.shift &&
                RtdbClient.str(it, "area_kerja").lowercase() in setOf("bar", "kitchen")
        }
        if (prodShifts.isNotEmpty()) {
            val opnames = RtdbClient.getList("stok_opname")
            return prodShifts.all { ps ->
                val psId = RtdbClient.str(ps, "id")
                val psArea = RtdbClient.str(ps, "area_kerja").lowercase()
                opnames.any { op ->
                    RtdbClient.str(op, "jadwal_shift_id") == psId &&
                        RtdbClient.str(op, "titik").lowercase() == psArea &&
                        RtdbClient.str(op, "tipe") == "akhir_shift"
                }
            }
        }
        // Fallback: locked when kasir has clocked out
        val abs = RtdbClient.getList("absensi").firstOrNull {
            RtdbClient.str(it, "jadwal_shift_id") == shift.id
        }
        return !RtdbClient.strOrNull(abs ?: emptyMap(), "jam_pulang").isNullOrBlank()
    }

    // ── Shift Aktif Laporan ─────────────────────────────────────────────────

    suspend fun getShiftLaporanAktif(user: Karyawan, activeShift: ShiftAktif?): ShiftLaporanAktif {
        val shift = activeShift?.jadwal ?: return ShiftLaporanAktif()
        val trxs = RtdbClient.getList("transaksi").filter {
            RtdbClient.str(it, "jadwal_shift_id") == shift.id &&
                RtdbClient.str(it, "status") == "selesai"
        }
        var totalPenjualan = 0.0
        var totalDiskon = 0.0
        var totalCash = 0.0
        var totalQris = 0.0
        var totalDebit = 0.0
        for (t in trxs) {
            val total = RtdbClient.dbl(t, "total_harga", 0.0)
            totalPenjualan += total
            totalDiskon += RtdbClient.dbl(t, "diskon", 0.0)
            when (RtdbClient.str(t, "metode_bayar").lowercase()) {
                "cash" -> totalCash += total
                "qris" -> totalQris += total
                "debit" -> totalDebit += total
            }
        }
        return ShiftLaporanAktif(
            jadwalShiftId = shift.id,
            totalTransaksi = trxs.size,
            totalPenjualan = BusinessMath.round2(totalPenjualan),
            totalDiskon = BusinessMath.round2(totalDiskon),
            totalCash = BusinessMath.round2(totalCash),
            totalQris = BusinessMath.round2(totalQris),
            totalDebit = BusinessMath.round2(totalDebit),
            shiftLockedByOpname = isTransaksiLocked(shift)
        )
    }

    // ── Create Transaction (Checkout) ───────────────────────────────────────

    suspend fun createTransaksi(
        user: Karyawan,
        activeShift: ShiftAktif?,
        cartItems: List<CartItem>,
        metodeBayar: String,
        diskonNominal: Double,
        uangDiterima: Double?,
        nomorMeja: String?,
        catatanPesanan: String?,
        pesananMejaId: String?,
        fotoBuktiQrisId: String? = null
    ): Transaksi = trxMutex.withLock {
        require(cartItems.isNotEmpty()) { "Keranjang belanja tidak boleh kosong" }
        val cleanMetode = metodeBayar.lowercase()
        require(cleanMetode in setOf("cash", "qris", "debit")) { "Metode pembayaran tidak valid" }

        // Resolve jadwal_shift
        val shift = resolveShiftForTransaction(user, activeShift)
        require(!isTransaksiLocked(shift)) {
            "Transaksi shift ini sudah dikunci karena opname akhir shift selesai / absen pulang"
        }

        // Validate pesanan_meja if linked
        var resolvedMeja = nomorMeja?.trim()?.takeIf { it.isNotEmpty() }
        var resolvedCatatan = catatanPesanan?.trim()?.takeIf { it.isNotEmpty() }
        if (!pesananMejaId.isNullOrBlank()) {
            val pm = RtdbClient.getById("pesanan_meja", pesananMejaId)
                ?: throw IllegalArgumentException("Pesanan meja tidak ditemukan")
            val pmStatus = RtdbClient.str(pm, "status")
            require(pmStatus != "dibayar") { "Pesanan meja ini sudah dibayar" }
            require(pmStatus != "dibatalkan") { "Pesanan meja ini sudah dibatalkan" }
            if (resolvedMeja == null) resolvedMeja = RtdbClient.strOrNull(pm, "nomor_meja")
            if (resolvedCatatan == null) resolvedCatatan = RtdbClient.strOrNull(pm, "catatan")
        }

        // Load latest recipes & bahan prices for accurate HPP snapshot
        val menusMap = masterDataRepo.listMenus(true).associateBy { it.id }
        val bahanMap = masterDataRepo.listBahan().associateBy { it.id }

        val trxId = RtdbClient.newId("trx")
        val hexSuffix = UUID.randomUUID().toString().replace("-", "").take(6).uppercase()
        val nomorTransaksi = "TRX-${LocalDate.now().format(compactDateFmt)}-$hexSuffix"
        val nowIso = RtdbClient.nowLocalIso()

        val details = mutableListOf<TransaksiDetail>()
        var subtotalHarga = 0.0

        for (item in cartItems) {
            require(item.qty > 0) { "Jumlah pesanan harus minimal 1" }
            val freshMenu = menusMap[item.menu.id] ?: item.menu
            val combinedNote = item.combinedCatatan.takeIf { it.isNotBlank() }
            val addonExtra = BusinessMath.hitungTambahanAddon(combinedNote)
            val hargaSatuan = BusinessMath.round2(freshMenu.harga + addonExtra)
            val subtotal = BusinessMath.round2(hargaSatuan * item.qty)
            subtotalHarga += subtotal

            // Snapshot HPP at checkout from active menu_resep × bahan.harga_rata_rata
            val hppSatuan = BusinessMath.round2(
                freshMenu.resep.sumOf { r ->
                    val avg = bahanMap[r.bahanId]?.hargaRataRata ?: 0.0
                    r.jumlahTerpakai * avg
                }
            )

            val detailId = RtdbClient.newId("trxd")
            details.add(
                TransaksiDetail(
                    id = detailId,
                    transaksiId = trxId,
                    menuId = freshMenu.id,
                    namaMenu = freshMenu.nama,
                    kodeMenu = freshMenu.kodeMenu,
                    areaProduksi = freshMenu.areaProduksi,
                    qty = item.qty,
                    hargaSatuan = hargaSatuan,
                    hppSatuan = hppSatuan,
                    catatan = combinedNote,
                    subtotal = subtotal,
                    statusItem = "menunggu",
                    nomorTransaksi = nomorTransaksi,
                    nomorMeja = resolvedMeja,
                    catatanPesanan = resolvedCatatan,
                    namaKasir = user.nama,
                    waktuTransaksi = nowIso
                )
            )
        }

        subtotalHarga = BusinessMath.round2(subtotalHarga)
        val cleanDiskon = BusinessMath.round2(diskonNominal.coerceIn(0.0, subtotalHarga))
        val totalHarga = BusinessMath.round2((subtotalHarga - cleanDiskon).coerceAtLeast(0.0))

        val finalUangDiterima: Double
        val finalKembalian: Double
        if (cleanMetode == "cash") {
            finalUangDiterima = uangDiterima ?: totalHarga
            require(finalUangDiterima + 0.01 >= totalHarga) { "Uang diterima kurang dari total belanja" }
            finalKembalian = BusinessMath.round2((finalUangDiterima - totalHarga).coerceAtLeast(0.0))
        } else {
            finalUangDiterima = totalHarga
            finalKembalian = 0.0
        }

        // Claim optional QRIS proof photo
        if (!fotoBuktiQrisId.isNullOrBlank()) {
            try { RtdbClient.updateRecord("foto", fotoBuktiQrisId, mapOf("dipakai" to true)) } catch (_: Exception) {}
        }

        // Save transaksi header
        RtdbClient.setRecord(
            "transaksi",
            trxId,
            mapOf(
                "id" to trxId,
                "jadwal_shift_id" to shift.id,
                "kasir_id" to user.id,
                "nama_kasir" to user.nama,
                "nomor_transaksi" to nomorTransaksi,
                "nomor_meja" to resolvedMeja,
                "metode_bayar" to cleanMetode,
                "subtotal_harga" to subtotalHarga,
                "diskon" to cleanDiskon,
                "total_harga" to totalHarga,
                "uang_diterima" to AesCryptoHelper.encryptDouble(finalUangDiterima),
                "kembalian" to AesCryptoHelper.encryptDouble(finalKembalian),
                "catatan_pesanan" to AesCryptoHelper.encrypt(resolvedCatatan),
                "pesanan_meja_id" to pesananMejaId,
                "foto_bukti_qris_id" to fotoBuktiQrisId,
                "status" to "selesai",
                "waktu_transaksi" to nowIso,
                "created_at" to nowIso
            )
        )

        // Save transaksi_detail records (with denormalized fields for instant KDS rendering)
        for (d in details) {
            RtdbClient.setRecord(
                "transaksi_detail",
                d.id,
                mapOf(
                    "id" to d.id,
                    "transaksi_id" to d.transaksiId,
                    "menu_id" to d.menuId,
                    "nama_menu" to d.namaMenu,
                    "kode_menu" to d.kodeMenu,
                    "area_produksi" to d.areaProduksi,
                    "qty" to d.qty,
                    "harga_satuan" to d.hargaSatuan,
                    "hpp_satuan" to AesCryptoHelper.encryptDouble(d.hppSatuan),
                    "catatan" to AesCryptoHelper.encrypt(d.catatan),
                    "subtotal" to d.subtotal,
                    "status_item" to d.statusItem,
                    "nomor_transaksi" to d.nomorTransaksi,
                    "nomor_meja" to d.nomorMeja,
                    "catatan_pesanan" to AesCryptoHelper.encrypt(d.catatanPesanan),
                    "nama_kasir" to d.namaKasir,
                    "waktu_transaksi" to d.waktuTransaksi
                )
            )
        }

        // Update linked pesanan_meja to dibayar
        if (!pesananMejaId.isNullOrBlank()) {
            RtdbClient.updateRecord(
                "pesanan_meja",
                pesananMejaId,
                mapOf(
                    "status" to "dibayar",
                    "transaksi_id" to trxId,
                    "updated_at" to nowIso
                )
            )
        }

        Transaksi(
            id = trxId,
            jadwalShiftId = shift.id,
            kasirId = user.id,
            namaKasir = user.nama,
            nomorTransaksi = nomorTransaksi,
            nomorMeja = resolvedMeja,
            metodeBayar = cleanMetode,
            subtotalHarga = subtotalHarga,
            diskon = cleanDiskon,
            totalHarga = totalHarga,
            uangDiterima = finalUangDiterima,
            kembalian = finalKembalian,
            catatanPesanan = resolvedCatatan,
            pesananMejaId = pesananMejaId,
            fotoBuktiQrisId = fotoBuktiQrisId,
            status = "selesai",
            waktuTransaksi = nowIso,
            createdAt = nowIso,
            details = details
        )
    }

    private suspend fun resolveShiftForTransaction(user: Karyawan, activeShift: ShiftAktif?): JadwalShift {
        if (!user.isAdminOrOwner) {
            val active = activeShift ?: attendanceRepo.getActiveShift(user)
                ?: throw IllegalStateException("Anda tidak memiliki shift aktif hari ini")
            require(active.isOnDuty) { "Anda harus absen masuk terlebih dahulu sebelum bertransaksi" }
            require(active.jadwal.areaKerja.equals("kasir", ignoreCase = true)) {
                "Hanya karyawan dengan area kerja Kasir yang dapat membuat transaksi POS"
            }
            return active.jadwal
        }

        // Admin/Owner fallback: own active shift -> today's kasir shift -> any today shift -> synthetic
        val own = activeShift?.jadwal ?: attendanceRepo.getActiveShift(user)?.jadwal
        if (own != null) return own

        val today = RtdbClient.todayDate()
        val todayShifts = attendanceRepo.listJadwal(tanggal = today)
        todayShifts.firstOrNull { it.areaKerja == "kasir" }?.let { return it }
        todayShifts.firstOrNull()?.let { return it }

        val synthId = "shift-kasir-${LocalDate.now().format(compactDateFmt)}"
        val now = RtdbClient.nowLocalIso()
        RtdbClient.setRecord(
            "jadwal_shift",
            synthId,
            mapOf(
                "id" to synthId,
                "karyawan_id" to user.id,
                "tanggal" to today,
                "shift" to "shift_1",
                "shift_nama" to "Shift Admin",
                "area_kerja" to "kasir",
                "jam_mulai" to "00:00:00",
                "jam_selesai" to "23:59:59",
                "dibuat_oleh" to user.id,
                "created_at" to now,
                "updated_at" to now
            )
        )
        return JadwalShift(
            id = synthId,
            karyawanId = user.id,
            karyawanNama = user.nama,
            tanggal = today,
            shift = "shift_1",
            shiftNama = "Shift Admin",
            areaKerja = "kasir",
            jamMulai = "00:00:00",
            jamSelesai = "23:59:59"
        )
    }

    // ── Transaction History & Void ──────────────────────────────────────────

    suspend fun listTransaksi(tanggal: String? = null): List<Transaksi> = coroutineScope {
        val trxD = async(Dispatchers.IO) { RtdbClient.getList("transaksi") }
        val detD = async(Dispatchers.IO) { RtdbClient.getList("transaksi_detail") }
        val menuD = async(Dispatchers.IO) { RtdbClient.getMap("menu") }
        val katD = async(Dispatchers.IO) { RtdbClient.getMap("kategori_menu") }
        val karD = async(Dispatchers.IO) { RtdbClient.getMap("karyawan") }
        val fotoD = async(Dispatchers.IO) { RtdbClient.getMap("foto") }

        val trxRaw = trxD.await()
        val detRaw = detD.await()
        val menuMap = menuD.await()
        val katMap = katD.await()
        val karyawanMap = karD.await()
        val fotoMap = fotoD.await()

        val detByTrx = detRaw.groupBy { RtdbClient.str(it, "transaksi_id") }

        trxRaw.mapNotNull { m ->
            val waktu = RtdbClient.str(m, "waktu_transaksi", RtdbClient.str(m, "created_at"))
            if (!tanggal.isNullOrBlank()) {
                val d = RtdbClient.parseLocalDate(waktu)?.format(RtdbClient.dateFmt)
                if (d != tanggal) return@mapNotNull null
            }
            val trxId = RtdbClient.str(m, "id")
            val kasirId = RtdbClient.str(m, "kasir_id")
            val namaKasir = RtdbClient.str(m, "nama_kasir").ifBlank {
                karyawanMap[kasirId]?.let { RtdbClient.str(it, "nama") } ?: "Kasir"
            }
            val nomorTrx = RtdbClient.str(m, "nomor_transaksi")
            val nomorMeja = RtdbClient.strOrNull(m, "nomor_meja")
            val catatanPesanan = RtdbClient.decStrOrNull(m, "catatan_pesanan")
            val fotoQrisId = RtdbClient.strOrNull(m, "foto_bukti_qris_id")
            val fotoQrisUrl = fotoQrisId?.let { id ->
                if (id.startsWith("http")) id else fotoMap[id]?.let { RtdbClient.strOrNull(it, "supabase_url") }
            }

            val detList = (detByTrx[trxId] ?: emptyList()).map { dm ->
                val mId = RtdbClient.str(dm, "menu_id")
                val menuNode = menuMap[mId]
                val katId = menuNode?.let { RtdbClient.str(it, "kategori_id") }
                val area = RtdbClient.str(dm, "area_produksi").ifBlank {
                    katId?.let { katMap[it]?.let { k -> RtdbClient.str(k, "area_produksi", "kitchen") } } ?: "kitchen"
                }
                TransaksiDetail(
                    id = RtdbClient.str(dm, "id"),
                    transaksiId = trxId,
                    menuId = mId,
                    namaMenu = RtdbClient.str(dm, "nama_menu").ifBlank {
                        menuNode?.let { RtdbClient.str(it, "nama") } ?: "Menu"
                    },
                    kodeMenu = RtdbClient.str(dm, "kode_menu").ifBlank {
                        menuNode?.let { RtdbClient.str(it, "kode_menu") } ?: ""
                    },
                    areaProduksi = area.lowercase(),
                    qty = RtdbClient.intVal(dm, "qty", 1),
                    hargaSatuan = RtdbClient.dbl(dm, "harga_satuan", 0.0),
                    hppSatuan = RtdbClient.decDbl(dm, "hpp_satuan", 0.0),
                    catatan = RtdbClient.decStrOrNull(dm, "catatan"),
                    subtotal = RtdbClient.dbl(dm, "subtotal", 0.0),
                    statusItem = RtdbClient.str(dm, "status_item", "menunggu"),
                    nomorTransaksi = nomorTrx,
                    nomorMeja = nomorMeja,
                    catatanPesanan = catatanPesanan,
                    namaKasir = namaKasir,
                    waktuTransaksi = waktu
                )
            }

            val total = RtdbClient.dbl(m, "total_harga", 0.0)
            val diskon = RtdbClient.dbl(m, "diskon", 0.0)
            val subtotal = RtdbClient.dbl(m, "subtotal_harga", total + diskon)

            Transaksi(
                id = trxId,
                jadwalShiftId = RtdbClient.str(m, "jadwal_shift_id"),
                kasirId = kasirId,
                namaKasir = namaKasir,
                nomorTransaksi = nomorTrx,
                nomorMeja = nomorMeja,
                metodeBayar = RtdbClient.str(m, "metode_bayar", "cash").lowercase(),
                subtotalHarga = subtotal,
                diskon = diskon,
                totalHarga = total,
                uangDiterima = RtdbClient.decDblOrNull(m, "uang_diterima"),
                kembalian = RtdbClient.decDblOrNull(m, "kembalian"),
                catatanPesanan = catatanPesanan,
                pesananMejaId = RtdbClient.strOrNull(m, "pesanan_meja_id"),
                fotoBuktiQrisId = fotoQrisId,
                fotoBuktiQrisUrl = fotoQrisUrl,
                status = RtdbClient.str(m, "status", "selesai").lowercase(),
                waktuTransaksi = waktu,
                createdAt = RtdbClient.str(m, "created_at"),
                details = detList
            )
        }.sortedByDescending { it.waktuTransaksi }
    }

    suspend fun voidTransaksi(user: Karyawan, transaksiId: String) = trxMutex.withLock {
        val trxMap = RtdbClient.getById("transaksi", transaksiId)
            ?: throw IllegalArgumentException("Transaksi tidak ditemukan")
        require(RtdbClient.str(trxMap, "status") != "dibatalkan") {
            "Transaksi sudah dibatalkan sebelumnya"
        }
        val shiftId = RtdbClient.str(trxMap, "jadwal_shift_id")
        val shiftMap = RtdbClient.getById("jadwal_shift", shiftId)
        if (shiftMap != null) {
            val shift = JadwalShift(
                id = shiftId,
                karyawanId = RtdbClient.str(shiftMap, "karyawan_id"),
                tanggal = RtdbClient.str(shiftMap, "tanggal"),
                shift = RtdbClient.str(shiftMap, "shift"),
                areaKerja = RtdbClient.str(shiftMap, "area_kerja", "kasir")
            )
            require(!isTransaksiLocked(shift)) {
                "Shift sudah dikunci oleh opname akhir shift / absen pulang, transaksi tidak dapat dibatalkan"
            }
        }
        if (!user.isAdminOrOwner) {
            val active = attendanceRepo.getActiveShift(user)
                ?: throw IllegalStateException("Tidak ada shift aktif")
            require(active.isOnDuty && active.jadwal.areaKerja == "kasir") {
                "Hanya kasir on-duty yang dapat membatalkan transaksi"
            }
            require(RtdbClient.str(trxMap, "kasir_id") == user.id && shiftId == active.jadwal.id) {
                "Anda hanya dapat membatalkan transaksi milik Anda sendiri pada shift aktif"
            }
        }

        RtdbClient.updateRecord("transaksi", transaksiId, mapOf("status" to "dibatalkan"))
    }

    // ── Pesanan Meja (QR Table Orders — Realtime) ───────────────────────────

    fun observePendingPesananMeja(): Flow<List<PesananMeja>> =
        combine(
            RtdbClient.observeNode("pesanan_meja"),
            RtdbClient.observeNode("pesanan_meja_detail"),
            RtdbClient.observeNode("menu"),
            RtdbClient.observeNode("kategori_menu")
        ) { pmRaw, detRaw, menuRaw, katRaw ->
            val menuMap = menuRaw.associateBy { RtdbClient.str(it, "id") }
            val katMap = katRaw.associateBy { RtdbClient.str(it, "id") }
            val detByPm = detRaw.groupBy { RtdbClient.str(it, "pesanan_meja_id") }

            pmRaw.filter { RtdbClient.str(it, "status") == "menunggu_bayar" }.map { pm ->
                val pmId = RtdbClient.str(pm, "id")
                val details = (detByPm[pmId] ?: emptyList()).map { dm ->
                    val mId = RtdbClient.str(dm, "menu_id")
                    val mNode = menuMap[mId]
                    val kId = mNode?.let { RtdbClient.str(it, "kategori_id") }
                    PesananMejaDetail(
                        id = RtdbClient.str(dm, "id"),
                        pesananMejaId = pmId,
                        menuId = mId,
                        kodeMenu = RtdbClient.str(dm, "kode_menu").ifBlank { mNode?.let { RtdbClient.str(it, "kode_menu") } ?: "" },
                        namaMenu = RtdbClient.str(dm, "nama_menu").ifBlank { mNode?.let { RtdbClient.str(it, "nama") } ?: "Menu" },
                        areaProduksi = RtdbClient.str(dm, "area_produksi").ifBlank {
                            kId?.let { katMap[it]?.let { k -> RtdbClient.str(k, "area_produksi", "kitchen") } } ?: "kitchen"
                        },
                        qty = RtdbClient.intVal(dm, "qty", 1),
                        hargaSatuan = RtdbClient.dbl(dm, "harga_satuan", 0.0),
                        catatan = RtdbClient.strOrNull(dm, "catatan"),
                        subtotal = RtdbClient.dbl(dm, "subtotal", 0.0)
                    )
                }
                PesananMeja(
                    id = pmId,
                    nomorPesanan = RtdbClient.str(pm, "nomor_pesanan"),
                    nomorMeja = RtdbClient.str(pm, "nomor_meja"),
                    namaCustomer = RtdbClient.strOrNull(pm, "nama_customer"),
                    catatan = RtdbClient.strOrNull(pm, "catatan"),
                    totalHarga = RtdbClient.dbl(pm, "total_harga", details.sumOf { it.subtotal }),
                    status = RtdbClient.str(pm, "status", "menunggu_bayar"),
                    transaksiId = RtdbClient.strOrNull(pm, "transaksi_id"),
                    waktuPesan = RtdbClient.str(pm, "waktu_pesan", RtdbClient.str(pm, "created_at")),
                    createdAt = RtdbClient.str(pm, "created_at"),
                    updatedAt = RtdbClient.str(pm, "updated_at"),
                    details = details
                )
            }.sortedByDescending { it.waktuPesan }
        }

    suspend fun cancelPesananMeja(pesananMejaId: String) {
        val pm = RtdbClient.getById("pesanan_meja", pesananMejaId)
            ?: throw IllegalArgumentException("Pesanan meja tidak ditemukan")
        val status = RtdbClient.str(pm, "status")
        require(status != "dibayar") { "Pesanan meja sudah dibayar, tidak dapat dibatalkan" }
        require(status != "dibatalkan") { "Pesanan meja sudah dibatalkan" }
        RtdbClient.updateRecord(
            "pesanan_meja",
            pesananMejaId,
            mapOf("status" to "dibatalkan", "updated_at" to RtdbClient.nowLocalIso())
        )
    }

    // ── Realtime KDS / Checker Kitchen & Bar ────────────────────────────────

    fun observeKdsTickets(area: String): Flow<List<CheckerTicketGroup>> =
        combine(
            RtdbClient.observeNode("transaksi"),
            RtdbClient.observeNode("transaksi_detail"),
            RtdbClient.observeNode("menu"),
            RtdbClient.observeNode("kategori_menu"),
            RtdbClient.observeNode("karyawan")
        ) { trxRaw, detRaw, menuRaw, katRaw, karyawanRaw ->
            val cleanArea = area.lowercase()
            val today = RtdbClient.todayDate()
            val activeTrxMap = trxRaw.filter { t ->
                val status = RtdbClient.str(t, "status", "selesai").lowercase()
                val waktu = RtdbClient.str(t, "waktu_transaksi", RtdbClient.str(t, "created_at"))
                val d = RtdbClient.parseLocalDate(waktu)?.format(RtdbClient.dateFmt)
                status == "selesai" && (d == today || d == null)
            }.associateBy { RtdbClient.str(it, "id") }

            val menuMap = menuRaw.associateBy { RtdbClient.str(it, "id") }
            val katMap = katRaw.associateBy { RtdbClient.str(it, "id") }
            val karyawanMap = karyawanRaw.associateBy { RtdbClient.str(it, "id") }

            val matchedDetails = detRaw.mapNotNull { dm ->
                val trxId = RtdbClient.str(dm, "transaksi_id")
                val trx = activeTrxMap[trxId] ?: return@mapNotNull null
                val mId = RtdbClient.str(dm, "menu_id")
                val mNode = menuMap[mId]
                val kId = mNode?.let { RtdbClient.str(it, "kategori_id") }
                val itemArea = RtdbClient.str(dm, "area_produksi").ifBlank {
                    kId?.let { katMap[it]?.let { k -> RtdbClient.str(k, "area_produksi", "kitchen") } } ?: "kitchen"
                }.lowercase()
                if (cleanArea != "all" && itemArea != cleanArea) return@mapNotNull null

                val kasirId = RtdbClient.str(trx, "kasir_id")
                val namaKasir = RtdbClient.str(trx, "nama_kasir").ifBlank {
                    karyawanMap[kasirId]?.let { RtdbClient.str(it, "nama") } ?: "Kasir"
                }

                TransaksiDetail(
                    id = RtdbClient.str(dm, "id"),
                    transaksiId = trxId,
                    menuId = mId,
                    namaMenu = RtdbClient.str(dm, "nama_menu").ifBlank {
                        mNode?.let { RtdbClient.str(it, "nama") } ?: "Menu"
                    },
                    kodeMenu = RtdbClient.str(dm, "kode_menu").ifBlank {
                        mNode?.let { RtdbClient.str(it, "kode_menu") } ?: ""
                    },
                    areaProduksi = itemArea,
                    qty = RtdbClient.intVal(dm, "qty", 1),
                    hargaSatuan = RtdbClient.dbl(dm, "harga_satuan", 0.0),
                    hppSatuan = RtdbClient.decDbl(dm, "hpp_satuan", 0.0),
                    catatan = RtdbClient.decStrOrNull(dm, "catatan"),
                    subtotal = RtdbClient.dbl(dm, "subtotal", 0.0),
                    statusItem = RtdbClient.str(dm, "status_item", "menunggu").lowercase(),
                    nomorTransaksi = RtdbClient.str(trx, "nomor_transaksi"),
                    nomorMeja = RtdbClient.strOrNull(trx, "nomor_meja"),
                    catatanPesanan = RtdbClient.decStrOrNull(trx, "catatan_pesanan"),
                    namaKasir = namaKasir,
                    waktuTransaksi = RtdbClient.str(trx, "waktu_transaksi", RtdbClient.str(trx, "created_at"))
                )
            }.sortedByDescending { it.waktuTransaksi }

            matchedDetails.groupBy { it.transaksiId }.map { (trxId, items) ->
                val first = items.first()
                CheckerTicketGroup(
                    transaksiId = trxId,
                    nomorTransaksi = first.nomorTransaksi,
                    nomorMeja = first.nomorMeja,
                    catatanPesanan = first.catatanPesanan,
                    namaKasir = first.namaKasir,
                    waktuTransaksi = first.waktuTransaksi,
                    items = items
                )
            }.sortedByDescending { it.waktuTransaksi }
        }

    suspend fun updateCheckerGroupStatus(detailIds: List<String>, newStatus: String) {
        require(newStatus in setOf("menunggu", "diproses", "selesai")) { "Status KDS tidak valid" }
        for (id in detailIds) {
            RtdbClient.updateRecord("transaksi_detail", id, mapOf("status_item" to newStatus))
        }
    }
}
