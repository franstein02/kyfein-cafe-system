package com.example.kyfein_frontend.data.repository

import com.example.kyfein_frontend.data.model.Bahan
import com.example.kyfein_frontend.data.model.Karyawan
import com.example.kyfein_frontend.data.model.KategoriMenu
import com.example.kyfein_frontend.data.model.MenuItemModel
import com.example.kyfein_frontend.data.model.MenuResep
import com.example.kyfein_frontend.data.model.StokMenipisItem
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.data.remote.SupabaseStorageClient
import com.example.kyfein_frontend.domain.AesCryptoHelper
import com.example.kyfein_frontend.domain.BusinessMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class MasterDataRepository {

    // ── Kategori Menu ───────────────────────────────────────────────────────

    suspend fun listKategoriMenu(includeNonaktif: Boolean = true): List<KategoriMenu> {
        return RtdbClient.getList("kategori_menu").map { m ->
            KategoriMenu(
                id = RtdbClient.str(m, "id"),
                nama = RtdbClient.str(m, "nama"),
                areaProduksi = RtdbClient.str(m, "area_produksi", "kitchen"),
                statusAktif = RtdbClient.boolVal(m, "status_aktif", true),
                createdAt = RtdbClient.str(m, "created_at")
            )
        }.filter { includeNonaktif || it.statusAktif }
            .sortedBy { it.nama.lowercase() }
    }

    suspend fun createKategoriMenu(nama: String, areaProduksi: String): KategoriMenu {
        val clean = nama.trim()
        require(clean.isNotBlank()) { "Nama kategori wajib diisi" }
        val existing = listKategoriMenu(true)
        require(existing.none { it.nama.equals(clean, ignoreCase = true) }) {
            "Kategori '$clean' sudah ada"
        }
        val id = RtdbClient.newId("kat")
        val now = RtdbClient.nowLocalIso()
        RtdbClient.setRecord(
            "kategori_menu",
            id,
            mapOf(
                "id" to id,
                "nama" to clean,
                "area_produksi" to areaProduksi.lowercase(),
                "status_aktif" to true,
                "created_at" to now
            )
        )
        return KategoriMenu(id, clean, areaProduksi.lowercase(), true, now)
    }

    suspend fun updateKategoriMenu(
        id: String,
        nama: String? = null,
        areaProduksi: String? = null,
        statusAktif: Boolean? = null
    ) {
        val updates = mutableMapOf<String, Any?>()
        if (nama != null) {
            val clean = nama.trim()
            require(clean.isNotBlank()) { "Nama kategori wajib diisi" }
            val existing = listKategoriMenu(true)
            require(existing.none { it.id != id && it.nama.equals(clean, ignoreCase = true) }) {
                "Kategori '$clean' sudah ada"
            }
            updates["nama"] = clean
        }
        if (areaProduksi != null) updates["area_produksi"] = areaProduksi.lowercase()
        if (statusAktif != null) updates["status_aktif"] = statusAktif
        if (updates.isNotEmpty()) {
            RtdbClient.updateRecord("kategori_menu", id, updates)
        }
    }

    // ── Bahan Baku ──────────────────────────────────────────────────────────

    suspend fun listBahan(): List<Bahan> {
        return RtdbClient.getList("bahan").map { m ->
            Bahan(
                id = RtdbClient.str(m, "id"),
                nama = RtdbClient.str(m, "nama"),
                satuan = RtdbClient.str(m, "satuan", "gram"),
                area = RtdbClient.str(m, "area", "semua").lowercase(),
                isiPerKemasan = RtdbClient.dbl(m, "isi_per_kemasan", 0.0),
                stokMinimum = RtdbClient.dbl(m, "stok_minimum", 0.0),
                hargaRataRata = RtdbClient.decDbl(m, "harga_rata_rata", 0.0),
                createdAt = RtdbClient.str(m, "created_at"),
                updatedAt = RtdbClient.str(m, "updated_at")
            )
        }.sortedBy { it.nama.lowercase() }
    }

    suspend fun createBahan(
        nama: String,
        satuan: String,
        area: String,
        isiPerKemasan: Double,
        stokMinimum: Double,
        hargaRataRata: Double
    ): Bahan {
        val clean = nama.trim()
        require(clean.isNotBlank()) { "Nama bahan wajib diisi" }
        val cleanArea = area.lowercase().takeIf { it in setOf("bar", "kitchen", "semua") } ?: "semua"
        val id = RtdbClient.newId("bhn")
        val now = RtdbClient.nowLocalIso()

        RtdbClient.setRecord(
            "bahan",
            id,
            mapOf(
                "id" to id,
                "nama" to clean,
                "satuan" to satuan.trim().ifBlank { "gram" },
                "area" to cleanArea,
                "isi_per_kemasan" to if (isiPerKemasan > 0) isiPerKemasan else null,
                "stok_minimum" to stokMinimum.coerceAtLeast(0.0),
                "harga_rata_rata" to AesCryptoHelper.encryptDouble(hargaRataRata.coerceAtLeast(0.0)),
                "created_at" to now,
                "updated_at" to now
            )
        )

        // Auto-initialize stok_gudang
        val sgId = RtdbClient.newId("sg")
        RtdbClient.setRecord(
            "stok_gudang",
            sgId,
            mapOf(
                "id" to sgId,
                "bahan_id" to id,
                "jumlah_kemasan_besar" to 0,
                "jumlah_satuan_kecil" to 0.0,
                "updated_at" to now
            )
        )

        // Auto-sync stok_titik per area
        syncStokTitikForBahan(id, cleanArea, now)

        return Bahan(id, clean, satuan.trim(), cleanArea, isiPerKemasan, stokMinimum, hargaRataRata, now, now)
    }

    suspend fun updateBahan(
        id: String,
        nama: String,
        satuan: String,
        area: String,
        isiPerKemasan: Double,
        stokMinimum: Double,
        hargaRataRata: Double
    ) {
        val clean = nama.trim()
        require(clean.isNotBlank()) { "Nama bahan wajib diisi" }
        val cleanArea = area.lowercase().takeIf { it in setOf("bar", "kitchen", "semua") } ?: "semua"
        val now = RtdbClient.nowLocalIso()
        RtdbClient.updateRecord(
            "bahan",
            id,
            mapOf(
                "nama" to clean,
                "satuan" to satuan.trim().ifBlank { "gram" },
                "area" to cleanArea,
                "isi_per_kemasan" to if (isiPerKemasan > 0) isiPerKemasan else null,
                "stok_minimum" to stokMinimum.coerceAtLeast(0.0),
                "harga_rata_rata" to AesCryptoHelper.encryptDouble(hargaRataRata.coerceAtLeast(0.0)),
                "updated_at" to now
            )
        )
        syncStokTitikForBahan(id, cleanArea, now)
    }

    private suspend fun syncStokTitikForBahan(bahanId: String, area: String, now: String) {
        val desiredTitiks = when (area) {
            "bar" -> setOf("bar")
            "kitchen" -> setOf("kitchen")
            else -> setOf("bar", "kitchen")
        }
        val existing = RtdbClient.getList("stok_titik").filter { RtdbClient.str(it, "bahan_id") == bahanId }
        val existingTitiks = existing.map { RtdbClient.str(it, "titik") }.toSet()

        for (titik in desiredTitiks - existingTitiks) {
            val stId = RtdbClient.newId("st")
            RtdbClient.setRecord(
                "stok_titik",
                stId,
                mapOf(
                    "id" to stId,
                    "bahan_id" to bahanId,
                    "titik" to titik,
                    "jumlah" to 0.0,
                    "updated_at" to now
                )
            )
        }
        // Delete unused titik rows only if their stock is 0
        for (row in existing) {
            val t = RtdbClient.str(row, "titik")
            val qty = RtdbClient.dbl(row, "jumlah", 0.0)
            if (t !in desiredTitiks && qty == 0.0) {
                RtdbClient.deleteRecord("stok_titik", RtdbClient.str(row, "id"))
            }
        }
    }

    suspend fun getStokMenipis(): List<StokMenipisItem> {
        val bahans = listBahan()
        val sgList = RtdbClient.getList("stok_gudang")
        val stList = RtdbClient.getList("stok_titik")

        val sgByBahan = sgList.associateBy { RtdbClient.str(it, "bahan_id") }
        val stByBahan = stList.groupBy { RtdbClient.str(it, "bahan_id") }

        val result = mutableListOf<StokMenipisItem>()
        for (b in bahans) {
            val batasMin = b.batasMinimumSatuanKecil
            if (batasMin <= 0.0) continue
            val sg = sgByBahan[b.id]
            val gudangKecil = if (sg != null) {
                RtdbClient.intVal(sg, "jumlah_kemasan_besar", 0) * b.isiEfektif +
                    RtdbClient.dbl(sg, "jumlah_satuan_kecil", 0.0)
            } else 0.0
            val titikKecil = stByBahan[b.id]?.sumOf { RtdbClient.dbl(it, "jumlah", 0.0) } ?: 0.0
            val total = BusinessMath.round2(gudangKecil + titikKecil)
            if (total <= batasMin) {
                result.add(
                    StokMenipisItem(
                        id = b.id,
                        nama = b.nama,
                        satuan = b.satuan,
                        area = b.area,
                        isiPerKemasan = b.isiPerKemasan,
                        stokMinimum = b.stokMinimum,
                        stokMinimumKecil = batasMin,
                        stokGudang = BusinessMath.round2(gudangKecil),
                        stokTitik = BusinessMath.round2(titikKecil),
                        totalStok = total
                    )
                )
            }
        }
        return result.sortedBy { it.totalStok - it.stokMinimumKecil }
    }

    // ── Menu & Resep (BOM) ──────────────────────────────────────────────────

    suspend fun listMenus(includeNonaktif: Boolean = true): List<MenuItemModel> = coroutineScope {
        val menusDeferred = async(Dispatchers.IO) { RtdbClient.getList("menu") }
        val katDeferred = async(Dispatchers.IO) { RtdbClient.getMap("kategori_menu") }
        val resepDeferred = async(Dispatchers.IO) { RtdbClient.getList("menu_resep") }
        val bahanDeferred = async(Dispatchers.IO) { RtdbClient.getMap("bahan") }
        val fotoDeferred = async(Dispatchers.IO) { RtdbClient.getMap("foto") }

        val menusRaw = menusDeferred.await()
        val katMap = katDeferred.await()
        val resepRaw = resepDeferred.await()
        val bahanMap = bahanDeferred.await()
        val fotoMap = fotoDeferred.await()

        val resepByMenu = resepRaw.groupBy { RtdbClient.str(it, "menu_id") }

        menusRaw.map { m ->
            val id = RtdbClient.str(m, "id")
            val katId = RtdbClient.str(m, "kategori_id")
            val kat = katMap[katId]
            val fotoId = RtdbClient.strOrNull(m, "foto_id")
            val directFotoUrl = RtdbClient.strOrNull(m, "foto_url")
            val resolvedUrl = when {
                !directFotoUrl.isNullOrBlank() -> directFotoUrl
                !fotoId.isNullOrBlank() && fotoId.startsWith("http", ignoreCase = true) -> fotoId
                !fotoId.isNullOrBlank() -> {
                    val f = fotoMap[fotoId]
                    RtdbClient.strOrNull(f ?: emptyMap(), "supabase_url")
                        ?: RtdbClient.strOrNull(f ?: emptyMap(), "path")
                            ?.takeIf { it.startsWith("http", ignoreCase = true) }
                }
                else -> null
            }

            val reseps = (resepByMenu[id] ?: emptyList()).map { r ->
                val bId = RtdbClient.str(r, "bahan_id")
                val b = bahanMap[bId]
                MenuResep(
                    id = RtdbClient.str(r, "id"),
                    menuId = id,
                    bahanId = bId,
                    namaBahan = b?.let { RtdbClient.str(it, "nama") } ?: "",
                    satuan = b?.let { RtdbClient.str(it, "satuan") } ?: "",
                    jumlahTerpakai = RtdbClient.dbl(r, "jumlah_terpakai", 0.0)
                )
            }

            MenuItemModel(
                id = id,
                nama = RtdbClient.str(m, "nama"),
                kodeMenu = RtdbClient.str(m, "kode_menu"),
                harga = RtdbClient.dbl(m, "harga", 0.0),
                kategoriId = katId,
                namaKategori = kat?.let { RtdbClient.str(it, "nama") } ?: "",
                areaProduksi = kat?.let { RtdbClient.str(it, "area_produksi", "kitchen") } ?: "kitchen",
                fotoId = fotoId,
                fotoUrl = resolvedUrl,
                statusAktif = RtdbClient.boolVal(m, "status_aktif", true),
                dibuatOleh = RtdbClient.strOrNull(m, "dibuat_oleh"),
                diubahOleh = RtdbClient.strOrNull(m, "diubah_oleh"),
                createdAt = RtdbClient.str(m, "created_at"),
                updatedAt = RtdbClient.str(m, "updated_at"),
                resep = reseps
            )
        }.filter { includeNonaktif || it.statusAktif }
            .sortedBy { it.kodeMenu.lowercase() }
    }

    suspend fun createMenu(
        kodeMenu: String,
        nama: String,
        harga: Double,
        kategoriId: String,
        fotoUrl: String?,
        resepItems: List<Pair<String, Double>>, // (bahanId, jumlahTerpakai)
        dibuatOleh: String
    ): MenuItemModel {
        val cleanKode = kodeMenu.trim().uppercase()
        val cleanNama = nama.trim()
        require(cleanKode.isNotBlank() && cleanNama.isNotBlank()) { "Kode dan nama menu wajib diisi" }
        require(harga > 0) { "Harga harus lebih dari 0" }
        require(kategoriId.isNotBlank()) { "Kategori wajib dipilih" }

        val existing = listMenus(true)
        require(existing.none { it.kodeMenu.equals(cleanKode, ignoreCase = true) }) {
            "Kode menu '$cleanKode' sudah digunakan"
        }

        val id = RtdbClient.newId("menu")
        val now = RtdbClient.nowLocalIso()
        RtdbClient.setRecord(
            "menu",
            id,
            mapOf(
                "id" to id,
                "kode_menu" to cleanKode,
                "nama" to cleanNama,
                "harga" to harga,
                "kategori_id" to kategoriId,
                "foto_id" to fotoUrl,
                "foto_url" to fotoUrl,
                "status_aktif" to true,
                "dibuat_oleh" to dibuatOleh,
                "diubah_oleh" to dibuatOleh,
                "created_at" to now,
                "updated_at" to now
            )
        )
        replaceMenuResep(id, resepItems)
        return listMenus(true).first { it.id == id }
    }

    suspend fun updateMenu(
        id: String,
        kodeMenu: String,
        nama: String,
        harga: Double,
        kategoriId: String,
        fotoUrl: String?,
        oldFotoUrl: String?,
        resepItems: List<Pair<String, Double>>,
        diubahOleh: String
    ) {
        val cleanKode = kodeMenu.trim().uppercase()
        val cleanNama = nama.trim()
        require(cleanKode.isNotBlank() && cleanNama.isNotBlank()) { "Kode dan nama menu wajib diisi" }
        require(harga > 0) { "Harga harus lebih dari 0" }

        val existing = listMenus(true)
        require(existing.none { it.id != id && it.kodeMenu.equals(cleanKode, ignoreCase = true) }) {
            "Kode menu '$cleanKode' sudah digunakan"
        }

        val now = RtdbClient.nowLocalIso()
        RtdbClient.updateRecord(
            "menu",
            id,
            mapOf(
                "kode_menu" to cleanKode,
                "nama" to cleanNama,
                "harga" to harga,
                "kategori_id" to kategoriId,
                "foto_id" to fotoUrl,
                "foto_url" to fotoUrl,
                "diubah_oleh" to diubahOleh,
                "updated_at" to now
            )
        )
        // Properly replace menu_resep records in RTDB
        replaceMenuResep(id, resepItems)

        if (!oldFotoUrl.isNullOrBlank() && oldFotoUrl != fotoUrl) {
            SupabaseStorageClient.deleteObjectByUrlOrPath(oldFotoUrl)
        }
    }

    private suspend fun replaceMenuResep(menuId: String, resepItems: List<Pair<String, Double>>) {
        val existing = RtdbClient.getList("menu_resep").filter { RtdbClient.str(it, "menu_id") == menuId }
        for (old in existing) {
            RtdbClient.deleteRecord("menu_resep", RtdbClient.str(old, "id"))
        }
        val merged = linkedMapOf<String, Double>()
        for ((bahanId, qty) in resepItems) {
            if (bahanId.isNotBlank() && qty > 0) {
                merged[bahanId] = (merged[bahanId] ?: 0.0) + qty
            }
        }
        for ((bahanId, qty) in merged) {
            val rId = RtdbClient.newId("resep")
            RtdbClient.setRecord(
                "menu_resep",
                rId,
                mapOf(
                    "id" to rId,
                    "menu_id" to menuId,
                    "bahan_id" to bahanId,
                    "jumlah_terpakai" to qty
                )
            )
        }
    }

    suspend fun toggleMenuStatus(id: String, active: Boolean) {
        RtdbClient.updateRecord(
            "menu",
            id,
            mapOf("status_aktif" to active, "updated_at" to RtdbClient.nowLocalIso())
        )
    }

    suspend fun deleteMenu(id: String, fotoUrl: String?) {
        val reseps = RtdbClient.getList("menu_resep").filter { RtdbClient.str(it, "menu_id") == id }
        for (r in reseps) RtdbClient.deleteRecord("menu_resep", RtdbClient.str(r, "id"))
        RtdbClient.deleteRecord("menu", id)
        if (!fotoUrl.isNullOrBlank()) {
            SupabaseStorageClient.deleteObjectByUrlOrPath(fotoUrl)
        }
    }

    // ── Kelola Karyawan ─────────────────────────────────────────────────────

    suspend fun listKaryawan(includeAdmins: Boolean = true): List<Karyawan> {
        return RtdbClient.getList("karyawan").map { m ->
            Karyawan(
                id = RtdbClient.str(m, "id"),
                role = RtdbClient.str(m, "role", "karyawan"),
                divisi = RtdbClient.strOrNull(m, "divisi"),
                nama = RtdbClient.str(m, "nama"),
                email = RtdbClient.str(m, "email"),
                nomorHp = RtdbClient.decStrOrNull(m, "nomor_hp"),
                password = RtdbClient.str(m, "password"),
                fotoProfileId = RtdbClient.strOrNull(m, "foto_profile_id"),
                fcmToken = RtdbClient.strOrNull(m, "fcm_token"),
                statusAktif = RtdbClient.boolVal(m, "status_aktif", true),
                createdAt = RtdbClient.str(m, "created_at"),
                updatedAt = RtdbClient.str(m, "updated_at")
            )
        }.filter { includeAdmins || !it.isAdminOrOwner }
            .sortedBy { it.nama.lowercase() }
    }

    suspend fun createKaryawan(
        nama: String,
        email: String,
        divisi: String?,
        nomorHp: String?,
        password: String,
        role: String = "karyawan"
    ): Karyawan {
        val cleanNama = nama.trim()
        val cleanEmail = email.trim().lowercase()
        val cleanHp = nomorHp?.trim()?.takeIf { it.isNotEmpty() }
        require(cleanNama.isNotBlank()) { "Nama lengkap wajib diisi" }
        require(cleanEmail.contains("@") && cleanEmail.contains(".")) { "Format email tidak valid" }
        require(password.length >= 8) { "Password minimal 8 karakter" }

        val existing = listKaryawan(true)
        require(existing.none { it.email.equals(cleanEmail, ignoreCase = true) }) {
            "Email '$cleanEmail' sudah terdaftar"
        }
        if (cleanHp != null) {
            require(existing.none { it.nomorHp == cleanHp }) {
                "Nomor HP '$cleanHp' sudah terdaftar"
            }
        }

        val id = RtdbClient.newId("karyawan")
        val now = RtdbClient.nowLocalIso()
        val hashed = BusinessMath.hashPassword(password)
        val cleanDivisi = if (role == "admin") null else (divisi?.lowercase() ?: "kasir")

        RtdbClient.setRecord(
            "karyawan",
            id,
            mapOf(
                "id" to id,
                "role" to role,
                "divisi" to cleanDivisi,
                "nama" to cleanNama,
                "email" to cleanEmail,
                "nomor_hp" to AesCryptoHelper.encrypt(cleanHp),
                "password" to hashed,
                "status_aktif" to true,
                "created_at" to now,
                "updated_at" to now
            )
        )
        return Karyawan(id, role, cleanDivisi, cleanNama, cleanEmail, cleanHp, hashed, null, null, true, now, now)
    }

    suspend fun updateKaryawan(
        id: String,
        nama: String,
        email: String,
        divisi: String,
        nomorHp: String?,
        newPassword: String?,
        statusAktif: Boolean
    ) {
        val cleanNama = nama.trim()
        val cleanEmail = email.trim().lowercase()
        val cleanHp = nomorHp?.trim()?.takeIf { it.isNotEmpty() }
        require(cleanNama.isNotBlank()) { "Nama lengkap wajib diisi" }
        require(cleanEmail.contains("@") && cleanEmail.contains(".")) { "Format email tidak valid" }

        val existing = listKaryawan(true)
        val target = existing.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("Karyawan tidak ditemukan")
        require(!target.role.equals("admin", ignoreCase = true) && !target.role.equals("owner", ignoreCase = true)) {
            "Akun admin/owner tidak dapat diubah dari halaman kelola karyawan"
        }
        require(existing.none { it.id != id && it.email.equals(cleanEmail, ignoreCase = true) }) {
            "Email '$cleanEmail' sudah dipakai akun lain"
        }
        if (cleanHp != null) {
            require(existing.none { it.id != id && it.nomorHp == cleanHp }) {
                "Nomor HP '$cleanHp' sudah dipakai akun lain"
            }
        }

        val updates = mutableMapOf<String, Any?>(
            "nama" to cleanNama,
            "email" to cleanEmail,
            "divisi" to divisi.lowercase(),
            "nomor_hp" to AesCryptoHelper.encrypt(cleanHp),
            "status_aktif" to statusAktif,
            "updated_at" to RtdbClient.nowLocalIso()
        )
        if (!newPassword.isNullOrBlank()) {
            require(newPassword.length >= 8) { "Password baru minimal 8 karakter" }
            updates["password"] = BusinessMath.hashPassword(newPassword)
        }
        RtdbClient.updateRecord("karyawan", id, updates)
    }

    suspend fun toggleKaryawanStatus(id: String, active: Boolean) {
        RtdbClient.updateRecord(
            "karyawan",
            id,
            mapOf("status_aktif" to active, "updated_at" to RtdbClient.nowLocalIso())
        )
    }
}
