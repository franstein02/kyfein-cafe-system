package com.example.kyfein_frontend.data.model

enum class TitikStok(val apiValue: String, val label: String) {
    BAR("bar", "Bar"),
    KITCHEN("kitchen", "Kitchen"),
    EKSTERNAL("eksternal", "Eksternal");

    companion object {
        fun fromApi(value: String?): TitikStok = when (value?.lowercase()) {
            "bar" -> BAR
            "kitchen" -> KITCHEN
            "eksternal" -> EKSTERNAL
            else -> BAR
        }
    }
}

enum class TipeOpname(val apiValue: String, val label: String) {
    AWAL_SHIFT("awal_shift", "Awal Shift"),
    AKHIR_SHIFT("akhir_shift", "Akhir Shift");

    companion object {
        fun fromApi(value: String?): TipeOpname =
            if (value == "akhir_shift") AKHIR_SHIFT else AWAL_SHIFT
    }
}

data class Bahan(
    val id: String = "",
    val nama: String = "",
    val satuan: String = "gram",
    val area: String = "semua", // bar | kitchen | semua
    val isiPerKemasan: Double = 0.0,
    val stokMinimum: Double = 0.0, // stored in packs when isiPerKemasan > 0
    val hargaRataRata: Double = 0.0,
    val createdAt: String = "",
    val updatedAt: String = ""
) {
    val punyaKemasan: Boolean get() = isiPerKemasan > 0.0
    val isiEfektif: Double get() = if (isiPerKemasan > 0.0) isiPerKemasan else 1.0
    val batasMinimumSatuanKecil: Double
        get() = if (stokMinimum <= 0.0) 0.0 else stokMinimum * isiEfektif

    fun cocokUntukTitik(titik: TitikStok): Boolean =
        titik == TitikStok.EKSTERNAL || area == "semua" || area.equals(titik.apiValue, ignoreCase = true)
}

data class StokGudangBomItem(
    val menuId: String,
    val kodeMenu: String,
    val namaMenu: String,
    val areaProduksi: String,
    val jumlahTerpakai: Double,
    val biayaPerPorsi: Double,
    val estimasiPorsi: Int?
)

data class StokGudang(
    val id: String = "",
    val bahan: Bahan,
    val jumlahKemasanBesar: Int = 0,
    val jumlahSatuanKecil: Double = 0.0,
    val updatedAt: String = "",
    val hargaRataRata: Double? = null,
    val hargaRataRataPerKemasan: Double? = null,
    val nilaiPersediaan: Double? = null,
    val bomPemakaian: List<StokGudangBomItem> = emptyList()
) {
    val totalSatuanKecil: Double
        get() = jumlahKemasanBesar * bahan.isiEfektif + jumlahSatuanKecil

    val menipis: Boolean
        get() = bahan.batasMinimumSatuanKecil > 0.0 && totalSatuanKecil <= bahan.batasMinimumSatuanKecil

    val hasPricing: Boolean
        get() = hargaRataRata != null
}

data class StokTitik(
    val id: String = "",
    val bahan: Bahan,
    val titik: String = "bar", // bar | kitchen
    val jumlah: Double = 0.0,
    val updatedAt: String = ""
)

data class BarangMasukInputItem(
    val bahanId: String,
    val jumlahKemasanBesar: Int,
    val jumlahSatuanKecil: Double,
    val hargaTotal: Double
)

data class BarangKeluarInputItem(
    val bahanId: String,
    val jumlahKemasanBesar: Int,
    val jumlahSatuanKecil: Double,
    val jumlahTotal: Double
)

data class BarangMasukRekapDetail(
    val id: String,
    val bahanId: String,
    val namaBahan: String,
    val satuan: String,
    val area: String,
    val isiPerKemasan: Double,
    val jumlahKemasanBesar: Int,
    val jumlahSatuanKecil: Double,
    val totalSatuanKecil: Double,
    val hargaTotal: Double,
    val hargaPerSatuanKecil: Double,
    val hargaPerKemasan: Double?,
    val hargaRataRataSaatIni: Double,
    val selisihVsAvg: Double
)

data class BarangMasukRekapItem(
    val id: String,
    val waktu: String,
    val karyawanId: String,
    val namaKaryawan: String,
    val catatan: String,
    val jumlahItem: Int,
    val totalNilai: Double,
    val details: List<BarangMasukRekapDetail>
)

data class BarangMasukRekapResponse(
    val totalTransaksi: Int = 0,
    val totalItemMasuk: Int = 0,
    val totalNilaiPembelian: Double = 0.0,
    val items: List<BarangMasukRekapItem> = emptyList()
)

data class BarangKeluarRekapDetail(
    val id: String,
    val bahanId: String,
    val namaBahan: String,
    val satuan: String,
    val isiPerKemasan: Double,
    val jumlahKemasanBesar: Int,
    val jumlahSatuanKecil: Double,
    val jumlah: Double,
    val hargaSatuan: Double,
    val subtotalNilai: Double
)

data class BarangKeluarRekapItem(
    val id: String,
    val titikTujuan: String,
    val tujuanEksternal: String?,
    val catatan: String?,
    val nilaiKeluar: Double,
    val karyawanId: String,
    val namaKaryawan: String,
    val waktu: String,
    val details: List<BarangKeluarRekapDetail>
)

data class BarangKeluarRekapResponse(
    val totalTransaksi: Int = 0,
    val totalItemKeluar: Int = 0,
    val totalNilaiKeluar: Double = 0.0,
    val totalNilaiEksternal: Double = 0.0,
    val items: List<BarangKeluarRekapItem> = emptyList()
)

data class StokMenipisItem(
    val id: String,
    val nama: String,
    val satuan: String,
    val area: String,
    val isiPerKemasan: Double,
    val stokMinimum: Double,
    val stokMinimumKecil: Double,
    val stokGudang: Double,
    val stokTitik: Double,
    val totalStok: Double
)

// ── Opname Hub, BOM Audit & Shift Handover Models ───────────────────────────

data class ShiftOpnameSnapshot(
    val shiftKey: String,
    val shiftLabel: String,
    val jadwalShiftId: String?,
    val karyawanNama: String?,
    val stokAwal: Double?,
    val transferMasuk: Double,
    val pemakaianBom: Double,
    val ekspektasiStok: Double?,
    val stokAkhir: Double?,
    val pemakaianAktual: Double?,
    val selisihVsBom: Double?,
    val statusAudit: String,
    val diagnosa: String
)

data class ShiftComparisonItem(
    val bahanId: String,
    val namaBahan: String,
    val satuan: String,
    val titik: String,
    val shift1: ShiftOpnameSnapshot?,
    val shift2: ShiftOpnameSnapshot?,
    val selisihAkhirS1VsAwalS2: Double?,
    val selisihStokAkhirS1VsS2: Double?,
    val selisihPemakaianS1VsS2: Double?,
    val selisihVariansS1VsS2: Double?,
    val statusHandover: String, // sesuai | kurang | lebih | belum_lengkap
    val catatanPerbandingan: String
)

data class OpnameHarianSesi(
    val id: String,
    val jadwalShiftId: String,
    val shiftKey: String?,
    val shiftLabel: String?,
    val titik: String,
    val tipe: String,
    val metode: String,
    val karyawanNama: String?,
    val waktuOpname: String,
    val catatan: String?,
    val itemsCount: Int,
    val details: Map<String, Double> = emptyMap()
)

data class OpnameHarianItem(
    val bahanId: String,
    val namaBahan: String,
    val satuan: String,
    val titik: String,
    val stokAwal: Double?,
    val transferMasuk: Double,
    val pemakaianBom: Double,
    val ekspektasiStok: Double?,
    val stokAkhir: Double?,
    val selisih: Double?,
    val selisihVsBom: Double?,
    val diagnosa: String?,
    val status: String // lengkap | hanya_awal | hanya_akhir | belum_opname
)

data class OpnameHarianResponse(
    val tanggal: String = "",
    val titik: String = "semua",
    val sesi: List<OpnameHarianSesi> = emptyList(),
    val items: List<OpnameHarianItem> = emptyList(),
    val perbandinganShift: List<ShiftComparisonItem> = emptyList()
)

data class BomItemDetail(
    val menuId: String,
    val namaMenu: String,
    val qtyTerjual: Int,
    val takaran: Double,
    val subtotalBom: Double
)

data class OpnameAuditItem(
    val bahanId: String,
    val namaBahan: String,
    val satuan: String,
    val titik: String,
    val stokAwal: Double?,
    val transferMasuk: Double,
    val stokAkhir: Double?,
    val pemakaianFisik: Double?,
    val pemakaianBom: Double,
    val ekspektasiStok: Double?,
    val selisihStokAkhirVsEkspektasi: Double?,
    val varians: Double?,
    val persentaseSelisih: Double,
    val statusAudit: String, // sesuai | lebih_boros | lebih_hemat | belum_lengkap
    val diagnosa: String,
    val penjelasanDiagnosa: String,
    val detailMenu: List<BomItemDetail> = emptyList()
)

data class OpnameAuditSummary(
    val totalTransaksi: Int = 0,
    val totalItemTerjual: Int = 0,
    val totalBahanDiaudit: Int = 0,
    val bahanSesuai: Int = 0,
    val bahanSelisih: Int = 0,
    val bahanBelumLengkap: Int = 0,
    val bahanIndikasiTumpah: Int = 0,
    val bahanSurplus: Int = 0,
    val totalShiftDibandingkan: Int = 0,
    val handoverSelisihCount: Int = 0
)

data class OpnameAuditResponse(
    val tanggal: String = "",
    val titik: String = "semua",
    val summary: OpnameAuditSummary = OpnameAuditSummary(),
    val items: List<OpnameAuditItem> = emptyList(),
    val perbandinganShift: List<ShiftComparisonItem> = emptyList()
)
