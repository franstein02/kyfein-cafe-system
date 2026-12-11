package com.example.kyfein_frontend.service

import com.example.kyfein_frontend.data.repository.MasterDataRepository
import com.example.kyfein_frontend.data.repository.ReportingRepository
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Google Gemini AI (LLM) integration grounded with live Kyfein Cafe operational metrics
 * from Firebase Realtime Database (P&L, Cashflow, Low Stock, HPP Margin, Team Attendance).
 */
object GeminiAiService {
    private val MODEL_CANDIDATES = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.5-flash",
        "gemini-3-flash-preview"
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun buildLiveCafeContext(
        reportingRepo: ReportingRepository,
        masterDataRepo: MasterDataRepository
    ): String {
        return try {
            val today = LocalDate.now()
            val monthStart = today.withDayOfMonth(1)
            val todayReport = reportingRepo.getPeriodProfitReport(today, today)
            val monthReport = reportingRepo.getPeriodProfitReport(monthStart, today)
            val hpp = reportingRepo.getHppMenuReport("semua", false)
            val lowStock = masterDataRepo.getStokMenipis()

            val lowList = if (lowStock.isEmpty()) "Tidak ada" else lowStock.take(8).joinToString("; ") {
                "${it.nama}: ${KyfeinFormat.angka(it.totalStok)} ${it.satuan} (min ${KyfeinFormat.angka(it.stokMinimumKecil)})"
            }
            val thinMenus = hpp.menus.filter { it.punyaResep && it.marginPersen < 30.0 }.take(6).joinToString("; ") {
                "${it.namaMenu} (jual ${KyfeinFormat.rupiah(it.hargaJual)}, HPP ${KyfeinFormat.rupiah(it.hppSaatIni)}, margin ${it.marginPersen}%)"
            }.ifBlank { "Tidak ada" }

            """
            DATA LIVE KYFEIN CAFE ($today):
            - Hari Ini: Omzet ${KyfeinFormat.rupiah(todayReport.totalPenjualan)}, ${todayReport.jumlahTransaksi} transaksi (${todayReport.totalMinumanTerjual} minuman, ${todayReport.totalMakananTerjual} makanan), HPP ${KyfeinFormat.rupiah(todayReport.totalHppTeoritis)}, Net Profit ${KyfeinFormat.rupiah(todayReport.netProfit)}.
            - Bulan Ini ($monthStart s.d. $today): Omzet ${KyfeinFormat.rupiah(monthReport.totalPenjualan)}, Net Profit ${KyfeinFormat.rupiah(monthReport.netProfit)} (margin ${monthReport.netMarginPersen}%), Arus Kas Bersih ${KyfeinFormat.rupiah(monthReport.arusKasBersih)}, Nilai Aset Stok ${KyfeinFormat.rupiah(monthReport.nilaiAsetStokSaatIni)}.
            - Kedisiplinan Tim Bulan Ini: Ketepatan waktu ${monthReport.tingkatKetepatanTimPersen}%, Hadir ${monthReport.totalHadir}/${monthReport.totalShiftTerjadwal}, Telat ${monthReport.totalTelat}x, Alpha ${monthReport.totalAlpha}x.
            - Stok Menipis (${lowStock.size} bahan): $lowList.
            - Menu Margin Tipis (<30%): $thinMenus.
            - Menu Tanpa Resep BOM: ${hpp.jumlahMenuTanpaResep}.
            """.trimIndent()
        } catch (e: Exception) {
            "Ringkasan data tidak lengkap (${e.message})."
        }
    }

    suspend fun askGemini(
        apiKey: String,
        userPrompt: String,
        cafeContext: String
    ): String = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotBlank()) {
            "API Key Gemini belum diisi. Tekan tombol 'Atur API Key' di kanan atas untuk memasukkan Gemini API Key Anda."
        }

        val systemInstruction = """
            Kamu adalah Kyfein AI Business Assistant, konsultan operasional dan keuangan untuk Kyfein Cafe.
            Jawab dalam Bahasa Indonesia yang ringkas, terstruktur, praktis, dan berbasis angka dari DATA LIVE berikut.
            Jangan mengarang angka yang tidak ada di data.

            $cafeContext
        """.trimIndent()

        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put("text", "$systemInstruction\n\nPertanyaan pengguna:\n$userPrompt")
                            )
                        )
                    }
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.4)
                    put("maxOutputTokens", 1024)
                }
            )
        }

        var lastError: String? = null
        for (model in MODEL_CANDIDATES) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$cleanKey"
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = try {
                        JSONObject(bodyStr).optJSONObject("error")?.optString("message")
                    } catch (_: Exception) { null }
                    lastError = "Gemini API error (${resp.code} / $model): ${errMsg ?: bodyStr.take(200)}"
                    if (resp.code in setOf(404, 429, 503)) return@use
                    throw RuntimeException(lastError)
                }
                val json = JSONObject(bodyStr)
                val candidates = json.optJSONArray("candidates")
                val text = candidates
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                if (!text.isNullOrBlank()) return@withContext text
                lastError = "Gemini ($model) tidak mengembalikan jawaban."
            }
        }
        throw RuntimeException(lastError ?: "Gemini tidak mengembalikan jawaban.")
    }
}
