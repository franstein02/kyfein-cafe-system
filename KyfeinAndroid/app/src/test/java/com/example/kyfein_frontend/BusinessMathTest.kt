package com.example.kyfein_frontend

import com.example.kyfein_frontend.data.model.CartItem
import com.example.kyfein_frontend.data.model.MenuItemModel
import com.example.kyfein_frontend.domain.AesCryptoHelper
import com.example.kyfein_frontend.domain.BusinessMath
import com.example.kyfein_frontend.service.TfliteStockPredictor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class BusinessMathTest {

    @Test
    fun addonSurcharges_matchCanonicalPricing() {
        assertEquals(0.0, BusinessMath.hitungTambahanAddon("Ice, Less Sugar, Oat Milk"), 0.01)
        assertEquals(8000.0, BusinessMath.hitungTambahanAddon("Ice, Extra Shot (+4000), Extra Syrup (+4000)"), 0.01)
        assertEquals(11000.0, BusinessMath.hitungTambahanAddon("Pedas, Tambah Nasi (+5000), Extra Telur (+4000), Extra Sambal (+2000)"), 0.01)
    }

    @Test
    fun cartItemHydration_parsesVariantsAndAddons() {
        val menu = MenuItemModel(id = "m1", nama = "Coffee Latte", harga = 18000.0, areaProduksi = "bar")
        val item = CartItem.fromIncomingCatatan("k1", menu, 2, "Ice, Less Sugar, Arabica, Extra Shot (+4000), tanpa sedotan")
        assertEquals("Ice", item.suhu)
        assertEquals("Less Sugar", item.sugarLevel)
        assertEquals("Arabica", item.beansType)
        assertTrue(item.extraShot)
        assertEquals("tanpa sedotan", item.catatanBebas)
        assertEquals(22000.0, item.hargaSatuan, 0.01)
        assertEquals(44000.0, item.subtotal, 0.01)
    }

    @Test
    fun haversineGeofence_computesAccurateMeters() {
        // Same point -> 0m
        assertEquals(0.0, BusinessMath.haversineDistanceMeters(-7.83344, 112.00331, -7.83344, 112.00331), 0.1)
        // ~111m north (0.001 degree latitude)
        val dist = BusinessMath.haversineDistanceMeters(-7.83344, 112.00331, -7.83244, 112.00331)
        assertTrue("Expected ~111m, got $dist", dist in 105.0..118.0)
    }

    @Test
    fun movingWeightedAverageHpp_computesProperly() {
        // Empty initial stock
        assertEquals(50.0, BusinessMath.hitungMovingWeightedAvg(0.0, 0.0, 1000.0, 50000.0), 0.01)
        // Existing 1000g @ Rp 50 + incoming 1000g @ Rp 70 total 70,000 => avg Rp 60
        assertEquals(60.0, BusinessMath.hitungMovingWeightedAvg(1000.0, 50.0, 1000.0, 70000.0), 0.01)
    }

    @Test
    fun deductGudangStock_handlesPackBreakingAndExactCases() {
        // Case A: Exact pack + loose
        val resA = BusinessMath.deductGudangStock(5, 300.0, 1000.0, 2, 100.0, 2100.0)
        assertEquals(3, resA.sisaKemasan)
        assertEquals(200.0, resA.sisaKecil, 0.01)

        // Case C: Break bulk pack (5 packs + 100g = 5100g, take 600g -> 4 packs + 500g)
        val resC = BusinessMath.deductGudangStock(5, 100.0, 1000.0, 0, 600.0, 600.0)
        assertEquals(4, resC.sisaKemasan)
        assertEquals(500.0, resC.sisaKecil, 0.01)
    }

    @Test
    fun proRataBulanan_spansMultiMonthCorrectly() {
        val monthly = mapOf(
            YearMonth.of(2026, 4) to 3_000_000.0, // 30 days -> 100k/day
            YearMonth.of(2026, 5) to 3_100_000.0  // 31 days -> 100k/day
        )
        // Apr 29..May 2 = 2 days in Apr (200k) + 2 days in May (200k) = 400k
        val total = BusinessMath.hitungProRataBulanan(
            LocalDate.of(2026, 4, 29),
            LocalDate.of(2026, 5, 2),
            monthly
        )
        assertEquals(400_000.0, total, 0.01)
    }

    @Test
    fun bomAuditDiagnosis_detectsSesuaiBorosAndSurplus() {
        val exact = BusinessMath.diagnosaBomVsAktual(1000.0, 500.0, 400.0, 1100.0)
        assertEquals("sesuai", exact.statusAudit)
        assertEquals(0.0, exact.varians!!, 0.01)

        val waste = BusinessMath.diagnosaBomVsAktual(1000.0, 500.0, 400.0, 1000.0)
        assertEquals("lebih_boros", waste.statusAudit)
        assertEquals(-100.0, waste.varians!!, 0.01)

        val surplus = BusinessMath.diagnosaBomVsAktual(1000.0, 500.0, 400.0, 1150.0)
        assertEquals("lebih_hemat", surplus.statusAudit)
        assertEquals(50.0, surplus.varians!!, 0.01)
    }

    @Test
    fun employeeBehaviorClassification_matchesRules() {
        assertEquals("disiplin", BusinessMath.classifyEmployeeBehavior(10, 0, 0, 0, 0, 0).first)
        assertEquals("waspada", BusinessMath.classifyEmployeeBehavior(10, 1, 10, 0, 0, 0).first)
        assertEquals("perlu_perhatian", BusinessMath.classifyEmployeeBehavior(10, 3, 25, 0, 0, 0).first)
        assertEquals("perlu_perhatian", BusinessMath.classifyEmployeeBehavior(10, 0, 0, 2, 0, 0).first)
    }

    @Test
    fun passwordVerification_supportsBcryptAndPlaintext() {
        val hash = BusinessMath.hashPassword("kyfein2026")
        assertTrue(BusinessMath.verifyPassword("kyfein2026", hash))
        assertFalse(BusinessMath.verifyPassword("wrong", hash))

        // Python passlib $2b$ prefix compatibility
        val pyHash = "\$2b\$" + hash.substring(4)
        assertTrue(BusinessMath.verifyPassword("kyfein2026", pyHash))

        // Legacy plaintext fallback
        assertTrue(BusinessMath.verifyPassword("123456", "123456"))
        assertFalse(BusinessMath.verifyPassword("000000", "123456"))
    }

    @Test
    fun aesCrypto_roundTripRandomIvAndLegacyFallback() {
        val plain = "081234567890 - Tanpa Gula"
        val enc1 = AesCryptoHelper.encrypt(plain)!!
        val enc2 = AesCryptoHelper.encrypt(plain)!!

        assertTrue(AesCryptoHelper.isEncrypted(enc1))
        assertNotEquals("Each AES-GCM encryption must use a fresh random IV", enc1, enc2)
        assertEquals(plain, AesCryptoHelper.decrypt(enc1))
        assertEquals(plain, AesCryptoHelper.decrypt(enc2))

        // Double encryption/decryption roundtrip
        val encVal = AesCryptoHelper.encryptDouble(45750.5)!!
        assertTrue(AesCryptoHelper.isEncrypted(encVal))
        assertEquals(45750.5, AesCryptoHelper.decryptDouble(encVal), 0.001)

        // Backward compatibility with legacy unencrypted Firebase RTDB values
        assertEquals("legacy_plain_note", AesCryptoHelper.decrypt("legacy_plain_note"))
        assertEquals(12500.0, AesCryptoHelper.decryptDouble(12500.0), 0.001)
        assertEquals(8500.0, AesCryptoHelper.decryptDouble("8500"), 0.001)
    }

    @Test
    fun tfliteFeatureVector_normalizesWithinUnitBounds() {
        val critical = TfliteStockPredictor.buildFeatureVector(
            totalStok = 50.0,
            batasMinimum = 500.0,
            dailyUsage = 80.0,
            menuCount = 6,
            avgPrice = 100.0,
            lastPrice = 130.0
        )
        val healthy = TfliteStockPredictor.buildFeatureVector(
            totalStok = 2000.0,
            batasMinimum = 500.0,
            dailyUsage = 50.0,
            menuCount = 2,
            avgPrice = 100.0,
            lastPrice = 95.0
        )

        assertEquals(5, critical.size)
        assertEquals(5, healthy.size)
        critical.forEach { v -> assertTrue("Feature $v out of [0,1]", v in 0f..1f) }
        healthy.forEach { v -> assertTrue("Feature $v out of [0,1]", v in 0f..1f) }
        assertTrue("Critical stock ratio must be smaller than healthy", critical[0] < healthy[0])
        assertTrue("Critical usage pressure must exceed healthy", critical[1] > healthy[1])
        assertTrue("Critical days of cover must be smaller than healthy", critical[2] < healthy[2])
    }
}
