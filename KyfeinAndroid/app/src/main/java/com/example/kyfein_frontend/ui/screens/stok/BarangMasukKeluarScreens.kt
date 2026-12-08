package com.example.kyfein_frontend.ui.screens.stok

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import com.example.kyfein_frontend.data.model.BarangKeluarInputItem
import com.example.kyfein_frontend.data.model.BarangKeluarRekapResponse
import com.example.kyfein_frontend.data.model.BarangMasukInputItem
import com.example.kyfein_frontend.data.model.BarangMasukRekapResponse
import com.example.kyfein_frontend.data.model.StokGudang
import com.example.kyfein_frontend.data.model.StokTitik
import com.example.kyfein_frontend.data.model.TitikStok
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.ui.theme.EmptyStateCard
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch
import java.time.LocalDate

// ── 1. BARANG MASUK SCREEN ──────────────────────────────────────────────────

private data class MasukRowState(
    val id: String = RtdbClient.newId("mr"),
    val bahanId: String? = null,
    val kemasanText: String = "",
    val eceranText: String = "",
    val hargaTotalText: String = ""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarangMasukScreen(
    container: AppContainer,
    appState: AppUiState,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var bahans by remember { mutableStateOf<List<Bahan>>(emptyList()) }
    var rows by remember { mutableStateOf(listOf(MasukRowState())) }
    var catatan by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try { bahans = container.masterDataRepo.listBahan() } catch (_: Exception) {}
    }

    val bahanMap = remember(bahans) { bahans.associateBy { it.id } }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Input Barang Masuk (Restock)", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = null, tint = Color.White) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = KyfeinColors.Primary, titleContentColor = Color.White)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(rows, key = { it.id }) { row ->
                val selectedBahan = row.bahanId?.let { bahanMap[it] }
                val usedIds = rows.mapNotNull { it.bahanId }.filter { it != row.bahanId }.toSet()
                val availableBahans = bahans.filter { it.id !in usedIds }
                var dropdownOpen by remember { mutableStateOf(false) }

                val kem = row.kemasanText.toIntOrNull() ?: 0
                val kec = row.eceranText.toDoubleOrNull() ?: 0.0
                val harga = row.hargaTotalText.toDoubleOrNull() ?: 0.0
                val totalKecil = if (selectedBahan != null) kem * selectedBahan.isiEfektif + kec else 0.0
                val perUnit = if (totalKecil > 0 && harga > 0) harga / totalKecil else 0.0

                KyfeinCard(contentPadding = 12) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Item Bahan Masuk", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        if (rows.size > 1) {
                            IconButton(onClick = { rows = rows.filterNot { it.id == row.id } }) {
                                Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = KyfeinColors.ErrorDark)
                            }
                        }
                    }

                    ExposedDropdownMenuBox(expanded = dropdownOpen, onExpandedChange = { dropdownOpen = it }) {
                        OutlinedTextField(
                            value = selectedBahan?.let { "${it.nama} (${it.satuan})" } ?: "Pilih bahan baku...",
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownOpen) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = dropdownOpen, onDismissRequest = { dropdownOpen = false }) {
                            availableBahans.forEach { b ->
                                DropdownMenuItem(
                                    text = { Text("${b.nama} (${b.satuan})") },
                                    onClick = {
                                        rows = rows.map { if (it.id == row.id) it.copy(bahanId = b.id) else it }
                                        dropdownOpen = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = row.kemasanText,
                            onValueChange = { v -> rows = rows.map { if (it.id == row.id) it.copy(kemasanText = v.filter { c -> c.isDigit() }) else it } },
                            enabled = selectedBahan?.punyaKemasan == true,
                            label = { Text("Kemasan") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = row.eceranText,
                            onValueChange = { v -> rows = rows.map { if (it.id == row.id) it.copy(eceranText = v) else it } },
                            label = { Text("Eceran (${selectedBahan?.satuan ?: "unit"})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = row.hargaTotalText,
                        onValueChange = { v -> rows = rows.map { if (it.id == row.id) it.copy(hargaTotalText = v.filter { c -> c.isDigit() || c == '.' }) else it } },
                        label = { Text("Harga Total Beli Baris Ini (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (selectedBahan != null && totalKecil > 0 && harga > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Total ${KyfeinFormat.angka(totalKecil)} ${selectedBahan.satuan} · ${KyfeinFormat.rupiah(perUnit)} / ${selectedBahan.satuan}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = KyfeinColors.Primary
                        )
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = { rows = rows + MasukRowState() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text(" Tambah Bahan")
                }
            }

            item {
                OutlinedTextField(
                    value = catatan,
                    onValueChange = { catatan = it },
                    label = { Text("Keterangan / Supplier / No. Nota (Opsional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Button(
                    onClick = {
                        val user = appState.currentUser ?: return@Button
                        val parsed = rows.mapNotNull { r ->
                            val bId = r.bahanId ?: return@mapNotNull null
                            BarangMasukInputItem(
                                bahanId = bId,
                                jumlahKemasanBesar = r.kemasanText.toIntOrNull() ?: 0,
                                jumlahSatuanKecil = r.eceranText.toDoubleOrNull() ?: 0.0,
                                hargaTotal = r.hargaTotalText.toDoubleOrNull() ?: 0.0
                            )
                        }
                        if (parsed.size != rows.size) {
                            scope.launch { snackbar.showSnackbar("Lengkapi semua baris bahan terlebih dahulu") }
                            return@Button
                        }
                        scope.launch {
                            isSaving = true
                            try {
                                container.stokRepo.createBarangMasuk(user, parsed, catatan)
                                onSaved()
                            } catch (e: Exception) {
                                snackbar.showSnackbar("Gagal simpan: ${e.message}")
                            } finally {
                                isSaving = false
                            }
                        }
                    },
                    enabled = !isSaving,
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    if (isSaving) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    else Text("Simpan Barang Masuk & Update HPP AVG", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ── 2. BARANG KELUAR SCREEN ─────────────────────────────────────────────────

private data class KeluarRowState(
    val id: String = RtdbClient.newId("kr"),
    val bahanId: String? = null,
    val kemasanText: String = "",
    val eceranText: String = ""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarangKeluarScreen(
    container: AppContainer,
    appState: AppUiState,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val isAdmin = appState.isAdminOrOwner
    val lockedTitik = if (!isAdmin && appState.effectiveWorkArea in setOf("bar", "kitchen")) {
        TitikStok.fromApi(appState.effectiveWorkArea)
    } else null

    var titik by remember { mutableStateOf(lockedTitik ?: TitikStok.BAR) }
    var tujuanEksternal by remember { mutableStateOf("") }
    var catatan by remember { mutableStateOf("") }
    var gudangItems by remember { mutableStateOf<List<StokGudang>>(emptyList()) }
    var rows by remember { mutableStateOf(listOf(KeluarRowState())) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try { gudangItems = container.stokRepo.listStokGudang(isAdmin) } catch (_: Exception) {}
    }

    val eligible = remember(gudangItems, titik) {
        gudangItems.filter { it.totalSatuanKecil > 0.0 && it.bahan.cocokUntukTitik(titik) }
    }
    val gudangMap = remember(gudangItems) { gudangItems.associateBy { it.bahan.id } }

    val totalEksternalNilai = remember(rows, gudangMap) {
        rows.sumOf { r ->
            val sg = r.bahanId?.let { gudangMap[it] } ?: return@sumOf 0.0
            val qty = (r.kemasanText.toIntOrNull() ?: 0) * sg.bahan.isiEfektif + (r.eceranText.toDoubleOrNull() ?: 0.0)
            qty * (sg.hargaRataRata ?: 0.0)
        }
    }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Ambil / Transfer Barang Keluar", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = null, tint = Color.White) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = KyfeinColors.Primary, titleContentColor = Color.White)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                KyfeinCard(contentPadding = 12) {
                    Text("Tujuan Pengambilan / Transfer", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    if (lockedTitik != null) {
                        StatusBadge("Titik Terkunci: ${lockedTitik.label}", KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = titik == TitikStok.BAR,
                                onClick = { titik = TitikStok.BAR; rows = listOf(KeluarRowState()) },
                                label = { Text("Bar") }
                            )
                            FilterChip(
                                selected = titik == TitikStok.KITCHEN,
                                onClick = { titik = TitikStok.KITCHEN; rows = listOf(KeluarRowState()) },
                                label = { Text("Kitchen") }
                            )
                            if (isAdmin) {
                                FilterChip(
                                    selected = titik == TitikStok.EKSTERNAL,
                                    onClick = { titik = TitikStok.EKSTERNAL; rows = listOf(KeluarRowState()) },
                                    label = { Text("Eksternal") }
                                )
                            }
                        }
                    }

                    if (titik == TitikStok.EKSTERNAL) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = tujuanEksternal,
                            onValueChange = { tujuanEksternal = it },
                            label = { Text("Nama Tujuan Eksternal (Wajib)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Surface(color = KyfeinColors.WarningBg, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, KyfeinColors.WarningBorder)) {
                            Text(
                                "Transfer eksternal tidak masuk BOM cafe dan mengurangi beban belanja bahan di arus kas. Nilai AVG: ${KyfeinFormat.rupiah(totalEksternalNilai)}",
                                fontSize = 11.5.sp,
                                color = KyfeinColors.WarningBadgeText,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = catatan,
                        onValueChange = { catatan = it },
                        label = { Text("Catatan (Opsional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            items(rows, key = { it.id }) { row ->
                val selectedSg = row.bahanId?.let { gudangMap[it] }
                val usedIds = rows.mapNotNull { it.bahanId }.filter { it != row.bahanId }.toSet()
                val available = eligible.filter { it.bahan.id !in usedIds }
                var open by remember { mutableStateOf(false) }

                val kem = row.kemasanText.toIntOrNull() ?: 0
                val kec = row.eceranText.toDoubleOrNull() ?: 0.0
                val totalKeluar = if (selectedSg != null) kem * selectedSg.bahan.isiEfektif + kec else 0.0

                KyfeinCard(contentPadding = 12) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Bahan Keluar", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        if (rows.size > 1) {
                            IconButton(onClick = { rows = rows.filterNot { it.id == row.id } }) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = KyfeinColors.ErrorDark)
                            }
                        }
                    }
                    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
                        OutlinedTextField(
                            value = selectedSg?.let { "${it.bahan.nama} (Tersedia ${KyfeinFormat.angka(it.totalSatuanKecil)} ${it.bahan.satuan})" } ?: "Pilih bahan...",
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            available.forEach { sg ->
                                DropdownMenuItem(
                                    text = { Text("${sg.bahan.nama} (${KyfeinFormat.angka(sg.totalSatuanKecil)} ${sg.bahan.satuan})") },
                                    onClick = {
                                        rows = rows.map { if (it.id == row.id) it.copy(bahanId = sg.bahan.id) else it }
                                        open = false
                                    }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (selectedSg?.bahan?.punyaKemasan == true) {
                            OutlinedTextField(
                                value = row.kemasanText,
                                onValueChange = { v -> rows = rows.map { if (it.id == row.id) it.copy(kemasanText = v.filter { c -> c.isDigit() }) else it } },
                                label = { Text("Kemasan") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = row.eceranText,
                            onValueChange = { v -> rows = rows.map { if (it.id == row.id) it.copy(eceranText = v) else it } },
                            label = { Text("Jumlah (${selectedSg?.bahan?.satuan ?: "unit"})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (selectedSg != null && totalKeluar > 0) {
                        val over = totalKeluar > selectedSg.totalSatuanKecil + 1e-6
                        Text(
                            "Total keluar: ${KyfeinFormat.angka(totalKeluar)} ${selectedSg.bahan.satuan}" +
                                if (over) " (Melebihi stok tersedia!)" else "",
                            color = if (over) KyfeinColors.ErrorDark else KyfeinColors.Primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }

            item {
                OutlinedButton(onClick = { rows = rows + KeluarRowState() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text(" Tambah Bahan")
                }
            }

            item {
                Button(
                    onClick = {
                        val user = appState.currentUser ?: return@Button
                        val parsed = rows.mapNotNull { r ->
                            val sg = r.bahanId?.let { gudangMap[it] } ?: return@mapNotNull null
                            val kem = r.kemasanText.toIntOrNull() ?: 0
                            val kec = r.eceranText.toDoubleOrNull() ?: 0.0
                            val tot = kem * sg.bahan.isiEfektif + kec
                            BarangKeluarInputItem(sg.bahan.id, kem, kec, tot)
                        }
                        if (parsed.size != rows.size) {
                            scope.launch { snackbar.showSnackbar("Lengkapi semua baris bahan terlebih dahulu") }
                            return@Button
                        }
                        scope.launch {
                            isSaving = true
                            try {
                                container.stokRepo.createBarangKeluar(user, titik, tujuanEksternal, catatan, parsed)
                                onSaved()
                            } catch (e: Exception) {
                                snackbar.showSnackbar("Gagal simpan: ${e.message}")
                            } finally {
                                isSaving = false
                            }
                        }
                    },
                    enabled = !isSaving,
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    if (isSaving) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    else Text("Simpan Barang Keluar", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ── 3. REKAP BARANG MASUK & RIWAYAT KELUAR & STOK TITIK ─────────────────────

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RekapBarangMasukScreen(container: AppContainer, onBack: () -> Unit) {
    var period by remember { mutableStateOf("bulan_ini") }
    var area by remember { mutableStateOf("semua") }
    var search by remember { mutableStateOf("") }
    var resp by remember { mutableStateOf(BarangMasukRekapResponse()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(period, area) {
        isLoading = true
        val today = LocalDate.now()
        val (s, e) = when (period) {
            "hari_ini" -> today.toString() to today.toString()
            "7_hari" -> today.minusDays(6).toString() to today.toString()
            "bulan_ini" -> today.withDayOfMonth(1).toString() to today.toString()
            else -> null to null
        }
        try { resp = container.stokRepo.listBarangMasukRekap(s, e, area) } catch (_: Exception) {}
        isLoading = false
    }

    Scaffold(
        containerColor = KyfeinColors.Background,
        topBar = {
            TopAppBar(
                title = { Text("Rekap Barang Masuk & Harga", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = null, tint = Color.White) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = KyfeinColors.Primary, titleContentColor = Color.White)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("semua" to "Semua", "hari_ini" to "Hari Ini", "7_hari" to "7 Hari", "bulan_ini" to "Bulan Ini").forEach { (k, l) ->
                        FilterChip(selected = period == k, onClick = { period = k }, label = { Text(l) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("semua" to "Semua Area", "bar" to "Bar", "kitchen" to "Kitchen").forEach { (k, l) ->
                        FilterChip(selected = area == k, onClick = { area = k }, label = { Text(l) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Cari bahan atau catatan nota...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                KyfeinCard(contentPadding = 12) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("Nota Masuk", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                            Text("${resp.totalTransaksi} nota (${resp.totalItemMasuk} item)", fontWeight = FontWeight.Bold)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Total Pembelian", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                            Text(KyfeinFormat.rupiah(resp.totalNilaiPembelian), fontWeight = FontWeight.ExtraBold, color = KyfeinColors.Primary)
                        }
                    }
                }
            }
            if (isLoading) {
                item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            } else {
                val filtered = resp.items.filter { b ->
                    search.isBlank() || b.catatan.contains(search, true) || b.details.any { it.namaBahan.contains(search, true) }
                }
                items(filtered, key = { it.id }) { batch ->
                    KyfeinCard(contentPadding = 12) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(KyfeinFormat.dateTimeDisplay(batch.waktu), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("${batch.namaKaryawan}${if (batch.catatan.isNotBlank()) " · ${batch.catatan}" else ""}", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                            }
                            Text(KyfeinFormat.rupiah(batch.totalNilai), fontWeight = FontWeight.Bold, color = KyfeinColors.Primary)
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        batch.details.forEach { d ->
                            val (trendLabel, tBg, tFg) = when {
                                d.selisihVsAvg > 0.5 -> Triple("Naik", KyfeinColors.ErrorBadgeBg, KyfeinColors.ErrorBadgeText)
                                d.selisihVsAvg < -0.5 -> Triple("Turun", KyfeinColors.SuccessBadgeBg, KyfeinColors.SuccessBadgeText)
                                else -> Triple("Stabil", KyfeinColors.SurfaceTint, KyfeinColors.TextMuted)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(d.namaBahan, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                                    Text(
                                        "${KyfeinFormat.angka(d.totalSatuanKecil)} ${d.satuan} · Beli ${KyfeinFormat.rupiah(d.hargaPerSatuanKecil)}/${d.satuan} (AVG ${KyfeinFormat.rupiah(d.hargaRataRataSaatIni)})",
                                        fontSize = 11.sp,
                                        color = KyfeinColors.TextMuted
                                    )
                                }
                                StatusBadge(trendLabel, tBg, tFg)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RiwayatBarangKeluarScreen(container: AppContainer, isAdmin: Boolean, onBack: () -> Unit) {
    var period by remember { mutableStateOf("bulan_ini") }
    var tujuan by remember { mutableStateOf("semua") }
    var resp by remember { mutableStateOf(BarangKeluarRekapResponse()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(period, tujuan) {
        isLoading = true
        val today = LocalDate.now()
        val (s, e) = when (period) {
            "hari_ini" -> today.toString() to today.toString()
            "7_hari" -> today.minusDays(6).toString() to today.toString()
            "bulan_ini" -> today.withDayOfMonth(1).toString() to today.toString()
            else -> null to null
        }
        try { resp = container.stokRepo.listBarangKeluarRekap(isAdmin, tujuan, s, e) } catch (_: Exception) {}
        isLoading = false
    }

    Scaffold(
        containerColor = KyfeinColors.Background,
        topBar = {
            TopAppBar(
                title = { Text("Riwayat Barang Keluar", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = null, tint = Color.White) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = KyfeinColors.Primary, titleContentColor = Color.White)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("semua" to "Semua", "hari_ini" to "Hari Ini", "7_hari" to "7 Hari", "bulan_ini" to "Bulan Ini").forEach { (k, l) ->
                        FilterChip(selected = period == k, onClick = { period = k }, label = { Text(l) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("semua" to "Semua", "bar" to "Bar", "kitchen" to "Kitchen", "eksternal" to "Eksternal").forEach { (k, l) ->
                        FilterChip(selected = tujuan == k, onClick = { tujuan = k }, label = { Text(l) })
                    }
                }
            }
            item {
                KyfeinCard(contentPadding = 12) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("Nota Keluar", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                            Text("${resp.totalTransaksi} nota (${resp.totalItemKeluar} item)", fontWeight = FontWeight.Bold)
                        }
                        if (isAdmin) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Total Nilai (AVG)", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                                Text(KyfeinFormat.rupiah(resp.totalNilaiKeluar), fontWeight = FontWeight.ExtraBold, color = KyfeinColors.Primary)
                            }
                        }
                    }
                }
            }
            if (isLoading) {
                item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            } else {
                items(resp.items, key = { it.id }) { batch ->
                    KyfeinCard(contentPadding = 12) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusBadge(batch.titikTujuan.uppercase(), KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                                    Text(KyfeinFormat.dateTimeDisplay(batch.waktu), fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                }
                                Text(
                                    "${batch.namaKaryawan}${batch.tujuanEksternal?.let { " → $it" } ?: ""}${batch.catatan?.let { " · $it" } ?: ""}",
                                    fontSize = 11.5.sp,
                                    color = KyfeinColors.TextMuted
                                )
                            }
                            if (isAdmin) {
                                Text(KyfeinFormat.rupiah(batch.nilaiKeluar), fontWeight = FontWeight.Bold, color = KyfeinColors.Primary)
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        batch.details.forEach { d ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(d.namaBahan, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                Text("${KyfeinFormat.angka(d.jumlah)} ${d.satuan}", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StokTitikScreen(container: AppContainer, onBack: () -> Unit) {
    var selectedTitik by remember { mutableStateOf(TitikStok.BAR) }
    var list by remember { mutableStateOf<List<StokTitik>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(selectedTitik) {
        isLoading = true
        try { list = container.stokRepo.listStokTitik(selectedTitik) } catch (_: Exception) {}
        isLoading = false
    }

    Scaffold(
        containerColor = KyfeinColors.Background,
        topBar = {
            TopAppBar(
                title = { Text("Stok Titik Bar & Kitchen", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = null, tint = Color.White) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = KyfeinColors.Primary, titleContentColor = Color.White)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = selectedTitik == TitikStok.BAR, onClick = { selectedTitik = TitikStok.BAR }, label = { Text("Bar") })
                FilterChip(selected = selectedTitik == TitikStok.KITCHEN, onClick = { selectedTitik = TitikStok.KITCHEN }, label = { Text("Kitchen") })
            }
            Surface(color = KyfeinColors.InfoBadgeBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Angka stok titik ini bersifat read-only berdasarkan hasil opname fisik terakhir pada titik ${selectedTitik.label}.",
                    color = KyfeinColors.InfoBadgeText,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(10.dp)
                )
            }
            if (isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (list.isEmpty()) {
                EmptyStateCard(Icons.Default.Inventory, "Belum ada stok titik", "Belum ada data bahan untuk area ${selectedTitik.label}.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list, key = { it.bahan.id }) { st ->
                        KyfeinCard(contentPadding = 12) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text(st.bahan.nama, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(
                                        if (st.updatedAt.isNotBlank()) "Opname terakhir: ${KyfeinFormat.dateTimeDisplay(st.updatedAt)}" else "Belum pernah opname",
                                        fontSize = 11.5.sp,
                                        color = KyfeinColors.TextMuted
                                    )
                                }
                                Text("${KyfeinFormat.angka(st.jumlah)} ${st.bahan.satuan}", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = KyfeinColors.Primary)
                            }
                        }
                    }
                }
            }
        }
    }
}
