package com.example.kyfein_frontend.domain

import org.mindrot.jbcrypt.BCrypt
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin domain math & validation engine covering every financial, inventory,
 * geofencing, add-on pricing, BOM audit, and employee behavior rule in Kyfein Cafe.
 */
object BusinessMath {

    private const val EARTH_RADIUS_METERS = 6371000.0
    const val SHIFT_TOLERANSI_JAM = 3L
    const val TOLERANSI_PULANG_MENIT = 15L
    const val LUPA_PULANG_THRESHOLD_MENIT = 90L

    private val ADDON_SURCHARGES: List<Pair<String, Double>> = listOf(
        "extra syrup" to 4000.0,
        "extra shot" to 4000.0,
        "tambah nasi" to 5000.0,
        "extra telur" to 4000.0,
        "extra sambal" to 2000.0
    )

    fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0
    fun round1(value: Double): Double = (value * 10.0).roundToLong() / 10.0

    /** Canonical add-on surcharge matching addon_helper.py & CartItem. */
    fun hitungTambahanAddon(catatan: String?): Double {
        if (catatan.isNullOrBlank()) return 0.0
        val lower = catatan.lowercase()
        var extra = 0.0
        for ((keyword, price) in ADDON_SURCHARGES) {
            if (lower.contains(keyword)) extra += price
        }
        return extra
    }

    /** Haversine distance in meters for GPS attendance geofencing. */
    fun haversineDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dPhi = Math.toRadians(lat2 - lat1)
        val dLambda = Math.toRadians(lon2 - lon1)
        val a = sin(dPhi / 2) * sin(dPhi / 2) +
            cos(phi1) * cos(phi2) * sin(dLambda / 2) * sin(dLambda / 2)
        val c = 2 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
        return EARTH_RADIUS_METERS * c
    }

    /** Moving Weighted Average HPP per base unit upon Barang Masuk. */
    fun hitungMovingWeightedAvg(
        stokLamaKecil: Double,
        avgLama: Double,
        masukKecil: Double,
        hargaTotalMasuk: Double
    ): Double {
        if (masukKecil <= 0.0) return avgLama
        if (stokLamaKecil <= 0.0) return round2(hargaTotalMasuk / masukKecil)
        val totalQty = stokLamaKecil + masukKecil
        val totalValue = stokLamaKecil * avgLama + hargaTotalMasuk
        return round2(totalValue / totalQty)
    }

    /** Precision pack + loose deduction from warehouse (Cases A, B, C). */
    data class GudangDeductionResult(
        val sisaKemasan: Int,
        val sisaKecil: Double
    )

    fun deductGudangStock(
        currentKemasan: Int,
        currentKecil: Double,
        isiPerKemasan: Double,
        reqKemasan: Int,
        reqKecil: Double,
        reqTotal: Double
    ): GudangDeductionResult {
        val isiEff = if (isiPerKemasan > 0.0) isiPerKemasan else 1.0
        val totalGudang = currentKemasan * isiEff + currentKecil
        val qtyKeluar = if (reqKemasan > 0 || reqKecil > 0.0) {
            reqKemasan * isiEff + reqKecil
        } else {
            reqTotal
        }
        require(qtyKeluar > 0.0) { "Jumlah keluar harus lebih dari 0" }
        require(totalGudang + 1e-6 >= qtyKeluar) {
            "Stok gudang tidak mencukupi (tersedia ${round2(totalGudang)}, diminta ${round2(qtyKeluar)})"
        }

        // Case A: Exact pack + loose available
        if (reqKemasan > 0 && currentKemasan >= reqKemasan && currentKecil + 1e-6 >= reqKecil) {
            return GudangDeductionResult(
                sisaKemasan = currentKemasan - reqKemasan,
                sisaKecil = max(0.0, round2(currentKecil - reqKecil))
            )
        }
        // Case B: Loose-only request covered by loose stock
        if (reqKemasan == 0 && currentKecil + 1e-6 >= qtyKeluar) {
            return GudangDeductionResult(
                sisaKemasan = currentKemasan,
                sisaKecil = max(0.0, round2(currentKecil - qtyKeluar))
            )
        }
        // Case C: Break bulk packs cleanly
        val sisaTotal = max(0.0, totalGudang - qtyKeluar)
        return if (isiPerKemasan > 0.0) {
            val newKemasan = floor(sisaTotal / isiPerKemasan).toInt()
            val newKecil = max(0.0, round2(sisaTotal - newKemasan * isiPerKemasan))
            GudangDeductionResult(newKemasan, newKecil)
        } else {
            GudangDeductionResult(0, round2(sisaTotal))
        }
    }

    /** Pro-rata monthly operational expense over [startDate, endDate]. */
    fun hitungProRataBulanan(
        startDate: LocalDate,
        endDate: LocalDate,
        monthlyTotals: Map<YearMonth, Double>
    ): Double {
        if (endDate.isBefore(startDate)) return 0.0
        var total = 0.0
        var ym = YearMonth.from(startDate)
        val endYm = YearMonth.from(endDate)
        while (!ym.isAfter(endYm)) {
            val monthBudget = monthlyTotals[ym] ?: 0.0
            if (monthBudget > 0.0) {
                val daysInMonth = ym.lengthOfMonth()
                val oStart = maxOf(startDate, ym.atDay(1))
                val oEnd = minOf(endDate, ym.atEndOfMonth())
                val activeDays = (oEnd.toEpochDay() - oStart.toEpochDay() + 1).toInt()
                if (activeDays > 0) {
                    total += (monthBudget / daysInMonth) * activeDays
                }
            }
            ym = ym.plusMonths(1)
        }
        return round2(total)
    }

    /** BOM vs Physical Stock Audit diagnosis. */
    data class AuditDiagnosis(
        val ekspektasiStok: Double?,
        val pemakaianFisik: Double?,
        val varians: Double?,
        val persentaseSelisih: Double,
        val statusAudit: String,
        val diagnosa: String,
        val penjelasan: String
    )

    fun diagnosaBomVsAktual(
        stokAwal: Double?,
        transferMasuk: Double,
        pemakaianBom: Double,
        stokAkhir: Double?
    ): AuditDiagnosis {
        val ekspektasi = stokAwal?.let { round2(it + transferMasuk - pemakaianBom) }
        val pemakaianFisik = if (stokAwal != null && stokAkhir != null) {
            round2(stokAwal + transferMasuk - stokAkhir)
        } else null
        val varians = if (stokAkhir != null && ekspektasi != null) {
            round2(stokAkhir - ekspektasi)
        } else null

        val pct = when {
            varians == null -> 0.0
            pemakaianBom > 0.0 -> round2((varians / pemakaianBom) * 100.0)
            (pemakaianFisik ?: 0.0) > 0.0 -> -100.0
            else -> 0.0
        }

        return when {
            stokAwal != null && stokAkhir != null && varians != null -> when {
                abs(varians) < 0.005 -> AuditDiagnosis(
                    ekspektasi, pemakaianFisik, 0.0, 0.0,
                    "sesuai", "Sesuai Ekspektasi BOM",
                    "Stok fisik akhir sama persis dengan perhitungan ekspektasi BOM."
                )
                varians < 0.0 -> AuditDiagnosis(
                    ekspektasi, pemakaianFisik, varians, pct,
                    "lebih_boros", "Indikasi Tumpah / Susut / Over-portion",
                    "Stok akhir lebih sedikit ${round2(abs(varians))} dibanding ekspektasi BOM."
                )
                else -> AuditDiagnosis(
                    ekspektasi, pemakaianFisik, varians, pct,
                    "lebih_hemat", "Surplus / Takaran Kurang",
                    "Stok akhir lebih banyak ${round2(varians)} dibanding ekspektasi BOM."
                )
            }
            stokAwal != null -> AuditDiagnosis(
                ekspektasi, null, null, 0.0,
                "belum_lengkap", "Menunggu Opname Akhir Shift",
                "Opname awal sudah dicatat, menunggu opname akhir shift untuk menyelesaikan audit."
            )
            else -> AuditDiagnosis(
                null, null, null, 0.0,
                "belum_lengkap", "Belum Ada Opname Awal",
                "Belum ada opname awal shift tercatat untuk bahan ini."
            )
        }
    }

    /** Employee discipline & attendance behavior classification. */
    fun classifyEmployeeBehavior(
        totalHadir: Int,
        telatCount: Int,
        totalMenitTelat: Int,
        tanpaKeteranganCount: Int,
        lupaPulangCount: Int,
        izinTidakMasukCount: Int
    ): Pair<String, String> {
        val lateRatio = if (totalHadir > 0) telatCount.toDouble() / totalHadir else 0.0
        return when {
            telatCount >= 3 ||
                tanpaKeteranganCount >= 2 ||
                lupaPulangCount >= 2 ||
                (totalHadir >= 2 && lateRatio >= 0.4) ||
                totalMenitTelat >= 60 -> {
                val reasons = mutableListOf<String>()
                if (telatCount > 0) reasons.add("terlambat ${telatCount}x (${totalMenitTelat} mnt)")
                if (tanpaKeteranganCount > 0) reasons.add("alpha ${tanpaKeteranganCount}x")
                if (lupaPulangCount > 0) reasons.add("lupa absen pulang ${lupaPulangCount}x")
                "perlu_perhatian" to ("Perlu pembinaan: " + reasons.joinToString(", "))
            }
            telatCount >= 1 ||
                tanpaKeteranganCount >= 1 ||
                lupaPulangCount >= 1 ||
                izinTidakMasukCount >= 2 -> {
                val reasons = mutableListOf<String>()
                if (telatCount > 0) reasons.add("telat ${telatCount}x")
                if (tanpaKeteranganCount > 0) reasons.add("alpha ${tanpaKeteranganCount}x")
                if (lupaPulangCount > 0) reasons.add("lupa pulang ${lupaPulangCount}x")
                if (izinTidakMasukCount >= 2) reasons.add("izin absen ${izinTidakMasukCount}x")
                "waspada" to ("Perlu pemantauan: " + reasons.joinToString(", "))
            }
            totalHadir > 0 -> "disiplin" to "Kehadiran tepat waktu & konsisten."
            else -> "belum_ada_data" to "Belum ada data kehadiran pada periode ini."
        }
    }

    /** Password verification supporting BOTH bcrypt ($2a$/$2b$/$2y$) and legacy plaintext RTDB entries. */
    fun verifyPassword(inputPassword: String, storedPassword: String): Boolean {
        if (storedPassword.isBlank()) return false
        return if (storedPassword.startsWith("\$2a\$") ||
            storedPassword.startsWith("\$2b\$") ||
            storedPassword.startsWith("\$2y\$")
        ) {
            try {
                // jBCrypt expects $2a$ prefix; Python passlib bcrypt outputs $2b$
                val normalized = "\$2a\$" + storedPassword.substring(4)
                BCrypt.checkpw(inputPassword, normalized)
            } catch (_: Exception) {
                false
            }
        } else {
            inputPassword == storedPassword
        }
    }

    fun hashPassword(plainPassword: String): String = BCrypt.hashpw(plainPassword, BCrypt.gensalt(10))
}
