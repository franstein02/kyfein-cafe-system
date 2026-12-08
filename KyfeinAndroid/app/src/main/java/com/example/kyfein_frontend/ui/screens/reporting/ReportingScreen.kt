package com.example.kyfein_frontend.ui.screens.reporting

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.data.model.BarangKeluarRekapResponse
import com.example.kyfein_frontend.data.model.BarangMasukRekapResponse
import com.example.kyfein_frontend.data.model.ExpenseBreakdownReport
import com.example.kyfein_frontend.data.model.HppMenuReport
import com.example.kyfein_frontend.data.model.KategoriPengeluaran
import com.example.kyfein_frontend.data.model.Pengeluaran
import com.example.kyfein_frontend.data.model.PeriodProfitReport
import com.example.kyfein_frontend.data.model.StokMenipisItem
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReportingScreen(
    container: AppContainer,
    appState: AppUiState,
    initialSection: Int = 0, // 0 Laba Rugi, 1 Stok & Opname, 2 Absensi, 3 Catat Pengeluaran, 4 Kategori Biaya, 5 HPP & Margin
    refreshTick: Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val user = appState.currentUser ?: return

    // Period filter state (Sections 0, 1, 2)
    var periodFilter by remember { mutableStateOf("bulanan") } // harian | range | bulanan | tahunan
    var singleDate by remember { mutableStateOf(LocalDate.now()) }
    var rangeStart by remember { mutableStateOf(LocalDate.now().minusDays(6)) }
    var rangeEnd by remember { mutableStateOf(LocalDate.now()) }
    var selectedYm by remember { mutableStateOf(YearMonth.now()) }
    var selectedYear by remember { mutableStateOf(LocalDate.now().year) }

    val (resolvedStart, resolvedEnd) = remember(periodFilter, singleDate, rangeStart, rangeEnd, selectedYm, selectedYear) {
        when (periodFilter) {
            "harian" -> singleDate to singleDate
            "range" -> rangeStart to rangeEnd
            "tahunan" -> LocalDate.of(selectedYear, 1, 1) to LocalDate.of(selectedYear, 12, 31)
            else -> selectedYm.atDay(1) to selectedYm.atEndOfMonth()
        }
    }

    var isLoading by remember { mutableStateOf(true) }
    var profitReport by remember { mutableStateOf(PeriodProfitReport()) }
    var breakdown by remember { mutableStateOf(ExpenseBreakdownReport()) }
    var showBreakdownWithBahan by remember { mutableStateOf(true) }

    // Section 1 state
    var bmRekap by remember { mutableStateOf(BarangMasukRekapResponse()) }
    var bkRekap by remember { mutableStateOf(BarangKeluarRekapResponse()) }
    var stokMenipis by remember { mutableStateOf<List<StokMenipisItem>>(emptyList()) }

    // Section 2 state
    var empSearch by remember { mutableStateOf("") }
    var empDivisi by remember { mutableStateOf("semua") }
    var expandedEmpIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Section 3 & 4 state
    var categories by remember { mutableStateOf<List<KategoriPengeluaran>>(emptyList()) }
    var pengeluarans by remember { mutableStateOf<List<Pengeluaran>>(emptyList()) }
    var pengFilterTipe by remember { mutableStateOf("") }
    var editingPeng by remember { mutableStateOf<Pengeluaran?>(null) }
    var newKatName by remember { mutableStateOf("") }
    var editingKat by remember { mutableStateOf<KategoriPengeluaran?>(null) }

    // Section 5 state
    var hppReport by remember { mutableStateOf(HppMenuReport()) }
    var hppSubMode by remember { mutableStateOf(0) } // 0 Menu HPP, 1 Bahan AVG Monitor
    var hppArea by remember { mutableStateOf("semua") }
    var hppSearch by remember { mutableStateOf("") }
    var expandedHppMenuIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    fun loadAll() {
        scope.launch {
            isLoading = true
            try {
                when (initialSection) {
                    0, 1, 2 -> {
                        profitReport = container.reportingRepo.getPeriodProfitReport(resolvedStart, resolvedEnd)
                        if (initialSection == 0) {
                            breakdown = container.reportingRepo.getExpenseBreakdown(resolvedStart, resolvedEnd)
                        }
                        if (initialSection == 1) {
                            bmRekap = container.stokRepo.listBarangMasukRekap(resolvedStart.toString(), resolvedEnd.toString())
                            bkRekap = container.stokRepo.listBarangKeluarRekap(true, "semua", resolvedStart.toString(), resolvedEnd.toString())
                            stokMenipis = container.masterDataRepo.getStokMenipis()
                        }
                    }
                    3 -> {
                        categories = container.reportingRepo.listKategoriPengeluaran(includeNonaktif = false)
                        pengeluarans = container.reportingRepo.listPengeluaran(pengFilterTipe, includeBarangMasuk = true)
                    }
                    4 -> {
                        categories = container.reportingRepo.listKategoriPengeluaran(includeNonaktif = true)
                    }
                    5 -> {
                        hppReport = container.reportingRepo.getHppMenuReport(hppArea, includeNonaktif = false)
                    }
                }
            } catch (e: Exception) {
                snackbar.showSnackbar("Gagal memuat laporan: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(initialSection, resolvedStart, resolvedEnd, pengFilterTipe, hppArea, refreshTick) {
        loadAll()
    }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Shared Period Filter for Sections 0, 1, 2
            if (initialSection in 0..2) {
                item {
                    KyfeinCard(contentPadding = 12) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("harian" to "Harian", "range" to "Rentang", "bulanan" to "Bulanan", "tahunan" to "Tahunan").forEach { (k, l) ->
                                FilterChip(selected = periodFilter == k, onClick = { periodFilter = k }, label = { Text(l, fontSize = 12.sp) })
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = {
                                    DatePickerDialog(context, { _, y, m, d ->
                                        val picked = LocalDate.of(y, m + 1, d)
                                        when (periodFilter) {
                                            "harian" -> singleDate = picked
                                            "range" -> rangeStart = picked
                                            "bulanan" -> selectedYm = YearMonth.of(y, m + 1)
                                            "tahunan" -> selectedYear = y
                                        }
                                    }, resolvedStart.year, resolvedStart.monthValue - 1, resolvedStart.dayOfMonth).show()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    when (periodFilter) {
                                        "harian" -> KyfeinFormat.dateDisplay(singleDate.toString())
                                        "range" -> "Mulai: ${KyfeinFormat.dateDisplay(rangeStart.toString())}"
                                        "bulanan" -> "Bulan: ${selectedYm}"
                                        else -> "Tahun: $selectedYear"
                                    },
                                    fontSize = 12.sp
                                )
                            }
                            if (periodFilter == "range") {
                                OutlinedButton(
                                    onClick = {
                                        DatePickerDialog(context, { _, y, m, d ->
                                            rangeEnd = LocalDate.of(y, m + 1, d)
                                        }, rangeEnd.year, rangeEnd.monthValue - 1, rangeEnd.dayOfMonth).show()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Akhir: ${KyfeinFormat.dateDisplay(rangeEnd.toString())}", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }

            if (isLoading) {
                item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = KyfeinColors.Primary) } }
            } else {
                when (initialSection) {
                    // ── SECTION 0: LABA RUGI & PENJUALAN ────────────────────
                    0 -> {
                        val r = profitReport
                        item {
                            Surface(
                                color = if (r.netProfit >= 0) KyfeinColors.Primary else KyfeinColors.ErrorDark,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(18.dp)) {
                                    Text("Laba Bersih (Net Profit)", color = Color.White.copy(alpha = 0.85f), fontSize = 12.5.sp)
                                    Text(KyfeinFormat.rupiah(r.netProfit), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
                                    Text(
                                        "Net Margin ${r.netMarginPersen}% · Gross Margin ${r.grossMarginPersen}% · ${r.jumlahTransaksi} transaksi (${r.jumlahTransaksiDibatalkan} batal)",
                                        color = Color.White.copy(alpha = 0.85f),
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                        }

                        if (r.menuTanpaResep.isNotEmpty()) {
                            item {
                                Surface(color = KyfeinColors.WarningBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, KyfeinColors.WarningBorder), modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        "⚠ Menu terjual tanpa resep BOM (HPP = Rp 0): ${r.menuTanpaResep.joinToString(", ")}",
                                        color = KyfeinColors.WarningBadgeText,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                        }

                        // Corporate Financial Statement (A: Laba Rugi, B: Arus Kas, C: Valuasi Stok)
                        item {
                            KyfeinCard(contentPadding = 14) {
                                Text("A. Laporan Laba Rugi (Akrual / Pemakaian)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = KyfeinColors.Primary)
                                Spacer(Modifier.height(6.dp))
                                FinRow("Omzet Penjualan Bersih", r.totalPenjualan, bold = true)
                                if (r.totalDiskon > 0) FinRow("Total Diskon Diberikan", -r.totalDiskon, muted = true)
                                FinRow("HPP Teoritis (Snapshot BOM)", -r.totalHppTeoritis)
                                FinRow("Laba Kotor (Gross Profit)", r.labaKotor, bold = true)
                                FinRow("Operasional Bulanan (Pro-Rata)", -r.pengeluaranBulananProRata)
                                FinRow("Operasional Mendadak", -r.pengeluaranMendadak)
                                FinRow("Pengeluaran Internal (Tim/Owner)", -r.pengeluaranInternal)
                                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                FinRow("LABA BERSIH (NET PROFIT)", r.netProfit, bold = true, highlight = true)

                                Spacer(Modifier.height(12.dp))
                                Text("B. Arus Kas Riil (Cashflow)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = KyfeinColors.Primary)
                                Spacer(Modifier.height(6.dp))
                                FinRow("Kas Masuk Penjualan", r.totalPenjualan)
                                FinRow("Belanja Bahan Bruto (${r.jumlahBarangMasuk} nota)", -r.totalBelanjaBarangMasuk)
                                if (r.totalBarangKeluarEksternal > 0) FinRow("Pengurang Transfer Eksternal", r.totalBarangKeluarEksternal)
                                FinRow("Belanja Bahan Bersih", -r.totalBelanjaBarangMasukBersih)
                                FinRow("Biaya Operasional", -r.totalOperasional)
                                FinRow("ARUS KAS BERSIH", r.arusKasBersih, bold = true, highlight = true)

                                Spacer(Modifier.height(12.dp))
                                Text("C. Valuasi Aset Persediaan Saat Ini", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = KyfeinColors.Primary)
                                Spacer(Modifier.height(6.dp))
                                FinRow("Aset Stok Gudang", r.nilaiAsetStokGudang)
                                FinRow("Aset Stok Titik (Bar & Kitchen)", r.nilaiAsetStokTitik)
                                FinRow("TOTAL ASET STOK", r.nilaiAsetStokSaatIni, bold = true)
                            }
                        }

                        // Payment & Item Breakdown
                        item {
                            KyfeinCard(contentPadding = 14) {
                                Text("Metode Pembayaran & Komposisi Item", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Spacer(Modifier.height(8.dp))
                                FinRow("Tunai (Cash)", r.totalCash)
                                FinRow("QRIS Statis", r.totalQris)
                                FinRow("Kartu Debit (EDC)", r.totalDebit)
                                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                Text(
                                    "Total Terjual: ${r.totalItemTerjual} item (${r.totalMinumanTerjual} minuman · ${r.totalMakananTerjual} makanan)",
                                    fontSize = 12.5.sp,
                                    color = KyfeinColors.TextMuted
                                )
                            }
                        }

                        // Proporsi Pengeluaran
                        item {
                            KyfeinCard(contentPadding = 14) {
                                Text("Proporsi Pengeluaran", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = showBreakdownWithBahan, onClick = { showBreakdownWithBahan = true }, label = { Text("Semua (Bahan + Ops)", fontSize = 11.5.sp) })
                                    FilterChip(selected = !showBreakdownWithBahan, onClick = { showBreakdownWithBahan = false }, label = { Text("Operasional Saja", fontSize = 11.5.sp) })
                                }
                                Spacer(Modifier.height(8.dp))
                                val entries = if (showBreakdownWithBahan) breakdown.itemsDenganBahan else breakdown.items
                                if (entries.isEmpty()) {
                                    Text("Belum ada pengeluaran pada periode ini.", fontSize = 12.5.sp, color = KyfeinColors.TextMuted)
                                } else {
                                    entries.forEach { e ->
                                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(e.namaKategori, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                                Text("${KyfeinFormat.rupiah(e.totalNominal)} (${e.persentase}%)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            LinearProgressIndicator(
                                                progress = { (e.persentase / 100.0).toFloat().coerceIn(0f, 1f) },
                                                modifier = Modifier.fillMaxWidth().height(7.dp),
                                                color = KyfeinColors.Primary,
                                                trackColor = KyfeinColors.Divider
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ── SECTION 1: LAPORAN STOK & OPNAME ────────────────────
                    1 -> {
                        val r = profitReport
                        item {
                            KyfeinCard(contentPadding = 14) {
                                Text("Ringkasan Pergerakan Stok & Opname", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Spacer(Modifier.height(8.dp))
                                FinRow("Nota Barang Masuk (${r.jumlahBarangMasuk})", r.totalBelanjaBarangMasuk)
                                FinRow("Nota Barang Keluar (${r.jumlahBarangKeluar})", bkRekap.totalNilaiKeluar)
                                FinRow("Transfer Eksternal (${r.jumlahBarangKeluarEksternal})", r.totalBarangKeluarEksternal)
                                Text("Sesi Opname Tercatat: ${r.jumlahSesiOpname} · Stok Menipis: ${stokMenipis.size}", fontSize = 12.5.sp, color = KyfeinColors.TextMuted, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                        item { Text("Bahan Baku di Bawah Stok Minimum (${stokMenipis.size})", fontWeight = FontWeight.Bold, fontSize = 14.5.sp) }
                        if (stokMenipis.isEmpty()) {
                            item { KyfeinCard(contentPadding = 12) { Text("Semua stok aman di atas batas minimum ✓", color = KyfeinColors.SuccessDark, fontWeight = FontWeight.SemiBold) } }
                        } else {
                            items(stokMenipis, key = { it.id }) { m ->
                                KyfeinCard(borderColor = KyfeinColors.Error, contentPadding = 12) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Column {
                                            Text(m.nama, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            Text("Gudang: ${KyfeinFormat.angka(m.stokGudang)} · Titik: ${KyfeinFormat.angka(m.stokTitik)} ${m.satuan}", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                                        }
                                        StatusBadge("${KyfeinFormat.angka(m.totalStok)} / min ${KyfeinFormat.angka(m.stokMinimumKecil)}", KyfeinColors.ErrorBadgeBg, KyfeinColors.ErrorBadgeText)
                                    }
                                }
                            }
                        }
                        item { Text("Rekap Barang Masuk Periode (${bmRekap.items.size} nota)", fontWeight = FontWeight.Bold, fontSize = 14.5.sp) }
                        items(bmRekap.items.take(15), key = { "bm_${it.id}" }) { b ->
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${KyfeinFormat.dateTimeDisplay(b.waktu)} · ${b.jumlahItem} item", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(KyfeinFormat.rupiah(b.totalNilai), fontWeight = FontWeight.Bold, color = KyfeinColors.Primary)
                                }
                                if (b.catatan.isNotBlank()) Text(b.catatan, fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                            }
                        }
                    }

                    // ── SECTION 2: LAPORAN ABSENSI & PERILAKU ───────────────
                    2 -> {
                        val r = profitReport
                        item {
                            KyfeinCard(contentPadding = 14) {
                                Text("Ringkasan Kedisiplinan Tim", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Spacer(Modifier.height(8.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    MetricCol("Ketepatan Tim", "${r.tingkatKetepatanTimPersen}%")
                                    MetricCol("Hadir / Shift", "${r.totalHadir}/${r.totalShiftTerjadwal}")
                                    MetricCol("Terlambat", "${r.totalTelat}")
                                    MetricCol("Alpha", "${r.totalAlpha}")
                                }
                            }
                        }
                        item {
                            OutlinedTextField(
                                value = empSearch,
                                onValueChange = { empSearch = it },
                                placeholder = { Text("Cari nama karyawan...") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("semua" to "Semua", "kasir" to "Kasir", "bar" to "Bar", "kitchen" to "Kitchen").forEach { (k, l) ->
                                    FilterChip(selected = empDivisi == k, onClick = { empDivisi = k }, label = { Text(l) })
                                }
                            }
                        }
                        val filteredEmps = r.absensiPerKaryawan.filter { e ->
                            (empDivisi == "semua" || e.divisi == empDivisi) &&
                                (empSearch.isBlank() || e.nama.contains(empSearch, true))
                        }
                        items(filteredEmps, key = { it.karyawanId }) { emp ->
                            val isExp = emp.karyawanId in expandedEmpIds
                            val (bg, fg, label) = when (emp.kategoriPerilaku) {
                                "perlu_perhatian" -> Triple(KyfeinColors.ErrorBadgeBg, KyfeinColors.ErrorBadgeText, "Perlu Perhatian")
                                "waspada" -> Triple(KyfeinColors.WarningBadgeBg, KyfeinColors.WarningBadgeText, "Waspada")
                                "disiplin" -> Triple(KyfeinColors.SuccessBadgeBg, KyfeinColors.SuccessBadgeText, "Disiplin")
                                else -> Triple(KyfeinColors.SurfaceTint, KyfeinColors.TextMuted, "Belum Ada Data")
                            }
                            KyfeinCard(
                                modifier = Modifier.clickable {
                                    expandedEmpIds = if (isExp) expandedEmpIds - emp.karyawanId else expandedEmpIds + emp.karyawanId
                                },
                                contentPadding = 12
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${emp.nama} (${emp.divisi.uppercase()})", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(emp.ringkasanPerilaku, fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                                    }
                                    StatusBadge(label, bg, fg)
                                }
                                Spacer(Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    StatusBadge("Hadir ${emp.totalHadir}/${emp.totalShiftTerjadwal}", KyfeinColors.SurfaceTint, KyfeinColors.TextDark)
                                    StatusBadge("Tepat ${emp.tingkatKetepatanPersen}%", KyfeinColors.SuccessBadgeBg, KyfeinColors.SuccessBadgeText)
                                    if (emp.telatCount > 0) StatusBadge("Telat ${emp.telatCount}x (${emp.totalMenitTelat}m)", KyfeinColors.WarningBadgeBg, KyfeinColors.WarningBadgeText)
                                    if (emp.tanpaKeteranganCount > 0) StatusBadge("Alpha ${emp.tanpaKeteranganCount}x", KyfeinColors.ErrorBadgeBg, KyfeinColors.ErrorBadgeText)
                                    if (emp.lupaAbsenPulangCount > 0) StatusBadge("Lupa Pulang ${emp.lupaAbsenPulangCount}x", KyfeinColors.OrangeBadgeBg, KyfeinColors.OrangeBadgeText)
                                }
                                if (isExp && emp.logs.isNotEmpty()) {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                    emp.logs.forEach { log ->
                                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${log.tanggal} · ${log.shiftLabel}", fontSize = 12.sp)
                                            Text(
                                                "${log.status.uppercase()} ${log.jamMasuk?.let { KyfeinFormat.timeDisplay(it) } ?: ""}",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ── SECTION 3: CATAT PENGELUARAN OPERASIONAL ────────────
                    3 -> {
                        item {
                            CatatPengeluaranFormCard(
                                categories = categories,
                                onSubmit = { tipe, katId, namaPeng, nominal, bulanStr, tanggalStr, ket ->
                                    scope.launch {
                                        try {
                                            container.reportingRepo.createPengeluaran(user, tipe, katId, namaPeng, nominal, bulanStr, tanggalStr, ket)
                                            snackbar.showSnackbar("Pengeluaran operasional tersimpan")
                                            loadAll()
                                        } catch (e: Exception) {
                                            snackbar.showSnackbar("Gagal simpan: ${e.message}")
                                        }
                                    }
                                }
                            )
                        }
                        item {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("" to "Semua", "mendadak" to "Mendadak", "bulanan" to "Bulanan", "belanja_bahan" to "Belanja Bahan").forEach { (k, l) ->
                                    FilterChip(selected = pengFilterTipe == k, onClick = { pengFilterTipe = k }, label = { Text(l, fontSize = 11.5.sp) })
                                }
                            }
                        }
                        items(pengeluarans, key = { it.id }) { p ->
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            StatusBadge(p.tipe.uppercase(), KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                                            Text(p.namaKategori, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                        }
                                        Text(
                                            "${p.tanggal ?: p.bulan ?: ""}${p.keterangan?.let { " · $it" } ?: ""}",
                                            fontSize = 11.5.sp,
                                            color = KyfeinColors.TextMuted
                                        )
                                        p.proRataHarian?.let { pr ->
                                            Text("Pro-rata harian: ${KyfeinFormat.rupiah(pr)} / hari", fontSize = 11.sp, color = KyfeinColors.Primary)
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(KyfeinFormat.rupiah(p.nominal), fontWeight = FontWeight.Bold, color = KyfeinColors.Primary)
                                        if (p.editable) {
                                            IconButton(onClick = { editingPeng = p }) { Icon(Icons.Default.Edit, contentDescription = null, tint = KyfeinColors.Primary) }
                                            IconButton(onClick = {
                                                scope.launch {
                                                    container.reportingRepo.deletePengeluaran(p.id)
                                                    snackbar.showSnackbar("Pengeluaran dihapus")
                                                    loadAll()
                                                }
                                            }) { Icon(Icons.Default.Delete, contentDescription = null, tint = KyfeinColors.ErrorDark) }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ── SECTION 4: KATEGORI BIAYA ───────────────────────────
                    4 -> {
                        item {
                            KyfeinCard(contentPadding = 12) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = newKatName,
                                        onValueChange = { newKatName = it },
                                        label = { Text("Nama Kategori Biaya Baru") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                try {
                                                    container.reportingRepo.createKategoriPengeluaran(newKatName)
                                                    newKatName = ""
                                                    loadAll()
                                                } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                                    ) { Icon(Icons.Default.Add, contentDescription = null) }
                                }
                            }
                        }
                        items(categories, key = { it.id }) { cat ->
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text(cat.nama, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(if (cat.statusAktif) "Aktif" else "Nonaktif", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Switch(checked = cat.statusAktif, onCheckedChange = { v ->
                                            scope.launch {
                                                container.reportingRepo.updateKategoriPengeluaran(cat.id, statusAktif = v)
                                                loadAll()
                                            }
                                        })
                                        IconButton(onClick = { editingKat = cat }) { Icon(Icons.Default.Edit, contentDescription = null, tint = KyfeinColors.Primary) }
                                    }
                                }
                            }
                        }
                    }

                    // ── SECTION 5: HPP & MARGIN MENU ────────────────────────
                    else -> {
                        item {
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    MetricCol("Beresep", "${hppReport.jumlahMenuBeresep}")
                                    MetricCol("Rata Margin", "${hppReport.rataRataMarginPersen}%")
                                    MetricCol("Margin <30%", "${hppReport.jumlahMenuMarginTipis}")
                                    MetricCol("Tanpa Resep", "${hppReport.jumlahMenuTanpaResep}")
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = hppSubMode == 0, onClick = { hppSubMode = 0 }, label = { Text("HPP & Margin Menu") })
                                    FilterChip(selected = hppSubMode == 1, onClick = { hppSubMode = 1 }, label = { Text("Harga AVG Bahan") })
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("semua" to "Semua", "bar" to "Bar", "kitchen" to "Kitchen").forEach { (k, l) ->
                                        FilterChip(selected = hppArea == k, onClick = { hppArea = k }, label = { Text(l) })
                                    }
                                }
                                OutlinedTextField(
                                    value = hppSearch,
                                    onValueChange = { hppSearch = it },
                                    placeholder = { Text("Cari menu atau bahan...") },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                                )
                            }
                        }

                        if (hppSubMode == 0) {
                            val filteredMenus = hppReport.menus.filter { hppSearch.isBlank() || it.namaMenu.contains(hppSearch, true) || it.kodeMenu.contains(hppSearch, true) }
                            items(filteredMenus, key = { it.menuId }) { m ->
                                val exp = m.menuId in expandedHppMenuIds
                                KyfeinCard(
                                    modifier = Modifier.clickable {
                                        expandedHppMenuIds = if (exp) expandedHppMenuIds - m.menuId else expandedHppMenuIds + m.menuId
                                    },
                                    contentPadding = 12
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${m.namaMenu} (${m.kodeMenu})", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            Text("Jual ${KyfeinFormat.rupiah(m.hargaJual)} · HPP ${KyfeinFormat.rupiah(m.hppSaatIni)} · Laba ${KyfeinFormat.rupiah(m.labaKotor)}", fontSize = 12.sp, color = KyfeinColors.TextMuted)
                                        }
                                        StatusBadge(
                                            if (!m.punyaResep) "No BOM" else "${m.marginPersen}%",
                                            if (!m.punyaResep || m.marginPersen < 30.0) KyfeinColors.ErrorBadgeBg else KyfeinColors.SuccessBadgeBg,
                                            if (!m.punyaResep || m.marginPersen < 30.0) KyfeinColors.ErrorBadgeText else KyfeinColors.SuccessBadgeText
                                        )
                                    }
                                    if (exp && m.resepDetails.isNotEmpty()) {
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                        m.resepDetails.forEach { r ->
                                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("${r.namaBahan} (${KyfeinFormat.angka(r.jumlahTerpakai)} ${r.satuan})", fontSize = 12.sp)
                                                Text("${KyfeinFormat.rupiah(r.subtotalHpp)} (${r.persentaseKontribusi}%)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            val filteredBahans = hppReport.bahanMonitor.filter { hppSearch.isBlank() || it.namaBahan.contains(hppSearch, true) }
                            items(filteredBahans, key = { it.bahanId }) { b ->
                                KyfeinCard(contentPadding = 12) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Column {
                                            Text(b.namaBahan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            Text("Digunakan di ${b.jumlahMenuTerkait} menu · Satuan: ${b.satuan}", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("AVG: ${KyfeinFormat.rupiah(b.hargaRataRata)}", fontWeight = FontWeight.Bold, color = KyfeinColors.Primary, fontSize = 13.sp)
                                            b.hargaBeliTerakhir?.let {
                                                Text("Beli Akhir: ${KyfeinFormat.rupiah(it)}", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Edit Pengeluaran Dialog
    editingPeng?.let { p ->
        var nom by remember(p) { mutableStateOf(p.nominal.toLong().toString()) }
        var namaPeng by remember(p) { mutableStateOf(p.namaPengeluaran ?: "") }
        var ket by remember(p) { mutableStateOf(p.keterangan ?: "") }
        AlertDialog(
            onDismissRequest = { editingPeng = null },
            title = { Text("Edit Pengeluaran", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (p.kategoriId == null) {
                        OutlinedTextField(value = namaPeng, onValueChange = { namaPeng = it }, label = { Text("Nama Pengeluaran") }, singleLine = true)
                    }
                    OutlinedTextField(value = nom, onValueChange = { nom = it.filter { c -> c.isDigit() } }, label = { Text("Nominal (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    OutlinedTextField(value = ket, onValueChange = { ket = it }, label = { Text("Keterangan") })
                }
            },
            dismissButton = { TextButton(onClick = { editingPeng = null }) { Text("Batal") } },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        try {
                            container.reportingRepo.updatePengeluaran(p.id, nom.toDoubleOrNull() ?: 0.0, if (p.kategoriId == null) namaPeng else null, ket)
                            editingPeng = null
                            loadAll()
                        } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)) { Text("Simpan") }
            }
        )
    }

    // Edit Kategori Biaya Dialog
    editingKat?.let { k ->
        var nama by remember(k) { mutableStateOf(k.nama) }
        AlertDialog(
            onDismissRequest = { editingKat = null },
            title = { Text("Edit Kategori Biaya", fontWeight = FontWeight.Bold) },
            text = { OutlinedTextField(value = nama, onValueChange = { nama = it }, label = { Text("Nama Kategori") }, singleLine = true) },
            dismissButton = { TextButton(onClick = { editingKat = null }) { Text("Batal") } },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        try {
                            container.reportingRepo.updateKategoriPengeluaran(k.id, nama = nama)
                            editingKat = null
                            loadAll()
                        } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)) { Text("Simpan") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatatPengeluaranFormCard(
    categories: List<KategoriPengeluaran>,
    onSubmit: (tipe: String, katId: String?, namaPeng: String?, nominal: Double, bulan: String?, tanggal: String?, ket: String?) -> Unit
) {
    var tipe by remember { mutableStateOf("mendadak") }
    var selectedKatId by remember { mutableStateOf<String?>(categories.firstOrNull()?.id) }
    var namaPeng by remember { mutableStateOf("") }
    var nominalText by remember { mutableStateOf("") }
    var ket by remember { mutableStateOf("") }
    var katOpen by remember { mutableStateOf(false) }

    KyfeinCard(contentPadding = 14) {
        Text("Catat Pengeluaran Operasional Baru", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text("Catatan: Belanja bahan baku tercatat otomatis lewat menu Barang Masuk Gudang.", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tipe == "mendadak", onClick = { tipe = "mendadak" }, label = { Text("Mendadak / Harian") })
            FilterChip(selected = tipe == "bulanan", onClick = { tipe = "bulanan" }, label = { Text("Bulanan (${YearMonth.now()})") })
        }
        Spacer(Modifier.height(8.dp))
        if (tipe == "bulanan") {
            ExposedDropdownMenuBox(expanded = katOpen, onExpandedChange = { katOpen = it }) {
                OutlinedTextField(
                    value = categories.firstOrNull { it.id == selectedKatId }?.nama ?: "Pilih Kategori Biaya",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Kategori Biaya (Max 1x / bulan)") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = katOpen) },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(expanded = katOpen, onDismissRequest = { katOpen = false }) {
                    categories.forEach { c ->
                        DropdownMenuItem(text = { Text(c.nama) }, onClick = { selectedKatId = c.id; katOpen = false })
                    }
                }
            }
        } else {
            OutlinedTextField(
                value = namaPeng,
                onValueChange = { namaPeng = it },
                label = { Text("Nama Pengeluaran Mendadak (mis. Beli Es Batu / Gas)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = nominalText,
            onValueChange = { nominalText = it.filter { c -> c.isDigit() } },
            label = { Text("Nominal (Rp)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = ket,
            onValueChange = { ket = it },
            label = { Text("Keterangan (Opsional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                val nom = nominalText.toDoubleOrNull() ?: 0.0
                onSubmit(
                    tipe,
                    if (tipe == "bulanan") selectedKatId else null,
                    if (tipe == "mendadak") namaPeng else null,
                    nom,
                    if (tipe == "bulanan") YearMonth.now().toString() else null,
                    if (tipe == "mendadak") RtdbClient.todayDate() else null,
                    ket
                )
                namaPeng = ""
                nominalText = ""
                ket = ""
            },
            colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(46.dp)
        ) { Text("Simpan Pengeluaran", fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun FinRow(label: String, value: Double, bold: Boolean = false, muted: Boolean = false, highlight: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            fontSize = 12.5.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = if (muted) KyfeinColors.TextMuted else KyfeinColors.TextDark
        )
        Text(
            KyfeinFormat.rupiah(value),
            fontSize = 12.5.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = when {
                highlight && value >= 0 -> KyfeinColors.SuccessDark
                highlight && value < 0 -> KyfeinColors.ErrorDark
                value < 0 -> KyfeinColors.ErrorDark
                else -> KyfeinColors.TextDark
            }
        )
    }
}

@Composable
private fun MetricCol(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.5.sp, color = KyfeinColors.TextMuted)
        Text(value, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = KyfeinColors.Primary)
    }
}
