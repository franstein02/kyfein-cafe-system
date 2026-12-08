package com.example.kyfein_frontend.ui.screens.reporting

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.data.model.Bahan
import com.example.kyfein_frontend.data.model.MenuItemModel
import com.example.kyfein_frontend.data.model.PengeluaranInternal
import com.example.kyfein_frontend.data.model.PengeluaranInternalCreateItem
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.ui.theme.EmptyStateCard
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch

private val PIHAK_LIST = listOf("barista", "bar", "kitchen", "owner", "keluarga", "karyawan", "lainnya")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PengeluaranInternalScreen(
    container: AppContainer,
    appState: AppUiState,
    refreshTick: Int
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val user = appState.currentUser ?: return
    val isAdmin = user.isAdminOrOwner

    var isLoading by remember { mutableStateOf(true) }
    var pihakFilter by remember { mutableStateOf("semua") }
    var list by remember { mutableStateOf<List<PengeluaranInternal>>(emptyList()) }
    var menus by remember { mutableStateOf<List<MenuItemModel>>(emptyList()) }
    var bahans by remember { mutableStateOf<List<Bahan>>(emptyList()) }
    var showCreateDialog by remember { mutableStateOf(false) }

    fun loadData() {
        scope.launch {
            isLoading = true
            try {
                menus = container.masterDataRepo.listMenus(false)
                bahans = container.masterDataRepo.listBahan()
                list = container.reportingRepo.listPengeluaranInternal(user, pihakFilter = pihakFilter)
            } catch (e: Exception) {
                snackbar.showSnackbar("Gagal memuat pengeluaran internal: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(pihakFilter, refreshTick) { loadData() }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = KyfeinColors.Primary,
                contentColor = Color.White
            ) { Icon(Icons.Default.Add, contentDescription = "Catat Konsumsi Internal") }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 84.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                KyfeinCard(contentPadding = 12) {
                    Text("Konsumsi Internal & Pelacakan BOM", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        "Catat minuman/makanan untuk barista, tim, atau owner agar pemakaian bahan masuk ke Audit BOM & Laba Rugi (bukan dianggap tumpah/susut).",
                        fontSize = 12.sp,
                        color = KyfeinColors.TextMuted
                    )
                    if (isAdmin) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Total Biaya Tercatat: ${KyfeinFormat.rupiah(list.sumOf { it.totalBiaya })} (${list.size} catatan)",
                            fontWeight = FontWeight.Bold,
                            color = KyfeinColors.Primary,
                            fontSize = 13.5.sp
                        )
                    }
                }
            }

            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = pihakFilter == "semua", onClick = { pihakFilter = "semua" }, label = { Text("Semua") })
                    PIHAK_LIST.forEach { p ->
                        FilterChip(
                            selected = pihakFilter == p,
                            onClick = { pihakFilter = p },
                            label = { Text(p.replaceFirstChar { it.uppercase() }, fontSize = 11.5.sp) }
                        )
                    }
                }
            }

            if (isLoading) {
                item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = KyfeinColors.Primary) } }
            } else if (list.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Default.LocalCafe,
                        title = "Belum Ada Catatan Internal",
                        subtitle = "Tekan tombol + untuk mencatat konsumsi tim/owner (menu resmi atau racikan custom)."
                    )
                }
            } else {
                items(list, key = { it.id }) { pi ->
                    KyfeinCard(contentPadding = 12) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusBadge(pi.pihak.uppercase(), KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                                    Text(pi.namaPenerima ?: pi.namaPencatat, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                                Text(
                                    "${KyfeinFormat.dateTimeDisplay(pi.waktu)} · Dicatat: ${pi.namaPencatat}",
                                    fontSize = 11.5.sp,
                                    color = KyfeinColors.TextMuted
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isAdmin) {
                                    Text(KyfeinFormat.rupiah(pi.totalBiaya), fontWeight = FontWeight.Bold, color = KyfeinColors.Primary, fontSize = 13.5.sp)
                                    IconButton(onClick = {
                                        scope.launch {
                                            container.reportingRepo.deletePengeluaranInternal(pi.id)
                                            snackbar.showSnackbar("Catatan dihapus")
                                            loadData()
                                        }
                                    }) { Icon(Icons.Default.Delete, contentDescription = null, tint = KyfeinColors.ErrorDark) }
                                }
                            }
                        }
                        if (!pi.catatan.isNullOrBlank()) {
                            Text("Catatan: ${pi.catatan}", fontSize = 12.sp, color = KyfeinColors.TextMuted, modifier = Modifier.padding(top = 4.dp))
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        pi.items.forEach { itItem ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "${itItem.qty}x ${itItem.namaItem} (${itItem.areaProduksi.uppercase()})",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (isAdmin) Text(KyfeinFormat.rupiah(itItem.subtotalBiaya), fontSize = 12.sp, color = KyfeinColors.TextMuted)
                            }
                            if (itItem.bahanDetails.isNotEmpty()) {
                                Text(
                                    "BOM: " + itItem.bahanDetails.joinToString(", ") { b -> "${b.namaBahan} ${KyfeinFormat.angka(b.jumlahTerpakai)} ${b.satuan}" },
                                    fontSize = 11.sp,
                                    color = KyfeinColors.TextMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreatePengeluaranInternalDialog(
            menus = menus,
            bahans = bahans,
            onDismiss = { showCreateDialog = false },
            onSubmit = { pihak, penerima, catatan, createItems ->
                scope.launch {
                    try {
                        container.reportingRepo.createPengeluaranInternal(
                            user = user,
                            pihak = pihak,
                            namaPenerima = penerima,
                            tanggal = RtdbClient.todayDate(),
                            catatan = catatan,
                            items = createItems
                        )
                        showCreateDialog = false
                        snackbar.showSnackbar("Pengeluaran internal berhasil dicatat")
                        loadData()
                    } catch (e: Exception) {
                        snackbar.showSnackbar("Gagal mencatat: ${e.message}")
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CreatePengeluaranInternalDialog(
    menus: List<MenuItemModel>,
    bahans: List<Bahan>,
    onDismiss: () -> Unit,
    onSubmit: (pihak: String, penerima: String?, catatan: String?, items: List<PengeluaranInternalCreateItem>) -> Unit
) {
    var pihak by remember { mutableStateOf("barista") }
    var penerima by remember { mutableStateOf("") }
    var catatan by remember { mutableStateOf("") }
    var tipeItem by remember { mutableStateOf("menu_resmi") } // menu_resmi | menu_custom
    var selectedMenu by remember { mutableStateOf(menus.firstOrNull()) }
    var customName by remember { mutableStateOf("") }
    var customArea by remember { mutableStateOf("bar") }
    var qtyText by remember { mutableStateOf("1") }
    var customBahans by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var menuDropdownOpen by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Catat Pengeluaran Internal", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pihak Penerima", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PIHAK_LIST.forEach { p ->
                        FilterChip(selected = pihak == p, onClick = { pihak = p }, label = { Text(p.replaceFirstChar { it.uppercase() }, fontSize = 11.sp) })
                    }
                }
                OutlinedTextField(value = penerima, onValueChange = { penerima = it }, label = { Text("Nama Penerima (Opsional)") }, singleLine = true)
                OutlinedTextField(value = catatan, onValueChange = { catatan = it }, label = { Text("Catatan (Opsional)") }, singleLine = true)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = tipeItem == "menu_resmi", onClick = { tipeItem = "menu_resmi" }, label = { Text("Menu Resmi") })
                    FilterChip(selected = tipeItem == "menu_custom", onClick = { tipeItem = "menu_custom" }, label = { Text("Racikan Custom") })
                }

                if (tipeItem == "menu_resmi") {
                    ExposedDropdownMenuBox(expanded = menuDropdownOpen, onExpandedChange = { menuDropdownOpen = it }) {
                        OutlinedTextField(
                            value = selectedMenu?.nama ?: "Pilih Menu",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Menu Resmi") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuDropdownOpen) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = menuDropdownOpen, onDismissRequest = { menuDropdownOpen = false }) {
                            menus.forEach { m ->
                                DropdownMenuItem(text = { Text("${m.nama} (${m.resep.size} BOM)") }, onClick = { selectedMenu = m; menuDropdownOpen = false })
                            }
                        }
                    }
                } else {
                    OutlinedTextField(value = customName, onValueChange = { customName = it }, label = { Text("Nama Menu Custom") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = customArea == "bar", onClick = { customArea = "bar" }, label = { Text("Bar") })
                        FilterChip(selected = customArea == "kitchen", onClick = { customArea = "kitchen" }, label = { Text("Kitchen") })
                    }
                    Text("Komposisi Bahan (per 1 porsi)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    customBahans.forEachIndexed { idx, (bId, qStr) ->
                        var openB by remember { mutableStateOf(false) }
                        val b = bahans.firstOrNull { it.id == bId }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            ExposedDropdownMenuBox(expanded = openB, onExpandedChange = { openB = it }, modifier = Modifier.weight(1.3f)) {
                                OutlinedTextField(value = b?.let { "${it.nama} (${it.satuan})" } ?: "Bahan", onValueChange = {}, readOnly = true, modifier = Modifier.menuAnchor().fillMaxWidth())
                                ExposedDropdownMenu(expanded = openB, onDismissRequest = { openB = false }) {
                                    bahans.forEach { cand ->
                                        DropdownMenuItem(text = { Text("${cand.nama} (${cand.satuan})") }, onClick = {
                                            customBahans = customBahans.mapIndexed { i, p -> if (i == idx) cand.id to p.second else p }
                                            openB = false
                                        })
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = qStr,
                                onValueChange = { v -> customBahans = customBahans.mapIndexed { i, p -> if (i == idx) p.first to v else p } },
                                label = { Text("Qty") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(0.7f)
                            )
                            IconButton(onClick = { customBahans = customBahans.filterIndexed { i, _ -> i != idx } }) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = KyfeinColors.ErrorDark, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    TextButton(onClick = {
                        val firstB = bahans.firstOrNull()
                        if (firstB != null) customBahans = customBahans + (firstB.id to "10")
                    }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Tambah Bahan Custom")
                    }
                }

                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it.filter { c -> c.isDigit() } },
                    label = { Text("Jumlah Porsi (Qty)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
        confirmButton = {
            Button(
                onClick = {
                    val qty = (qtyText.toIntOrNull() ?: 1).coerceAtLeast(1)
                    val item = if (tipeItem == "menu_resmi") {
                        PengeluaranInternalCreateItem("menu_resmi", menuId = selectedMenu?.id, qty = qty)
                    } else {
                        val parsed = customBahans.mapNotNull { (id, q) ->
                            val v = q.toDoubleOrNull() ?: return@mapNotNull null
                            if (v > 0) id to v else null
                        }
                        PengeluaranInternalCreateItem("menu_custom", namaItem = customName, areaProduksi = customArea, qty = qty, bahanItems = parsed)
                    }
                    onSubmit(pihak, penerima.takeIf { it.isNotBlank() }, catatan.takeIf { it.isNotBlank() }, listOf(item))
                },
                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
            ) { Text("Simpan") }
        }
    )
}
