package com.example.kyfein_frontend.ui.screens.masterdata

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Restaurant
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
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.kyfein_frontend.data.model.Bahan
import com.example.kyfein_frontend.data.model.Karyawan
import com.example.kyfein_frontend.data.model.KategoriMenu
import com.example.kyfein_frontend.data.model.MenuItemModel
import com.example.kyfein_frontend.data.remote.SupabaseStorageClient
import com.example.kyfein_frontend.ui.components.CameraXCaptureDialog
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MasterDataScreen(
    container: AppContainer,
    appState: AppUiState,
    initialSection: Int = 0, // 0 Menu & Resep, 1 Kategori, 2 Bahan, 3 Karyawan
    refreshTick: Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val admin = appState.currentUser ?: return

    var isLoading by remember { mutableStateOf(true) }
    var menus by remember { mutableStateOf<List<MenuItemModel>>(emptyList()) }
    var categories by remember { mutableStateOf<List<KategoriMenu>>(emptyList()) }
    var bahans by remember { mutableStateOf<List<Bahan>>(emptyList()) }
    var karyawans by remember { mutableStateOf<List<Karyawan>>(emptyList()) }

    // Filters
    var menuKatFilter by remember { mutableStateOf<String?>(null) }
    var bahanAreaFilter by remember { mutableStateOf("semua") }
    var empSearch by remember { mutableStateOf("") }
    var empFilter by remember { mutableStateOf("semua") } // semua | kasir | bar | kitchen | nonaktif

    // Dialog triggers
    var editingMenu by remember { mutableStateOf<MenuItemModel?>(null) }
    var showCreateMenu by remember { mutableStateOf(false) }
    var editingKat by remember { mutableStateOf<KategoriMenu?>(null) }
    var showCreateKat by remember { mutableStateOf(false) }
    var editingBahan by remember { mutableStateOf<Bahan?>(null) }
    var showCreateBahan by remember { mutableStateOf(false) }
    var editingEmp by remember { mutableStateOf<Karyawan?>(null) }
    var showCreateEmp by remember { mutableStateOf(false) }

    fun loadAll() {
        scope.launch {
            isLoading = true
            try {
                categories = container.masterDataRepo.listKategoriMenu(includeNonaktif = true)
                bahans = container.masterDataRepo.listBahan()
                menus = container.masterDataRepo.listMenus(includeNonaktif = true)
                karyawans = container.masterDataRepo.listKaryawan(includeAdmins = false)
            } catch (e: Exception) {
                snackbar.showSnackbar("Gagal memuat master data: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(initialSection, refreshTick) { loadAll() }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    when (initialSection) {
                        0 -> showCreateMenu = true
                        1 -> showCreateKat = true
                        2 -> showCreateBahan = true
                        else -> showCreateEmp = true
                    }
                },
                containerColor = KyfeinColors.Primary,
                contentColor = Color.White
            ) { Icon(Icons.Default.Add, contentDescription = "Tambah") }
        }
    ) { padding ->
        if (isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = KyfeinColors.Primary)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 84.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (initialSection) {
                    // ── SECTION 0: MENU & RESEP BOM ─────────────────────────
                    0 -> {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(selected = menuKatFilter == null, onClick = { menuKatFilter = null }, label = { Text("Semua (${menus.size})") })
                                }
                                items(categories, key = { it.id }) { cat ->
                                    FilterChip(selected = menuKatFilter == cat.id, onClick = { menuKatFilter = cat.id }, label = { Text(cat.nama) })
                                }
                            }
                        }
                        val filtered = menus.filter { menuKatFilter == null || it.kategoriId == menuKatFilter }
                        items(filtered, key = { it.id }) { m ->
                            KyfeinCard(contentPadding = 12) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(KyfeinColors.SurfaceTint),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!m.resolvedFotoUrl.isNullOrBlank()) {
                                            AsyncImage(model = m.resolvedFotoUrl, contentDescription = m.nama, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        } else {
                                            Icon(if (m.isDrinkCategory) Icons.Default.Coffee else Icons.Default.Restaurant, contentDescription = null, tint = KyfeinColors.Primary)
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(m.nama, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                        Text("${m.kodeMenu} · ${m.namaKategori}", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                                        Text(KyfeinFormat.rupiah(m.harga), fontWeight = FontWeight.ExtraBold, color = KyfeinColors.Primary, fontSize = 14.sp)
                                        StatusBadge(
                                            if (m.resep.isEmpty()) "Belum Ada Resep (BOM)" else "${m.resep.size} Bahan Resep (BOM)",
                                            if (m.resep.isEmpty()) KyfeinColors.WarningBadgeBg else KyfeinColors.SuccessBadgeBg,
                                            if (m.resep.isEmpty()) KyfeinColors.WarningBadgeText else KyfeinColors.SuccessBadgeText,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Switch(checked = m.statusAktif, onCheckedChange = { active ->
                                            scope.launch {
                                                container.masterDataRepo.toggleMenuStatus(m.id, active)
                                                loadAll()
                                            }
                                        })
                                        Row {
                                            IconButton(onClick = { editingMenu = m }) { Icon(Icons.Default.Edit, contentDescription = "Edit", tint = KyfeinColors.Primary) }
                                            IconButton(onClick = {
                                                scope.launch {
                                                    container.masterDataRepo.deleteMenu(m.id, m.resolvedFotoUrl)
                                                    snackbar.showSnackbar("Menu ${m.nama} dihapus")
                                                    loadAll()
                                                }
                                            }) { Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = KyfeinColors.ErrorDark) }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ── SECTION 1: KATEGORI MENU ────────────────────────────
                    1 -> {
                        items(categories, key = { it.id }) { cat ->
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(
                                            if (cat.areaProduksi == "bar") Icons.Default.Coffee else Icons.Default.Restaurant,
                                            contentDescription = null,
                                            tint = if (cat.areaProduksi == "bar") KyfeinColors.InfoBlue else KyfeinColors.WarningDeep
                                        )
                                        Column {
                                            Text(cat.nama, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                            Text("Area KDS: ${cat.areaProduksi.uppercase()} · ${if (cat.statusAktif) "Aktif" else "Nonaktif"}", fontSize = 12.sp, color = KyfeinColors.TextMuted)
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Switch(checked = cat.statusAktif, onCheckedChange = { v ->
                                            scope.launch {
                                                container.masterDataRepo.updateKategoriMenu(cat.id, statusAktif = v)
                                                loadAll()
                                            }
                                        })
                                        IconButton(onClick = { editingKat = cat }) {
                                            Icon(Icons.Default.Edit, contentDescription = null, tint = KyfeinColors.Primary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ── SECTION 2: MASTER BAHAN BAKU ────────────────────────
                    2 -> {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = bahanAreaFilter == "semua", onClick = { bahanAreaFilter = "semua" }, label = { Text("Semua") })
                                FilterChip(selected = bahanAreaFilter == "bar", onClick = { bahanAreaFilter = "bar" }, label = { Text("Bar") })
                                FilterChip(selected = bahanAreaFilter == "kitchen", onClick = { bahanAreaFilter = "kitchen" }, label = { Text("Kitchen") })
                            }
                        }
                        val filtered = bahans.filter { bahanAreaFilter == "semua" || it.area == "semua" || it.area == bahanAreaFilter }
                        items(filtered, key = { it.id }) { b ->
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(b.nama, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                            StatusBadge(b.area.uppercase(), KyfeinColors.SurfaceTint, KyfeinColors.Primary)
                                        }
                                        Text(
                                            "Satuan: ${b.satuan}" + (if (b.punyaKemasan) " · Isi/Kemasan: ${KyfeinFormat.angka(b.isiPerKemasan)}" else "") +
                                                " · Min: ${KyfeinFormat.angka(b.stokMinimum)} (${KyfeinFormat.angka(b.batasMinimumSatuanKecil)} ${b.satuan})",
                                            fontSize = 11.5.sp,
                                            color = KyfeinColors.TextMuted
                                        )
                                        Text(
                                            "Harga AVG (HPP): ${KyfeinFormat.rupiah(b.hargaRataRata)} / ${b.satuan}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = KyfeinColors.Primary
                                        )
                                    }
                                    IconButton(onClick = { editingBahan = b }) {
                                        Icon(Icons.Default.Edit, contentDescription = null, tint = KyfeinColors.Primary)
                                    }
                                }
                            }
                        }
                    }

                    // ── SECTION 3: KELOLA KARYAWAN ──────────────────────────
                    else -> {
                        item {
                            OutlinedTextField(
                                value = empSearch,
                                onValueChange = { empSearch = it },
                                placeholder = { Text("Cari nama, email, atau nomor HP...") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    "semua" to "Semua (${karyawans.size})",
                                    "kasir" to "Kasir (${karyawans.count { it.effectiveDivisi == "kasir" && it.statusAktif }})",
                                    "bar" to "Bar (${karyawans.count { it.effectiveDivisi == "bar" && it.statusAktif }})",
                                    "kitchen" to "Kitchen (${karyawans.count { it.effectiveDivisi == "kitchen" && it.statusAktif }})",
                                    "nonaktif" to "Nonaktif (${karyawans.count { !it.statusAktif }})"
                                ).forEach { (k, label) ->
                                    FilterChip(selected = empFilter == k, onClick = { empFilter = k }, label = { Text(label, fontSize = 11.5.sp) })
                                }
                            }
                        }
                        val filtered = karyawans.filter { emp ->
                            val filterOk = when (empFilter) {
                                "nonaktif" -> !emp.statusAktif
                                "kasir", "bar", "kitchen" -> emp.statusAktif && emp.effectiveDivisi == empFilter
                                else -> true
                            }
                            val searchOk = empSearch.isBlank() || emp.nama.contains(empSearch, true) ||
                                emp.email.contains(empSearch, true) || (emp.nomorHp ?: "").contains(empSearch, true)
                            filterOk && searchOk
                        }
                        items(filtered, key = { it.id }) { emp ->
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(emp.nama, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                            StatusBadge(emp.effectiveDivisi.uppercase(), KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                                            if (!emp.statusAktif) StatusBadge("Nonaktif", KyfeinColors.ErrorBadgeBg, KyfeinColors.ErrorBadgeText)
                                        }
                                        Text(emp.email, fontSize = 12.sp, color = KyfeinColors.TextMuted)
                                        emp.nomorHp?.let { Text("HP: $it", fontSize = 11.5.sp, color = KyfeinColors.TextMuted) }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Switch(checked = emp.statusAktif, onCheckedChange = { v ->
                                            scope.launch {
                                                container.masterDataRepo.toggleKaryawanStatus(emp.id, v)
                                                loadAll()
                                            }
                                        })
                                        IconButton(onClick = { editingEmp = emp }) {
                                            Icon(Icons.Default.Edit, contentDescription = null, tint = KyfeinColors.Primary)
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

    // ── DIALOGS ─────────────────────────────────────────────────────────────

    if (showCreateMenu || editingMenu != null) {
        MenuFormDialog(
            editing = editingMenu,
            categories = categories,
            bahans = bahans,
            onDismiss = { showCreateMenu = false; editingMenu = null },
            onSave = { kode, nama, harga, katId, photoUri, existingUrl, resep ->
                scope.launch {
                    try {
                        val finalUrl = if (photoUri != null) {
                            SupabaseStorageClient.uploadImageUri(context, photoUri, "menu", admin.id, claimImmediately = true).publicUrl
                        } else existingUrl
                        val cur = editingMenu
                        if (cur == null) {
                            container.masterDataRepo.createMenu(kode, nama, harga, katId, finalUrl, resep, admin.id)
                        } else {
                            container.masterDataRepo.updateMenu(cur.id, kode, nama, harga, katId, finalUrl, cur.resolvedFotoUrl, resep, admin.id)
                        }
                        showCreateMenu = false
                        editingMenu = null
                        snackbar.showSnackbar("Menu '$nama' tersimpan")
                        loadAll()
                    } catch (e: Exception) {
                        snackbar.showSnackbar("Gagal simpan menu: ${e.message}")
                    }
                }
            }
        )
    }

    if (showCreateKat || editingKat != null) {
        val cur = editingKat
        var nama by remember(cur) { mutableStateOf(cur?.nama ?: "") }
        var area by remember(cur) { mutableStateOf(cur?.areaProduksi ?: "bar") }
        AlertDialog(
            onDismissRequest = { showCreateKat = false; editingKat = null },
            title = { Text(if (cur == null) "Tambah Kategori Menu" else "Edit Kategori Menu", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = nama, onValueChange = { nama = it }, label = { Text("Nama Kategori") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = area == "bar", onClick = { area = "bar" }, label = { Text("Bar (Minuman)") })
                        FilterChip(selected = area == "kitchen", onClick = { area = "kitchen" }, label = { Text("Kitchen (Makanan)") })
                    }
                }
            },
            dismissButton = { TextButton(onClick = { showCreateKat = false; editingKat = null }) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                if (cur == null) container.masterDataRepo.createKategoriMenu(nama, area)
                                else container.masterDataRepo.updateKategoriMenu(cur.id, nama = nama, areaProduksi = area)
                                showCreateKat = false; editingKat = null
                                loadAll()
                            } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                ) { Text("Simpan") }
            }
        )
    }

    if (showCreateBahan || editingBahan != null) {
        val cur = editingBahan
        var nama by remember(cur) { mutableStateOf(cur?.nama ?: "") }
        var area by remember(cur) { mutableStateOf(cur?.area ?: "semua") }
        var satuan by remember(cur) { mutableStateOf(cur?.satuan ?: "gram") }
        var isi by remember(cur) { mutableStateOf((cur?.isiPerKemasan ?: 1000.0).toString()) }
        var min by remember(cur) { mutableStateOf((cur?.stokMinimum ?: 10.0).toString()) }
        var avg by remember(cur) { mutableStateOf((cur?.hargaRataRata ?: 0.0).toString()) }

        AlertDialog(
            onDismissRequest = { showCreateBahan = false; editingBahan = null },
            title = { Text(if (cur == null) "Tambah Bahan Baku" else "Edit Bahan Baku", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = nama, onValueChange = { nama = it }, label = { Text("Nama Bahan Baku") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("bar" to "Bar", "kitchen" to "Kitchen", "semua" to "Semua").forEach { (k, l) ->
                            FilterChip(selected = area == k, onClick = { area = k }, label = { Text(l) })
                        }
                    }
                    OutlinedTextField(value = satuan, onValueChange = { satuan = it }, label = { Text("Satuan Kecil (gram/ml/pcs)") }, singleLine = true)
                    OutlinedTextField(value = isi, onValueChange = { isi = it }, label = { Text("Isi per Kemasan Besar") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = min, onValueChange = { min = it }, label = { Text("Batas Stok Minimum (Kemasan)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = avg, onValueChange = { avg = it }, label = { Text("Harga Rata-Rata per Satuan (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                }
            },
            dismissButton = { TextButton(onClick = { showCreateBahan = false; editingBahan = null }) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                val isiV = isi.toDoubleOrNull() ?: 0.0
                                val minV = min.toDoubleOrNull() ?: 0.0
                                val avgV = avg.toDoubleOrNull() ?: 0.0
                                if (cur == null) container.masterDataRepo.createBahan(nama, satuan, area, isiV, minV, avgV)
                                else container.masterDataRepo.updateBahan(cur.id, nama, satuan, area, isiV, minV, avgV)
                                showCreateBahan = false; editingBahan = null
                                loadAll()
                            } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                ) { Text("Simpan") }
            }
        )
    }

    if (showCreateEmp || editingEmp != null) {
        val cur = editingEmp
        var nama by remember(cur) { mutableStateOf(cur?.nama ?: "") }
        var email by remember(cur) { mutableStateOf(cur?.email ?: "") }
        var divisi by remember(cur) { mutableStateOf(cur?.effectiveDivisi ?: "kasir") }
        var hp by remember(cur) { mutableStateOf(cur?.nomorHp ?: "") }
        var pass by remember(cur) { mutableStateOf("") }
        var aktif by remember(cur) { mutableStateOf(cur?.statusAktif ?: true) }

        AlertDialog(
            onDismissRequest = { showCreateEmp = false; editingEmp = null },
            title = { Text(if (cur == null) "Tambah Karyawan" else "Edit Karyawan", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = nama, onValueChange = { nama = it }, label = { Text("Nama Lengkap") }, singleLine = true)
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email Login") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("kasir" to "Kasir", "bar" to "Bar", "kitchen" to "Kitchen").forEach { (k, l) ->
                            FilterChip(selected = divisi == k, onClick = { divisi = k }, label = { Text(l) })
                        }
                    }
                    OutlinedTextField(value = hp, onValueChange = { hp = it }, label = { Text("Nomor HP (Opsional)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text(if (cur == null) "Password (Min 8 karakter)" else "Reset Password (Opsional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    if (cur != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Akun Aktif")
                            Switch(checked = aktif, onCheckedChange = { aktif = it })
                        }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { showCreateEmp = false; editingEmp = null }) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                if (cur == null) container.masterDataRepo.createKaryawan(nama, email, divisi, hp, pass)
                                else container.masterDataRepo.updateKaryawan(cur.id, nama, email, divisi, hp, pass.takeIf { it.isNotBlank() }, aktif)
                                showCreateEmp = false; editingEmp = null
                                loadAll()
                            } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                ) { Text("Simpan") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MenuFormDialog(
    editing: MenuItemModel?,
    categories: List<KategoriMenu>,
    bahans: List<Bahan>,
    onDismiss: () -> Unit,
    onSave: (kode: String, nama: String, harga: Double, katId: String, photoUri: Uri?, existingUrl: String?, resep: List<Pair<String, Double>>) -> Unit
) {
    var kode by remember(editing) { mutableStateOf(editing?.kodeMenu ?: "") }
    var nama by remember(editing) { mutableStateOf(editing?.nama ?: "") }
    var harga by remember(editing) { mutableStateOf(editing?.harga?.toLong()?.toString() ?: "") }
    var katId by remember(editing) { mutableStateOf(editing?.kategoriId ?: categories.firstOrNull()?.id ?: "") }
    var photoUri by remember(editing) { mutableStateOf<Uri?>(null) }
    var openKat by remember { mutableStateOf(false) }
    var resepRows by remember(editing) {
        mutableStateOf<List<Pair<String, String>>>(
            editing?.resep?.map { it.bahanId to it.jumlahTerpakai.toString() } ?: emptyList()
        )
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) photoUri = uri
    }
    var showCameraX by remember { mutableStateOf(false) }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) showCameraX = true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "Tambah Menu & Resep" else "Edit Menu & Resep", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = kode, onValueChange = { kode = it }, label = { Text("Kode Menu (mis. MN-01)") }, singleLine = true)
                OutlinedTextField(value = nama, onValueChange = { nama = it }, label = { Text("Nama Menu") }, singleLine = true)
                OutlinedTextField(value = harga, onValueChange = { harga = it.filter { c -> c.isDigit() } }, label = { Text("Harga Jual (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)

                ExposedDropdownMenuBox(expanded = openKat, onExpandedChange = { openKat = it }) {
                    OutlinedTextField(
                        value = categories.firstOrNull { it.id == katId }?.nama ?: "Pilih Kategori",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Kategori Menu") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = openKat) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = openKat, onDismissRequest = { openKat = false }) {
                        categories.forEach { c ->
                            DropdownMenuItem(text = { Text("${c.nama} (${c.areaProduksi})") }, onClick = { katId = c.id; openKat = false })
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { camPerm.launch(Manifest.permission.CAMERA) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" CameraX", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { picker.launch("image/*") }, modifier = Modifier.weight(1f)) {
                        Text(if (photoUri != null) "Terpilih ✓" else "Galeri", fontSize = 12.sp)
                    }
                }

                Text("Resep Bahan Baku (BOM)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                resepRows.forEachIndexed { idx, (bId, qtyStr) ->
                    var openB by remember { mutableStateOf(false) }
                    val b = bahans.firstOrNull { it.id == bId }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExposedDropdownMenuBox(expanded = openB, onExpandedChange = { openB = it }, modifier = Modifier.weight(1.3f)) {
                            OutlinedTextField(
                                value = b?.let { "${it.nama} (${it.satuan})" } ?: "Bahan",
                                onValueChange = {},
                                readOnly = true,
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = openB, onDismissRequest = { openB = false }) {
                                bahans.forEach { cand ->
                                    DropdownMenuItem(text = { Text("${cand.nama} (${cand.satuan})") }, onClick = {
                                        resepRows = resepRows.mapIndexed { i, pair -> if (i == idx) cand.id to pair.second else pair }
                                        openB = false
                                    })
                                }
                            }
                        }
                        OutlinedTextField(
                            value = qtyStr,
                            onValueChange = { v -> resepRows = resepRows.mapIndexed { i, pair -> if (i == idx) pair.first to v else pair } },
                            label = { Text("Qty") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(0.7f)
                        )
                        IconButton(onClick = { resepRows = resepRows.filterIndexed { i, _ -> i != idx } }) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = KyfeinColors.ErrorDark, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                TextButton(onClick = {
                    val used = resepRows.map { it.first }.toSet()
                    val nextBahan = bahans.firstOrNull { it.id !in used } ?: bahans.firstOrNull()
                    if (nextBahan != null) resepRows = resepRows + (nextBahan.id to "1")
                }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Tambah Bahan ke Resep")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
        confirmButton = {
            Button(
                onClick = {
                    val parsedResep = resepRows.mapNotNull { (bId, q) ->
                        val v = q.toDoubleOrNull() ?: return@mapNotNull null
                        if (v > 0) bId to v else null
                    }
                    onSave(kode, nama, harga.toDoubleOrNull() ?: 0.0, katId, photoUri, editing?.resolvedFotoUrl, parsedResep)
                },
                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
            ) { Text("Simpan") }
        }
    )

    if (showCameraX) {
        CameraXCaptureDialog(
            title = "Foto Menu (CameraX)",
            preferFrontCamera = false,
            onDismiss = { showCameraX = false },
            onImageCaptured = { uri ->
                photoUri = uri
                showCameraX = false
            }
        )
    }
}
