package com.example.kyfein_frontend.data.model

import com.example.kyfein_frontend.domain.BusinessMath

data class KategoriMenu(
    val id: String = "",
    val nama: String = "",
    val areaProduksi: String = "kitchen", // bar | kitchen
    val statusAktif: Boolean = true,
    val createdAt: String = ""
)

data class MenuResep(
    val id: String = "",
    val menuId: String = "",
    val bahanId: String = "",
    val namaBahan: String = "",
    val satuan: String = "",
    val jumlahTerpakai: Double = 0.0
)

data class MenuItemModel(
    val id: String = "",
    val nama: String = "",
    val kodeMenu: String = "",
    val harga: Double = 0.0,
    val kategoriId: String = "",
    val namaKategori: String = "",
    val areaProduksi: String = "kitchen",
    val fotoId: String? = null,
    val fotoUrl: String? = null,
    val statusAktif: Boolean = true,
    val dibuatOleh: String? = null,
    val diubahOleh: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
    val resep: List<MenuResep> = emptyList()
) {
    val resolvedFotoUrl: String?
        get() = when {
            !fotoUrl.isNullOrBlank() -> fotoUrl
            !fotoId.isNullOrBlank() && fotoId.startsWith("http", ignoreCase = true) -> fotoId
            else -> null
        }

    val isDrinkCategory: Boolean
        get() {
            val k = namaKategori.lowercase()
            return areaProduksi.equals("bar", ignoreCase = true) ||
                k.contains("minum") || k.contains("coffee") || k.contains("kopi") || k.contains("drink")
        }

    val isFoodCategory: Boolean
        get() {
            val k = namaKategori.lowercase()
            return areaProduksi.equals("kitchen", ignoreCase = true) ||
                k.contains("makan") || k.contains("food") || k.contains("main")
        }
}

data class CartItem(
    val localKey: String,
    val menu: MenuItemModel,
    val qty: Int = 1,
    // Drink variants
    val suhu: String? = null,          // Hot | Ice
    val sugarLevel: String? = null,    // No Sugar | Less Sugar | Normal Sugar
    val beansType: String? = null,     // Robusta | Arabica
    val extraShot: Boolean = false,    // +4000
    val extraSyrup: Boolean = false,   // +4000
    val oatMilk: Boolean = false,      // +0
    // Food variants
    val levelPedas: String? = null,    // Tidak Pedas | Sedang | Pedas
    val tambahNasi: Boolean = false,   // +5000
    val extraTelur: Boolean = false,   // +4000
    val extraSambal: Boolean = false,  // +2000
    val catatanBebas: String = ""
) {
    val combinedCatatan: String
        get() {
            val parts = mutableListOf<String>()
            if (!suhu.isNullOrBlank()) parts.add(suhu)
            if (!sugarLevel.isNullOrBlank()) parts.add(sugarLevel)
            if (!beansType.isNullOrBlank()) parts.add(beansType)
            if (extraShot) parts.add("Extra Shot (+4000)")
            if (extraSyrup) parts.add("Extra Syrup (+4000)")
            if (oatMilk) parts.add("Oat Milk")
            if (!levelPedas.isNullOrBlank()) parts.add(levelPedas)
            if (tambahNasi) parts.add("Tambah Nasi (+5000)")
            if (extraTelur) parts.add("Extra Telur (+4000)")
            if (extraSambal) parts.add("Extra Sambal (+2000)")
            if (catatanBebas.isNotBlank()) parts.add(catatanBebas.trim())
            return parts.joinToString(", ")
        }

    val addonExtra: Double
        get() = BusinessMath.hitungTambahanAddon(combinedCatatan)

    val hargaSatuan: Double
        get() = menu.harga + addonExtra

    val subtotal: Double
        get() = hargaSatuan * qty

    companion object {
        fun fromIncomingCatatan(localKey: String, menu: MenuItemModel, qty: Int, rawCatatan: String?): CartItem {
            var suhu: String? = null
            var sugar: String? = null
            var beans: String? = null
            var extraShot = false
            var extraSyrup = false
            var oatMilk = false
            var pedas: String? = null
            var nasi = false
            var telur = false
            var sambal = false
            val freeTokens = mutableListOf<String>()

            (rawCatatan ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
                val lower = token.lowercase()
                when {
                    lower == "hot" -> suhu = "Hot"
                    lower == "ice" -> suhu = "Ice"
                    lower == "no sugar" -> sugar = "No Sugar"
                    lower == "less sugar" -> sugar = "Less Sugar"
                    lower == "normal sugar" -> sugar = "Normal Sugar"
                    lower == "robusta" -> beans = "Robusta"
                    lower == "arabica" -> beans = "Arabica"
                    lower.contains("extra shot") -> extraShot = true
                    lower.contains("extra syrup") -> extraSyrup = true
                    lower.contains("oat milk") -> oatMilk = true
                    lower == "tidak pedas" -> pedas = "Tidak Pedas"
                    lower == "sedang" -> pedas = "Sedang"
                    lower == "pedas" -> pedas = "Pedas"
                    lower.contains("tambah nasi") -> nasi = true
                    lower.contains("extra telur") -> telur = true
                    lower.contains("extra sambal") -> sambal = true
                    else -> freeTokens.add(token)
                }
            }
            return CartItem(
                localKey = localKey,
                menu = menu,
                qty = qty,
                suhu = suhu,
                sugarLevel = sugar,
                beansType = beans,
                extraShot = extraShot,
                extraSyrup = extraSyrup,
                oatMilk = oatMilk,
                levelPedas = pedas,
                tambahNasi = nasi,
                extraTelur = telur,
                extraSambal = sambal,
                catatanBebas = freeTokens.joinToString(", ")
            )
        }
    }
}

data class TransaksiDetail(
    val id: String = "",
    val transaksiId: String = "",
    val menuId: String = "",
    val namaMenu: String = "",
    val kodeMenu: String = "",
    val areaProduksi: String = "kitchen",
    val qty: Int = 1,
    val hargaSatuan: Double = 0.0,
    val hppSatuan: Double = 0.0,
    val catatan: String? = null,
    val subtotal: Double = 0.0,
    val statusItem: String = "menunggu", // menunggu | diproses | selesai
    // Enriched KDS ticket metadata
    val nomorTransaksi: String = "",
    val nomorMeja: String? = null,
    val catatanPesanan: String? = null,
    val namaKasir: String = "",
    val waktuTransaksi: String = ""
)

data class Transaksi(
    val id: String = "",
    val jadwalShiftId: String = "",
    val kasirId: String = "",
    val namaKasir: String = "",
    val nomorTransaksi: String = "",
    val nomorMeja: String? = null,
    val metodeBayar: String = "cash", // cash | qris | debit
    val subtotalHarga: Double = 0.0,
    val diskon: Double = 0.0,
    val totalHarga: Double = 0.0,
    val uangDiterima: Double? = null,
    val kembalian: Double? = null,
    val catatanPesanan: String? = null,
    val pesananMejaId: String? = null,
    val fotoBuktiQrisId: String? = null,
    val fotoBuktiQrisUrl: String? = null,
    val status: String = "selesai", // selesai | dibatalkan
    val waktuTransaksi: String = "",
    val createdAt: String = "",
    val details: List<TransaksiDetail> = emptyList()
) {
    fun toPrintableData(): PrintableOrderData = PrintableOrderData(
        nomorTransaksi = nomorTransaksi,
        nomorMeja = nomorMeja,
        waktuTransaksi = waktuTransaksi,
        namaKasir = namaKasir.ifBlank { "Kasir" },
        metodeBayar = metodeBayar,
        subtotalHarga = if (subtotalHarga > 0) subtotalHarga else totalHarga + diskon,
        diskon = diskon,
        totalHarga = totalHarga,
        uangDiterima = uangDiterima,
        kembalian = kembalian,
        catatanPesanan = catatanPesanan,
        items = details.map {
            PrintableOrderItem(
                namaMenu = it.namaMenu,
                qty = it.qty,
                hargaSatuan = it.hargaSatuan,
                subtotal = it.subtotal,
                catatan = it.catatan,
                areaProduksi = it.areaProduksi
            )
        }
    )
}

data class PesananMejaDetail(
    val id: String = "",
    val pesananMejaId: String = "",
    val menuId: String = "",
    val kodeMenu: String = "",
    val namaMenu: String = "",
    val areaProduksi: String = "kitchen",
    val qty: Int = 1,
    val hargaSatuan: Double = 0.0,
    val catatan: String? = null,
    val subtotal: Double = 0.0
)

data class PesananMeja(
    val id: String = "",
    val nomorPesanan: String = "",
    val nomorMeja: String = "",
    val namaCustomer: String? = null,
    val catatan: String? = null,
    val totalHarga: Double = 0.0,
    val status: String = "menunggu_bayar", // menunggu_bayar | dibayar | dibatalkan
    val transaksiId: String? = null,
    val waktuPesan: String = "",
    val createdAt: String = "",
    val updatedAt: String = "",
    val details: List<PesananMejaDetail> = emptyList()
) {
    val totalQty: Int get() = details.sumOf { it.qty }
}

data class CheckerTicketGroup(
    val transaksiId: String,
    val nomorTransaksi: String,
    val nomorMeja: String?,
    val catatanPesanan: String?,
    val namaKasir: String,
    val waktuTransaksi: String,
    val items: List<TransaksiDetail>
) {
    val totalQty: Int get() = items.sumOf { it.qty }

    val statusChecker: String
        get() = when {
            items.isEmpty() -> "menunggu"
            items.all { it.statusItem == "selesai" } -> "selesai"
            items.any { it.statusItem == "diproses" } ||
                (items.any { it.statusItem == "selesai" } && items.any { it.statusItem == "menunggu" }) -> "diproses"
            else -> "menunggu"
        }

    fun toPrintableData(): PrintableOrderData = PrintableOrderData(
        nomorTransaksi = nomorTransaksi,
        nomorMeja = nomorMeja,
        waktuTransaksi = waktuTransaksi,
        namaKasir = namaKasir.ifBlank { "Kasir" },
        metodeBayar = "cash",
        subtotalHarga = items.sumOf { it.subtotal },
        diskon = 0.0,
        totalHarga = items.sumOf { it.subtotal },
        uangDiterima = null,
        kembalian = null,
        catatanPesanan = catatanPesanan,
        items = items.map {
            PrintableOrderItem(
                namaMenu = it.namaMenu,
                qty = it.qty,
                hargaSatuan = it.hargaSatuan,
                subtotal = it.subtotal,
                catatan = it.catatan,
                areaProduksi = it.areaProduksi
            )
        }
    )
}

data class PrintableOrderItem(
    val namaMenu: String,
    val qty: Int,
    val hargaSatuan: Double,
    val subtotal: Double,
    val catatan: String? = null,
    val areaProduksi: String = "kitchen"
)

data class PrintableOrderData(
    val nomorTransaksi: String,
    val nomorMeja: String? = null,
    val waktuTransaksi: String,
    val namaKasir: String,
    val metodeBayar: String,
    val subtotalHarga: Double,
    val diskon: Double = 0.0,
    val totalHarga: Double,
    val uangDiterima: Double? = null,
    val kembalian: Double? = null,
    val catatanPesanan: String? = null,
    val items: List<PrintableOrderItem> = emptyList()
) {
    val kitchenItems: List<PrintableOrderItem>
        get() = items.filter { it.areaProduksi.equals("kitchen", ignoreCase = true) }

    val metodeBayarLabel: String
        get() = when (metodeBayar.lowercase()) {
            "cash" -> "Tunai (Cash)"
            "qris" -> "QRIS Statis"
            "debit" -> "Kartu Debit (EDC)"
            else -> metodeBayar.uppercase()
        }
}

data class ShiftLaporanAktif(
    val jadwalShiftId: String = "",
    val totalTransaksi: Int = 0,
    val totalPenjualan: Double = 0.0,
    val totalDiskon: Double = 0.0,
    val totalCash: Double = 0.0,
    val totalQris: Double = 0.0,
    val totalDebit: Double = 0.0,
    val shiftLockedByOpname: Boolean = false
)

data class RekapMenuTerjual(
    val menuId: String,
    val namaMenu: String,
    val totalQty: Int,
    val totalOmset: Double
)

data class RekapBahanBom(
    val bahanId: String,
    val namaBahan: String,
    val satuan: String,
    val estimasiTerpakai: Double,
    val sumberMenu: List<String>
)
