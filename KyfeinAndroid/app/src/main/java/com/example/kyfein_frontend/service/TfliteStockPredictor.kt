package com.example.kyfein_frontend.service

import android.content.Context
import com.example.kyfein_frontend.data.model.Bahan
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.data.repository.MasterDataRepository
import com.example.kyfein_frontend.domain.BusinessMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.time.LocalDate

data class StockRiskPrediction(
    val bahanId: String,
    val namaBahan: String,
    val satuan: String,
    val area: String,
    val totalStok: Double,
    val batasMinimum: Double,
    val estimasiPemakaianHarian: Double,
    val estimasiHariBertahan: Double,
    val jumlahMenuTerkait: Int,
    val riskClass: Int,      // 0 = AMAN, 1 = PERLU_RESTOCK, 2 = KRITIS
    val riskLabel: String,
    val confidencePercent: Double,
    val rekomendasi: String
)

/**
 * On-device TensorFlow Lite AI Engine running `assets/kyfein_stock_risk_model.tflite`
 * via `org.tensorflow.lite.Interpreter` to classify every ingredient's restock priority.
 */
object TfliteStockPredictor {
    private const val MODEL_ASSET = "kyfein_stock_risk_model.tflite"

    /** Pure feature normalization shared with unit tests & TFLite input tensor [1, 5]. */
    fun buildFeatureVector(
        totalStok: Double,
        batasMinimum: Double,
        dailyUsage: Double,
        menuCount: Int,
        avgPrice: Double,
        lastPrice: Double?
    ): FloatArray {
        val effMin = if (batasMinimum > 0.0) batasMinimum else 100.0
        val stockRatio = (totalStok / effMin).coerceIn(0.0, 3.0) / 3.0
        val usagePressure = (dailyUsage / totalStok.coerceAtLeast(1.0)).coerceIn(0.0, 2.0) / 2.0
        val daysOfCover = (totalStok / dailyUsage.coerceAtLeast(0.1)).coerceIn(0.0, 14.0) / 14.0
        val menuDep = menuCount.coerceIn(0, 10) / 10.0
        val priceDelta = if (lastPrice != null && avgPrice > 0.0) {
            ((lastPrice - avgPrice) / avgPrice).coerceIn(-0.5, 0.5)
        } else 0.0
        val priceTrend = priceDelta + 0.5

        return floatArrayOf(
            stockRatio.toFloat(),
            usagePressure.toFloat(),
            daysOfCover.toFloat(),
            menuDep.toFloat(),
            priceTrend.toFloat()
        )
    }

    private fun loadModelBuffer(context: Context): MappedByteBuffer {
        val fd = context.assets.openFd(MODEL_ASSET)
        return FileInputStream(fd.fileDescriptor).use { fis ->
            fis.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length)
        }
    }

    suspend fun predictAllIngredients(
        context: Context,
        masterDataRepo: MasterDataRepository
    ): List<StockRiskPrediction> = coroutineScope {
        val bahansD = async(Dispatchers.IO) { masterDataRepo.listBahan() }
        val menusD = async(Dispatchers.IO) { masterDataRepo.listMenus(false) }
        val sgD = async(Dispatchers.IO) { RtdbClient.getList("stok_gudang") }
        val stD = async(Dispatchers.IO) { RtdbClient.getList("stok_titik") }
        val trxD = async(Dispatchers.IO) { RtdbClient.getList("transaksi") }
        val trxDetD = async(Dispatchers.IO) { RtdbClient.getList("transaksi_detail") }
        val bmD = async(Dispatchers.IO) { RtdbClient.getMap("barang_masuk") }
        val bmdD = async(Dispatchers.IO) { RtdbClient.getList("barang_masuk_detail") }

        val bahans = bahansD.await()
        val menus = menusD.await()
        val sgByBahan = sgD.await().associateBy { RtdbClient.str(it, "bahan_id") }
        val stByBahan = stD.await().groupBy { RtdbClient.str(it, "bahan_id") }
        val menuById = menus.associateBy { it.id }

        // Compute 7-day average daily BOM consumption per ingredient
        val cutoff = LocalDate.now().minusDays(6)
        val recentTrxIds = trxD.await().filter { t ->
            val st = RtdbClient.str(t, "status", "selesai").lowercase()
            val d = RtdbClient.parseLocalDate(RtdbClient.str(t, "waktu_transaksi", RtdbClient.str(t, "created_at")))
            st == "selesai" && d != null && !d.isBefore(cutoff)
        }.map { RtdbClient.str(it, "id") }.toSet()

        val usage7d = mutableMapOf<String, Double>()
        for (td in trxDetD.await()) {
            if (RtdbClient.str(td, "transaksi_id") !in recentTrxIds) continue
            val menu = menuById[RtdbClient.str(td, "menu_id")] ?: continue
            val qty = RtdbClient.intVal(td, "qty", 0)
            for (r in menu.resep) {
                usage7d[r.bahanId] = (usage7d[r.bahanId] ?: 0.0) + r.jumlahTerpakai * qty
            }
        }

        // Latest purchase unit price per bahan
        val bmMap = bmD.await()
        val bahanMap = bahans.associateBy { it.id }
        val latestPrice = mutableMapOf<String, Pair<String, Double>>()
        for (d in bmdD.await()) {
            val bId = RtdbClient.str(d, "bahan_id")
            val b = bahanMap[bId] ?: continue
            val bm = bmMap[RtdbClient.str(d, "barang_masuk_id")] ?: continue
            val waktu = RtdbClient.str(bm, "waktu", RtdbClient.str(bm, "created_at"))
            val totKecil = RtdbClient.intVal(d, "jumlah_kemasan_besar", 0) * b.isiEfektif +
                RtdbClient.dbl(d, "jumlah_satuan_kecil", 0.0)
            if (totKecil <= 0.0) continue
            val unitP = RtdbClient.dbl(d, "harga_total", 0.0) / totKecil
            val prev = latestPrice[bId]
            if (prev == null || waktu > prev.first) latestPrice[bId] = waktu to unitP
        }

        // Run TensorFlow Lite Interpreter on Dispatchers.Default
        withContext(Dispatchers.Default) {
            Interpreter(loadModelBuffer(context)).use { interpreter ->
                bahans.map { b ->
                    predictSingle(
                        interpreter = interpreter,
                        bahan = b,
                        sg = sgByBahan[b.id],
                        stList = stByBahan[b.id] ?: emptyList(),
                        dailyUsage = BusinessMath.round2((usage7d[b.id] ?: 0.0) / 7.0),
                        menuCount = menus.count { m -> m.resep.any { it.bahanId == b.id } },
                        lastUnitPrice = latestPrice[b.id]?.second
                    )
                }.sortedWith(compareByDescending<StockRiskPrediction> { it.riskClass }.thenByDescending { it.confidencePercent })
            }
        }
    }

    private fun predictSingle(
        interpreter: Interpreter,
        bahan: Bahan,
        sg: Map<String, Any?>?,
        stList: List<Map<String, Any?>>,
        dailyUsage: Double,
        menuCount: Int,
        lastUnitPrice: Double?
    ): StockRiskPrediction {
        val gudang = if (sg != null) {
            RtdbClient.intVal(sg, "jumlah_kemasan_besar", 0) * bahan.isiEfektif +
                RtdbClient.dbl(sg, "jumlah_satuan_kecil", 0.0)
        } else 0.0
        val titik = stList.sumOf { RtdbClient.dbl(it, "jumlah", 0.0) }
        val totalStok = BusinessMath.round2(gudang + titik)
        val batasMin = bahan.batasMinimumSatuanKecil
        val daysCover = if (dailyUsage > 0.0) BusinessMath.round1(totalStok / dailyUsage) else 14.0

        val features = buildFeatureVector(
            totalStok = totalStok,
            batasMinimum = batasMin,
            dailyUsage = dailyUsage,
            menuCount = menuCount,
            avgPrice = bahan.hargaRataRata,
            lastPrice = lastUnitPrice
        )

        val input = arrayOf(features)
        val output = arrayOf(FloatArray(3))
        interpreter.run(input, output)
        val probs = output[0]

        var bestIdx = 0
        var bestProb = probs[0]
        for (i in 1..2) {
            if (probs[i] > bestProb) {
                bestProb = probs[i]
                bestIdx = i
            }
        }

        val (label, rec) = when (bestIdx) {
            2 -> "KRITIS · BELI HARI INI" to "Stok sangat tipis dibanding batas minimum/pemakaian. Segera input Barang Masuk."
            1 -> "PERLU RESTOCK SEGERA" to "Jadwalkan pembelian dalam 1–3 hari agar operasional tidak terganggu."
            else -> "STOK AMAN" to "Persediaan mencukupi untuk operasional harian."
        }

        return StockRiskPrediction(
            bahanId = bahan.id,
            namaBahan = bahan.nama,
            satuan = bahan.satuan,
            area = bahan.area,
            totalStok = totalStok,
            batasMinimum = batasMin,
            estimasiPemakaianHarian = dailyUsage,
            estimasiHariBertahan = daysCover,
            jumlahMenuTerkait = menuCount,
            riskClass = bestIdx,
            riskLabel = label,
            confidencePercent = BusinessMath.round1(bestProb * 100.0),
            rekomendasi = rec
        )
    }
}
