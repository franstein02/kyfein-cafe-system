package com.example.kyfein_frontend.data.model

data class Karyawan(
    val id: String = "",
    val role: String = "karyawan", // admin | owner | karyawan
    val divisi: String? = "kasir", // kasir | bar | kitchen | null
    val nama: String = "",
    val email: String = "",
    val nomorHp: String? = null,
    val password: String = "",
    val fotoProfileId: String? = null,
    val fcmToken: String? = null,
    val statusAktif: Boolean = true,
    val createdAt: String = "",
    val updatedAt: String = ""
) {
    val isAdminOrOwner: Boolean
        get() = role.equals("admin", ignoreCase = true) || role.equals("owner", ignoreCase = true)

    val isOwner: Boolean
        get() = role.equals("owner", ignoreCase = true)

    val effectiveDivisi: String
        get() = when (divisi?.lowercase()) {
            "kasir", "bar", "kitchen" -> divisi.lowercase()
            else -> "kasir"
        }

    val roleBadge: String
        get() = when {
            role.equals("owner", ignoreCase = true) -> "★ OWNER"
            role.equals("admin", ignoreCase = true) -> "⚙ ADMIN"
            effectiveDivisi == "kitchen" -> "🍳 KITCHEN"
            effectiveDivisi == "bar" -> "☕ BAR / BARISTA"
            effectiveDivisi == "kasir" -> "🧾 KASIR"
            else -> "👤 KARYAWAN"
        }
}

data class KonfigurasiLokasi(
    val id: String = "lokasi-utama",
    val latitude: Double = -7.83344070,
    val longitude: Double = 112.00330990,
    val radiusMeter: Double = 100.0,
    val updatedBy: String? = null,
    val updatedAt: String = ""
)

data class ShiftTemplate(
    val id: String = "",
    val shift: String = "",
    val nama: String = "",
    val jamMulai: String = "08:00:00",
    val jamSelesai: String = "16:00:00",
    val updatedAt: String = ""
) {
    val displayTitle: String
        get() = nama.ifBlank {
            shift.split("_").joinToString(" ") { part ->
                part.replaceFirstChar { it.uppercase() }
            }.ifBlank { "Shift" }
        }
}

data class JadwalShift(
    val id: String = "",
    val karyawanId: String = "",
    val karyawanNama: String = "",
    val tanggal: String = "", // yyyy-MM-dd
    val shift: String = "",
    val shiftNama: String = "",
    val areaKerja: String = "kasir", // kasir | bar | kitchen
    val shiftTemplateId: String? = null,
    val jamMulai: String = "08:00:00",
    val jamSelesai: String = "16:00:00",
    val dibuatOleh: String? = null,
    val createdAt: String = "",
    val updatedAt: String = ""
) {
    val displayShiftTitle: String
        get() = shiftNama.ifBlank {
            shift.split("_").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
                .ifBlank { "Shift" }
        }
}

data class Absensi(
    val id: String = "",
    val karyawanId: String = "",
    val karyawanNama: String = "",
    val jadwalShiftId: String = "",
    val jamMasuk: String = "",
    val jamPulang: String? = null,
    val latMasuk: Double = 0.0,
    val lngMasuk: Double = 0.0,
    val latPulang: Double? = null,
    val lngPulang: Double? = null,
    val fotoMasukId: String = "",
    val fotoMasukUrl: String? = null,
    val fotoPulangId: String? = null,
    val fotoPulangUrl: String? = null,
    val menitTelat: Int = 0,
    val izinTelatId: String? = null,
    val statusPulang: String? = null, // tepat_waktu | telat | lupa_absen
    val createdAt: String = ""
)

data class ShiftAktif(
    val jadwal: JadwalShift,
    val absensi: Absensi? = null,
    val opnameAwalSubmit: Boolean = false,
    val opnameAkhirSubmit: Boolean = false
) {
    val sudahAbsenMasuk: Boolean get() = absensi != null
    val sudahAbsenPulang: Boolean get() = !absensi?.jamPulang.isNullOrBlank()
    val isOnDuty: Boolean get() = sudahAbsenMasuk && !sudahAbsenPulang
}

data class AbsensiStatusToday(
    val hasShift: Boolean = false,
    val shift: JadwalShift? = null,
    val sudahMasuk: Boolean = false,
    val sudahPulang: Boolean = false,
    val absensi: Absensi? = null,
    val izinTelat: IzinRecord? = null,
    val izinTidakMasuk: IzinRecord? = null,
    val lokasiCafe: KonfigurasiLokasi = KonfigurasiLokasi()
)

data class RequestOff(
    val id: String = "",
    val karyawanId: String = "",
    val karyawanNama: String = "",
    val tanggal: String = "",
    val alasan: String = "",
    val diajukanAt: String = ""
)

data class TukarShift(
    val id: String = "",
    val shiftAId: String = "",
    val shiftBId: String = "",
    val karyawanPengajuId: String = "",
    val karyawanTargetId: String = "",
    val namaPengaju: String = "",
    val namaTarget: String = "",
    val tanggalShift: String = "",
    val infoShiftA: String = "",
    val infoShiftB: String = "",
    val status: String = "pending",        // pending | disetujui | ditolak
    val statusTarget: String = "pending",  // pending | disetujui | ditolak
    val dikonfirmasiTargetAt: String? = null,
    val alasan: String = "",
    val diajukanAt: String = "",
    val diprosesOleh: String? = null,
    val diprosesAt: String? = null
)

data class IzinRecord(
    val id: String = "",
    val tipe: String = "izin_telat", // izin_telat | izin_tidak_masuk
    val karyawanId: String = "",
    val karyawanNama: String = "",
    val jadwalShiftId: String = "",
    val tanggalShift: String = "",
    val infoShift: String = "",
    val alasan: String = "",
    val fotoId: String? = null,
    val fotoUrl: String? = null,
    val status: String = "pending", // pending | disetujui | ditolak
    val diajukanAt: String = "",
    val diprosesOleh: String? = null,
    val diprosesAt: String? = null
)

data class FotoRecord(
    val id: String = "",
    val jenis: String = "absensi", // absensi | izin | qris | menu | profil
    val path: String = "",
    val supabaseUrl: String? = null,
    val uploaderId: String = "",
    val dipakai: Boolean = false,
    val createdAt: String = ""
)

data class KyfeinNotification(
    val id: String = "",
    val title: String = "",
    val body: String = "",
    val time: String = "",
    val data: Map<String, String> = emptyMap()
)

data class PendingApprovalItem(
    val id: String,
    val type: String, // swap_shift | izin_telat | izin_tidak_masuk | request_off
    val title: String,
    val subtitle: String,
    val tanggal: String,
    val alasan: String,
    val fotoUrl: String? = null
)
