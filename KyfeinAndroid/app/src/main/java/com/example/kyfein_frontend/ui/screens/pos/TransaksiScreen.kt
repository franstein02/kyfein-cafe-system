package com.example.kyfein_frontend.ui.screens.pos

import android.app.DatePickerDialog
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.data.model.MenuItemModel
import com.example.kyfein_frontend.data.model.PrintableOrderData
import com.example.kyfein_frontend.data.model.RekapBahanBom
import com.example.kyfein_frontend.data.model.RekapMenuTerjual
import com.example.kyfein_frontend.data.model.Transaksi
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.domain.BusinessMath
import com.example.kyfein_frontend.ui.components.BillCheckerPreviewDialog
import com.example.kyfein_frontend.ui.theme.EmptyStateCard
import com.example.kyfein_frontend.ui.theme.KpiCard
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun TransaksiScreen(
    container: AppContainer,
    appState: AppUiState,
    refreshTick: Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var isLoading by remember { mutableStateOf(true) }
    var dateMode by remember { mutableStateOf("today") } // today | yesterday | all | custom
    var selectedDate by remember { mutableStateOf<LocalDate?>(LocalDate.now()) }
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("semua") } // semua | selesai | dibatalkan
    var heroTab by remember { mutableIntStateOf(0) }

    var allTransaksi by remember { mutableStateOf<List<Transaksi>>(emptyList()) }
    var menusById by remember { mutableStateOf<Map<String, MenuItemModel>>(emptyMap()) }
    var expandedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmVoidTrx by remember { mutableStateOf<Transaksi?>(null) }
    var printPreview by remember { mutableStateOf<Pair<PrintableOrderData, Int>?>(null) }

    fun loadData() {
        scope.launch {
            isLoading = true
            try {
                val menus = container.masterDataRepo.listMenus(true)
                menusById = menus.associateBy { it.id }
                val dateStr = selectedDate?.format(RtdbClient.dateFmt)
                allTransaksi = container.posRepo.listTransaksi(dateStr)
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Gagal memuat transaksi: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(selectedDate, refreshTick) { loadData() }

    val completed = remember(allTransaksi) { allTransaksi.filter { it.status == "selesai" } }
    val totalOmset = completed.sumOf { it.totalHarga }
    val totalCash = completed.filter { it.metodeBayar == "cash" }.sumOf { it.totalHarga }
    val totalQris = completed.filter { it.metodeBayar == "qris" }.sumOf { it.totalHarga }
    val totalDebit = completed.filter { it.metodeBayar == "debit" }.sumOf { it.totalHarga }
    val totalMinuman = completed.flatMap { it.details }.filter { it.areaProduksi == "bar" }.sumOf { it.qty }
    val totalMakanan = completed.flatMap { it.details }.filter { it.areaProduksi == "kitchen" }.sumOf { it.qty }

    val rekapMenu = remember(completed) {
        completed.flatMap { it.details }
            .groupBy { it.menuId }
            .map { (mId, list) ->
                RekapMenuTerjual(
                    menuId = mId,
                    namaMenu = list.first().namaMenu,
                    totalQty = list.sumOf { it.qty },
                    totalOmset = list.sumOf { it.subtotal }
                )
            }.sortedByDescending { it.totalQty }
    }

    val rekapBom = remember(rekapMenu, menusById) {
        val acc = linkedMapOf<String, Triple<String, String, Pair<Double, MutableList<String>>>>()
        for (rm in rekapMenu) {
            val menu = menusById[rm.menuId] ?: continue
            for (r in menu.resep) {
                val used = r.jumlahTerpakai * rm.totalQty
                val cur = acc[r.bahanId]
                if (cur == null) {
                    acc[r.bahanId] = Triple(r.namaBahan, r.satuan, used to mutableListOf("${rm.totalQty}x ${rm.namaMenu}"))
                } else {
                    cur.third.second.add("${rm.totalQty}x ${rm.namaMenu}")
                    acc[r.bahanId] = Triple(cur.first, cur.second, (cur.third.first + used) to cur.third.second)
                }
            }
        }
        acc.map { (bId, v) ->
            RekapBahanBom(bId, v.first, v.second, BusinessMath.round2(v.third.first), v.third.second)
        }.sortedByDescending { it.estimasiTerpakai }
    }

    val filteredList = remember(allTransaksi, searchQuery, statusFilter) {
        allTransaksi.filter { trx ->
            (statusFilter == "semua" || trx.status == statusFilter) &&
                (searchQuery.isBlank() ||
                    trx.nomorTransaksi.contains(searchQuery, true) ||
                    trx.namaKasir.contains(searchQuery, true) ||
                    (trx.nomorMeja ?: "").contains(searchQuery, true) ||
                    trx.details.any { it.namaMenu.contains(searchQuery, true) })
        }
    }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        if (isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = KyfeinColors.Primary)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Date filter chips
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = dateMode == "today",
                                onClick = { dateMode = "today"; selectedDate = LocalDate.now() },
                                label = { Text("Hari Ini") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = dateMode == "yesterday",
                                onClick = { dateMode = "yesterday"; selectedDate = LocalDate.now().minusDays(1) },
                                label = { Text("Kemarin") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = dateMode == "all",
                                onClick = { dateMode = "all"; selectedDate = null },
                                label = { Text("Semua Waktu") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = dateMode == "custom",
                                onClick = {
                                    val init = selectedDate ?: LocalDate.now()
                                    DatePickerDialog(context, { _, y, m, d ->
                                        dateMode = "custom"
                                        selectedDate = LocalDate.of(y, m + 1, d)
                                    }, init.year, init.monthValue - 1, init.dayOfMonth).show()
                                },
                                label = {
                                    Text(
                                        if (dateMode == "custom" && selectedDate != null)
                                            KyfeinFormat.dateDisplay(selectedDate.toString())
                                        else "Pilih Tanggal"
                                    )
                                }
                            )
                        }
                    }
                }

                // KPI Grid
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            title = "Total Omset",
                            value = KyfeinFormat.rupiah(totalOmset),
                            subtitle = "${totalMinuman + totalMakanan} item terjual",
                            icon = Icons.Default.AttachMoney,
                            iconTint = KyfeinColors.Success,
                            modifier = Modifier.weight(1f)
                        )
                        KpiCard(
                            title = "Transaksi",
                            value = "${completed.size} Order",
                            subtitle = "${allTransaksi.size} tercatat",
                            icon = Icons.Default.ReceiptLong,
                            iconTint = KyfeinColors.Primary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            title = "Minuman (Bar)",
                            value = "$totalMinuman Item",
                            subtitle = "Cash: ${KyfeinFormat.compactRupiah(totalCash)}",
                            icon = Icons.Default.Coffee,
                            iconTint = KyfeinColors.InfoBlue,
                            modifier = Modifier.weight(1f)
                        )
                        KpiCard(
                            title = "Makanan (Kitchen)",
                            value = "$totalMakanan Item",
                            subtitle = "QRIS: ${KyfeinFormat.compactRupiah(totalQris)} · Debit: ${KyfeinFormat.compactRupiah(totalDebit)}",
                            icon = Icons.Default.Restaurant,
                            iconTint = KyfeinColors.WarningDeep,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Hero 2-Tab Analytical Summary (Rekap Menu & Perkiraan BOM)
                item {
                    KyfeinCard(contentPadding = 12) {
                        TabRow(selectedTabIndex = heroTab) {
                            Tab(selected = heroTab == 0, onClick = { heroTab = 0 }, text = { Text("Menu Terjual (${rekapMenu.size})", fontSize = 12.sp) })
                            Tab(selected = heroTab == 1, onClick = { heroTab = 1 }, text = { Text("Perkiraan BOM (${rekapBom.size})", fontSize = 12.sp) })
                        }
                        Spacer(Modifier.height(10.dp))
                        if (heroTab == 0) {
                            if (rekapMenu.isEmpty()) {
                                Text("Belum ada penjualan selesai.", fontSize = 12.5.sp, color = KyfeinColors.TextMuted)
                            } else {
                                rekapMenu.take(10).forEach { rm ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(rm.namaMenu, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            Text("Omset: ${KyfeinFormat.rupiah(rm.totalOmset)}", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                                        }
                                        StatusBadge("${rm.totalQty} Terjual", KyfeinColors.SuccessBadgeBg, KyfeinColors.SuccessBadgeText)
                                    }
                                }
                            }
                        } else {
                            if (rekapBom.isEmpty()) {
                                Text("Belum ada estimasi pemakaian bahan BOM.", fontSize = 12.5.sp, color = KyfeinColors.TextMuted)
                            } else {
                                rekapBom.take(12).forEach { rb ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(rb.namaBahan, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            Text("Sumber: ${rb.sumberMenu.joinToString(", ")}", fontSize = 11.sp, color = KyfeinColors.TextMuted)
                                        }
                                        StatusBadge("${KyfeinFormat.angka(rb.estimasiTerpakai)} ${rb.satuan}", KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                                    }
                                }
                            }
                        }
                    }
                }

                // Search & Status Filter
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Cari nomor transaksi, kasir, meja, menu...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("semua" to "Semua", "selesai" to "Selesai", "dibatalkan" to "Dibatalkan").forEach { (k, label) ->
                            FilterChip(selected = statusFilter == k, onClick = { statusFilter = k }, label = { Text(label) })
                        }
                    }
                }

                if (filteredList.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Default.ReceiptLong,
                            title = "Belum ada transaksi",
                            subtitle = "Transaksi yang sesuai filter akan tampil di sini."
                        )
                    }
                } else {
                    items(filteredList, key = { it.id }) { trx ->
                        val isExpanded = trx.id in expandedIds
                        val isCancelled = trx.status == "dibatalkan"
                        KyfeinCard(
                            modifier = Modifier.clickable {
                                expandedIds = if (isExpanded) expandedIds - trx.id else expandedIds + trx.id
                            },
                            contentPadding = 12
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    val payIcon = when (trx.metodeBayar) {
                                        "debit" -> Icons.Default.CreditCard
                                        "qris" -> Icons.Default.QrCode
                                        else -> Icons.Default.AttachMoney
                                    }
                                    Icon(
                                        payIcon,
                                        contentDescription = null,
                                        tint = if (isCancelled) KyfeinColors.ErrorDark else KyfeinColors.Primary
                                    )
                                    Column(modifier = Modifier.padding(start = 10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(trx.nomorTransaksi, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                            StatusBadge(
                                                if (isCancelled) "DIBATALKAN" else "SELESAI",
                                                if (isCancelled) KyfeinColors.ErrorBadgeBg else KyfeinColors.SuccessBadgeBg,
                                                if (isCancelled) KyfeinColors.ErrorBadgeText else KyfeinColors.SuccessBadgeText
                                            )
                                        }
                                        Text(
                                            "${KyfeinFormat.dateTimeDisplay(trx.waktuTransaksi)} · ${trx.namaKasir}${trx.nomorMeja?.let { " · Meja $it" } ?: ""}",
                                            fontSize = 11.5.sp,
                                            color = KyfeinColors.TextMuted
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        KyfeinFormat.rupiah(trx.totalHarga),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        textDecoration = if (isCancelled) TextDecoration.LineThrough else TextDecoration.None,
                                        color = if (isCancelled) KyfeinColors.ErrorDark else KyfeinColors.TextDark
                                    )
                                    Icon(if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
                                }
                            }

                            if (isExpanded) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                trx.details.forEach { d ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${d.qty}x ${d.namaMenu}", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                                            if (!d.catatan.isNullOrBlank()) {
                                                Text("Catatan: ${d.catatan}", fontSize = 11.sp, color = KyfeinColors.TextMuted)
                                            }
                                            Text("Checker: ${d.statusItem.uppercase()}", fontSize = 10.5.sp, color = KyfeinColors.InfoBlue)
                                        }
                                        Text(KyfeinFormat.rupiah(d.subtotal), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                                if (trx.diskon > 0) {
                                    Text("Diskon: - ${KyfeinFormat.rupiah(trx.diskon)}", fontSize = 12.sp, color = KyfeinColors.ErrorDark)
                                }
                                if (trx.metodeBayar == "cash" && trx.uangDiterima != null) {
                                    Text(
                                        "Tunai: ${KyfeinFormat.rupiah(trx.uangDiterima)} · Kembali: ${KyfeinFormat.rupiah(trx.kembalian ?: 0.0)}",
                                        fontSize = 12.sp,
                                        color = KyfeinColors.TextMuted
                                    )
                                }
                                if (!isCancelled) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { printPreview = trx.toPrintableData() to 0 },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Cetak Bill", fontSize = 12.sp) }
                                        OutlinedButton(
                                            onClick = { printPreview = trx.toPrintableData() to 1 },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Checker", fontSize = 12.sp) }
                                        Button(
                                            onClick = { confirmVoidTrx = trx },
                                            colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.ErrorDark),
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Batalkan", fontSize = 12.sp) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmVoidTrx?.let { trx ->
        AlertDialog(
            onDismissRequest = { confirmVoidTrx = null },
            title = { Text("Batalkan Transaksi?") },
            text = { Text("Transaksi ${trx.nomorTransaksi} (${KyfeinFormat.rupiah(trx.totalHarga)}) akan ditandai DIBATALKAN dan dihapus dari antrean KDS.") },
            dismissButton = { TextButton(onClick = { confirmVoidTrx = null }) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        val user = appState.currentUser ?: return@Button
                        scope.launch {
                            try {
                                container.posRepo.voidTransaksi(user, trx.id)
                                confirmVoidTrx = null
                                snackbarHostState.showSnackbar("Transaksi ${trx.nomorTransaksi} dibatalkan")
                                loadData()
                            } catch (e: Exception) {
                                confirmVoidTrx = null
                                snackbarHostState.showSnackbar("Gagal membatalkan: ${e.message}")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.ErrorDark)
                ) { Text("Ya, Batalkan") }
            }
        )
    }

    printPreview?.let { (printable, tab) ->
        BillCheckerPreviewDialog(
            data = printable,
            initialTab = tab,
            onDismiss = { printPreview = null }
        )
    }
}
