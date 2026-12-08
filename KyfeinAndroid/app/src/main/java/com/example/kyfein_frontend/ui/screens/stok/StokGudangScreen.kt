package com.example.kyfein_frontend.ui.screens.stok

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.data.model.StokGudang
import com.example.kyfein_frontend.ui.theme.EmptyStateCard
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch

private enum class StokSubView { GUDANG, BARANG_MASUK, BARANG_KELUAR, REKAP_MASUK, RIWAYAT_KELUAR, STOK_TITIK }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StokGudangScreen(
    container: AppContainer,
    appState: AppUiState,
    refreshTick: Int
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val isAdmin = appState.isAdminOrOwner

    var subView by remember { mutableStateOf(StokSubView.GUDANG) }
    var isLoading by remember { mutableStateOf(true) }
    var items by remember { mutableStateOf<List<StokGudang>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var areaFilter by remember { mutableStateOf("semua") } // semua | bar | kitchen
    var onlyMenipis by remember { mutableStateOf(false) }
    var expandedBomIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var editingItem by remember { mutableStateOf<StokGudang?>(null) }

    fun loadData() {
        scope.launch {
            isLoading = true
            try {
                items = container.stokRepo.listStokGudang(isAdmin)
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Gagal memuat stok gudang: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(refreshTick, subView) {
        if (subView == StokSubView.GUDANG) loadData()
    }

    when (subView) {
        StokSubView.BARANG_MASUK -> {
            BarangMasukScreen(
                container = container,
                appState = appState,
                onBack = { subView = StokSubView.GUDANG },
                onSaved = {
                    subView = StokSubView.GUDANG
                    loadData()
                }
            )
            return
        }
        StokSubView.BARANG_KELUAR -> {
            BarangKeluarScreen(
                container = container,
                appState = appState,
                onBack = { subView = StokSubView.GUDANG },
                onSaved = {
                    subView = StokSubView.GUDANG
                    loadData()
                }
            )
            return
        }
        StokSubView.REKAP_MASUK -> {
            RekapBarangMasukScreen(container = container, onBack = { subView = StokSubView.GUDANG })
            return
        }
        StokSubView.RIWAYAT_KELUAR -> {
            RiwayatBarangKeluarScreen(container = container, isAdmin = isAdmin, onBack = { subView = StokSubView.GUDANG })
            return
        }
        StokSubView.STOK_TITIK -> {
            StokTitikScreen(container = container, onBack = { subView = StokSubView.GUDANG })
            return
        }
        StokSubView.GUDANG -> Unit
    }

    val menipisCount = items.count { it.menipis }
    val filtered = remember(items, searchQuery, areaFilter, onlyMenipis) {
        items.filter { sg ->
            val areaOk = areaFilter == "semua" || sg.bahan.area == "semua" || sg.bahan.area == areaFilter
            val minOk = !onlyMenipis || sg.menipis
            val searchOk = searchQuery.isBlank() || sg.bahan.nama.contains(searchQuery, true)
            areaOk && minOk && searchOk
        }
    }
    val totalValuation = items.sumOf { it.nilaiPersediaan ?: 0.0 }
    val bomUsedCount = items.count { it.bomPemakaian.isNotEmpty() }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Surface(
                color = KyfeinColors.Surface,
                border = BorderStroke(1.dp, KyfeinColors.Border)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isAdmin) {
                        Button(
                            onClick = { subView = StokSubView.BARANG_MASUK },
                            colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Barang Masuk", fontSize = 13.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = { subView = StokSubView.BARANG_KELUAR },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Barang Keluar", fontSize = 13.sp)
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top action shortcuts
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isAdmin) {
                        OutlinedButton(onClick = { subView = StokSubView.REKAP_MASUK }) {
                            Text("Rekap Masuk & Harga", fontSize = 12.sp)
                        }
                    }
                    OutlinedButton(onClick = { subView = StokSubView.RIWAYAT_KELUAR }) {
                        Text("Riwayat Keluar", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { subView = StokSubView.STOK_TITIK }) {
                        Text("Lihat Stok Bar / Kitchen", fontSize = 12.sp)
                    }
                }
            }

            // Admin Valuation Banner
            if (isAdmin && items.isNotEmpty()) {
                item {
                    Surface(
                        color = KyfeinColors.Primary,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Total Nilai Aset Stok Gudang (AVG)", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                            Text(KyfeinFormat.rupiah(totalValuation), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                            Text("${items.size} Bahan · $bomUsedCount terhubung ke resep BOM", color = Color.White.copy(alpha = 0.85f), fontSize = 11.5.sp)
                        }
                    }
                }
            }

            // Search & Filter chips
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Cari bahan di gudang...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = areaFilter == "semua", onClick = { areaFilter = "semua" }, label = { Text("Semua") })
                    FilterChip(selected = areaFilter == "bar", onClick = { areaFilter = "bar" }, label = { Text("Bar") })
                    FilterChip(selected = areaFilter == "kitchen", onClick = { areaFilter = "kitchen" }, label = { Text("Kitchen") })
                    FilterChip(
                        selected = onlyMenipis,
                        onClick = { onlyMenipis = !onlyMenipis },
                        label = { Text("Menipis ($menipisCount)") }
                    )
                }
            }

            if (isLoading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = KyfeinColors.Primary)
                    }
                }
            } else if (filtered.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Default.Inventory2,
                        title = "Tidak ada bahan ditemukan",
                        subtitle = "Tambahkan bahan di Master Data atau ubah filter pencarian."
                    )
                }
            } else {
                items(filtered, key = { it.bahan.id }) { sg ->
                    val isBomExpanded = sg.bahan.id in expandedBomIds
                    KyfeinCard(
                        borderColor = if (sg.menipis) KyfeinColors.Error else KyfeinColors.Border,
                        contentPadding = 14
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(sg.bahan.nama, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                    StatusBadge(
                                        when (sg.bahan.area) {
                                            "bar" -> "BAR"
                                            "kitchen" -> "KITCHEN"
                                            else -> "UMUM"
                                        },
                                        KyfeinColors.SurfaceTint,
                                        KyfeinColors.Primary
                                    )
                                    if (sg.menipis) {
                                        StatusBadge("Menipis", KyfeinColors.ErrorBadgeBg, KyfeinColors.ErrorBadgeText)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    KyfeinFormat.stokGudang(sg.jumlahKemasanBesar, sg.jumlahSatuanKecil, sg.bahan.satuan, sg.bahan.isiPerKemasan),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp,
                                    color = KyfeinColors.Primary
                                )
                                Text(
                                    "Total: ${KyfeinFormat.angka(sg.totalSatuanKecil)} ${sg.bahan.satuan}" +
                                        (if (sg.bahan.punyaKemasan) " · 1 kemasan = ${KyfeinFormat.angka(sg.bahan.isiPerKemasan)} ${sg.bahan.satuan}" else "") +
                                        (if (sg.bahan.batasMinimumSatuanKecil > 0) " · Min: ${KyfeinFormat.angka(sg.bahan.batasMinimumSatuanKecil)} ${sg.bahan.satuan}" else ""),
                                    fontSize = 11.5.sp,
                                    color = KyfeinColors.TextMuted
                                )
                            }
                            if (isAdmin) {
                                IconButton(onClick = { editingItem = sg }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit Stok", tint = KyfeinColors.Primary)
                                }
                            }
                        }

                        if (isAdmin && sg.hasPricing) {
                            Spacer(Modifier.height(8.dp))
                            Surface(color = KyfeinColors.SurfaceTint, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text("AVG / ${sg.bahan.satuan}", fontSize = 10.sp, color = KyfeinColors.TextMuted)
                                        Text(KyfeinFormat.rupiah(sg.hargaRataRata ?: 0.0), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                    }
                                    sg.hargaRataRataPerKemasan?.let { perKem ->
                                        Column {
                                            Text("AVG / Kemasan", fontSize = 10.sp, color = KyfeinColors.TextMuted)
                                            Text(KyfeinFormat.rupiah(perKem), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("Nilai Stok", fontSize = 10.sp, color = KyfeinColors.TextMuted)
                                        Text(KyfeinFormat.rupiah(sg.nilaiPersediaan ?: 0.0), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = KyfeinColors.Primary)
                                    }
                                }
                            }
                        }

                        if (isAdmin && sg.bomPemakaian.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        expandedBomIds = if (isBomExpanded) expandedBomIds - sg.bahan.id else expandedBomIds + sg.bahan.id
                                    }
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Biaya & Takaran Per BOM (${sg.bomPemakaian.size} Menu)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = KyfeinColors.Primary)
                                Icon(if (isBomExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = KyfeinColors.Primary)
                            }
                            if (isBomExpanded) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                sg.bomPemakaian.forEach { bom ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(bom.namaMenu, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                            Text(
                                                "${KyfeinFormat.angka(bom.jumlahTerpakai)} ${sg.bahan.satuan}/porsi · Est. ±${bom.estimasiPorsi ?: 0} porsi",
                                                fontSize = 11.sp,
                                                color = KyfeinColors.TextMuted
                                            )
                                        }
                                        Text(KyfeinFormat.rupiah(bom.biayaPerPorsi), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingItem?.let { sg ->
        EditStokGudangDialog(
            item = sg,
            onDismiss = { editingItem = null },
            onSave = { kem, kec, isi, min ->
                scope.launch {
                    try {
                        container.stokRepo.updateStokGudang(sg.bahan.id, kem, kec, isi, min)
                        editingItem = null
                        snackbarHostState.showSnackbar("Stok ${sg.bahan.nama} berhasil diperbarui")
                        loadData()
                    } catch (e: Exception) {
                        snackbarHostState.showSnackbar("Gagal update stok: ${e.message}")
                    }
                }
            }
        )
    }
}

@Composable
private fun EditStokGudangDialog(
    item: StokGudang,
    onDismiss: () -> Unit,
    onSave: (kemasan: Int, kecil: Double, isiPerKemasan: Double, stokMin: Double) -> Unit
) {
    var kemasan by remember { mutableIntStateOf(item.jumlahKemasanBesar) }
    var kecilText by remember { mutableStateOf(if (item.jumlahSatuanKecil > 0) KyfeinFormat.angka(item.jumlahSatuanKecil).replace(",", "") else "0") }
    var isiText by remember { mutableStateOf(if (item.bahan.isiPerKemasan > 0) item.bahan.isiPerKemasan.toString() else "0") }
    var minText by remember { mutableStateOf(item.bahan.stokMinimum.toString()) }

    val isiVal = isiText.toDoubleOrNull() ?: 0.0
    val kecVal = kecilText.toDoubleOrNull() ?: 0.0
    val totalPreview = kemasan * (if (isiVal > 0) isiVal else 1.0) + kecVal

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Stok · ${item.bahan.nama}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = KyfeinColors.SurfaceTint, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Preview Total Fisik: ${KyfeinFormat.angka(totalPreview)} ${item.bahan.satuan}",
                        fontWeight = FontWeight.Bold,
                        color = KyfeinColors.Primary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Kemasan Besar", fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (kemasan > 0) kemasan-- }) { Icon(Icons.Default.Remove, contentDescription = null) }
                        Text("$kemasan", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        IconButton(onClick = { kemasan++ }) { Icon(Icons.Default.Add, contentDescription = null) }
                    }
                }
                OutlinedTextField(
                    value = kecilText,
                    onValueChange = { kecilText = it },
                    label = { Text("Satuan Kecil / Eceran (${item.bahan.satuan})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = isiText,
                    onValueChange = { isiText = it },
                    label = { Text("Isi per Kemasan (${item.bahan.satuan}, 0 = tanpa kemasan)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = minText,
                    onValueChange = { minText = it },
                    label = { Text("Stok Minimum (${if (isiVal > 0) "kemasan" else item.bahan.satuan})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
        confirmButton = {
            Button(
                onClick = { onSave(kemasan, kecVal.coerceAtLeast(0.0), isiVal.coerceAtLeast(0.0), (minText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)) },
                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
            ) { Text("Simpan") }
        }
    )
}
