package com.example.kyfein_frontend.ui.screens.stok

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.data.model.OpnameAuditResponse
import com.example.kyfein_frontend.data.model.OpnameHarianResponse
import com.example.kyfein_frontend.data.model.ShiftComparisonItem
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import java.time.LocalDate

@Composable
fun StokOpnameHubScreen(
    container: AppContainer,
    initialSection: Int = 0, // 0 = Rekap Stok Harian, 1 = Audit Pemakaian BOM
    refreshTick: Int
) {
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var titikFilter by remember { mutableStateOf("semua") } // semua | bar | kitchen
    var search by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(true) }
    var harian by remember { mutableStateOf(OpnameHarianResponse()) }
    var audit by remember { mutableStateOf(OpnameAuditResponse()) }
    var expandedAuditKeys by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(selectedDate, titikFilter, refreshTick) {
        isLoading = true
        try {
            val (h, a) = container.stokRepo.getOpnameHarianAndAudit(selectedDate.format(RtdbClient.dateFmt), titikFilter)
            harian = h
            audit = a
        } catch (_: Exception) {
        } finally {
            isLoading = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Date navigator + Titik chips + Search
        item {
            KyfeinCard(contentPadding = 10) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { selectedDate = selectedDate.minusDays(1) }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Kemarin")
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(KyfeinFormat.dayDateDisplay(selectedDate), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        if (selectedDate != LocalDate.now()) {
                            OutlinedButton(
                                onClick = { selectedDate = LocalDate.now() },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier.height(26.dp)
                            ) { Text("Ke Hari Ini", fontSize = 11.sp) }
                        }
                    }
                    IconButton(onClick = { selectedDate = selectedDate.plusDays(1) }) {
                        Icon(Icons.Default.ChevronRight, contentDescription = "Besok")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("semua" to "Semua", "bar" to "Bar", "kitchen" to "Kitchen").forEach { (k, l) ->
                        FilterChip(selected = titikFilter == k, onClick = { titikFilter = k }, label = { Text(l) })
                    }
                }
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Cari nama bahan...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
            }
        }

        if (isLoading) {
            item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = KyfeinColors.Primary) } }
        } else if (initialSection == 0) {
            // SECTION 0: Rekap Stok Harian
            if (harian.sesi.isNotEmpty()) {
                item {
                    KyfeinCard(contentPadding = 12) {
                        Text("Sesi Opname Tercatat (${harian.sesi.size})", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Spacer(Modifier.height(6.dp))
                        harian.sesi.forEach { s ->
                            Text(
                                "• ${s.titik.uppercase()} · ${s.shiftLabel ?: s.shiftKey ?: "-"} · ${if (s.tipe == "awal_shift") "Awal Shift" else "Akhir Shift"} (${KyfeinFormat.timeDisplay(s.waktuOpname)}) — ${s.karyawanNama ?: "-"} (${s.itemsCount} bahan)",
                                fontSize = 12.sp,
                                color = KyfeinColors.TextPrimary
                            )
                        }
                    }
                }
            }

            if (harian.perbandinganShift.isNotEmpty()) {
                item { ShiftComparisonSection(harian.perbandinganShift) }
            }

            val filteredHarian = harian.items.filter { search.isBlank() || it.namaBahan.contains(search, true) }
            items(filteredHarian, key = { "${it.bahanId}_${it.titik}" }) { item ->
                val (badgeLabel, bg, fg) = when (item.status) {
                    "lengkap" -> Triple("Lengkap", KyfeinColors.SuccessBadgeBg, KyfeinColors.SuccessBadgeText)
                    "hanya_awal" -> Triple("Awal Saja", KyfeinColors.WarningBadgeBg, KyfeinColors.WarningBadgeText)
                    "hanya_akhir" -> Triple("Akhir Saja", KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                    else -> Triple("Belum Opname", KyfeinColors.SurfaceTint, KyfeinColors.TextMuted)
                }
                KyfeinCard(contentPadding = 12) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("${item.namaBahan} (${item.titik.uppercase()})", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            item.diagnosa?.let { Text(it, fontSize = 11.5.sp, color = KyfeinColors.TextMuted) }
                        }
                        StatusBadge(badgeLabel, bg, fg)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatMini("Awal", item.stokAwal?.let { "${KyfeinFormat.angka(it)} ${item.satuan}" } ?: "-")
                        StatMini("Transfer", "+${KyfeinFormat.angka(item.transferMasuk)}")
                        StatMini("BOM", KyfeinFormat.angka(item.pemakaianBom))
                        StatMini("Akhir", item.stokAkhir?.let { KyfeinFormat.angka(it) } ?: "-")
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatMini("Ekspektasi", item.ekspektasiStok?.let { KyfeinFormat.angka(it) } ?: "-")
                        StatMini("Pakai Fisik", item.selisih?.let { KyfeinFormat.angka(it) } ?: "-")
                        StatMini(
                            "Selisih vs BOM",
                            item.selisihVsBom?.let { "${if (it > 0) "+" else ""}${KyfeinFormat.angka(it)}" } ?: "-"
                        )
                    }
                }
            }
        } else {
            // SECTION 1: Audit Pemakaian BOM
            item {
                val sum = audit.summary
                KyfeinCard(contentPadding = 12) {
                    Text("Ringkasan Audit BOM vs Fisik", fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Rumus: Ekspektasi = (Awal + Transfer) - BOM · Varians = Akhir - Ekspektasi",
                        fontSize = 11.sp,
                        color = KyfeinColors.TextMuted
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatMini("Transaksi", "${sum.totalTransaksi} (${sum.totalItemTerjual} item)")
                        StatMini("Sesuai", "${sum.bahanSesuai}")
                        StatMini("Susut/Tumpah", "${sum.bahanIndikasiTumpah}")
                        StatMini("Belum Lengkap", "${sum.bahanBelumLengkap}")
                    }
                }
            }

            if (audit.perbandinganShift.isNotEmpty()) {
                item { ShiftComparisonSection(audit.perbandinganShift) }
            }

            val filteredAudit = audit.items.filter { search.isBlank() || it.namaBahan.contains(search, true) }
            items(filteredAudit, key = { "aud_${it.bahanId}_${it.titik}" }) { item ->
                val key = "${item.bahanId}_${item.titik}"
                val expanded = key in expandedAuditKeys
                val (bColor, bg, fg, label) = when (item.statusAudit) {
                    "sesuai" -> AuditStyle(KyfeinColors.Success, KyfeinColors.SuccessBadgeBg, KyfeinColors.SuccessBadgeText, "SESUAI")
                    "lebih_boros" -> AuditStyle(KyfeinColors.Error, KyfeinColors.ErrorBadgeBg, KyfeinColors.ErrorBadgeText, "TUMPAH / SUSUT")
                    "lebih_hemat" -> AuditStyle(KyfeinColors.Warning, KyfeinColors.WarningBadgeBg, KyfeinColors.WarningBadgeText, "SURPLUS")
                    else -> AuditStyle(KyfeinColors.Border, KyfeinColors.SurfaceTint, KyfeinColors.TextMuted, "BELUM LENGKAP")
                }

                KyfeinCard(borderColor = bColor, contentPadding = 12) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${item.namaBahan} (${item.titik.uppercase()})", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(item.diagnosa, fontSize = 11.5.sp, color = fg, fontWeight = FontWeight.SemiBold)
                        }
                        StatusBadge(label, bg, fg)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatMini("Awal", item.stokAwal?.let { KyfeinFormat.angka(it) } ?: "-")
                        StatMini("Transfer", KyfeinFormat.angka(item.transferMasuk))
                        StatMini("BOM", KyfeinFormat.angka(item.pemakaianBom))
                        StatMini("Akhir", item.stokAkhir?.let { KyfeinFormat.angka(it) } ?: "-")
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatMini("Ekspektasi", item.ekspektasiStok?.let { KyfeinFormat.angka(it) } ?: "-")
                        StatMini("Fisik Terpakai", item.pemakaianFisik?.let { KyfeinFormat.angka(it) } ?: "-")
                        StatMini("Varians", item.varians?.let { "${if (it > 0) "+" else ""}${KyfeinFormat.angka(it)} (${item.persentaseSelisih}%)" } ?: "-")
                    }
                    if (item.detailMenu.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .clickable {
                                    expandedAuditKeys = if (expanded) expandedAuditKeys - key else expandedAuditKeys + key
                                },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Rincian BOM Penjualan & Internal (${item.detailMenu.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = KyfeinColors.Primary)
                            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = KyfeinColors.Primary)
                        }
                        if (expanded) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            item.detailMenu.forEach { dm ->
                                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${dm.qtyTerjual}x ${dm.namaMenu}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text("${KyfeinFormat.angka(dm.subtotalBom)} ${item.satuan}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShiftComparisonSection(items: List<ShiftComparisonItem>) {
    KyfeinCard(contentPadding = 12) {
        Text("Perbandingan Handover Shift 1 vs Shift 2 (${items.size})", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        items.take(10).forEach { c ->
            val (bg, fg) = when (c.statusHandover) {
                "sesuai" -> KyfeinColors.SuccessBadgeBg to KyfeinColors.SuccessBadgeText
                "kurang" -> KyfeinColors.ErrorBadgeBg to KyfeinColors.ErrorBadgeText
                "lebih" -> KyfeinColors.WarningBadgeBg to KyfeinColors.WarningBadgeText
                else -> KyfeinColors.SurfaceTint to KyfeinColors.TextMuted
            }
            Surface(color = KyfeinColors.SurfaceTint, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${c.namaBahan} (${c.titik.uppercase()})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        StatusBadge(c.statusHandover.uppercase(), bg, fg)
                    }
                    Text(c.catatanPerbandingan, fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                    Spacer(Modifier.height(4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("S1 Akhir: ${c.shift1?.stokAkhir?.let { KyfeinFormat.angka(it) } ?: "-"}", fontSize = 11.5.sp)
                        Text("S2 Awal: ${c.shift2?.stokAwal?.let { KyfeinFormat.angka(it) } ?: "-"}", fontSize = 11.5.sp)
                        Text(
                            "Selisih: ${c.selisihAkhirS1VsAwalS2?.let { "${if (it > 0) "+" else ""}${KyfeinFormat.angka(it)}" } ?: "-"}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMini(label: String, value: String) {
    Column {
        Text(label, fontSize = 10.sp, color = KyfeinColors.TextMuted)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = KyfeinColors.TextDark)
    }
}

private data class AuditStyle(
    val border: androidx.compose.ui.graphics.Color,
    val bg: androidx.compose.ui.graphics.Color,
    val fg: androidx.compose.ui.graphics.Color,
    val label: String
)
