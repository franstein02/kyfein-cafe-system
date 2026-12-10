package com.example.kyfein_frontend.data.repository

import com.example.kyfein_frontend.data.model.Bahan
import com.example.kyfein_frontend.data.model.BarangKeluarInputItem
import com.example.kyfein_frontend.data.model.BarangKeluarRekapDetail
import com.example.kyfein_frontend.data.model.BarangKeluarRekapItem
import com.example.kyfein_frontend.data.model.BarangKeluarRekapResponse
import com.example.kyfein_frontend.data.model.BarangMasukInputItem
import com.example.kyfein_frontend.data.model.BarangMasukRekapDetail
import com.example.kyfein_frontend.data.model.BarangMasukRekapItem
import com.example.kyfein_frontend.data.model.BarangMasukRekapResponse
import com.example.kyfein_frontend.data.model.BomItemDetail
import com.example.kyfein_frontend.data.model.JadwalShift
import com.example.kyfein_frontend.data.model.Karyawan
import com.example.kyfein_frontend.data.model.OpnameAuditItem
import com.example.kyfein_frontend.data.model.OpnameAuditResponse
import com.example.kyfein_frontend.data.model.OpnameAuditSummary
import com.example.kyfein_frontend.data.model.OpnameHarianItem
import com.example.kyfein_frontend.data.model.OpnameHarianResponse
import com.example.kyfein_frontend.data.model.OpnameHarianSesi
import com.example.kyfein_frontend.data.model.ShiftAktif
import com.example.kyfein_frontend.data.model.ShiftComparisonItem
import com.example.kyfein_frontend.data.model.ShiftOpnameSnapshot
import com.example.kyfein_frontend.data.model.StokGudang
import com.example.kyfein_frontend.data.model.StokGudangBomItem
import com.example.kyfein_frontend.data.model.StokTitik
import com.example.kyfein_frontend.data.model.TipeOpname
import com.example.kyfein_frontend.data.model.TitikStok
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.domain.AesCryptoHelper
import com.example.kyfein_frontend.domain.BusinessMath
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.floor

class StokRepository(
    private val masterDataRepo: MasterDataRepository,
    private val attendanceRepo: AttendanceRepository
) {
    private val compactDateFmt = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val stokMutex = Mutex()

    // ── Stok Gudang ─────────────────────────────────────────────────────────

    suspend fun listStokGudang(isAdmin: Boolean): List<StokGudang> {
        val bahans = masterDataRepo.listBahan()
        val sgList = RtdbClient.getList("stok_gudang")
        val sgByBahan = sgList.associateBy { RtdbClient.str(it, "bahan_id") }
        val menus = if (isAdmin) masterDataRepo.listMenus(false) else emptyList()

        return bahans.map { bahan ->
            val sg = sgByBahan[bahan.id]
            val kemasan = sg?.let { RtdbClient.intVal(it, "jumlah_kemasan_besar", 0) } ?: 0
            val kecil = sg?.let { RtdbClient.dbl(it, "jumlah_satuan_kecil", 0.0) } ?: 0.0
            val totalKecil = kemasan * bahan.isiEfektif + kecil

            val bomItems = if (isAdmin) {
                menus.mapNotNull { menu ->
                    val r = menu.resep.firstOrNull { it.bahanId == bahan.id } ?: return@mapNotNull null
                    val estPorsi = if (r.jumlahTerpakai > 0) floor(totalKecil / r.jumlahTerpakai).toInt() else null
                    StokGudangBomItem(
                        menuId = menu.id,
                        kodeMenu = menu.kodeMenu,
                        namaMenu = menu.nama,
                        areaProduksi = menu.areaProduksi,
                        jumlahTerpakai = r.jumlahTerpakai,
                        biayaPerPorsi = BusinessMath.round2(r.jumlahTerpakai * bahan.hargaRataRata),
                        estimasiPorsi = estPorsi
                    )
                }
            } else emptyList()

            StokGudang(
                id = sg?.let { RtdbClient.str(it, "id") } ?: "",
                bahan = if (isAdmin) bahan else bahan.copy(hargaRataRata = 0.0),
                jumlahKemasanBesar = kemasan,
                jumlahSatuanKecil = kecil,
                updatedAt = sg?.let { RtdbClient.str(it, "updated_at") } ?: "",
                hargaRataRata = if (isAdmin) bahan.hargaRataRata else null,
                hargaRataRataPerKemasan = if (isAdmin && bahan.punyaKemasan) {
                    BusinessMath.round2(bahan.hargaRataRata * bahan.isiPerKemasan)
                } else null,
                nilaiPersediaan = if (isAdmin) BusinessMath.round2(totalKecil * bahan.hargaRataRata) else null,
                bomPemakaian = bomItems
            )
        }
    }

    suspend fun updateStokGudang(
        bahanId: String,
        jumlahKemasanBesar: Int,
        jumlahSatuanKecil: Double,
        isiPerKemasan: Double,
        stokMinimum: Double
    ) {
        require(jumlahKemasanBesar >= 0 && jumlahSatuanKecil >= 0.0) { "Jumlah stok tidak boleh negatif" }
        val now = RtdbClient.nowLocalIso()

        // Update bahan pack & threshold settings
        RtdbClient.updateRecord(
            "bahan",
            bahanId,
            mapOf(
                "isi_per_kemasan" to if (isiPerKemasan > 0) isiPerKemasan else null,
                "stok_minimum" to stokMinimum.coerceAtLeast(0.0),
                "updated_at" to now
            )
        )

        // Update or insert stok_gudang
        val existing = RtdbClient.getList("stok_gudang").firstOrNull {
            RtdbClient.str(it, "bahan_id") == bahanId
        }
        val sgId = existing?.let { RtdbClient.str(it, "id") } ?: RtdbClient.newId("sg")
        RtdbClient.setRecord(
            "stok_gudang",
            sgId,
            mapOf(
                "id" to sgId,
                "bahan_id" to bahanId,
                "jumlah_kemasan_besar" to jumlahKemasanBesar,
                "jumlah_satuan_kecil" to BusinessMath.round2(jumlahSatuanKecil),
                "updated_at" to now
            )
        )
    }

    // ── Stok Titik (Read-Only from Last Physical Opname) ────────────────────

    suspend fun listStokTitik(titik: TitikStok): List<StokTitik> {
        val bahans = masterDataRepo.listBahan().filter { it.cocokUntukTitik(titik) }
        val stList = RtdbClient.getList("stok_titik").filter {
            RtdbClient.str(it, "titik").equals(titik.apiValue, ignoreCase = true)
        }
        val stByBahan = stList.associateBy { RtdbClient.str(it, "bahan_id") }

        return bahans.map { b ->
            val st = stByBahan[b.id]
            StokTitik(
                id = st?.let { RtdbClient.str(it, "id") } ?: "",
                bahan = b,
                titik = titik.apiValue,
                jumlah = st?.let { RtdbClient.dbl(it, "jumlah", 0.0) } ?: 0.0,
                updatedAt = st?.let { RtdbClient.str(it, "updated_at") } ?: ""
            )
        }
    }

    // ── Barang Masuk (Restock + Moving Weighted Average HPP) ────────────────

    suspend fun createBarangMasuk(
        user: Karyawan,
        items: List<BarangMasukInputItem>,
        catatan: String
    ) = stokMutex.withLock {
        require(items.isNotEmpty()) { "Minimal 1 item bahan masuk wajib diisi" }
        val bahanMap = masterDataRepo.listBahan().associateBy { it.id }
        val sgList = RtdbClient.getList("stok_gudang")
        val sgByBahan = sgList.associateBy { RtdbClient.str(it, "bahan_id") }.toMutableMap()

        val bmId = RtdbClient.newId("bm")
        val now = RtdbClient.nowLocalIso()

        // Validate all rows first
        for (item in items) {
            val b = bahanMap[item.bahanId] ?: throw IllegalArgumentException("Bahan tidak ditemukan")
            val masukKecil = item.jumlahKemasanBesar * b.isiEfektif + item.jumlahSatuanKecil
            require(masukKecil > 0.0) { "Jumlah masuk untuk ${b.nama} harus lebih dari 0" }
            require(item.hargaTotal > 0.0) { "Harga total untuk ${b.nama} harus lebih dari 0" }
        }

        RtdbClient.setRecord(
            "barang_masuk",
            bmId,
            mapOf(
                "id" to bmId,
                "karyawan_id" to user.id,
                "keterangan" to catatan.trim(),
                "waktu" to now,
                "created_at" to now
            )
        )

        for (item in items) {
            val b = bahanMap[item.bahanId]!!
            val sg = sgByBahan[b.id]
            val oldKemasan = sg?.let { RtdbClient.intVal(it, "jumlah_kemasan_besar", 0) } ?: 0
            val oldKecil = sg?.let { RtdbClient.dbl(it, "jumlah_satuan_kecil", 0.0) } ?: 0.0
            val totalLama = oldKemasan * b.isiEfektif + oldKecil
            val totalMasuk = item.jumlahKemasanBesar * b.isiEfektif + item.jumlahSatuanKecil

            val newAvg = BusinessMath.hitungMovingWeightedAvg(
                stokLamaKecil = totalLama,
                avgLama = b.hargaRataRata,
                masukKecil = totalMasuk,
                hargaTotalMasuk = item.hargaTotal
            )

            // Update bahan AVG price (AES-encrypted)
            RtdbClient.updateRecord(
                "bahan",
                b.id,
                mapOf("harga_rata_rata" to AesCryptoHelper.encryptDouble(newAvg), "updated_at" to now)
            )

            // Update stok_gudang (no auto-repacking)
            val sgId = sg?.let { RtdbClient.str(it, "id") } ?: RtdbClient.newId("sg")
            val newKemasan = oldKemasan + item.jumlahKemasanBesar
            val newKecil = BusinessMath.round2(oldKecil + item.jumlahSatuanKecil)
            val sgData = mapOf(
                "id" to sgId,
                "bahan_id" to b.id,
                "jumlah_kemasan_besar" to newKemasan,
                "jumlah_satuan_kecil" to newKecil,
                "updated_at" to now
            )
            RtdbClient.setRecord("stok_gudang", sgId, sgData)
            sgByBahan[b.id] = sgData

            // Save barang_masuk_detail
            val bmdId = RtdbClient.newId("bmd")
            RtdbClient.setRecord(
                "barang_masuk_detail",
                bmdId,
                mapOf(
                    "id" to bmdId,
                    "barang_masuk_id" to bmId,
                    "bahan_id" to b.id,
                    "jumlah_kemasan_besar" to item.jumlahKemasanBesar,
                    "jumlah_satuan_kecil" to item.jumlahSatuanKecil,
                    "harga_total" to item.hargaTotal
                )
            )
        }
    }

    suspend fun listBarangMasukRekap(
        startDate: String? = null,
        endDate: String? = null,
        areaFilter: String? = null
    ): BarangMasukRekapResponse {
        val bmRaw = RtdbClient.getList("barang_masuk")
        val detRaw = RtdbClient.getList("barang_masuk_detail")
        val bahanMap = masterDataRepo.listBahan().associateBy { it.id }
        val karyawanMap = RtdbClient.getMap("karyawan")

        val detByBm = detRaw.groupBy { RtdbClient.str(it, "barang_masuk_id") }
        val start = RtdbClient.parseLocalDate(startDate)
        val end = RtdbClient.parseLocalDate(endDate)

        val items = bmRaw.mapNotNull { bm ->
            val waktu = RtdbClient.str(bm, "waktu", RtdbClient.str(bm, "created_at"))
            val d = RtdbClient.parseLocalDate(waktu)
            if (start != null && d != null && d.isBefore(start)) return@mapNotNull null
            if (end != null && d != null && d.isAfter(end)) return@mapNotNull null

            val bmId = RtdbClient.str(bm, "id")
            val kId = RtdbClient.str(bm, "karyawan_id")
            val details = (detByBm[bmId] ?: emptyList()).mapNotNull { dm ->
                val bId = RtdbClient.str(dm, "bahan_id")
                val b = bahanMap[bId] ?: return@mapNotNull null
                if (!areaFilter.isNullOrBlank() && areaFilter != "semua" &&
                    b.area != "semua" && !b.area.equals(areaFilter, ignoreCase = true)
                ) return@mapNotNull null

                val kem = RtdbClient.intVal(dm, "jumlah_kemasan_besar", 0)
                val kec = RtdbClient.dbl(dm, "jumlah_satuan_kecil", 0.0)
                val totalKecil = kem * b.isiEfektif + kec
                val hargaTotal = RtdbClient.dbl(dm, "harga_total", 0.0)
                val perUnit = if (totalKecil > 0) BusinessMath.round2(hargaTotal / totalKecil) else 0.0
                val perKemasan = if (b.punyaKemasan && totalKecil > 0) {
                    BusinessMath.round2((hargaTotal * b.isiPerKemasan) / totalKecil)
                } else null
                BarangMasukRekapDetail(
                    id = RtdbClient.str(dm, "id"),
                    bahanId = bId,
                    namaBahan = b.nama,
                    satuan = b.satuan,
                    area = b.area,
                    isiPerKemasan = b.isiPerKemasan,
                    jumlahKemasanBesar = kem,
                    jumlahSatuanKecil = kec,
                    totalSatuanKecil = BusinessMath.round2(totalKecil),
                    hargaTotal = hargaTotal,
                    hargaPerSatuanKecil = perUnit,
                    hargaPerKemasan = perKemasan,
                    hargaRataRataSaatIni = b.hargaRataRata,
                    selisihVsAvg = BusinessMath.round2(perUnit - b.hargaRataRata)
                )
            }
            if (details.isEmpty()) return@mapNotNull null

            BarangMasukRekapItem(
                id = bmId,
                waktu = waktu,
                karyawanId = kId,
                namaKaryawan = karyawanMap[kId]?.let { RtdbClient.str(it, "nama") } ?: "Admin",
                catatan = RtdbClient.str(bm, "keterangan", RtdbClient.str(bm, "catatan")),
                jumlahItem = details.size,
                totalNilai = BusinessMath.round2(details.sumOf { it.hargaTotal }),
                details = details
            )
        }.sortedByDescending { it.waktu }

        return BarangMasukRekapResponse(
            totalTransaksi = items.size,
            totalItemMasuk = items.sumOf { it.jumlahItem },
            totalNilaiPembelian = BusinessMath.round2(items.sumOf { it.totalNilai }),
            items = items
        )
    }

    // ── Barang Keluar (Transfer Bar / Kitchen / Eksternal — NO stok_titik write!) ──

    suspend fun createBarangKeluar(
        user: Karyawan,
        titikTujuan: TitikStok,
        tujuanEksternal: String?,
        catatan: String?,
        items: List<BarangKeluarInputItem>
    ) = stokMutex.withLock {
        require(items.isNotEmpty()) { "Minimal 1 bahan keluar wajib dipilih" }
        if (titikTujuan == TitikStok.EKSTERNAL) {
            require(user.isAdminOrOwner) { "Transfer eksternal hanya dapat dilakukan oleh Admin/Owner" }
            require(!tujuanEksternal.isNullOrBlank()) { "Nama tujuan eksternal wajib diisi" }
        }

        val bahanMap = masterDataRepo.listBahan().associateBy { it.id }
        val sgList = RtdbClient.getList("stok_gudang")
        val sgByBahan = sgList.associateBy { RtdbClient.str(it, "bahan_id") }.toMutableMap()

        // Validate & compute deductions first
        data class PreparedLine(
            val bahan: Bahan,
            val sgId: String,
            val qtyKeluar: Double,
            val hargaSatuan: Double,
            val subtotalNilai: Double,
            val deduction: BusinessMath.GudangDeductionResult
        )

        val prepared = mutableListOf<PreparedLine>()
        for (item in items) {
            val b = bahanMap[item.bahanId] ?: throw IllegalArgumentException("Bahan tidak ditemukan")
            val sg = sgByBahan[b.id]
            val curKem = sg?.let { RtdbClient.intVal(it, "jumlah_kemasan_besar", 0) } ?: 0
            val curKec = sg?.let { RtdbClient.dbl(it, "jumlah_satuan_kecil", 0.0) } ?: 0.0
            val qtyKeluar = if (item.jumlahKemasanBesar > 0 || item.jumlahSatuanKecil > 0.0) {
                item.jumlahKemasanBesar * b.isiEfektif + item.jumlahSatuanKecil
            } else item.jumlahTotal

            val deduction = BusinessMath.deductGudangStock(
                currentKemasan = curKem,
                currentKecil = curKec,
                isiPerKemasan = b.isiPerKemasan,
                reqKemasan = item.jumlahKemasanBesar,
                reqKecil = item.jumlahSatuanKecil,
                reqTotal = qtyKeluar
            )
            val hargaSatuan = BusinessMath.round2(b.hargaRataRata)
            val subtotalNilai = BusinessMath.round2(qtyKeluar * hargaSatuan)
            val sgId = sg?.let { RtdbClient.str(it, "id") } ?: RtdbClient.newId("sg")
            prepared.add(PreparedLine(b, sgId, qtyKeluar, hargaSatuan, subtotalNilai, deduction))
        }

        val bkId = RtdbClient.newId("bk")
        val now = RtdbClient.nowLocalIso()
        val totalNilaiKeluar = BusinessMath.round2(prepared.sumOf { it.subtotalNilai })

        RtdbClient.setRecord(
            "barang_keluar",
            bkId,
            mapOf(
                "id" to bkId,
                "titik_tujuan" to titikTujuan.apiValue,
                "tujuan_eksternal" to if (titikTujuan == TitikStok.EKSTERNAL) tujuanEksternal?.trim() else null,
                "catatan" to catatan?.trim()?.takeIf { it.isNotEmpty() },
                "nilai_keluar" to totalNilaiKeluar,
                "karyawan_id" to user.id,
                "waktu" to now,
                "created_at" to now
            )
        )

        for (line in prepared) {
            // Deduct stok_gudang ONLY (stok_titik is strictly updated by physical opname)
            RtdbClient.setRecord(
                "stok_gudang",
                line.sgId,
                mapOf(
                    "id" to line.sgId,
                    "bahan_id" to line.bahan.id,
                    "jumlah_kemasan_besar" to line.deduction.sisaKemasan,
                    "jumlah_satuan_kecil" to line.deduction.sisaKecil,
                    "updated_at" to now
                )
            )
            val bkdId = RtdbClient.newId("bkd")
            RtdbClient.setRecord(
                "barang_keluar_detail",
                bkdId,
                mapOf(
                    "id" to bkdId,
                    "barang_keluar_id" to bkId,
                    "bahan_id" to line.bahan.id,
                    "jumlah" to BusinessMath.round2(line.qtyKeluar),
                    "harga_satuan" to line.hargaSatuan,
                    "subtotal_nilai" to line.subtotalNilai
                )
            )
        }
    }

    suspend fun listBarangKeluarRekap(
        isAdmin: Boolean,
        titikTujuan: String? = null,
        startDate: String? = null,
        endDate: String? = null
    ): BarangKeluarRekapResponse {
        val bkRaw = RtdbClient.getList("barang_keluar")
        val detRaw = RtdbClient.getList("barang_keluar_detail")
        val bahanMap = masterDataRepo.listBahan().associateBy { it.id }
        val karyawanMap = RtdbClient.getMap("karyawan")

        val detByBk = detRaw.groupBy { RtdbClient.str(it, "barang_keluar_id") }
        val start = RtdbClient.parseLocalDate(startDate)
        val end = RtdbClient.parseLocalDate(endDate)

        val items = bkRaw.mapNotNull { bk ->
            val tujuan = RtdbClient.str(bk, "titik_tujuan").lowercase()
            if (!titikTujuan.isNullOrBlank() && titikTujuan != "semua" && tujuan != titikTujuan.lowercase()) {
                return@mapNotNull null
            }
            val waktu = RtdbClient.str(bk, "waktu", RtdbClient.str(bk, "created_at"))
            val d = RtdbClient.parseLocalDate(waktu)
            if (start != null && d != null && d.isBefore(start)) return@mapNotNull null
            if (end != null && d != null && d.isAfter(end)) return@mapNotNull null

            val bkId = RtdbClient.str(bk, "id")
            val kId = RtdbClient.str(bk, "karyawan_id")
            val details = (detByBk[bkId] ?: emptyList()).mapNotNull { dm ->
                val bId = RtdbClient.str(dm, "bahan_id")
                val b = bahanMap[bId] ?: return@mapNotNull null
                val qty = RtdbClient.dbl(dm, "jumlah", 0.0)
                val kem = if (b.punyaKemasan) floor(qty / b.isiPerKemasan).toInt() else 0
                val kec = if (b.punyaKemasan) BusinessMath.round2(qty - kem * b.isiPerKemasan) else qty
                val hSat = if (isAdmin) RtdbClient.dbl(dm, "harga_satuan", b.hargaRataRata) else 0.0
                val sub = if (isAdmin) RtdbClient.dbl(dm, "subtotal_nilai", BusinessMath.round2(qty * hSat)) else 0.0
                BarangKeluarRekapDetail(
                    id = RtdbClient.str(dm, "id"),
                    bahanId = bId,
                    namaBahan = b.nama,
                    satuan = b.satuan,
                    isiPerKemasan = b.isiPerKemasan,
                    jumlahKemasanBesar = kem,
                    jumlahSatuanKecil = kec,
                    jumlah = qty,
                    hargaSatuan = hSat,
                    subtotalNilai = sub
                )
            }
            val nilai = if (isAdmin) RtdbClient.dbl(bk, "nilai_keluar", details.sumOf { it.subtotalNilai }) else 0.0
            BarangKeluarRekapItem(
                id = bkId,
                titikTujuan = tujuan,
                tujuanEksternal = RtdbClient.strOrNull(bk, "tujuan_eksternal"),
                catatan = RtdbClient.strOrNull(bk, "catatan"),
                nilaiKeluar = BusinessMath.round2(nilai),
                karyawanId = kId,
                namaKaryawan = karyawanMap[kId]?.let { RtdbClient.str(it, "nama") } ?: "Karyawan",
                waktu = waktu,
                details = details
            )
        }.sortedByDescending { it.waktu }

        return BarangKeluarRekapResponse(
            totalTransaksi = items.size,
            totalItemKeluar = items.sumOf { it.details.size },
            totalNilaiKeluar = if (isAdmin) BusinessMath.round2(items.sumOf { it.nilaiKeluar }) else 0.0,
            totalNilaiEksternal = if (isAdmin) BusinessMath.round2(items.filter { it.titikTujuan == "eksternal" }.sumOf { it.nilaiKeluar }) else 0.0,
            items = items
        )
    }

    // ── Submit Opname (Upsert, Carry Forward, Handover Mutasi, Susulan) ─────

    suspend fun submitOpname(
        user: Karyawan,
        activeShift: ShiftAktif?,
        titik: TitikStok,
        tipe: TipeOpname,
        requestedMetode: String, // hitung_manual | carry_forward
        itemCounts: Map<String, Double>,
        catatan: String
    ): Boolean = stokMutex.withLock {
        require(titik == TitikStok.BAR || titik == TitikStok.KITCHEN) { "Titik opname harus Bar atau Kitchen" }

        val shift = resolveShiftForOpname(user, activeShift, titik)
        val allOpnames = RtdbClient.getList("stok_opname")
        val allOpDetails = RtdbClient.getList("stok_opname_detail")

        // Enforce awal_shift before akhir_shift
        if (tipe == TipeOpname.AKHIR_SHIFT) {
            val hasAwal = allOpnames.any {
                RtdbClient.str(it, "jadwal_shift_id") == shift.id &&
                    RtdbClient.str(it, "titik").equals(titik.apiValue, ignoreCase = true) &&
                    RtdbClient.str(it, "tipe") == "awal_shift"
            }
            require(hasAwal) { "Opname Awal Shift harus disimpan terlebih dahulu sebelum Opname Akhir Shift" }
        }

        // Check susulan (past shift_end + 3h)
        val now = LocalDateTime.now()
        val shiftDate = RtdbClient.parseLocalDate(shift.tanggal) ?: LocalDate.now()
        val jm = RtdbClient.parseLocalTime(shift.jamMulai)
        val js = RtdbClient.parseLocalTime(shift.jamSelesai)
        var shiftEnd = LocalDateTime.of(shiftDate, js)
        if (!shiftEnd.isAfter(LocalDateTime.of(shiftDate, jm))) shiftEnd = shiftEnd.plusDays(1)
        val isSusulan = now.isAfter(shiftEnd.plusHours(BusinessMath.SHIFT_TOLERANSI_JAM))
        if (isSusulan && !user.isAdminOrOwner) {
            throw IllegalStateException("Jendela shift sudah habis, hanya admin yang dapat menyusulkan opname")
        }

        val finalMetode = if (isSusulan || tipe == TipeOpname.AKHIR_SHIFT) "hitung_manual" else requestedMetode
        val finalCatatan = catatan.trim().ifBlank { if (isSusulan) "Opname susulan otomatis" else "" }

        // Find last previous akhir_shift opname for handover comparison / carry-forward
        val prevAkhirOpname = allOpnames
            .filter {
                RtdbClient.str(it, "titik").equals(titik.apiValue, ignoreCase = true) &&
                    RtdbClient.str(it, "tipe") == "akhir_shift" &&
                    RtdbClient.str(it, "jadwal_shift_id") != shift.id
            }
            .maxByOrNull { RtdbClient.str(it, "waktu_opname") }

        val finalItems: Map<String, Double> = if (finalMetode == "carry_forward" && prevAkhirOpname != null) {
            val prevId = RtdbClient.str(prevAkhirOpname, "id")
            val prevTime = RtdbClient.str(prevAkhirOpname, "waktu_opname")
            val baseMap = allOpDetails
                .filter { RtdbClient.str(it, "stok_opname_id") == prevId }
                .associate { RtdbClient.str(it, "bahan_id") to RtdbClient.dbl(it, "jumlah", 0.0) }
                .toMutableMap()
            // Add transfers since previous opname
            val bkSince = RtdbClient.getList("barang_keluar").filter {
                RtdbClient.str(it, "titik_tujuan").equals(titik.apiValue, ignoreCase = true) &&
                    RtdbClient.str(it, "waktu") >= prevTime
            }.map { RtdbClient.str(it, "id") }.toSet()
            RtdbClient.getList("barang_keluar_detail")
                .filter { RtdbClient.str(it, "barang_keluar_id") in bkSince }
                .forEach { d ->
                    val bId = RtdbClient.str(d, "bahan_id")
                    baseMap[bId] = BusinessMath.round2((baseMap[bId] ?: 0.0) + RtdbClient.dbl(d, "jumlah", 0.0))
                }
            if (itemCounts.isNotEmpty()) itemCounts else baseMap
        } else {
            itemCounts
        }
        require(finalItems.isNotEmpty()) { "Minimal 1 bahan harus diisi jumlah fisiknya" }

        // Delete previous record for same (jadwal_shift_id, titik, tipe) on Edit/Revisi
        val existingSame = allOpnames.filter {
            RtdbClient.str(it, "jadwal_shift_id") == shift.id &&
                RtdbClient.str(it, "titik").equals(titik.apiValue, ignoreCase = true) &&
                RtdbClient.str(it, "tipe") == tipe.apiValue
        }
        for (oldOp in existingSame) {
            val oldId = RtdbClient.str(oldOp, "id")
            allOpDetails.filter { RtdbClient.str(it, "stok_opname_id") == oldId }.forEach { d ->
                RtdbClient.deleteRecord("stok_opname_detail", RtdbClient.str(d, "id"))
            }
            RtdbClient.deleteRecord("stok_opname", oldId)
        }

        val opId = RtdbClient.newId("opn")
        val nowIso = RtdbClient.nowLocalIso()
        RtdbClient.setRecord(
            "stok_opname",
            opId,
            mapOf(
                "id" to opId,
                "jadwal_shift_id" to shift.id,
                "titik" to titik.apiValue,
                "tipe" to tipe.apiValue,
                "metode" to finalMetode,
                "karyawan_id" to shift.karyawanId,
                "susulan" to isSusulan,
                "diinput_oleh" to user.id,
                "waktu_opname" to nowIso,
                "catatan" to finalCatatan,
                "created_at" to nowIso
            )
        )

        for ((bahanId, qty) in finalItems) {
            val detId = RtdbClient.newId("opnd")
            RtdbClient.setRecord(
                "stok_opname_detail",
                detId,
                mapOf(
                    "id" to detId,
                    "stok_opname_id" to opId,
                    "bahan_id" to bahanId,
                    "jumlah" to BusinessMath.round2(qty.coerceAtLeast(0.0))
                )
            )
        }

        // Log handover discrepancy mutation when manual awal_shift differs from previous akhir_shift + transfers
        if (tipe == TipeOpname.AWAL_SHIFT && finalMetode == "hitung_manual" && prevAkhirOpname != null) {
            val prevId = RtdbClient.str(prevAkhirOpname, "id")
            val prevTime = RtdbClient.str(prevAkhirOpname, "waktu_opname")
            val expMap = allOpDetails
                .filter { RtdbClient.str(it, "stok_opname_id") == prevId }
                .associate { RtdbClient.str(it, "bahan_id") to RtdbClient.dbl(it, "jumlah", 0.0) }
                .toMutableMap()
            val bkSince = RtdbClient.getList("barang_keluar").filter {
                RtdbClient.str(it, "titik_tujuan").equals(titik.apiValue, ignoreCase = true) &&
                    RtdbClient.str(it, "waktu") >= prevTime
            }.map { RtdbClient.str(it, "id") }.toSet()
            RtdbClient.getList("barang_keluar_detail")
                .filter { RtdbClient.str(it, "barang_keluar_id") in bkSince }
                .forEach { d ->
                    val bId = RtdbClient.str(d, "bahan_id")
                    expMap[bId] = BusinessMath.round2((expMap[bId] ?: 0.0) + RtdbClient.dbl(d, "jumlah", 0.0))
                }
            for ((bahanId, physVal) in finalItems) {
                val expVal = expMap[bahanId] ?: continue
                val diff = BusinessMath.round2(physVal - expVal)
                if (abs(diff) >= 0.01) {
                    val mId = RtdbClient.newId("mut")
                    RtdbClient.setRecord(
                        "mutasi_stok",
                        mId,
                        mapOf(
                            "id" to mId,
                            "bahan_id" to bahanId,
                            "titik" to titik.apiValue,
                            "jadwal_shift_id" to shift.id,
                            "tipe" to "selisih_handover",
                            "jumlah_selisih" to diff,
                            "keterangan" to "Selisih handover (fisik $physVal vs ekspektasi $expVal)",
                            "created_at" to nowIso
                        )
                    )
                }
            }
        }

        // Update stok_titik ONLY if no newer shift already has an opname for this titik
        val jadwalMap = RtdbClient.getMap("jadwal_shift")
        val hasNewerOpname = allOpnames.any { op ->
            if (!RtdbClient.str(op, "titik").equals(titik.apiValue, ignoreCase = true)) return@any false
            val otherJ = jadwalMap[RtdbClient.str(op, "jadwal_shift_id")] ?: return@any false
            val otherTgl = RtdbClient.str(otherJ, "tanggal")
            val otherJm = RtdbClient.str(otherJ, "jam_mulai")
            otherTgl > shift.tanggal || (otherTgl == shift.tanggal && otherJm > shift.jamMulai)
        }
        if (!hasNewerOpname) {
            val existingSt = RtdbClient.getList("stok_titik").filter {
                RtdbClient.str(it, "titik").equals(titik.apiValue, ignoreCase = true)
            }.associateBy { RtdbClient.str(it, "bahan_id") }
            for ((bahanId, qty) in finalItems) {
                val stId = existingSt[bahanId]?.let { RtdbClient.str(it, "id") } ?: RtdbClient.newId("st")
                RtdbClient.setRecord(
                    "stok_titik",
                    stId,
                    mapOf(
                        "id" to stId,
                        "bahan_id" to bahanId,
                        "titik" to titik.apiValue,
                        "jumlah" to BusinessMath.round2(qty.coerceAtLeast(0.0)),
                        "updated_at" to nowIso
                    )
                )
            }
        }
        !hasNewerOpname
    }

    private suspend fun resolveShiftForOpname(
        user: Karyawan,
        activeShift: ShiftAktif?,
        titik: TitikStok
    ): JadwalShift {
        if (!user.isAdminOrOwner) {
            val active = activeShift ?: attendanceRepo.getActiveShift(user)
                ?: throw IllegalStateException("Tidak ada shift aktif")
            require(active.isOnDuty) { "Anda harus absen masuk terlebih dahulu" }
            require(active.jadwal.areaKerja.equals(titik.apiValue, ignoreCase = true)) {
                "Anda hanya dapat melakukan opname pada titik ${active.jadwal.areaKerja}"
            }
            return active.jadwal
        }

        val today = RtdbClient.todayDate()
        val todayShifts = attendanceRepo.listJadwal(tanggal = today)
        todayShifts.firstOrNull { it.areaKerja.equals(titik.apiValue, ignoreCase = true) }?.let { return it }
        todayShifts.firstOrNull()?.let { return it }

        val synthId = "shift-${titik.apiValue}-${LocalDate.now().format(compactDateFmt)}"
        val now = RtdbClient.nowLocalIso()
        RtdbClient.setRecord(
            "jadwal_shift",
            synthId,
            mapOf(
                "id" to synthId,
                "karyawan_id" to user.id,
                "tanggal" to today,
                "shift" to "shift_1",
                "shift_nama" to "Shift ${titik.label}",
                "area_kerja" to titik.apiValue,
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
            shiftNama = "Shift ${titik.label}",
            areaKerja = titik.apiValue,
            jamMulai = "00:00:00",
            jamSelesai = "23:59:59"
        )
    }

    // ── Daily Opname Recap & BOM vs Physical Audit + Shift 1 vs Shift 2 ─────

    suspend fun getOpnameHarianAndAudit(
        tanggal: String,
        titikFilter: String = "semua" // semua | bar | kitchen
    ): Pair<OpnameHarianResponse, OpnameAuditResponse> {
        val bahans = masterDataRepo.listBahan()
        val menus = masterDataRepo.listMenus(true)
        val menuMap = menus.associateBy { it.id }
        val karyawanMap = RtdbClient.getMap("karyawan")
        val jadwalsAll = attendanceRepo.listJadwal(tanggal = tanggal)
        val jadwalMap = jadwalsAll.associateBy { it.id }
        val opnamesRaw = RtdbClient.getList("stok_opname")
        val opDetailsRaw = RtdbClient.getList("stok_opname_detail")
        val bkRaw = RtdbClient.getList("barang_keluar")
        val bkDetRaw = RtdbClient.getList("barang_keluar_detail")
        val trxRaw = RtdbClient.getList("transaksi")
        val trxDetRaw = RtdbClient.getList("transaksi_detail")
        val piRaw = RtdbClient.getList("pengeluaran_internal")
        val piItemRaw = RtdbClient.getList("pengeluaran_internal_item")
        val piBahanRaw = RtdbClient.getList("pengeluaran_internal_bahan")

        val opDetByOp = opDetailsRaw.groupBy { RtdbClient.str(it, "stok_opname_id") }
        val targetTitiks = when (titikFilter.lowercase()) {
            "bar" -> listOf("bar")
            "kitchen" -> listOf("kitchen")
            else -> listOf("bar", "kitchen")
        }

        // Filter opnames belonging to `tanggal`
        val dayOpnames = opnamesRaw.filter { op ->
            val t = RtdbClient.str(op, "titik").lowercase()
            if (t !in targetTitiks) return@filter false
            val jId = RtdbClient.str(op, "jadwal_shift_id")
            val jTgl = jadwalMap[jId]?.tanggal
            val wTgl = RtdbClient.parseLocalDate(RtdbClient.str(op, "waktu_opname"))?.format(RtdbClient.dateFmt)
            jTgl == tanggal || wTgl == tanggal
        }.sortedBy { RtdbClient.str(it, "waktu_opname") }

        val sesiList = dayOpnames.map { op ->
            val opId = RtdbClient.str(op, "id")
            val jId = RtdbClient.str(op, "jadwal_shift_id")
            val j = jadwalMap[jId]
            val kId = RtdbClient.str(op, "karyawan_id")
            val detMap = (opDetByOp[opId] ?: emptyList()).associate {
                RtdbClient.str(it, "bahan_id") to RtdbClient.dbl(it, "jumlah", 0.0)
            }
            OpnameHarianSesi(
                id = opId,
                jadwalShiftId = jId,
                shiftKey = j?.shift,
                shiftLabel = j?.displayShiftTitle,
                titik = RtdbClient.str(op, "titik").lowercase(),
                tipe = RtdbClient.str(op, "tipe"),
                metode = RtdbClient.str(op, "metode", "hitung_manual"),
                karyawanNama = karyawanMap[kId]?.let { RtdbClient.str(it, "nama") } ?: j?.karyawanNama,
                waktuOpname = RtdbClient.str(op, "waktu_opname"),
                catatan = RtdbClient.strOrNull(op, "catatan"),
                itemsCount = detMap.size,
                details = detMap
            )
        }

        // Transfers into bar/kitchen (strictly excluding eksternal)
        val bkById = bkRaw.filter { bk ->
            val tujuan = RtdbClient.str(bk, "titik_tujuan").lowercase()
            val wTgl = RtdbClient.parseLocalDate(RtdbClient.str(bk, "waktu", RtdbClient.str(bk, "created_at")))
                ?.format(RtdbClient.dateFmt)
            tujuan in targetTitiks && wTgl == tanggal
        }.associateBy { RtdbClient.str(it, "id") }

        val transferTotal = mutableMapOf<Pair<String, String>, Double>() // (bahanId, titik) -> qty
        for (d in bkDetRaw) {
            val bk = bkById[RtdbClient.str(d, "barang_keluar_id")] ?: continue
            val t = RtdbClient.str(bk, "titik_tujuan").lowercase()
            val bId = RtdbClient.str(d, "bahan_id")
            transferTotal[bId to t] = (transferTotal[bId to t] ?: 0.0) + RtdbClient.dbl(d, "jumlah", 0.0)
        }

        // POS BOM usage for completed transactions on `tanggal`
        val dayCompletedTrx = trxRaw.filter { trx ->
            val status = RtdbClient.str(trx, "status", "selesai").lowercase()
            val wTgl = RtdbClient.parseLocalDate(RtdbClient.str(trx, "waktu_transaksi", RtdbClient.str(trx, "created_at")))
                ?.format(RtdbClient.dateFmt)
            status == "selesai" && wTgl == tanggal
        }.associateBy { RtdbClient.str(it, "id") }

        var totalItemTerjual = 0
        val bomUsage = mutableMapOf<Pair<String, String>, Double>()
        val bomMenuDetails = mutableMapOf<Pair<String, String>, MutableMap<String, BomItemDetail>>()

        for (td in trxDetRaw) {
            val trxId = RtdbClient.str(td, "transaksi_id")
            if (trxId !in dayCompletedTrx) continue
            val qty = RtdbClient.intVal(td, "qty", 0)
            totalItemTerjual += qty
            val mId = RtdbClient.str(td, "menu_id")
            val menu = menuMap[mId] ?: continue
            val area = menu.areaProduksi.lowercase().ifBlank { "bar" }
            if (area !in targetTitiks) continue

            for (r in menu.resep) {
                val sub = r.jumlahTerpakai * qty
                val key = r.bahanId to area
                bomUsage[key] = (bomUsage[key] ?: 0.0) + sub
                val mapForBahan = bomMenuDetails.getOrPut(key) { linkedMapOf() }
                val prev = mapForBahan[menu.id]
                mapForBahan[menu.id] = if (prev == null) {
                    BomItemDetail(menu.id, menu.nama, qty, r.jumlahTerpakai, BusinessMath.round2(sub))
                } else {
                    prev.copy(
                        qtyTerjual = prev.qtyTerjual + qty,
                        subtotalBom = BusinessMath.round2(prev.subtotalBom + sub)
                    )
                }
            }
        }

        // Pengeluaran Internal BOM usage on `tanggal`
        val dayPiMap = piRaw.filter { RtdbClient.str(it, "tanggal") == tanggal }
            .associateBy { RtdbClient.str(it, "id") }
        val piItemById = piItemRaw.filter { RtdbClient.str(it, "pengeluaran_internal_id") in dayPiMap }
            .associateBy { RtdbClient.str(it, "id") }

        for (pb in piBahanRaw) {
            val item = piItemById[RtdbClient.str(pb, "pengeluaran_internal_item_id")] ?: continue
            val pi = dayPiMap[RtdbClient.str(item, "pengeluaran_internal_id")] ?: continue
            val area = RtdbClient.str(item, "area_produksi", "bar").lowercase()
            if (area !in targetTitiks) continue
            val bId = RtdbClient.str(pb, "bahan_id")
            val qtyBahan = RtdbClient.dbl(pb, "jumlah_terpakai", 0.0)
            val qtyItem = RtdbClient.intVal(item, "qty", 1)
            val pihak = RtdbClient.str(pi, "pihak", "internal").replaceFirstChar { it.uppercase() }
            val label = "[Internal · $pihak] ${RtdbClient.str(item, "nama_item")}"
            val key = bId to area
            bomUsage[key] = (bomUsage[key] ?: 0.0) + qtyBahan
            val mapForBahan = bomMenuDetails.getOrPut(key) { linkedMapOf() }
            val syntheticId = "internal-${RtdbClient.str(item, "id")}"
            val prev = mapForBahan[syntheticId]
            val takaran = if (qtyItem > 0) BusinessMath.round2(qtyBahan / qtyItem) else qtyBahan
            mapForBahan[syntheticId] = if (prev == null) {
                BomItemDetail(syntheticId, label, qtyItem, takaran, BusinessMath.round2(qtyBahan))
            } else {
                prev.copy(qtyTerjual = prev.qtyTerjual + qtyItem, subtotalBom = BusinessMath.round2(prev.subtotalBom + qtyBahan))
            }
        }

        // Build per-(bahan, titik) daily & audit items
        val harianItems = mutableListOf<OpnameHarianItem>()
        val auditItems = mutableListOf<OpnameAuditItem>()
        val comparisons = mutableListOf<ShiftComparisonItem>()

        for (titik in targetTitiks) {
            val titikEnum = TitikStok.fromApi(titik)
            val titikBahans = bahans.filter { it.cocokUntukTitik(titikEnum) }
            val titikSesi = sesiList.filter { it.titik == titik }
            val awalSesi = titikSesi.filter { it.tipe == "awal_shift" }
            val akhirSesi = titikSesi.filter { it.tipe == "akhir_shift" }

            // Identify Shift 1 & Shift 2 schedules for this titik
            val titikJadwals = jadwalsAll.filter { it.areaKerja == titik }.sortedBy { it.jamMulai }
            val jS1 = titikJadwals.firstOrNull { it.shift == "shift_1" } ?: titikJadwals.getOrNull(0)
            val jS2 = titikJadwals.firstOrNull { it.shift == "shift_2" } ?: titikJadwals.getOrNull(1)

            for (b in titikBahans) {
                val stokAwal = awalSesi.firstNotNullOfOrNull { it.details[b.id] }
                val stokAkhir = akhirSesi.lastOrNull { it.details.containsKey(b.id) }?.details?.get(b.id)
                val transfer = BusinessMath.round2(transferTotal[b.id to titik] ?: 0.0)
                val bom = BusinessMath.round2(bomUsage[b.id to titik] ?: 0.0)
                val diag = BusinessMath.diagnosaBomVsAktual(stokAwal, transfer, bom, stokAkhir)

                val harianStatus = when {
                    stokAwal == null && stokAkhir == null && transfer == 0.0 && bom == 0.0 -> "belum_opname"
                    stokAwal != null && stokAkhir != null -> "lengkap"
                    stokAwal != null -> "hanya_awal"
                    else -> "hanya_akhir"
                }

                harianItems.add(
                    OpnameHarianItem(
                        bahanId = b.id,
                        namaBahan = b.nama,
                        satuan = b.satuan,
                        titik = titik,
                        stokAwal = stokAwal,
                        transferMasuk = transfer,
                        pemakaianBom = bom,
                        ekspektasiStok = diag.ekspektasiStok,
                        stokAkhir = stokAkhir,
                        selisih = diag.pemakaianFisik,
                        selisihVsBom = diag.varians,
                        diagnosa = diag.diagnosa,
                        status = harianStatus
                    )
                )

                auditItems.add(
                    OpnameAuditItem(
                        bahanId = b.id,
                        namaBahan = b.nama,
                        satuan = b.satuan,
                        titik = titik,
                        stokAwal = stokAwal,
                        transferMasuk = transfer,
                        stokAkhir = stokAkhir,
                        pemakaianFisik = diag.pemakaianFisik,
                        pemakaianBom = bom,
                        ekspektasiStok = diag.ekspektasiStok,
                        selisihStokAkhirVsEkspektasi = diag.varians,
                        varians = diag.varians,
                        persentaseSelisih = diag.persentaseSelisih,
                        statusAudit = diag.statusAudit,
                        diagnosa = diag.diagnosa,
                        penjelasanDiagnosa = diag.penjelasan,
                        detailMenu = (bomMenuDetails[b.id to titik]?.values?.toList() ?: emptyList())
                            .sortedByDescending { it.subtotalBom }
                    )
                )

                // Shift 1 vs Shift 2 comparison (if at least 2 shifts or any shift opname exists)
                if (jS1 != null && jS2 != null && jS1.id != jS2.id) {
                    val s1Snap = buildShiftSnapshot(b.id, jS1, titikSesi, bkById, bkDetRaw, dayCompletedTrx, trxDetRaw, menuMap, titik, jS1)
                    val s2Snap = buildShiftSnapshot(b.id, jS2, titikSesi, bkById, bkDetRaw, dayCompletedTrx, trxDetRaw, menuMap, titik, jS1)
                    if (s1Snap.stokAwal != null || s1Snap.stokAkhir != null || s2Snap.stokAwal != null || s2Snap.stokAkhir != null) {
                        val handoverDiff = if (s1Snap.stokAkhir != null && s2Snap.stokAwal != null) {
                            BusinessMath.round2(s2Snap.stokAwal - s1Snap.stokAkhir)
                        } else null
                        val handoverStatus = when {
                            handoverDiff == null -> "belum_lengkap"
                            abs(handoverDiff) < 0.005 -> "sesuai"
                            handoverDiff < 0 -> "kurang"
                            else -> "lebih"
                        }
                        val note = when (handoverStatus) {
                            "sesuai" -> "Handover Shift 1 → Shift 2 cocok tepat"
                            "kurang" -> "Stok awal Shift 2 berkurang ${abs(handoverDiff!!)} ${b.satuan} dari akhir Shift 1"
                            "lebih" -> "Stok awal Shift 2 lebih banyak +${handoverDiff} ${b.satuan} dari akhir Shift 1"
                            else -> "Menunggu data opname akhir Shift 1 & awal Shift 2"
                        }
                        comparisons.add(
                            ShiftComparisonItem(
                                bahanId = b.id,
                                namaBahan = b.nama,
                                satuan = b.satuan,
                                titik = titik,
                                shift1 = s1Snap,
                                shift2 = s2Snap,
                                selisihAkhirS1VsAwalS2 = handoverDiff,
                                selisihStokAkhirS1VsS2 = if (s1Snap.stokAkhir != null && s2Snap.stokAkhir != null) {
                                    BusinessMath.round2(s2Snap.stokAkhir - s1Snap.stokAkhir)
                                } else null,
                                selisihPemakaianS1VsS2 = if (s1Snap.pemakaianAktual != null && s2Snap.pemakaianAktual != null) {
                                    BusinessMath.round2(s2Snap.pemakaianAktual - s1Snap.pemakaianAktual)
                                } else null,
                                selisihVariansS1VsS2 = if (s1Snap.selisihVsBom != null && s2Snap.selisihVsBom != null) {
                                    BusinessMath.round2(s2Snap.selisihVsBom - s1Snap.selisihVsBom)
                                } else null,
                                statusHandover = handoverStatus,
                                catatanPerbandingan = note
                            )
                        )
                    }
                }
            }
        }

        val sortedAudit = auditItems.sortedWith(
            compareBy<OpnameAuditItem>(
                {
                    when (it.statusAudit) {
                        "lebih_boros", "lebih_hemat" -> 0
                        "belum_lengkap" -> 1
                        else -> 2
                    }
                },
                { -(abs(it.varians ?: 0.0)) },
                { it.namaBahan.lowercase() }
            )
        )

        val sortedComparisons = comparisons.sortedWith(
            compareBy<ShiftComparisonItem>(
                { if (it.statusHandover in setOf("kurang", "lebih")) 0 else 1 },
                { -(abs(it.selisihAkhirS1VsAwalS2 ?: 0.0)) },
                { it.namaBahan.lowercase() }
            )
        )

        val summary = OpnameAuditSummary(
            totalTransaksi = dayCompletedTrx.size,
            totalItemTerjual = totalItemTerjual,
            totalBahanDiaudit = sortedAudit.size,
            bahanSesuai = sortedAudit.count { it.statusAudit == "sesuai" },
            bahanSelisih = sortedAudit.count { it.statusAudit in setOf("lebih_boros", "lebih_hemat") },
            bahanBelumLengkap = sortedAudit.count { it.statusAudit == "belum_lengkap" },
            bahanIndikasiTumpah = sortedAudit.count { it.statusAudit == "lebih_boros" },
            bahanSurplus = sortedAudit.count { it.statusAudit == "lebih_hemat" },
            totalShiftDibandingkan = sortedComparisons.size,
            handoverSelisihCount = sortedComparisons.count { it.statusHandover in setOf("kurang", "lebih") }
        )

        val harianResp = OpnameHarianResponse(
            tanggal = tanggal,
            titik = titikFilter,
            sesi = sesiList,
            items = harianItems,
            perbandinganShift = sortedComparisons
        )
        val auditResp = OpnameAuditResponse(
            tanggal = tanggal,
            titik = titikFilter,
            summary = summary,
            items = sortedAudit,
            perbandinganShift = sortedComparisons
        )
        return harianResp to auditResp
    }

    private fun buildShiftSnapshot(
        bahanId: String,
        shift: JadwalShift,
        titikSesi: List<OpnameHarianSesi>,
        bkById: Map<String, Map<String, Any?>>,
        bkDetRaw: List<Map<String, Any?>>,
        dayCompletedTrx: Map<String, Map<String, Any?>>,
        trxDetRaw: List<Map<String, Any?>>,
        menuMap: Map<String, com.example.kyfein_frontend.data.model.MenuItemModel>,
        titik: String,
        shift1: JadwalShift
    ): ShiftOpnameSnapshot {
        val sSesi = titikSesi.filter { it.jadwalShiftId == shift.id }
        val awal = sSesi.firstOrNull { it.tipe == "awal_shift" }?.details?.get(bahanId)
        val akhir = sSesi.lastOrNull { it.tipe == "akhir_shift" }?.details?.get(bahanId)

        val jm = RtdbClient.parseLocalTime(shift.jamMulai)
        val js = RtdbClient.parseLocalTime(shift.jamSelesai)
        val s1End = RtdbClient.parseLocalTime(shift1.jamSelesai)

        fun belongsToShift(waktu: String): Boolean {
            val t = RtdbClient.parseLocalDateTime(waktu)?.toLocalTime() ?: LocalTime.NOON
            return if (js.isAfter(jm)) !t.isBefore(jm) && !t.isAfter(js)
            else !t.isBefore(jm) || !t.isAfter(js)
        }

        val transfer = bkDetRaw.filter { d ->
            val bk = bkById[RtdbClient.str(d, "barang_keluar_id")] ?: return@filter false
            RtdbClient.str(d, "bahan_id") == bahanId &&
                RtdbClient.str(bk, "titik_tujuan").equals(titik, ignoreCase = true) &&
                belongsToShift(RtdbClient.str(bk, "waktu", RtdbClient.str(bk, "created_at")))
        }.sumOf { RtdbClient.dbl(it, "jumlah", 0.0) }

        var bom = 0.0
        for (td in trxDetRaw) {
            val trx = dayCompletedTrx[RtdbClient.str(td, "transaksi_id")] ?: continue
            val waktu = RtdbClient.str(trx, "waktu_transaksi", RtdbClient.str(trx, "created_at"))
            val trxTime = RtdbClient.parseLocalDateTime(waktu)?.toLocalTime() ?: LocalTime.NOON
            val inShift = if (shift.id == shift1.id) trxTime.isBefore(s1End) else !trxTime.isBefore(s1End)
            if (!inShift) continue
            val menu = menuMap[RtdbClient.str(td, "menu_id")] ?: continue
            if (!menu.areaProduksi.equals(titik, ignoreCase = true)) continue
            val r = menu.resep.firstOrNull { it.bahanId == bahanId } ?: continue
            bom += r.jumlahTerpakai * RtdbClient.intVal(td, "qty", 0)
        }

        val diag = BusinessMath.diagnosaBomVsAktual(awal, BusinessMath.round2(transfer), BusinessMath.round2(bom), akhir)
        return ShiftOpnameSnapshot(
            shiftKey = shift.shift,
            shiftLabel = shift.displayShiftTitle,
            jadwalShiftId = shift.id,
            karyawanNama = shift.karyawanNama,
            stokAwal = awal,
            transferMasuk = BusinessMath.round2(transfer),
            pemakaianBom = BusinessMath.round2(bom),
            ekspektasiStok = diag.ekspektasiStok,
            stokAkhir = akhir,
            pemakaianAktual = diag.pemakaianFisik,
            selisihVsBom = diag.varians,
            statusAudit = diag.statusAudit,
            diagnosa = diag.diagnosa
        )
    }
}
