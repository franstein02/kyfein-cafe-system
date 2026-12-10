package com.example.kyfein_frontend.data.repository

import com.example.kyfein_frontend.data.model.BahanHargaMonitorItem
import com.example.kyfein_frontend.data.model.DashboardOverviewData
import com.example.kyfein_frontend.data.model.EmployeeBehaviorSummary
import com.example.kyfein_frontend.data.model.EmployeeShiftLog
import com.example.kyfein_frontend.data.model.ExpenseBreakdownEntry
import com.example.kyfein_frontend.data.model.ExpenseBreakdownReport
import com.example.kyfein_frontend.data.model.HppMenuReport
import com.example.kyfein_frontend.data.model.HppResepLine
import com.example.kyfein_frontend.data.model.Karyawan
import com.example.kyfein_frontend.data.model.KategoriPengeluaran
import com.example.kyfein_frontend.data.model.MenuHppMarginItem
import com.example.kyfein_frontend.data.model.Pengeluaran
import com.example.kyfein_frontend.data.model.PengeluaranInternal
import com.example.kyfein_frontend.data.model.PengeluaranInternalBahan
import com.example.kyfein_frontend.data.model.PengeluaranInternalCreateItem
import com.example.kyfein_frontend.data.model.PengeluaranInternalItem
import com.example.kyfein_frontend.data.model.PeriodProfitReport
import com.example.kyfein_frontend.data.model.SalesChartPoint
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.domain.AesCryptoHelper
import com.example.kyfein_frontend.domain.BusinessMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

class ReportingRepository(
    private val masterDataRepo: MasterDataRepository
) {
    private val dayLabelFmt = DateTimeFormatter.ofPattern("d MMM", Locale("id", "ID"))
    private val monthLabelFmt = DateTimeFormatter.ofPattern("MMM yy", Locale("id", "ID"))

    // ── Kategori Pengeluaran CRUD ───────────────────────────────────────────

    suspend fun listKategoriPengeluaran(includeNonaktif: Boolean = true): List<KategoriPengeluaran> {
        return RtdbClient.getList("kategori_pengeluaran").map { m ->
            KategoriPengeluaran(
                id = RtdbClient.str(m, "id"),
                nama = RtdbClient.str(m, "nama"),
                statusAktif = RtdbClient.boolVal(m, "status_aktif", true),
                createdAt = RtdbClient.str(m, "created_at")
            )
        }.filter { includeNonaktif || it.statusAktif }
            .sortedBy { it.nama.lowercase() }
    }

    suspend fun createKategoriPengeluaran(nama: String): KategoriPengeluaran {
        val clean = nama.trim()
        require(clean.isNotBlank()) { "Nama kategori biaya wajib diisi" }
        val existing = listKategoriPengeluaran(true)
        require(existing.none { it.nama.equals(clean, ignoreCase = true) }) {
            "Kategori biaya '$clean' sudah ada"
        }
        val id = RtdbClient.newId("kpeng")
        val now = RtdbClient.nowLocalIso()
        RtdbClient.setRecord(
            "kategori_pengeluaran",
            id,
            mapOf("id" to id, "nama" to clean, "status_aktif" to true, "created_at" to now)
        )
        return KategoriPengeluaran(id, clean, true, now)
    }

    suspend fun updateKategoriPengeluaran(id: String, nama: String? = null, statusAktif: Boolean? = null) {
        val updates = mutableMapOf<String, Any?>()
        if (nama != null) {
            val clean = nama.trim()
            require(clean.isNotBlank()) { "Nama kategori biaya wajib diisi" }
            val existing = listKategoriPengeluaran(true)
            require(existing.none { it.id != id && it.nama.equals(clean, ignoreCase = true) }) {
                "Kategori biaya '$clean' sudah ada"
            }
            updates["nama"] = clean
        }
        if (statusAktif != null) updates["status_aktif"] = statusAktif
        if (updates.isNotEmpty()) RtdbClient.updateRecord("kategori_pengeluaran", id, updates)
    }

    // ── Pengeluaran Operasional CRUD (+ virtual belanja_bahan rows) ─────────

    suspend fun listPengeluaran(
        tipeFilter: String = "", // "" | bulanan | mendadak | belanja_bahan
        includeBarangMasuk: Boolean = true
    ): List<Pengeluaran> {
        val katMap = listKategoriPengeluaran(true).associateBy { it.id }
        val out = mutableListOf<Pengeluaran>()

        if (tipeFilter != "belanja_bahan") {
            val raw = RtdbClient.getList("pengeluaran")
            for (m in raw) {
                val tipe = RtdbClient.str(m, "tipe", "mendadak").lowercase()
                if (tipeFilter.isNotBlank() && tipe != tipeFilter) continue
                val katId = RtdbClient.strOrNull(m, "kategori_id")
                val namaPeng = RtdbClient.strOrNull(m, "nama_pengeluaran")
                val ket = RtdbClient.decStrOrNull(m, "keterangan")
                val namaKat = when {
                    !katId.isNullOrBlank() -> katMap[katId]?.nama ?: "Lainnya"
                    !namaPeng.isNullOrBlank() -> namaPeng
                    !ket.isNullOrBlank() -> ket
                    else -> "Pengeluaran Mendadak"
                }
                val nominal = RtdbClient.dbl(m, "nominal", 0.0)
                val bulanStr = RtdbClient.strOrNull(m, "bulan")
                val ym = parseYearMonth(bulanStr)
                val daysInMonth = ym?.lengthOfMonth()
                val proRata = if (tipe == "bulanan" && daysInMonth != null && daysInMonth > 0) {
                    BusinessMath.round2(nominal / daysInMonth)
                } else null

                out.add(
                    Pengeluaran(
                        id = RtdbClient.str(m, "id"),
                        kategoriId = katId,
                        namaKategori = namaKat,
                        namaPengeluaran = namaPeng,
                        tipe = tipe,
                        nominal = nominal,
                        bulan = bulanStr,
                        tanggal = RtdbClient.strOrNull(m, "tanggal"),
                        keterangan = ket,
                        dicatatOleh = RtdbClient.strOrNull(m, "dicatat_oleh"),
                        createdAt = RtdbClient.str(m, "created_at"),
                        proRataHarian = proRata,
                        jumlahHariBulan = daysInMonth,
                        sumber = "operasional",
                        editable = true
                    )
                )
            }
        }

        if ((includeBarangMasuk && tipeFilter.isBlank()) || tipeFilter == "belanja_bahan") {
            val bmRaw = RtdbClient.getList("barang_masuk")
            val bmdRaw = RtdbClient.getList("barang_masuk_detail")
            val bmdByBm = bmdRaw.groupBy { RtdbClient.str(it, "barang_masuk_id") }
            for (bm in bmRaw) {
                val bmId = RtdbClient.str(bm, "id")
                val details = bmdByBm[bmId] ?: emptyList()
                val total = BusinessMath.round2(details.sumOf { RtdbClient.dbl(it, "harga_total", 0.0) })
                if (total <= 0.0) continue
                val waktu = RtdbClient.str(bm, "waktu", RtdbClient.str(bm, "created_at"))
                val ket = RtdbClient.str(bm, "keterangan", "Barang masuk gudang").ifBlank { "Barang masuk gudang" }
                out.add(
                    Pengeluaran(
                        id = "bm-$bmId",
                        kategoriId = "stok-gudang",
                        namaKategori = "Belanja Stok Bahan (Gudang)",
                        tipe = "belanja_bahan",
                        nominal = total,
                        tanggal = RtdbClient.parseLocalDate(waktu)?.format(RtdbClient.dateFmt),
                        keterangan = "$ket (${details.size} item bahan)",
                        dicatatOleh = RtdbClient.strOrNull(bm, "karyawan_id"),
                        createdAt = waktu,
                        sumber = "barang_masuk",
                        jumlahItem = details.size,
                        editable = false
                    )
                )
            }
        }
        return out.sortedByDescending { it.createdAt }
    }

    suspend fun createPengeluaran(
        user: Karyawan,
        tipe: String, // bulanan | mendadak
        kategoriId: String?,
        namaPengeluaran: String?,
        nominal: Double,
        bulan: String?,   // yyyy-MM or yyyy-MM-01
        tanggal: String?, // yyyy-MM-dd
        keterangan: String?
    ) {
        require(nominal > 0.0) { "Nominal pengeluaran harus lebih dari 0" }
        val cleanTipe = tipe.lowercase()
        val nowYm = YearMonth.now()

        val finalKatId: String?
        val finalNamaPeng: String?
        val finalBulan: String?
        val finalTanggal: String?

        if (cleanTipe == "bulanan") {
            require(!kategoriId.isNullOrBlank()) { "Kategori biaya wajib dipilih untuk pengeluaran bulanan" }
            val ym = parseYearMonth(bulan)
                ?: throw IllegalArgumentException("Bulan wajib diisi untuk pengeluaran bulanan")
            require(ym == nowYm) { "Pengeluaran bulanan hanya dapat dicatat untuk bulan berjalan (${nowYm})" }

            val existing = RtdbClient.getList("pengeluaran")
            require(existing.none {
                RtdbClient.str(it, "tipe") == "bulanan" &&
                    RtdbClient.strOrNull(it, "kategori_id") == kategoriId &&
                    parseYearMonth(RtdbClient.strOrNull(it, "bulan")) == ym
            }) { "Pengeluaran bulanan untuk kategori ini di bulan $ym sudah pernah dicatat" }

            finalKatId = kategoriId
            finalNamaPeng = null
            finalBulan = ym.atDay(1).format(RtdbClient.dateFmt)
            finalTanggal = null
        } else {
            require(!tanggal.isNullOrBlank()) { "Tanggal wajib diisi untuk pengeluaran mendadak" }
            val cleanNama = namaPengeluaran?.trim()?.takeIf { it.isNotEmpty() }
            val cleanKet = keterangan?.trim()?.takeIf { it.isNotEmpty() }
            require(!kategoriId.isNullOrBlank() || cleanNama != null || cleanKet != null) {
                "Isi nama pengeluaran atau keterangan"
            }
            finalKatId = kategoriId?.takeIf { it.isNotBlank() }
            finalNamaPeng = cleanNama ?: (if (finalKatId == null) cleanKet else null)
            finalBulan = null
            finalTanggal = tanggal
        }

        val id = RtdbClient.newId("peng")
        RtdbClient.setRecord(
            "pengeluaran",
            id,
            mapOf(
                "id" to id,
                "kategori_id" to finalKatId,
                "nama_pengeluaran" to finalNamaPeng,
                "tipe" to cleanTipe,
                "nominal" to BusinessMath.round2(nominal),
                "bulan" to finalBulan,
                "tanggal" to finalTanggal,
                "keterangan" to AesCryptoHelper.encrypt(keterangan?.trim()?.takeIf { it.isNotEmpty() }),
                "dicatat_oleh" to user.id,
                "created_at" to RtdbClient.nowLocalIso()
            )
        )
    }

    suspend fun updatePengeluaran(
        id: String,
        nominal: Double,
        namaPengeluaran: String?,
        keterangan: String?
    ) {
        require(nominal > 0.0) { "Nominal harus lebih dari 0" }
        val updates = mutableMapOf<String, Any?>(
            "nominal" to BusinessMath.round2(nominal),
            "keterangan" to AesCryptoHelper.encrypt(keterangan?.trim()?.takeIf { it.isNotEmpty() })
        )
        if (namaPengeluaran != null) {
            updates["nama_pengeluaran"] = namaPengeluaran.trim().takeIf { it.isNotEmpty() }
        }
        RtdbClient.updateRecord("pengeluaran", id, updates)
    }

    suspend fun deletePengeluaran(id: String) {
        RtdbClient.deleteRecord("pengeluaran", id)
    }

    // ── Pengeluaran Internal (Internal Consumption & BOM Tracking) ──────────

    suspend fun listPengeluaranInternal(
        user: Karyawan,
        startDate: String? = null,
        endDate: String? = null,
        pihakFilter: String = "semua"
    ): List<PengeluaranInternal> {
        val isAdmin = user.isAdminOrOwner
        val hidePricing = !isAdmin
        val today = RtdbClient.todayDate()
        val effectiveStart = if (!isAdmin && startDate.isNullOrBlank() && endDate.isNullOrBlank()) today else startDate
        val effectiveEnd = if (!isAdmin && startDate.isNullOrBlank() && endDate.isNullOrBlank()) today else endDate

        val piRaw = RtdbClient.getList("pengeluaran_internal")
        val itemRaw = RtdbClient.getList("pengeluaran_internal_item")
        val bahanDetRaw = RtdbClient.getList("pengeluaran_internal_bahan")
        val bahanMap = masterDataRepo.listBahan().associateBy { it.id }
        val karyawanMap = RtdbClient.getMap("karyawan")

        val itemsByPi = itemRaw.groupBy { RtdbClient.str(it, "pengeluaran_internal_id") }
        val bahanByItem = bahanDetRaw.groupBy { RtdbClient.str(it, "pengeluaran_internal_item_id") }

        val start = RtdbClient.parseLocalDate(effectiveStart)
        val end = RtdbClient.parseLocalDate(effectiveEnd)

        return piRaw.mapNotNull { pi ->
            val tgl = RtdbClient.str(pi, "tanggal")
            val d = RtdbClient.parseLocalDate(tgl)
            if (start != null && d != null && d.isBefore(start)) return@mapNotNull null
            if (end != null && d != null && d.isAfter(end)) return@mapNotNull null
            val pihak = RtdbClient.str(pi, "pihak", "barista").lowercase()
            if (pihakFilter != "semua" && pihakFilter.isNotBlank() && pihak != pihakFilter.lowercase()) {
                return@mapNotNull null
            }

            val piId = RtdbClient.str(pi, "id")
            val pencatatId = RtdbClient.str(pi, "dicatat_oleh")
            val items = (itemsByPi[piId] ?: emptyList()).map { itMap ->
                val itId = RtdbClient.str(itMap, "id")
                val bList = (bahanByItem[itId] ?: emptyList()).map { bMap ->
                    val bId = RtdbClient.str(bMap, "bahan_id")
                    val b = bahanMap[bId]
                    PengeluaranInternalBahan(
                        id = RtdbClient.str(bMap, "id"),
                        bahanId = bId,
                        namaBahan = b?.nama ?: "Bahan",
                        satuan = b?.satuan ?: "",
                        jumlahTerpakai = RtdbClient.dbl(bMap, "jumlah_terpakai", 0.0),
                        hargaSatuanSnapshot = if (hidePricing) 0.0 else RtdbClient.dbl(bMap, "harga_satuan_snapshot", 0.0),
                        subtotalBiaya = if (hidePricing) 0.0 else RtdbClient.dbl(bMap, "subtotal_biaya", 0.0)
                    )
                }
                PengeluaranInternalItem(
                    id = itId,
                    tipeItem = RtdbClient.str(itMap, "tipe_item", "menu_resmi"),
                    menuId = RtdbClient.strOrNull(itMap, "menu_id"),
                    namaItem = RtdbClient.str(itMap, "nama_item"),
                    areaProduksi = RtdbClient.str(itMap, "area_produksi", "bar"),
                    qty = RtdbClient.intVal(itMap, "qty", 1),
                    hppSatuan = if (hidePricing) 0.0 else RtdbClient.dbl(itMap, "hpp_satuan", 0.0),
                    subtotalBiaya = if (hidePricing) 0.0 else RtdbClient.dbl(itMap, "subtotal_biaya", 0.0),
                    bahanDetails = bList
                )
            }

            PengeluaranInternal(
                id = piId,
                pihak = pihak,
                namaPenerima = RtdbClient.strOrNull(pi, "nama_penerima"),
                tanggal = tgl,
                waktu = RtdbClient.str(pi, "waktu", RtdbClient.str(pi, "created_at")),
                catatan = RtdbClient.strOrNull(pi, "catatan"),
                totalBiaya = if (hidePricing) 0.0 else RtdbClient.dbl(pi, "total_biaya", 0.0),
                dicatatOleh = pencatatId,
                namaPencatat = karyawanMap[pencatatId]?.let { RtdbClient.str(it, "nama") } ?: "Karyawan",
                createdAt = RtdbClient.str(pi, "created_at"),
                items = items
            )
        }.sortedByDescending { it.waktu }
    }

    suspend fun createPengeluaranInternal(
        user: Karyawan,
        pihak: String,
        namaPenerima: String?,
        tanggal: String,
        catatan: String?,
        items: List<PengeluaranInternalCreateItem>
    ) {
        require(items.isNotEmpty()) { "Minimal 1 item konsumsi internal wajib diisi" }
        val menusMap = masterDataRepo.listMenus(true).associateBy { it.id }
        val bahanMap = masterDataRepo.listBahan().associateBy { it.id }

        val piId = RtdbClient.newId("pi")
        val nowIso = RtdbClient.nowLocalIso()
        var grandTotal = 0.0

        val itemRecords = mutableListOf<Map<String, Any?>>()
        val bahanRecords = mutableListOf<Map<String, Any?>>()

        for (req in items) {
            require(req.qty > 0) { "Qty harus minimal 1" }
            val itemId = RtdbClient.newId("pii")
            val namaItem: String
            val area: String
            val menuId: String?
            val perPortionBom: Map<String, Double>

            if (req.tipeItem == "menu_resmi") {
                val menu = menusMap[req.menuId]
                    ?: throw IllegalArgumentException("Menu resmi tidak ditemukan")
                namaItem = menu.nama
                area = menu.areaProduksi.ifBlank { "bar" }
                menuId = menu.id
                perPortionBom = menu.resep.associate { it.bahanId to it.jumlahTerpakai }
            } else {
                namaItem = req.namaItem?.trim()?.takeIf { it.isNotEmpty() }
                    ?: throw IllegalArgumentException("Nama menu custom wajib diisi")
                area = req.areaProduksi.lowercase().takeIf { it in setOf("bar", "kitchen") } ?: "bar"
                menuId = null
                val merged = linkedMapOf<String, Double>()
                for ((bId, qty) in req.bahanItems) {
                    if (bId.isNotBlank() && qty > 0) merged[bId] = (merged[bId] ?: 0.0) + qty
                }
                require(merged.isNotEmpty()) { "Menu custom wajib memiliki minimal 1 bahan" }
                perPortionBom = merged
            }

            var unitHpp = 0.0
            for ((bId, takaran) in perPortionBom) {
                val b = bahanMap[bId] ?: throw IllegalArgumentException("Bahan tidak ditemukan")
                val totalQtyBahan = BusinessMath.round2(takaran * req.qty)
                val snapAvg = BusinessMath.round2(b.hargaRataRata)
                val subBiaya = BusinessMath.round2(totalQtyBahan * snapAvg)
                unitHpp += takaran * b.hargaRataRata

                val pbId = RtdbClient.newId("pib")
                bahanRecords.add(
                    mapOf(
                        "id" to pbId,
                        "pengeluaran_internal_item_id" to itemId,
                        "bahan_id" to bId,
                        "jumlah_terpakai" to totalQtyBahan,
                        "harga_satuan_snapshot" to snapAvg,
                        "subtotal_biaya" to subBiaya
                    )
                )
            }

            val roundedUnitHpp = BusinessMath.round2(unitHpp)
            val subItemBiaya = BusinessMath.round2(roundedUnitHpp * req.qty)
            grandTotal += subItemBiaya

            itemRecords.add(
                mapOf(
                    "id" to itemId,
                    "pengeluaran_internal_id" to piId,
                    "tipe_item" to req.tipeItem,
                    "menu_id" to menuId,
                    "nama_item" to namaItem,
                    "area_produksi" to area,
                    "qty" to req.qty,
                    "hpp_satuan" to roundedUnitHpp,
                    "subtotal_biaya" to subItemBiaya
                )
            )
        }

        RtdbClient.setRecord(
            "pengeluaran_internal",
            piId,
            mapOf(
                "id" to piId,
                "pihak" to pihak.lowercase(),
                "nama_penerima" to namaPenerima?.trim()?.takeIf { it.isNotEmpty() },
                "tanggal" to tanggal.ifBlank { RtdbClient.todayDate() },
                "waktu" to nowIso,
                "catatan" to catatan?.trim()?.takeIf { it.isNotEmpty() },
                "total_biaya" to BusinessMath.round2(grandTotal),
                "dicatat_oleh" to user.id,
                "created_at" to nowIso
            )
        )
        for (ir in itemRecords) RtdbClient.setRecord("pengeluaran_internal_item", ir["id"].toString(), ir)
        for (br in bahanRecords) RtdbClient.setRecord("pengeluaran_internal_bahan", br["id"].toString(), br)
    }

    suspend fun deletePengeluaranInternal(id: String) {
        val items = RtdbClient.getList("pengeluaran_internal_item")
            .filter { RtdbClient.str(it, "pengeluaran_internal_id") == id }
        val itemIds = items.map { RtdbClient.str(it, "id") }.toSet()
        val bahans = RtdbClient.getList("pengeluaran_internal_bahan")
            .filter { RtdbClient.str(it, "pengeluaran_internal_item_id") in itemIds }

        for (b in bahans) RtdbClient.deleteRecord("pengeluaran_internal_bahan", RtdbClient.str(b, "id"))
        for (i in items) RtdbClient.deleteRecord("pengeluaran_internal_item", RtdbClient.str(i, "id"))
        RtdbClient.deleteRecord("pengeluaran_internal", id)
    }

    // ── Period Profit, Cashflow, Stock Valuation & Attendance Behavior ──────

    suspend fun getPeriodProfitReport(startDate: LocalDate, endDate: LocalDate): PeriodProfitReport {
        val snapshot = loadAnalyticsSnapshot()
        return computePeriodReport(startDate, endDate, snapshot, includeLogs = true, strictBehaviorRange = true)
    }

    suspend fun getExpenseBreakdown(startDate: LocalDate, endDate: LocalDate): ExpenseBreakdownReport {
        val snapshot = loadAnalyticsSnapshot()
        val katMap = snapshot.katPengeluaranMap

        val byKat = mutableMapOf<String, Pair<String, Double>>() // katId -> (name, total)
        fun addKat(id: String, name: String, amount: Double) {
            if (amount <= 0.0) return
            val prev = byKat[id]
            byKat[id] = name to ((prev?.second ?: 0.0) + amount)
        }

        // 1. Mendadak
        for (p in snapshot.pengeluaran) {
            if (RtdbClient.str(p, "tipe") != "mendadak") continue
            val d = RtdbClient.parseLocalDate(RtdbClient.strOrNull(p, "tanggal")) ?: continue
            if (d.isBefore(startDate) || d.isAfter(endDate)) continue
            val katId = RtdbClient.strOrNull(p, "kategori_id")
            val nom = RtdbClient.dbl(p, "nominal", 0.0)
            if (katId.isNullOrBlank()) {
                addKat("mendadak-insidental", "Pengeluaran Mendadak (Insidental)", nom)
            } else {
                addKat(katId, katMap[katId] ?: "Lainnya", nom)
            }
        }

        // 2. Bulanan pro-rata per category
        val bulananByKat = mutableMapOf<String, MutableMap<YearMonth, Double>>()
        for (p in snapshot.pengeluaran) {
            if (RtdbClient.str(p, "tipe") != "bulanan") continue
            val katId = RtdbClient.strOrNull(p, "kategori_id") ?: "lainnya"
            val ym = parseYearMonth(RtdbClient.strOrNull(p, "bulan")) ?: continue
            val nom = RtdbClient.dbl(p, "nominal", 0.0)
            val mMap = bulananByKat.getOrPut(katId) { mutableMapOf() }
            mMap[ym] = (mMap[ym] ?: 0.0) + nom
        }
        for ((katId, ymMap) in bulananByKat) {
            val proRata = BusinessMath.hitungProRataBulanan(startDate, endDate, ymMap)
            if (proRata > 0.0) addKat(katId, katMap[katId] ?: "Lainnya", proRata)
        }

        // 3. Pengeluaran Internal
        val totalInternal = BusinessMath.round2(
            snapshot.pengeluaranInternal.filter { pi ->
                val d = RtdbClient.parseLocalDate(RtdbClient.str(pi, "tanggal"))
                d != null && !d.isBefore(startDate) && !d.isAfter(endDate)
            }.sumOf { RtdbClient.dbl(it, "total_biaya", 0.0) }
        )
        if (totalInternal > 0.0) {
            addKat("pengeluaran-internal", "Pengeluaran Internal (Konsumsi Tim/Owner)", totalInternal)
        }

        val totalPengeluaran = BusinessMath.round2(byKat.values.sumOf { BusinessMath.round2(it.second) })
        val items = byKat.entries
            .map { (id, pair) ->
                val rounded = BusinessMath.round2(pair.second)
                ExpenseBreakdownEntry(
                    kategoriId = id,
                    namaKategori = pair.first,
                    totalNominal = rounded,
                    persentase = if (totalPengeluaran > 0) BusinessMath.round2(rounded / totalPengeluaran * 100.0) else 0.0
                )
            }
            .sortedByDescending { it.totalNominal }

        // 4. Net stock purchase (bruto barang_masuk - eksternal barang_keluar)
        val bmBruto = computeBarangMasukTotal(startDate, endDate, snapshot)
        val bkEksternal = computeBarangKeluarEksternalTotal(startDate, endDate, snapshot)
        val belanjaBahanBersih = BusinessMath.round2((bmBruto - bkEksternal).coerceAtLeast(0.0))
        val totalSemua = BusinessMath.round2(totalPengeluaran + belanjaBahanBersih)

        val withBahan = (byKat.entries.map { it.key to it.value } +
            (if (belanjaBahanBersih > 0.0) listOf("stok-gudang" to ("Belanja Stok Bahan (Gudang)" to belanjaBahanBersih)) else emptyList()))
            .map { (id, pair) ->
                val rounded = BusinessMath.round2(pair.second)
                ExpenseBreakdownEntry(
                    kategoriId = id,
                    namaKategori = pair.first,
                    totalNominal = rounded,
                    persentase = if (totalSemua > 0) BusinessMath.round2(rounded / totalSemua * 100.0) else 0.0
                )
            }
            .sortedByDescending { it.totalNominal }

        return ExpenseBreakdownReport(
            totalPengeluaran = totalPengeluaran,
            totalPengeluaranInternal = totalInternal,
            totalBelanjaBahan = belanjaBahanBersih,
            totalSemuaPengeluaran = totalSemua,
            items = items,
            itemsDenganBahan = withBahan
        )
    }

    // ── HPP & Margin Menu Report + Bahan Harga Monitor ──────────────────────

    suspend fun getHppMenuReport(areaFilter: String = "semua", includeNonaktif: Boolean = false): HppMenuReport {
        val menus = masterDataRepo.listMenus(includeNonaktif)
            .filter { areaFilter == "semua" || it.areaProduksi.equals(areaFilter, ignoreCase = true) }
        val bahans = masterDataRepo.listBahan()
        val bahanMap = bahans.associateBy { it.id }

        val completedTrxIds = RtdbClient.getList("transaksi")
            .filter { RtdbClient.str(it, "status", "selesai").lowercase() == "selesai" }
            .map { RtdbClient.str(it, "id") }.toSet()
        val trxDets = RtdbClient.getList("transaksi_detail")
            .filter { RtdbClient.str(it, "transaksi_id") in completedTrxIds }

        val soldQtyByMenu = mutableMapOf<String, Int>()
        val soldHppSumByMenu = mutableMapOf<String, Double>()
        for (d in trxDets) {
            val mId = RtdbClient.str(d, "menu_id")
            val qty = RtdbClient.intVal(d, "qty", 0)
            val hpp = RtdbClient.decDbl(d, "hpp_satuan", 0.0)
            soldQtyByMenu[mId] = (soldQtyByMenu[mId] ?: 0) + qty
            soldHppSumByMenu[mId] = (soldHppSumByMenu[mId] ?: 0.0) + qty * hpp
        }

        val menuHppItems = menus.map { menu ->
            val rawHpp = menu.resep.sumOf { r ->
                val avg = bahanMap[r.bahanId]?.hargaRataRata ?: 0.0
                r.jumlahTerpakai * avg
            }
            val hppSaatIni = BusinessMath.round2(rawHpp)
            val lines = menu.resep.map { r ->
                val avg = bahanMap[r.bahanId]?.hargaRataRata ?: 0.0
                val sub = BusinessMath.round2(r.jumlahTerpakai * avg)
                val pct = if (rawHpp > 0) BusinessMath.round2(sub / rawHpp * 100.0) else 0.0
                HppResepLine(r.bahanId, r.namaBahan, r.satuan, r.jumlahTerpakai, avg, sub, pct)
            }.sortedByDescending { it.subtotalHpp }

            val labaKotor = BusinessMath.round2(menu.harga - hppSaatIni)
            val margin = if (menu.harga > 0) BusinessMath.round2(labaKotor / menu.harga * 100.0) else 0.0
            val qtySold = soldQtyByMenu[menu.id] ?: 0
            val avgSoldHpp = if (qtySold > 0) BusinessMath.round2((soldHppSumByMenu[menu.id] ?: 0.0) / qtySold) else null
            val deltaHpp = if (avgSoldHpp != null && menu.resep.isNotEmpty()) {
                BusinessMath.round2(hppSaatIni - avgSoldHpp)
            } else null

            MenuHppMarginItem(
                menuId = menu.id,
                kodeMenu = menu.kodeMenu,
                namaMenu = menu.nama,
                namaKategori = menu.namaKategori,
                areaProduksi = menu.areaProduksi,
                statusAktif = menu.statusAktif,
                hargaJual = menu.harga,
                hppSaatIni = hppSaatIni,
                labaKotor = labaKotor,
                marginPersen = margin,
                punyaResep = menu.resep.isNotEmpty(),
                qtyTerjual = qtySold,
                hppTerjualRataRata = avgSoldHpp,
                selisihHppVsRataTerjual = deltaHpp,
                resepDetails = lines
            )
        }

        // Latest purchase price per bahan
        val bmMap = RtdbClient.getMap("barang_masuk")
        val bmdRaw = RtdbClient.getList("barang_masuk_detail")
        val latestPurchaseUnit = mutableMapOf<String, Pair<String, Double>>() // bahanId -> (waktu, unitPrice)
        for (d in bmdRaw) {
            val bId = RtdbClient.str(d, "bahan_id")
            val b = bahanMap[bId] ?: continue
            val bm = bmMap[RtdbClient.str(d, "barang_masuk_id")] ?: continue
            val waktu = RtdbClient.str(bm, "waktu", RtdbClient.str(bm, "created_at"))
            val totalKecil = RtdbClient.intVal(d, "jumlah_kemasan_besar", 0) * b.isiEfektif +
                RtdbClient.dbl(d, "jumlah_satuan_kecil", 0.0)
            if (totalKecil <= 0.0) continue
            val unitPrice = BusinessMath.round2(RtdbClient.dbl(d, "harga_total", 0.0) / totalKecil)
            val prev = latestPurchaseUnit[bId]
            if (prev == null || waktu > prev.first) {
                latestPurchaseUnit[bId] = waktu to unitPrice
            }
        }

        val bahanMonitor = bahans
            .filter { areaFilter == "semua" || it.area == "semua" || it.area.equals(areaFilter, ignoreCase = true) }
            .map { b ->
                val lastPrice = latestPurchaseUnit[b.id]?.second
                val relatedMenus = menus.count { m -> m.resep.any { it.bahanId == b.id } }
                BahanHargaMonitorItem(
                    bahanId = b.id,
                    namaBahan = b.nama,
                    satuan = b.satuan,
                    area = b.area,
                    hargaRataRata = b.hargaRataRata,
                    hargaBeliTerakhir = lastPrice,
                    selisihTerakhirVsAvg = lastPrice?.let { BusinessMath.round2(it - b.hargaRataRata) },
                    jumlahMenuTerkait = relatedMenus
                )
            }

        val beresep = menuHppItems.filter { it.punyaResep }
        val avgMargin = if (beresep.isNotEmpty()) BusinessMath.round2(beresep.map { it.marginPersen }.average()) else 0.0

        return HppMenuReport(
            jumlahMenuBeresep = beresep.size,
            rataRataMarginPersen = avgMargin,
            jumlahMenuMarginTipis = beresep.count { it.marginPersen < 30.0 },
            jumlahMenuTanpaResep = menuHppItems.count { !it.punyaResep },
            menus = menuHppItems,
            bahanMonitor = bahanMonitor
        )
    }

    // ── Admin Dashboard Overview + Interactive Sales Chart ──────────────────

    suspend fun getDashboardOverview(
        preset: String = "hari_ini",
        customStart: LocalDate? = null,
        customEnd: LocalDate? = null,
        chartMode: String = "auto" // auto | jam
    ): DashboardOverviewData {
        val today = LocalDate.now()
        val (startDate, endDate) = when (preset) {
            "7_hari" -> today.minusDays(6) to today
            "30_hari" -> today.minusDays(29) to today
            "bulan_ini" -> today.withDayOfMonth(1) to today
            "custom" -> (customStart ?: today.minusDays(6)) to (customEnd ?: today)
            else -> today to today
        }

        val snapshot = loadAnalyticsSnapshot()
        val report = computePeriodReport(startDate, endDate, snapshot, includeLogs = false, strictBehaviorRange = false)

        // Previous period comparison
        val periodDays = (endDate.toEpochDay() - startDate.toEpochDay() + 1).coerceAtLeast(1)
        val prevEnd = startDate.minusDays(1)
        val prevStart = prevEnd.minusDays(periodDays - 1)
        val prevReport = computePeriodReport(prevStart, prevEnd, snapshot, includeLogs = false, strictBehaviorRange = true)
        val deltaPct = when {
            prevReport.totalPenjualan > 0.0 ->
                BusinessMath.round1((report.totalPenjualan - prevReport.totalPenjualan) / prevReport.totalPenjualan * 100.0)
            report.totalPenjualan > 0.0 -> 100.0
            else -> null
        }

        val avgTrx = if (report.jumlahTransaksi > 0) {
            BusinessMath.round2(report.totalPenjualan / report.jumlahTransaksi)
        } else 0.0

        val (granularity, cStart, cEnd, points) = buildSalesChart(startDate, endDate, chartMode, snapshot)

        return DashboardOverviewData(
            preset = preset,
            startDate = startDate.format(RtdbClient.dateFmt),
            endDate = endDate.format(RtdbClient.dateFmt),
            totalPenjualan = report.totalPenjualan,
            perubahanPenjualanPersen = deltaPct,
            totalCash = report.totalCash,
            totalQris = report.totalQris,
            totalDebit = report.totalDebit,
            totalHpp = report.totalHppTeoritis,
            totalPengeluaran = BusinessMath.round2(report.totalOperasional + report.pengeluaranInternal),
            netProfit = report.netProfit,
            marginProfitPersen = if (report.totalPenjualan > 0) BusinessMath.round1(report.netProfit / report.totalPenjualan * 100.0) else 0.0,
            jumlahTransaksi = report.jumlahTransaksi,
            jumlahTransaksiDibatalkan = report.jumlahTransaksiDibatalkan,
            rataRataTransaksi = avgTrx,
            totalBelanjaBahanBersih = report.totalBelanjaBarangMasukBersih,
            totalPengeluaranKas = report.totalPengeluaranKas,
            arusKasBersih = report.arusKasBersih,
            nilaiAsetStokSaatIni = report.nilaiAsetStokSaatIni,
            chartGranularity = granularity,
            chartStartDate = cStart.format(RtdbClient.dateFmt),
            chartEndDate = cEnd.format(RtdbClient.dateFmt),
            grafikPenjualan = points,
            tingkatKetepatanTimPersen = report.tingkatKetepatanTimPersen,
            totalHadirTim = report.totalHadir,
            totalTelatTim = report.totalTelat,
            totalAlphaTim = report.totalAlpha,
            perilakuKaryawan = report.absensiPerKaryawan
        )
    }

    // ── Internal Analytics Computation Engine ───────────────────────────────

    private data class AnalyticsSnapshot(
        val transaksi: List<Map<String, Any?>>,
        val transaksiDetail: List<Map<String, Any?>>,
        val menus: Map<String, com.example.kyfein_frontend.data.model.MenuItemModel>,
        val bahans: List<com.example.kyfein_frontend.data.model.Bahan>,
        val stokGudang: List<Map<String, Any?>>,
        val stokTitik: List<Map<String, Any?>>,
        val barangMasuk: List<Map<String, Any?>>,
        val barangMasukDetail: List<Map<String, Any?>>,
        val barangKeluar: List<Map<String, Any?>>,
        val stokOpname: List<Map<String, Any?>>,
        val pengeluaran: List<Map<String, Any?>>,
        val pengeluaranInternal: List<Map<String, Any?>>,
        val katPengeluaranMap: Map<String, String>,
        val karyawan: List<Karyawan>,
        val jadwalShift: List<Map<String, Any?>>,
        val absensi: List<Map<String, Any?>>,
        val izinTelat: List<Map<String, Any?>>,
        val izinTidakMasuk: List<Map<String, Any?>>,
        val tukarShift: List<Map<String, Any?>>
    )

    private suspend fun loadAnalyticsSnapshot(): AnalyticsSnapshot = coroutineScope {
        val menusD = async(Dispatchers.IO) { masterDataRepo.listMenus(true).associateBy { it.id } }
        val bahansD = async(Dispatchers.IO) { masterDataRepo.listBahan() }
        val katPengD = async(Dispatchers.IO) { listKategoriPengeluaran(true).associate { it.id to it.nama } }
        val karD = async(Dispatchers.IO) { masterDataRepo.listKaryawan(true) }
        val trxD = async(Dispatchers.IO) { RtdbClient.getList("transaksi") }
        val trxDetD = async(Dispatchers.IO) { RtdbClient.getList("transaksi_detail") }
        val sgD = async(Dispatchers.IO) { RtdbClient.getList("stok_gudang") }
        val stD = async(Dispatchers.IO) { RtdbClient.getList("stok_titik") }
        val bmD = async(Dispatchers.IO) { RtdbClient.getList("barang_masuk") }
        val bmdD = async(Dispatchers.IO) { RtdbClient.getList("barang_masuk_detail") }
        val bkD = async(Dispatchers.IO) { RtdbClient.getList("barang_keluar") }
        val opD = async(Dispatchers.IO) { RtdbClient.getList("stok_opname") }
        val pengD = async(Dispatchers.IO) { RtdbClient.getList("pengeluaran") }
        val piD = async(Dispatchers.IO) { RtdbClient.getList("pengeluaran_internal") }
        val jdwD = async(Dispatchers.IO) { RtdbClient.getList("jadwal_shift") }
        val absD = async(Dispatchers.IO) { RtdbClient.getList("absensi") }
        val izTD = async(Dispatchers.IO) { RtdbClient.getList("izin_telat") }
        val izAD = async(Dispatchers.IO) { RtdbClient.getList("izin_tidak_masuk") }
        val tsD = async(Dispatchers.IO) { RtdbClient.getList("tukar_shift") }

        AnalyticsSnapshot(
            transaksi = trxD.await(),
            transaksiDetail = trxDetD.await(),
            menus = menusD.await(),
            bahans = bahansD.await(),
            stokGudang = sgD.await(),
            stokTitik = stD.await(),
            barangMasuk = bmD.await(),
            barangMasukDetail = bmdD.await(),
            barangKeluar = bkD.await(),
            stokOpname = opD.await(),
            pengeluaran = pengD.await(),
            pengeluaranInternal = piD.await(),
            katPengeluaranMap = katPengD.await(),
            karyawan = karD.await(),
            jadwalShift = jdwD.await(),
            absensi = absD.await(),
            izinTelat = izTD.await(),
            izinTidakMasuk = izAD.await(),
            tukarShift = tsD.await()
        )
    }

    private fun computePeriodReport(
        startDate: LocalDate,
        endDate: LocalDate,
        s: AnalyticsSnapshot,
        includeLogs: Boolean,
        strictBehaviorRange: Boolean
    ): PeriodProfitReport {
        val completedIds = mutableSetOf<String>()
        var totalPenjualan = 0.0
        var totalDiskon = 0.0
        var jmlTrx = 0
        var jmlBatal = 0
        var totalCash = 0.0
        var totalQris = 0.0
        var totalDebit = 0.0

        for (t in s.transaksi) {
            val d = RtdbClient.parseLocalDate(RtdbClient.str(t, "waktu_transaksi", RtdbClient.str(t, "created_at")))
                ?: continue
            if (d.isBefore(startDate) || d.isAfter(endDate)) continue
            val status = RtdbClient.str(t, "status", "selesai").lowercase()
            if (status == "dibatalkan") {
                jmlBatal++
                continue
            }
            if (status != "selesai") continue
            completedIds.add(RtdbClient.str(t, "id"))
            val total = RtdbClient.dbl(t, "total_harga", 0.0)
            totalPenjualan += total
            totalDiskon += RtdbClient.dbl(t, "diskon", 0.0)
            jmlTrx++
            when (RtdbClient.str(t, "metode_bayar").lowercase()) {
                "cash" -> totalCash += total
                "qris" -> totalQris += total
                "debit" -> totalDebit += total
            }
        }

        var totalHpp = 0.0
        var totalMinuman = 0
        var totalMakanan = 0
        val menuTanpaResep = linkedSetOf<String>()

        for (det in s.transaksiDetail) {
            if (RtdbClient.str(det, "transaksi_id") !in completedIds) continue
            val qty = RtdbClient.intVal(det, "qty", 0)
            val hppSat = RtdbClient.decDbl(det, "hpp_satuan", 0.0)
            totalHpp += hppSat * qty
            val mId = RtdbClient.str(det, "menu_id")
            val menu = s.menus[mId]
            val area = menu?.areaProduksi?.lowercase() ?: RtdbClient.str(det, "area_produksi", "kitchen").lowercase()
            if (area == "bar") totalMinuman += qty else totalMakanan += qty
            if (menu != null && menu.resep.isEmpty()) {
                menuTanpaResep.add(menu.nama)
            }
        }

        totalPenjualan = BusinessMath.round2(totalPenjualan)
        totalHpp = BusinessMath.round2(totalHpp)
        val labaKotor = BusinessMath.round2(totalPenjualan - totalHpp)
        val grossMargin = if (totalPenjualan > 0) BusinessMath.round2(labaKotor / totalPenjualan * 100.0) else 0.0

        // Monthly pro-rata & mendadak opex
        val monthlyTotals = mutableMapOf<YearMonth, Double>()
        var mendadak = 0.0
        for (p in s.pengeluaran) {
            val tipe = RtdbClient.str(p, "tipe").lowercase()
            val nom = RtdbClient.dbl(p, "nominal", 0.0)
            if (tipe == "bulanan") {
                val ym = parseYearMonth(RtdbClient.strOrNull(p, "bulan")) ?: continue
                monthlyTotals[ym] = (monthlyTotals[ym] ?: 0.0) + nom
            } else if (tipe == "mendadak") {
                val d = RtdbClient.parseLocalDate(RtdbClient.strOrNull(p, "tanggal")) ?: continue
                if (!d.isBefore(startDate) && !d.isAfter(endDate)) mendadak += nom
            }
        }
        val bulananProRata = BusinessMath.hitungProRataBulanan(startDate, endDate, monthlyTotals)
        mendadak = BusinessMath.round2(mendadak)
        val totalOps = BusinessMath.round2(bulananProRata + mendadak)

        val internalTotal = BusinessMath.round2(
            s.pengeluaranInternal.filter { pi ->
                val d = RtdbClient.parseLocalDate(RtdbClient.str(pi, "tanggal"))
                d != null && !d.isBefore(startDate) && !d.isAfter(endDate)
            }.sumOf { RtdbClient.dbl(it, "total_biaya", 0.0) }
        )

        val netProfit = BusinessMath.round2(labaKotor - totalOps - internalTotal)
        val netMargin = if (totalPenjualan > 0) BusinessMath.round2(netProfit / totalPenjualan * 100.0) else 0.0

        // Cashflow & Inventory movement
        val bmInRange = s.barangMasuk.filter { bm ->
            val d = RtdbClient.parseLocalDate(RtdbClient.str(bm, "waktu", RtdbClient.str(bm, "created_at")))
            d != null && !d.isBefore(startDate) && !d.isAfter(endDate)
        }
        val bmBruto = computeBarangMasukTotal(startDate, endDate, s)
        val bkInRange = s.barangKeluar.filter { bk ->
            val d = RtdbClient.parseLocalDate(RtdbClient.str(bk, "waktu", RtdbClient.str(bk, "created_at")))
            d != null && !d.isBefore(startDate) && !d.isAfter(endDate)
        }
        val bkEksternalList = bkInRange.filter { RtdbClient.str(it, "titik_tujuan").equals("eksternal", ignoreCase = true) }
        val bkEksternalVal = BusinessMath.round2(bkEksternalList.sumOf { RtdbClient.dbl(it, "nilai_keluar", 0.0) })
        val bmBersih = BusinessMath.round2((bmBruto - bkEksternalVal).coerceAtLeast(0.0))
        val totalPengeluaranKas = BusinessMath.round2(totalOps + bmBersih)
        val arusKasBersih = BusinessMath.round2(totalPenjualan - totalPengeluaranKas)
        val sesiOpnameCount = s.stokOpname.count { op ->
            val d = RtdbClient.parseLocalDate(RtdbClient.str(op, "waktu_opname"))
            d != null && !d.isBefore(startDate) && !d.isAfter(endDate)
        }

        // Point-in-time Stock Asset Valuation & Stok Menipis count
        val sgByBahan = s.stokGudang.associateBy { RtdbClient.str(it, "bahan_id") }
        val stByBahan = s.stokTitik.groupBy { RtdbClient.str(it, "bahan_id") }
        var asetGudang = 0.0
        var asetTitik = 0.0
        var menipisCount = 0
        for (b in s.bahans) {
            val sg = sgByBahan[b.id]
            val totGudang = if (sg != null) {
                RtdbClient.intVal(sg, "jumlah_kemasan_besar", 0) * b.isiEfektif +
                    RtdbClient.dbl(sg, "jumlah_satuan_kecil", 0.0)
            } else 0.0
            val totTitik = stByBahan[b.id]?.sumOf { RtdbClient.dbl(it, "jumlah", 0.0) } ?: 0.0
            asetGudang += totGudang * b.hargaRataRata
            asetTitik += totTitik * b.hargaRataRata
            if (b.batasMinimumSatuanKecil > 0.0 && (totGudang + totTitik) <= b.batasMinimumSatuanKecil) {
                menipisCount++
            }
        }
        asetGudang = BusinessMath.round2(asetGudang)
        asetTitik = BusinessMath.round2(asetTitik)

        // Employee Behavior Summary
        val behStart = if (!strictBehaviorRange && (endDate.toEpochDay() - startDate.toEpochDay()) < 6) {
            endDate.minusDays(29)
        } else startDate
        val behaviors = buildEmployeeBehavior(behStart, endDate, s, includeLogs)
        val totShift = behaviors.sumOf { it.totalShiftTerjadwal }
        val totHadir = behaviors.sumOf { it.totalHadir }
        val totTepat = behaviors.sumOf { it.tepatWaktuCount }
        val totTelat = behaviors.sumOf { it.telatCount }
        val totAlpha = behaviors.sumOf { it.tanpaKeteranganCount }
        val totLupa = behaviors.sumOf { it.lupaAbsenPulangCount }
        val teamPunctuality = if (totHadir > 0) BusinessMath.round1(totTepat.toDouble() / totHadir * 100.0) else 100.0

        return PeriodProfitReport(
            startDate = startDate.format(RtdbClient.dateFmt),
            endDate = endDate.format(RtdbClient.dateFmt),
            totalPenjualan = totalPenjualan,
            totalDiskon = BusinessMath.round2(totalDiskon),
            jumlahTransaksi = jmlTrx,
            jumlahTransaksiDibatalkan = jmlBatal,
            totalItemTerjual = totalMinuman + totalMakanan,
            totalMinumanTerjual = totalMinuman,
            totalMakananTerjual = totalMakanan,
            totalHppTeoritis = totalHpp,
            menuTanpaResep = menuTanpaResep.toList(),
            labaKotor = labaKotor,
            grossMarginPersen = grossMargin,
            pengeluaranBulananProRata = bulananProRata,
            pengeluaranMendadak = mendadak,
            pengeluaranInternal = internalTotal,
            totalOperasional = totalOps,
            netProfit = netProfit,
            netMarginPersen = netMargin,
            totalCash = BusinessMath.round2(totalCash),
            totalQris = BusinessMath.round2(totalQris),
            totalDebit = BusinessMath.round2(totalDebit),
            jumlahBarangMasuk = bmInRange.size,
            totalBelanjaBarangMasuk = bmBruto,
            jumlahBarangKeluar = bkInRange.size,
            jumlahBarangKeluarEksternal = bkEksternalList.size,
            totalBarangKeluarEksternal = bkEksternalVal,
            totalBelanjaBarangMasukBersih = bmBersih,
            totalPengeluaranKas = totalPengeluaranKas,
            arusKasBersih = arusKasBersih,
            jumlahSesiOpname = sesiOpnameCount,
            nilaiAsetStokGudang = asetGudang,
            nilaiAsetStokTitik = asetTitik,
            nilaiAsetStokSaatIni = BusinessMath.round2(asetGudang + asetTitik),
            jumlahStokMenipis = menipisCount,
            totalShiftTerjadwal = totShift,
            totalHadir = totHadir,
            totalTelat = totTelat,
            totalAlpha = totAlpha,
            totalLupaPulang = totLupa,
            tingkatKetepatanTimPersen = teamPunctuality,
            absensiPerKaryawan = behaviors
        )
    }

    private fun buildEmployeeBehavior(
        startDate: LocalDate,
        endDate: LocalDate,
        s: AnalyticsSnapshot,
        includeLogs: Boolean
    ): List<EmployeeBehaviorSummary> {
        val now = LocalDateTime.now()
        val activeEmployees = s.karyawan.filter { !it.isAdminOrOwner && it.statusAktif }
        val absByJadwal = s.absensi.associateBy { RtdbClient.str(it, "jadwal_shift_id") }
        val izinTelatByJadwal = s.izinTelat.groupBy { RtdbClient.str(it, "jadwal_shift_id") }
        val izinAbsenByJadwal = s.izinTidakMasuk.groupBy { RtdbClient.str(it, "jadwal_shift_id") }

        return activeEmployees.map { emp ->
            val empJadwals = s.jadwalShift.filter { j ->
                val d = RtdbClient.parseLocalDate(RtdbClient.str(j, "tanggal"))
                RtdbClient.str(j, "karyawan_id") == emp.id && d != null && !d.isBefore(startDate) && !d.isAfter(endDate)
            }.sortedByDescending { RtdbClient.str(it, "tanggal") }

            var totalShift = 0
            var totalHadir = 0
            var tepatCount = 0
            var telatCount = 0
            var totalMenitTelat = 0
            var lupaPulangCount = 0
            var alphaCount = 0
            var izinTelatCount = 0
            var izinAbsenCount = 0
            val logs = mutableListOf<EmployeeShiftLog>()

            for (j in empJadwals) {
                val jId = RtdbClient.str(j, "id")
                val tglStr = RtdbClient.str(j, "tanggal")
                val d = RtdbClient.parseLocalDate(tglStr) ?: continue
                val jm = RtdbClient.parseLocalTime(RtdbClient.str(j, "jam_mulai"))
                val js = RtdbClient.parseLocalTime(RtdbClient.str(j, "jam_selesai"))
                val startDt = LocalDateTime.of(d, jm)
                var endDt = LocalDateTime.of(d, js)
                if (!endDt.isAfter(startDt)) endDt = endDt.plusDays(1)

                val abs = absByJadwal[jId]
                val izT = izinTelatByJadwal[jId] ?: emptyList()
                val izA = izinAbsenByJadwal[jId] ?: emptyList()
                if (izT.isNotEmpty()) izinTelatCount++
                if (izA.isNotEmpty()) izinAbsenCount++

                if (!startDt.isAfter(now) || abs != null) totalShift++

                val status: String
                var menitTelat = 0
                var lupaPulang = false
                if (abs != null) {
                    totalHadir++
                    menitTelat = RtdbClient.intVal(abs, "menit_telat", 0)
                    if (menitTelat > 0) {
                        telatCount++
                        totalMenitTelat += menitTelat
                        status = "terlambat"
                    } else {
                        tepatCount++
                        status = "tepat_waktu"
                    }
                    val stPulang = RtdbClient.strOrNull(abs, "status_pulang")
                    val jamPulang = RtdbClient.strOrNull(abs, "jam_pulang")
                    if (stPulang == "lupa_absen" || (jamPulang == null && endDt.plusMinutes(BusinessMath.LUPA_PULANG_THRESHOLD_MENIT).isBefore(now))) {
                        lupaPulang = true
                        lupaPulangCount++
                    }
                } else {
                    status = when {
                        izA.any { RtdbClient.str(it, "status") == "disetujui" } -> "izin_tidak_masuk"
                        endDt.isBefore(now) -> {
                            alphaCount++
                            "alpha"
                        }
                        izA.isNotEmpty() -> "izin_tidak_masuk"
                        else -> "belum_mulai"
                    }
                }

                if (includeLogs) {
                    logs.add(
                        EmployeeShiftLog(
                            tanggal = tglStr,
                            shiftLabel = RtdbClient.str(j, "shift_nama").ifBlank { RtdbClient.str(j, "shift") },
                            areaKerja = RtdbClient.str(j, "area_kerja", emp.effectiveDivisi),
                            status = status,
                            jamMasuk = abs?.let { RtdbClient.strOrNull(it, "jam_masuk") },
                            jamPulang = abs?.let { RtdbClient.strOrNull(it, "jam_pulang") },
                            menitTelat = menitTelat,
                            lupaPulang = lupaPulang
                        )
                    )
                }
            }

            val tukarCount = s.tukarShift.count { ts ->
                val d = RtdbClient.parseLocalDate(RtdbClient.str(ts, "diajukan_at"))
                RtdbClient.str(ts, "karyawan_pengaju_id") == emp.id &&
                    d != null && !d.isBefore(startDate) && !d.isAfter(endDate)
            }

            val rataTelat = if (telatCount > 0) BusinessMath.round1(totalMenitTelat.toDouble() / telatCount) else 0.0
            val ketepatan = if (totalHadir > 0) BusinessMath.round1(tepatCount.toDouble() / totalHadir * 100.0) else 100.0
            val (kategori, ringkasan) = BusinessMath.classifyEmployeeBehavior(
                totalHadir, telatCount, totalMenitTelat, alphaCount, lupaPulangCount, izinAbsenCount
            )

            EmployeeBehaviorSummary(
                karyawanId = emp.id,
                nama = emp.nama,
                divisi = emp.effectiveDivisi,
                totalShiftTerjadwal = totalShift,
                totalHadir = totalHadir,
                tepatWaktuCount = tepatCount,
                telatCount = telatCount,
                totalMenitTelat = totalMenitTelat,
                rataMenitTelat = rataTelat,
                lupaAbsenPulangCount = lupaPulangCount,
                tanpaKeteranganCount = alphaCount,
                izinTelatCount = izinTelatCount,
                izinTidakMasukCount = izinAbsenCount,
                tukarShiftCount = tukarCount,
                tingkatKetepatanPersen = ketepatan,
                kategoriPerilaku = kategori,
                ringkasanPerilaku = ringkasan,
                logs = logs
            )
        }.sortedWith(
            compareBy<EmployeeBehaviorSummary>(
                {
                    when (it.kategoriPerilaku) {
                        "perlu_perhatian" -> 0
                        "waspada" -> 1
                        "disiplin" -> 2
                        else -> 3
                    }
                },
                { -it.telatCount },
                { -it.tanpaKeteranganCount },
                { -it.lupaAbsenPulangCount },
                { -it.totalMenitTelat },
                { it.nama.lowercase() }
            )
        )
    }

    private data class ChartResult(
        val granularity: String,
        val start: LocalDate,
        val end: LocalDate,
        val points: List<SalesChartPoint>
    )

    private fun buildSalesChart(
        startDate: LocalDate,
        endDate: LocalDate,
        chartMode: String,
        s: AnalyticsSnapshot
    ): ChartResult {
        val spanDays = endDate.toEpochDay() - startDate.toEpochDay()

        // Hourly chart for single day when chartMode == "jam"
        if (spanDays == 0L && chartMode == "jam") {
            val hppByTrx = s.transaksiDetail.groupBy { RtdbClient.str(it, "transaksi_id") }
                .mapValues { (_, list) -> list.sumOf { RtdbClient.decDbl(it, "hpp_satuan", 0.0) * RtdbClient.intVal(it, "qty", 0) } }
            val byHourSales = mutableMapOf<Int, Double>()
            val byHourHpp = mutableMapOf<Int, Double>()
            val byHourCount = mutableMapOf<Int, Int>()

            for (t in s.transaksi) {
                if (RtdbClient.str(t, "status", "selesai").lowercase() != "selesai") continue
                val dt = RtdbClient.parseLocalDateTime(RtdbClient.str(t, "waktu_transaksi", RtdbClient.str(t, "created_at")))
                    ?: continue
                if (dt.toLocalDate() != startDate) continue
                val h = dt.hour
                byHourSales[h] = (byHourSales[h] ?: 0.0) + RtdbClient.dbl(t, "total_harga", 0.0)
                byHourHpp[h] = (byHourHpp[h] ?: 0.0) + (hppByTrx[RtdbClient.str(t, "id")] ?: 0.0)
                byHourCount[h] = (byHourCount[h] ?: 0) + 1
            }

            val minH = (byHourSales.keys.minOrNull() ?: 8).coerceAtMost(8)
            val maxH = (byHourSales.keys.maxOrNull() ?: 22).coerceAtLeast(22)
            val points = (minH..maxH).map { h ->
                val sales = BusinessMath.round2(byHourSales[h] ?: 0.0)
                val hpp = BusinessMath.round2(byHourHpp[h] ?: 0.0)
                SalesChartPoint(
                    key = h.toString().padStart(2, '0'),
                    label = "${h.toString().padStart(2, '0')}:00",
                    totalPenjualan = sales,
                    totalHpp = hpp,
                    totalPengeluaran = 0.0,
                    netProfit = BusinessMath.round2(sales - hpp),
                    jumlahTransaksi = byHourCount[h] ?: 0
                )
            }
            return ChartResult("jam", startDate, endDate, points)
        }

        // Daily chart (7-day rolling if single day in auto mode, or up to 45 days)
        if (spanDays <= 45L) {
            val cStart = if (spanDays == 0L) endDate.minusDays(6) else startDate
            val cEnd = endDate
            val points = mutableListOf<SalesChartPoint>()
            var cur = cStart
            while (!cur.isAfter(cEnd)) {
                val r = computePeriodReport(cur, cur, s, includeLogs = false, strictBehaviorRange = true)
                points.add(
                    SalesChartPoint(
                        key = cur.format(RtdbClient.dateFmt),
                        label = cur.format(dayLabelFmt),
                        totalPenjualan = r.totalPenjualan,
                        totalHpp = r.totalHppTeoritis,
                        totalPengeluaran = BusinessMath.round2(r.totalOperasional + r.pengeluaranInternal),
                        netProfit = r.netProfit,
                        jumlahTransaksi = r.jumlahTransaksi
                    )
                )
                cur = cur.plusDays(1)
            }
            return ChartResult("hari", cStart, cEnd, points)
        }

        // Monthly chart (> 45 days)
        val points = mutableListOf<SalesChartPoint>()
        var ym = YearMonth.from(startDate)
        val endYm = YearMonth.from(endDate)
        while (!ym.isAfter(endYm)) {
            val mStart = maxOf(startDate, ym.atDay(1))
            val mEnd = minOf(endDate, ym.atEndOfMonth())
            val r = computePeriodReport(mStart, mEnd, s, includeLogs = false, strictBehaviorRange = true)
            points.add(
                SalesChartPoint(
                    key = ym.toString(),
                    label = ym.atDay(1).format(monthLabelFmt),
                    totalPenjualan = r.totalPenjualan,
                    totalHpp = r.totalHppTeoritis,
                    totalPengeluaran = BusinessMath.round2(r.totalOperasional + r.pengeluaranInternal),
                    netProfit = r.netProfit,
                    jumlahTransaksi = r.jumlahTransaksi
                )
            )
            ym = ym.plusMonths(1)
        }
        return ChartResult("bulan", startDate, endDate, points)
    }

    private fun computeBarangMasukTotal(startDate: LocalDate, endDate: LocalDate, s: AnalyticsSnapshot): Double {
        val validBmIds = s.barangMasuk.filter { bm ->
            val d = RtdbClient.parseLocalDate(RtdbClient.str(bm, "waktu", RtdbClient.str(bm, "created_at")))
            d != null && !d.isBefore(startDate) && !d.isAfter(endDate)
        }.map { RtdbClient.str(it, "id") }.toSet()
        return BusinessMath.round2(
            s.barangMasukDetail
                .filter { RtdbClient.str(it, "barang_masuk_id") in validBmIds }
                .sumOf { RtdbClient.dbl(it, "harga_total", 0.0) }
        )
    }

    private fun computeBarangKeluarEksternalTotal(startDate: LocalDate, endDate: LocalDate, s: AnalyticsSnapshot): Double {
        return BusinessMath.round2(
            s.barangKeluar.filter { bk ->
                val d = RtdbClient.parseLocalDate(RtdbClient.str(bk, "waktu", RtdbClient.str(bk, "created_at")))
                RtdbClient.str(bk, "titik_tujuan").equals("eksternal", ignoreCase = true) &&
                    d != null && !d.isBefore(startDate) && !d.isAfter(endDate)
            }.sumOf { RtdbClient.dbl(it, "nilai_keluar", 0.0) }
        )
    }

    private fun parseYearMonth(raw: String?): YearMonth? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim()
        return try {
            YearMonth.parse(s.take(7))
        } catch (_: Exception) {
            null
        }
    }
}
