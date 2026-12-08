package com.example.kyfein_frontend.data.model

data class KategoriPengeluaran(
    val id: String = "",
    val nama: String = "",
    val statusAktif: Boolean = true,
    val createdAt: String = ""
)

data class Pengeluaran(
    val id: String = "",
    val kategoriId: String? = null,
    val namaKategori: String = "",
    val namaPengeluaran: String? = null,
    val tipe: String = "mendadak", // bulanan | mendadak | belanja_bahan
    val nominal: Double = 0.0,
    val bulan: String? = null,     // yyyy-MM-01 or yyyy-MM
    val tanggal: String? = null,   // yyyy-MM-dd
    val keterangan: String? = null,
    val dicatatOleh: String? = null,
    val createdAt: String = "",
    val proRataHarian: Double? = null,
    val jumlahHariBulan: Int? = null,
    val sumber: String = "operasional", // operasional | barang_masuk
    val jumlahItem: Int? = null,
    val editable: Boolean = true
)

// ── Pengeluaran Internal (Internal Consumption & BOM Tracking) ──────────────

data class PengeluaranInternalBahan(
    val id: String = "",
    val bahanId: String = "",
    val namaBahan: String = "",
    val satuan: String = "",
    val jumlahTerpakai: Double = 0.0,
    val hargaSatuanSnapshot: Double = 0.0,
    val subtotalBiaya: Double = 0.0
)

data class PengeluaranInternalItem(
    val id: String = "",
    val tipeItem: String = "menu_resmi", // menu_resmi | menu_custom
    val menuId: String? = null,
    val namaItem: String = "",
    val areaProduksi: String = "bar",    // bar | kitchen
    val qty: Int = 1,
    val hppSatuan: Double = 0.0,
    val subtotalBiaya: Double = 0.0,
    val bahanDetails: List<PengeluaranInternalBahan> = emptyList()
)

data class PengeluaranInternal(
    val id: String = "",
    val pihak: String = "barista", // barista | bar | kitchen | owner | keluarga | karyawan | lainnya
    val namaPenerima: String? = null,
    val tanggal: String = "",      // yyyy-MM-dd
    val waktu: String = "",
    val catatan: String? = null,
    val totalBiaya: Double = 0.0,
    val dicatatOleh: String = "",
    val namaPencatat: String = "",
    val createdAt: String = "",
    val items: List<PengeluaranInternalItem> = emptyList()
)

data class PengeluaranInternalCreateItem(
    val tipeItem: String, // menu_resmi | menu_custom
    val menuId: String? = null,
    val namaItem: String? = null,
    val areaProduksi: String = "bar",
    val qty: Int = 1,
    val bahanItems: List<Pair<String, Double>> = emptyList() // (bahanId, jumlahPerPorsi)
)

// ── Reporting & Analytics Models ────────────────────────────────────────────

data class ExpenseBreakdownEntry(
    val kategoriId: String,
    val namaKategori: String,
    val totalNominal: Double,
    val persentase: Double
)

data class ExpenseBreakdownReport(
    val totalPengeluaran: Double = 0.0,
    val totalPengeluaranInternal: Double = 0.0,
    val totalBelanjaBahan: Double = 0.0,
    val totalSemuaPengeluaran: Double = 0.0,
    val items: List<ExpenseBreakdownEntry> = emptyList(),
    val itemsDenganBahan: List<ExpenseBreakdownEntry> = emptyList()
)

data class EmployeeShiftLog(
    val tanggal: String,
    val shiftLabel: String,
    val areaKerja: String,
    val status: String, // tepat_waktu | terlambat | izin_tidak_masuk | alpha | belum_mulai
    val jamMasuk: String?,
    val jamPulang: String?,
    val menitTelat: Int,
    val lupaPulang: Boolean
)

data class EmployeeBehaviorSummary(
    val karyawanId: String,
    val nama: String,
    val divisi: String,
    val totalShiftTerjadwal: Int,
    val totalHadir: Int,
    val tepatWaktuCount: Int,
    val telatCount: Int,
    val totalMenitTelat: Int,
    val rataMenitTelat: Double,
    val lupaAbsenPulangCount: Int,
    val tanpaKeteranganCount: Int,
    val izinTelatCount: Int,
    val izinTidakMasukCount: Int,
    val tukarShiftCount: Int,
    val tingkatKetepatanPersen: Double,
    val kategoriPerilaku: String, // perlu_perhatian | waspada | disiplin | belum_ada_data
    val ringkasanPerilaku: String,
    val logs: List<EmployeeShiftLog> = emptyList()
)

data class PeriodProfitReport(
    val startDate: String = "",
    val endDate: String = "",
    val totalPenjualan: Double = 0.0,
    val totalDiskon: Double = 0.0,
    val jumlahTransaksi: Int = 0,
    val jumlahTransaksiDibatalkan: Int = 0,
    val totalItemTerjual: Int = 0,
    val totalMinumanTerjual: Int = 0,
    val totalMakananTerjual: Int = 0,
    val totalHppTeoritis: Double = 0.0,
    val menuTanpaResep: List<String> = emptyList(),
    val labaKotor: Double = 0.0,
    val grossMarginPersen: Double = 0.0,
    val pengeluaranBulananProRata: Double = 0.0,
    val pengeluaranMendadak: Double = 0.0,
    val pengeluaranInternal: Double = 0.0,
    val totalOperasional: Double = 0.0,
    val netProfit: Double = 0.0,
    val netMarginPersen: Double = 0.0,
    val totalCash: Double = 0.0,
    val totalQris: Double = 0.0,
    val totalDebit: Double = 0.0,
    // Cashflow & Stock Valuation
    val jumlahBarangMasuk: Int = 0,
    val totalBelanjaBarangMasuk: Double = 0.0,
    val jumlahBarangKeluar: Int = 0,
    val jumlahBarangKeluarEksternal: Int = 0,
    val totalBarangKeluarEksternal: Double = 0.0,
    val totalBelanjaBarangMasukBersih: Double = 0.0,
    val totalPengeluaranKas: Double = 0.0,
    val arusKasBersih: Double = 0.0,
    val jumlahSesiOpname: Int = 0,
    val nilaiAsetStokGudang: Double = 0.0,
    val nilaiAsetStokTitik: Double = 0.0,
    val nilaiAsetStokSaatIni: Double = 0.0,
    val jumlahStokMenipis: Int = 0,
    // Attendance summary
    val totalShiftTerjadwal: Int = 0,
    val totalHadir: Int = 0,
    val totalTelat: Int = 0,
    val totalAlpha: Int = 0,
    val totalLupaPulang: Int = 0,
    val tingkatKetepatanTimPersen: Double = 100.0,
    val absensiPerKaryawan: List<EmployeeBehaviorSummary> = emptyList()
)

data class SalesChartPoint(
    val key: String,
    val label: String,
    val totalPenjualan: Double,
    val totalHpp: Double,
    val totalPengeluaran: Double,
    val netProfit: Double,
    val jumlahTransaksi: Int
)

data class DashboardOverviewData(
    val preset: String = "hari_ini",
    val startDate: String = "",
    val endDate: String = "",
    val totalPenjualan: Double = 0.0,
    val perubahanPenjualanPersen: Double? = null,
    val totalCash: Double = 0.0,
    val totalQris: Double = 0.0,
    val totalDebit: Double = 0.0,
    val totalHpp: Double = 0.0,
    val totalPengeluaran: Double = 0.0,
    val netProfit: Double = 0.0,
    val marginProfitPersen: Double = 0.0,
    val jumlahTransaksi: Int = 0,
    val jumlahTransaksiDibatalkan: Int = 0,
    val rataRataTransaksi: Double = 0.0,
    val totalBelanjaBahanBersih: Double = 0.0,
    val totalPengeluaranKas: Double = 0.0,
    val arusKasBersih: Double = 0.0,
    val nilaiAsetStokSaatIni: Double = 0.0,
    val chartGranularity: String = "hari", // jam | hari | bulan
    val chartStartDate: String = "",
    val chartEndDate: String = "",
    val grafikPenjualan: List<SalesChartPoint> = emptyList(),
    val tingkatKetepatanTimPersen: Double = 100.0,
    val totalHadirTim: Int = 0,
    val totalTelatTim: Int = 0,
    val totalAlphaTim: Int = 0,
    val perilakuKaryawan: List<EmployeeBehaviorSummary> = emptyList()
)

data class HppResepLine(
    val bahanId: String,
    val namaBahan: String,
    val satuan: String,
    val jumlahTerpakai: Double,
    val hargaRataRata: Double,
    val subtotalHpp: Double,
    val persentaseKontribusi: Double
)

data class MenuHppMarginItem(
    val menuId: String,
    val kodeMenu: String,
    val namaMenu: String,
    val namaKategori: String,
    val areaProduksi: String,
    val statusAktif: Boolean,
    val hargaJual: Double,
    val hppSaatIni: Double,
    val labaKotor: Double,
    val marginPersen: Double,
    val punyaResep: Boolean,
    val qtyTerjual: Int,
    val hppTerjualRataRata: Double?,
    val selisihHppVsRataTerjual: Double?,
    val resepDetails: List<HppResepLine>
)

data class BahanHargaMonitorItem(
    val bahanId: String,
    val namaBahan: String,
    val satuan: String,
    val area: String,
    val hargaRataRata: Double,
    val hargaBeliTerakhir: Double?,
    val selisihTerakhirVsAvg: Double?,
    val jumlahMenuTerkait: Int
)

data class HppMenuReport(
    val jumlahMenuBeresep: Int = 0,
    val rataRataMarginPersen: Double = 0.0,
    val jumlahMenuMarginTipis: Int = 0,
    val jumlahMenuTanpaResep: Int = 0,
    val menus: List<MenuHppMarginItem> = emptyList(),
    val bahanMonitor: List<BahanHargaMonitorItem> = emptyList()
)
