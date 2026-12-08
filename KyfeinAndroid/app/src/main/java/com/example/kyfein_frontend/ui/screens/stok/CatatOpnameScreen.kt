package com.example.kyfein_frontend.ui.screens.stok

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.data.model.Bahan
import com.example.kyfein_frontend.data.model.OpnameHarianSesi
import com.example.kyfein_frontend.data.model.TipeOpname
import com.example.kyfein_frontend.data.model.TitikStok
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.domain.BusinessMath
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch

private data class CalcPart(
    val id: String = RtdbClient.newId("p"),
    val jumlah: String = "",
    val pengali: String = "1"
) {
    val subtotal: Double
        get() {
            val j = jumlah.toDoubleOrNull() ?: 0.0
            val p = pengali.toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
            return BusinessMath.round2(j * p)
        }
}

@Composable
fun CatatOpnameScreen(
    container: AppContainer,
    appState: AppUiState,
    initialSection: Int = 0, // 0 = Awal Shift, 1 = Akhir Shift
    refreshTick: Int,
    onShiftChanged: () -> Unit,
    onOpenRekapHub: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val isAdmin = appState.isAdminOrOwner
    val lockedTitik = if (!isAdmin && appState.effectiveWorkArea in setOf("bar", "kitchen")) {
        TitikStok.fromApi(appState.effectiveWorkArea)
    } else null

    var activeTab by remember(initialSection) { mutableIntStateOf(initialSection.coerceIn(0, 1)) }
    var titik by remember(lockedTitik) { mutableStateOf(lockedTitik ?: TitikStok.BAR) }
    var metodeAwal by remember { mutableStateOf("hitung_manual") } // hitung_manual | carry_forward
    var search by remember { mutableStateOf("") }
    var catatan by remember { mutableStateOf("") }

    var bahans by remember { mutableStateOf<List<Bahan>>(emptyList()) }
    var partsByBahan by remember { mutableStateOf<Map<String, List<CalcPart>>>(emptyMap()) }
    var savedAwalSesi by remember { mutableStateOf<OpnameHarianSesi?>(null) }
    var savedAkhirSesi by remember { mutableStateOf<OpnameHarianSesi?>(null) }
    var isEditMode by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var isSubmitting by remember { mutableStateOf(false) }
    var showConfirmDialog by remember { mutableStateOf(false) }

    fun initPartsForBahans(list: List<Bahan>, prefill: Map<String, Double> = emptyMap()) {
        partsByBahan = list.associate { b ->
            val pre = prefill[b.id]
            val defaultMult = if (b.isiPerKemasan > 1.0) KyfeinFormat.angka(b.isiPerKemasan).replace(",", "") else "1"
            val parts = if (pre != null) {
                listOf(CalcPart(jumlah = KyfeinFormat.angka(pre).replace(",", ""), pengali = "1"))
            } else {
                listOf(CalcPart(jumlah = "", pengali = defaultMult))
            }
            b.id to parts
        }
    }

    fun loadState() {
        scope.launch {
            isLoading = true
            isEditMode = false
            try {
                val allBahan = container.masterDataRepo.listBahan().filter { it.cocokUntukTitik(titik) }
                bahans = allBahan
                val (harian, _) = container.stokRepo.getOpnameHarianAndAudit(RtdbClient.todayDate(), titik.apiValue)
                savedAwalSesi = harian.sesi.firstOrNull { it.tipe == "awal_shift" }
                savedAkhirSesi = harian.sesi.lastOrNull { it.tipe == "akhir_shift" }
                initPartsForBahans(allBahan)
            } catch (e: Exception) {
                snackbar.showSnackbar("Gagal memuat data opname: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(titik, refreshTick) { loadState() }

    val currentTipe = if (activeTab == 0) TipeOpname.AWAL_SHIFT else TipeOpname.AKHIR_SHIFT
    val activeSavedSesi = if (activeTab == 0) savedAwalSesi else savedAkhirSesi
    val isAkhirLocked = activeTab == 1 && savedAwalSesi == null

    val filledCounts: Map<String, Double> = remember(partsByBahan) {
        partsByBahan.mapNotNull { (bId, parts) ->
            val hasInput = parts.any { it.jumlah.isNotBlank() }
            if (!hasInput) null else bId to BusinessMath.round2(parts.sumOf { it.subtotal })
        }.toMap()
    }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TabRow(selectedTabIndex = activeTab) {
                Tab(selected = activeTab == 0, onClick = { activeTab = 0; isEditMode = false }, text = { Text("Opname Awal Shift") })
                Tab(selected = activeTab == 1, onClick = { activeTab = 1; isEditMode = false }, text = { Text("Opname Akhir Shift") })
            }

            // Area Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (lockedTitik != null) {
                    StatusBadge("Titik: ${lockedTitik.label}", KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = titik == TitikStok.BAR, onClick = { titik = TitikStok.BAR }, label = { Text("Bar") })
                        FilterChip(selected = titik == TitikStok.KITCHEN, onClick = { titik = TitikStok.KITCHEN }, label = { Text("Kitchen") })
                    }
                }
                Text("${filledCounts.size}/${bahans.size} Bahan", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = KyfeinColors.Primary)
            }

            if (isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = KyfeinColors.Primary)
                }
            } else if (isAkhirLocked) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    KyfeinCard(contentPadding = 24) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = KyfeinColors.WarningDark, modifier = Modifier.size(44.dp))
                            Text("Opname Akhir Shift Terkunci", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("Selesaikan dan simpan Opname Awal Shift untuk titik ${titik.label} terlebih dahulu.", fontSize = 13.sp, color = KyfeinColors.TextMuted)
                            Button(
                                onClick = { activeTab = 0 },
                                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                            ) { Text("Buka Tab Awal Shift") }
                        }
                    }
                }
            } else if (activeSavedSesi != null && !isEditMode) {
                // Saved Success Summary Card with Edit/Revisi button
                KyfeinCard(borderColor = KyfeinColors.Success, contentPadding = 18) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = KyfeinColors.Success, modifier = Modifier.size(32.dp))
                        Column {
                            Text("${currentTipe.label} ${titik.label} Tersimpan", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(
                                "Dicatat ${KyfeinFormat.dateTimeDisplay(activeSavedSesi.waktuOpname)} · ${activeSavedSesi.itemsCount} bahan",
                                fontSize = 12.sp,
                                color = KyfeinColors.TextMuted
                            )
                        }
                    }
                    if (!activeSavedSesi.catatan.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Catatan: ${activeSavedSesi.catatan}", fontSize = 12.5.sp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                initPartsForBahans(bahans, activeSavedSesi.details)
                                catatan = activeSavedSesi.catatan ?: ""
                                isEditMode = true
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Edit / Revisi") }
                        Button(
                            onClick = {
                                if (activeTab == 0) activeTab = 1 else onOpenRekapHub()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                            modifier = Modifier.weight(1f)
                        ) { Text(if (activeTab == 0) "Ke Stok Akhir →" else "Lihat Rekap Opname") }
                    }
                }
            } else {
                if (isEditMode) {
                    Surface(color = KyfeinColors.WarningBg, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, KyfeinColors.WarningBorder), modifier = Modifier.fillMaxWidth()) {
                        Text("Mode Revisi: Menyimpan akan memperbarui data opname shift ini.", color = KyfeinColors.WarningBadgeText, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
                    }
                }

                if (activeTab == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = metodeAwal == "hitung_manual",
                            onClick = { metodeAwal = "hitung_manual" },
                            label = { Text("Hitung Manual") }
                        )
                        FilterChip(
                            selected = metodeAwal == "carry_forward",
                            onClick = {
                                metodeAwal = "carry_forward"
                                scope.launch {
                                    val st = container.stokRepo.listStokTitik(titik).associate { it.bahan.id to it.jumlah }
                                    initPartsForBahans(bahans, st)
                                    snackbar.showSnackbar("Jumlah diisi otomatis dari stok titik terakhir (Carry Forward)")
                                }
                            },
                            label = { Text("Carry Forward") }
                        )
                    }
                }

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Cari bahan opname...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                val visibleBahans = bahans.filter { search.isBlank() || it.nama.contains(search, true) }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(visibleBahans, key = { it.id }) { bahan ->
                        val parts = partsByBahan[bahan.id] ?: listOf(CalcPart())
                        val total = BusinessMath.round2(parts.sumOf { it.subtotal })
                        val formula = parts.filter { (it.jumlah.toDoubleOrNull() ?: 0.0) > 0 }.joinToString(" + ") { p ->
                            val mult = p.pengali.toDoubleOrNull() ?: 1.0
                            if (mult > 1.0) "${p.jumlah} × ${p.pengali}" else p.jumlah
                        }

                        KyfeinCard(contentPadding = 12) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bahan.nama, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    if (formula.isNotBlank()) {
                                        Text("Rumus: $formula", fontSize = 11.sp, color = KyfeinColors.TextMuted)
                                    }
                                }
                                StatusBadge("${KyfeinFormat.angka(total)} ${bahan.satuan}", KyfeinColors.SuccessBadgeBg, KyfeinColors.SuccessBadgeText)
                            }
                            Spacer(Modifier.height(8.dp))
                            parts.forEachIndexed { idx, part ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 3.dp)
                                ) {
                                    OutlinedTextField(
                                        value = part.jumlah,
                                        onValueChange = { v ->
                                            partsByBahan = partsByBahan.toMutableMap().apply {
                                                this[bahan.id] = parts.mapIndexed { i, p -> if (i == idx) p.copy(jumlah = v) else p }
                                            }
                                        },
                                        label = { Text("Jumlah") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text("×", fontWeight = FontWeight.Bold)
                                    OutlinedTextField(
                                        value = part.pengali,
                                        onValueChange = { v ->
                                            partsByBahan = partsByBahan.toMutableMap().apply {
                                                this[bahan.id] = parts.mapIndexed { i, p -> if (i == idx) p.copy(pengali = v) else p }
                                            }
                                        },
                                        label = { Text("Isi (${bahan.satuan})") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (parts.size > 1) {
                                        IconButton(onClick = {
                                            partsByBahan = partsByBahan.toMutableMap().apply {
                                                this[bahan.id] = parts.filterIndexed { i, _ -> i != idx }
                                            }
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = null, tint = KyfeinColors.ErrorDark, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                            TextButton(
                                onClick = {
                                    partsByBahan = partsByBahan.toMutableMap().apply {
                                        this[bahan.id] = parts + CalcPart(jumlah = "", pengali = "1")
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" Tambah Bagian / Eceran", fontSize = 12.sp)
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = catatan,
                            onValueChange = { catatan = it },
                            label = { Text("Catatan Opname (Opsional)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Button(
                    onClick = { showConfirmDialog = true },
                    enabled = filledCounts.isNotEmpty() && !isSubmitting,
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    if (isSubmitting) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    else Text("Simpan ${currentTipe.label} (${filledCounts.size} bahan)", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text("Konfirmasi Simpan Opname") },
            text = { Text("Simpan hasil ${currentTipe.label} titik ${titik.label} untuk ${filledCounts.size} bahan?") },
            dismissButton = { TextButton(onClick = { showConfirmDialog = false }) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        val user = appState.currentUser ?: return@Button
                        showConfirmDialog = false
                        scope.launch {
                            isSubmitting = true
                            try {
                                container.stokRepo.submitOpname(
                                    user = user,
                                    activeShift = appState.activeShift,
                                    titik = titik,
                                    tipe = currentTipe,
                                    requestedMetode = if (activeTab == 0) metodeAwal else "hitung_manual",
                                    itemCounts = filledCounts,
                                    catatan = catatan
                                )
                                onShiftChanged()
                                snackbar.showSnackbar("${currentTipe.label} berhasil disimpan!")
                                loadState()
                            } catch (e: Exception) {
                                snackbar.showSnackbar("Gagal simpan opname: ${e.message}")
                            } finally {
                                isSubmitting = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                ) { Text("Ya, Simpan") }
            }
        )
    }
}
