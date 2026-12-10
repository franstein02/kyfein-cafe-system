package com.example.kyfein_frontend.ui.screens.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.domain.AesCryptoHelper
import com.example.kyfein_frontend.service.GeminiAiService
import com.example.kyfein_frontend.service.StockRiskPrediction
import com.example.kyfein_frontend.service.TfliteStockPredictor
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.google.firebase.inappmessaging.FirebaseInAppMessaging
import com.google.firebase.installations.FirebaseInstallations
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private data class ChatMessage(val isUser: Boolean, val text: String)

/**
 * Unified AI & Security Hub covering 3 high-weight UAS criteria:
 * - Tab 0: Gemini AI Assistant (LLM) grounded with live Kyfein RTDB analytics
 * - Tab 1: On-Device TensorFlow Lite Stock Risk & Restock Predictor
 * - Tab 2: AES-256-GCM Encryption Inspector & Firebase In-App Messaging Demo Panel
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAssistantScreen(
    container: AppContainer,
    initialTab: Int = 0
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }

    // Tab 0: Gemini AI
    var apiKey by remember { mutableStateOf(container.sessionManager.getGeminiApiKey()) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var promptInput by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }
    var messages by remember {
        mutableStateOf(
            listOf(
                ChatMessage(
                    isUser = false,
                    text = "Halo! Saya Kyfein AI Assistant (Gemini LLM). Saya membaca data omzet, profit, stok menipis, HPP, dan absensi live dari Firebase RTDB. Pilih pertanyaan cepat di bawah atau ketik pertanyaan bisnis Anda!"
                )
            )
        )
    }

    // Tab 1: TFLite Predictor
    var isTfliteLoading by remember { mutableStateOf(false) }
    var predictions by remember { mutableStateOf<List<StockRiskPrediction>>(emptyList()) }
    var tfliteError by remember { mutableStateOf<String?>(null) }

    // Tab 2: AES & In-App Messaging
    var aesInput by remember { mutableStateOf("Catatan Pesanan: Kopi Susu Gula Aren · Uang Diterima Rp 50.000") }
    var aesCipher by remember { mutableStateOf(AesCryptoHelper.encrypt(aesInput) ?: "") }
    var aesDecrypted by remember { mutableStateOf(AesCryptoHelper.decrypt(aesCipher) ?: "") }
    var firebaseFid by remember { mutableStateOf("Memuat Installation ID...") }

    fun runTfliteInference() {
        scope.launch {
            isTfliteLoading = true
            tfliteError = null
            try {
                predictions = TfliteStockPredictor.predictAllIngredients(context, container.masterDataRepo)
            } catch (e: Exception) {
                tfliteError = "Gagal menjalankan model TFLite: ${e.message}"
            } finally {
                isTfliteLoading = false
            }
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == 1 && predictions.isEmpty()) runTfliteInference()
        if (activeTab == 2) {
            try {
                firebaseFid = FirebaseInstallations.getInstance().id.await()
            } catch (e: Exception) {
                firebaseFid = "Gagal mengambil FID: ${e.message}"
            }
        }
    }

    fun sendToGemini(question: String) {
        val clean = question.trim()
        if (clean.isEmpty() || isThinking) return
        promptInput = ""
        messages = messages + ChatMessage(true, clean)
        scope.launch {
            isThinking = true
            try {
                val liveCtx = GeminiAiService.buildLiveCafeContext(container.reportingRepo, container.masterDataRepo)
                val answer = GeminiAiService.askGemini(apiKey, clean, liveCtx)
                messages = messages + ChatMessage(false, answer)
            } catch (e: Exception) {
                messages = messages + ChatMessage(false, "⚠ ${e.message}")
            } finally {
                isThinking = false
            }
        }
    }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = activeTab) {
                Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("Gemini AI", fontSize = 12.sp) })
                Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("TFLite Stok", fontSize = 12.sp) })
                Tab(selected = activeTab == 2, onClick = { activeTab = 2 }, text = { Text("AES & FIAM", fontSize = 12.sp) })
            }

            when (activeTab) {
                // ── TAB 0: GEMINI AI (LLM) ──────────────────────────────────
                0 -> {
                    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = KyfeinColors.Primary)
                                Text("Kyfein AI (Gemini 2.5 Flash)", fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                            }
                            OutlinedButton(
                                onClick = { showKeyDialog = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(15.dp))
                                Text(if (apiKey.isBlank()) " Atur API Key" else " API Key ✓", fontSize = 11.5.sp)
                            }
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(
                                "Analisis performa cafe hari ini & bulan ini",
                                "Bahan apa yang harus segera dibeli?",
                                "Evaluasi menu margin tipis (<30%)",
                                "Saran tingkatkan kedisiplinan tim"
                            ).forEach { q ->
                                FilterChip(selected = false, onClick = { sendToGemini(q) }, label = { Text(q, fontSize = 11.sp) })
                            }
                        }

                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(messages) { msg ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                                ) {
                                    Surface(
                                        color = if (msg.isUser) KyfeinColors.Primary else KyfeinColors.Surface,
                                        shape = RoundedCornerShape(14.dp),
                                        border = if (msg.isUser) null else BorderStroke(1.dp, KyfeinColors.Border),
                                        modifier = Modifier.fillMaxWidth(0.88f)
                                    ) {
                                        Text(
                                            msg.text,
                                            color = if (msg.isUser) Color.White else KyfeinColors.TextDark,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }
                            if (isThinking) {
                                item {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp), color = KyfeinColors.Primary)
                                        Text("Gemini AI sedang menganalisis data cafe...", fontSize = 12.sp, color = KyfeinColors.TextMuted)
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = promptInput,
                                onValueChange = { promptInput = it },
                                placeholder = { Text("Tanya analisis bisnis cafe...") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { sendToGemini(promptInput) },
                                enabled = promptInput.isNotBlank() && !isThinking,
                                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Kirim")
                            }
                        }
                    }
                }

                // ── TAB 1: TENSORFLOW LITE ON-DEVICE AI ─────────────────────
                1 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            KyfeinCard(contentPadding = 14) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.Psychology, contentDescription = null, tint = KyfeinColors.Primary)
                                        Column {
                                            Text("Prediksi Risiko Stok (TensorFlow Lite)", fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                            Text("Model: kyfein_stock_risk_model.tflite (On-Device Neural Network)", fontSize = 11.sp, color = KyfeinColors.TextMuted)
                                        }
                                    }
                                    OutlinedButton(onClick = { runTfliteInference() }) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(" Infer", fontSize = 11.5.sp)
                                    }
                                }
                                if (predictions.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        StatusBadge("Kritis: ${predictions.count { it.riskClass == 2 }}", KyfeinColors.ErrorBadgeBg, KyfeinColors.ErrorBadgeText)
                                        StatusBadge("Waspada: ${predictions.count { it.riskClass == 1 }}", KyfeinColors.WarningBadgeBg, KyfeinColors.WarningBadgeText)
                                        StatusBadge("Aman: ${predictions.count { it.riskClass == 0 }}", KyfeinColors.SuccessBadgeBg, KyfeinColors.SuccessBadgeText)
                                    }
                                }
                            }
                        }

                        tfliteError?.let { err ->
                            item { Text(err, color = KyfeinColors.ErrorDark, fontSize = 12.5.sp) }
                        }

                        if (isTfliteLoading) {
                            item {
                                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = KyfeinColors.Primary)
                                }
                            }
                        } else {
                            items(predictions, key = { it.bahanId }) { p ->
                                val (border, bg, fg) = when (p.riskClass) {
                                    2 -> Triple(KyfeinColors.Error, KyfeinColors.ErrorBadgeBg, KyfeinColors.ErrorBadgeText)
                                    1 -> Triple(KyfeinColors.Warning, KyfeinColors.WarningBadgeBg, KyfeinColors.WarningBadgeText)
                                    else -> Triple(KyfeinColors.Border, KyfeinColors.SuccessBadgeBg, KyfeinColors.SuccessBadgeText)
                                }
                                KyfeinCard(borderColor = border, contentPadding = 12) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${p.namaBahan} (${p.area.uppercase()})", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            Text(
                                                "Stok: ${KyfeinFormat.angka(p.totalStok)} ${p.satuan} · Min: ${KyfeinFormat.angka(p.batasMinimum)} · Pakai/hari: ${KyfeinFormat.angka(p.estimasiPemakaianHarian)}",
                                                fontSize = 11.5.sp,
                                                color = KyfeinColors.TextMuted
                                            )
                                        }
                                        StatusBadge("${p.confidencePercent}%", bg, fg)
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    StatusBadge(p.riskLabel, bg, fg)
                                    Text(
                                        "${p.rekomendasi} (Est. tahan ±${p.estimasiHariBertahan} hari · ${p.jumlahMenuTerkait} menu)",
                                        fontSize = 11.5.sp,
                                        color = KyfeinColors.TextMuted,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // ── TAB 2: AES-256 ENCRYPTION & FIREBASE IN-APP MESSAGING ───
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            KyfeinCard(contentPadding = 14) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = KyfeinColors.Primary)
                                    Text("Enkripsi / Dekripsi AES-256-GCM Database", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Field sensitif yang dienkripsi otomatis di Firebase RTDB:\n• Master Karyawan: nomor_hp\n• Master Bahan: harga_rata_rata (HPP modal)\n• Transaksi POS: uang_diterima, kembalian, catatan_pesanan\n• Detail Transaksi: hpp_satuan, catatan\n• Pengeluaran: keterangan",
                                    fontSize = 12.sp,
                                    color = KyfeinColors.TextMuted
                                )
                                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                                OutlinedTextField(
                                    value = aesInput,
                                    onValueChange = {
                                        aesInput = it
                                        val enc = AesCryptoHelper.encrypt(it) ?: ""
                                        aesCipher = enc
                                        aesDecrypted = AesCryptoHelper.decrypt(enc) ?: ""
                                    },
                                    label = { Text("Simulasi Plaintext Data Sensitif") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                Text("Ciphertext Tersimpan di Firebase RTDB (AES-256-GCM):", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                Surface(color = KyfeinColors.SurfaceTint, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(aesCipher, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(8.dp))
                                }
                                Spacer(Modifier.height(6.dp))
                                Text("Hasil Dekripsi di Aplikasi:", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                Surface(color = KyfeinColors.SuccessBadgeBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(aesDecrypted, color = KyfeinColors.SuccessBadgeText, fontSize = 12.sp, modifier = Modifier.padding(8.dp))
                                }
                            }
                        }

                        item {
                            KyfeinCard(contentPadding = 14) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.Campaign, contentDescription = null, tint = KyfeinColors.Primary)
                                    Text("Firebase In-App Messaging (FIAM)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Gunakan Firebase Installation ID (FID) di bawah untuk menguji kampanye pesan In-App (promo/pengumuman shift) langsung dari Firebase Console → Messaging → In-App Messaging → Test on device.",
                                    fontSize = 12.sp,
                                    color = KyfeinColors.TextMuted
                                )
                                Spacer(Modifier.height(8.dp))
                                Surface(color = KyfeinColors.SurfaceTint, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(firebaseFid, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, modifier = Modifier.padding(10.dp))
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("Firebase FID", firebaseFid))
                                            scope.launch { snackbar.showSnackbar("Firebase Installation ID disalin") }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(" Salin FID", fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = {
                                            try {
                                                FirebaseInAppMessaging.getInstance().triggerEvent("kyfein_promo_demo")
                                                scope.launch { snackbar.showSnackbar("Event FIAM 'kyfein_promo_demo' dipicu!") }
                                            } catch (e: Exception) {
                                                scope.launch { snackbar.showSnackbar("Error FIAM: ${e.message}") }
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Trigger Event FIAM", fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showKeyDialog) {
        var tempKey by remember(apiKey) { mutableStateOf(apiKey) }
        AlertDialog(
            onDismissRequest = { showKeyDialog = false },
            title = { Text("Atur Gemini AI API Key", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Masukkan API Key dari Google AI Studio (aistudio.google.com). Disimpan aman di EncryptedSharedPreferences lokal.", fontSize = 12.sp, color = KyfeinColors.TextMuted)
                    OutlinedTextField(
                        value = tempKey,
                        onValueChange = { tempKey = it },
                        label = { Text("Gemini API Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            dismissButton = { TextButton(onClick = { showKeyDialog = false }) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        apiKey = tempKey.trim()
                        container.sessionManager.saveGeminiApiKey(apiKey)
                        showKeyDialog = false
                        scope.launch { snackbar.showSnackbar("Gemini API Key tersimpan aman") }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                ) { Text("Simpan") }
            }
        )
    }
}
