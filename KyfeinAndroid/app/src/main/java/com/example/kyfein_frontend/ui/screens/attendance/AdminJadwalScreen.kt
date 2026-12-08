package com.example.kyfein_frontend.ui.screens.attendance

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.kyfein_frontend.data.model.IzinRecord
import com.example.kyfein_frontend.data.model.JadwalShift
import com.example.kyfein_frontend.data.model.Karyawan
import com.example.kyfein_frontend.data.model.RequestOff
import com.example.kyfein_frontend.data.model.ShiftTemplate
import com.example.kyfein_frontend.data.model.TukarShift
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminJadwalScreen(
    container: AppContainer,
    appState: AppUiState,
    initialSection: Int = 0, // 0 = Atur Jadwal, 1 = Approval Izin & Off, 2 = Template Shift
    refreshTick: Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val admin = appState.currentUser ?: return

    var isLoading by remember { mutableStateOf(true) }
    var employees by remember { mutableStateOf<List<Karyawan>>(emptyList()) }
    var templates by remember { mutableStateOf<List<ShiftTemplate>>(emptyList()) }
    var jadwals by remember { mutableStateOf<List<JadwalShift>>(emptyList()) }
    var requestOffs by remember { mutableStateOf<List<RequestOff>>(emptyList()) }
    var pendingIzinTelat by remember { mutableStateOf<List<IzinRecord>>(emptyList()) }
    var pendingIzinAbsen by remember { mutableStateOf<List<IzinRecord>>(emptyList()) }
    var pendingTukar by remember { mutableStateOf<List<TukarShift>>(emptyList()) }

    // Section 0 form state
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var selectedEmp by remember { mutableStateOf<Karyawan?>(null) }
    var selectedTpl by remember { mutableStateOf<ShiftTemplate?>(null) }
    var selectedArea by remember { mutableStateOf("kasir") }
    var jamMulai by remember { mutableStateOf("08:00") }
    var jamSelesai by remember { mutableStateOf("16:00") }

    // Dialog states
    var viewingPhotoUrl by remember { mutableStateOf<String?>(null) }
    var editingTemplate by remember { mutableStateOf<ShiftTemplate?>(null) }
    var showCreateTemplate by remember { mutableStateOf(false) }

    fun loadAll() {
        scope.launch {
            isLoading = true
            try {
                employees = container.masterDataRepo.listKaryawan(includeAdmins = false).filter { it.statusAktif }
                templates = container.attendanceRepo.getShiftTemplates()
                if (selectedTpl == null && templates.isNotEmpty()) {
                    val t = templates.first()
                    selectedTpl = t
                    jamMulai = t.jamMulai.take(5)
                    jamSelesai = t.jamSelesai.take(5)
                }
                jadwals = container.attendanceRepo.listJadwal()
                requestOffs = container.attendanceRepo.listRequestOff()
                pendingIzinTelat = container.attendanceRepo.listIzin("izin_telat").filter { it.status == "pending" }
                pendingIzinAbsen = container.attendanceRepo.listIzin("izin_tidak_masuk").filter { it.status == "pending" }
                pendingTukar = container.attendanceRepo.listTukarShift().filter { it.status == "pending" }
            } catch (e: Exception) {
                snackbar.showSnackbar("Gagal memuat data jadwal: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(refreshTick, initialSection) { loadAll() }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbar) }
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
                when (initialSection) {
                    // ── SECTION 0: ATUR JADWAL SHIFT ────────────────────────
                    0 -> {
                        val dateStr = selectedDate.format(RtdbClient.dateFmt)
                        val offsOnDate = requestOffs.filter { it.tanggal == dateStr }
                        val offEmpIds = offsOnDate.map { it.karyawanId }.toSet()
                        val scheduledOnDate = jadwals.filter { it.tanggal == dateStr }
                        val scheduledEmpIds = scheduledOnDate.map { it.karyawanId }.toSet()

                        item {
                            KyfeinCard(contentPadding = 14) {
                                Text("Form Penugasan Shift & Area Kerja", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Spacer(Modifier.height(10.dp))

                                OutlinedButton(
                                    onClick = {
                                        DatePickerDialog(context, { _, y, m, d ->
                                            selectedDate = LocalDate.of(y, m + 1, d)
                                        }, selectedDate.year, selectedDate.monthValue - 1, selectedDate.dayOfMonth).show()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.CalendarMonth, contentDescription = null)
                                    Text(" Tanggal: ${KyfeinFormat.dayDateDisplay(selectedDate)}")
                                }

                                if (offsOnDate.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Surface(color = KyfeinColors.WarningBg, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, KyfeinColors.WarningBorder), modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            "Request Off di tanggal ini: ${offsOnDate.joinToString(", ") { it.karyawanNama }}",
                                            color = KyfeinColors.WarningBadgeText,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(8.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(8.dp))
                                var empOpen by remember { mutableStateOf(false) }
                                ExposedDropdownMenuBox(expanded = empOpen, onExpandedChange = { empOpen = it }) {
                                    OutlinedTextField(
                                        value = selectedEmp?.let { "${it.nama} [${it.effectiveDivisi.uppercase()}]" } ?: "Pilih Karyawan...",
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Karyawan") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = empOpen) },
                                        modifier = Modifier.menuAnchor().fillMaxWidth()
                                    )
                                    ExposedDropdownMenu(expanded = empOpen, onDismissRequest = { empOpen = false }) {
                                        employees.forEach { emp ->
                                            val suffix = when {
                                                emp.id in offEmpIds -> " (REQUEST OFF)"
                                                emp.id in scheduledEmpIds -> " (Sudah Dijadwalkan)"
                                                else -> ""
                                            }
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "${emp.nama} [${emp.effectiveDivisi.uppercase()}]$suffix",
                                                        color = if (emp.id in offEmpIds) KyfeinColors.ErrorDark else KyfeinColors.TextDark
                                                    )
                                                },
                                                onClick = {
                                                    selectedEmp = emp
                                                    selectedArea = emp.effectiveDivisi
                                                    empOpen = false
                                                }
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(8.dp))
                                var tplOpen by remember { mutableStateOf(false) }
                                ExposedDropdownMenuBox(expanded = tplOpen, onExpandedChange = { tplOpen = it }) {
                                    OutlinedTextField(
                                        value = selectedTpl?.let { "${it.displayTitle} (${it.jamMulai.take(5)}–${it.jamSelesai.take(5)})" } ?: "Pilih Shift...",
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Template Shift") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = tplOpen) },
                                        modifier = Modifier.menuAnchor().fillMaxWidth()
                                    )
                                    ExposedDropdownMenu(expanded = tplOpen, onDismissRequest = { tplOpen = false }) {
                                        templates.forEach { tpl ->
                                            DropdownMenuItem(
                                                text = { Text("${tpl.displayTitle} (${tpl.jamMulai.take(5)}–${tpl.jamSelesai.take(5)})") },
                                                onClick = {
                                                    selectedTpl = tpl
                                                    jamMulai = tpl.jamMulai.take(5)
                                                    jamSelesai = tpl.jamSelesai.take(5)
                                                    tplOpen = false
                                                }
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("kasir" to "Kasir", "bar" to "Bar", "kitchen" to "Kitchen").forEach { (k, l) ->
                                        FilterChip(selected = selectedArea == k, onClick = { selectedArea = k }, label = { Text(l) })
                                    }
                                }

                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        val parts = jamMulai.split(":")
                                        TimePickerDialog(context, { _, h, m ->
                                            jamMulai = String.format(Locale.US, "%02d:%02d", h, m)
                                        }, parts.getOrNull(0)?.toIntOrNull() ?: 8, parts.getOrNull(1)?.toIntOrNull() ?: 0, true).show()
                                    }, modifier = Modifier.weight(1f)) { Text("Mulai: $jamMulai") }
                                    OutlinedButton(onClick = {
                                        val parts = jamSelesai.split(":")
                                        TimePickerDialog(context, { _, h, m ->
                                            jamSelesai = String.format(Locale.US, "%02d:%02d", h, m)
                                        }, parts.getOrNull(0)?.toIntOrNull() ?: 16, parts.getOrNull(1)?.toIntOrNull() ?: 0, true).show()
                                    }, modifier = Modifier.weight(1f)) { Text("Selesai: $jamSelesai") }
                                }

                                Spacer(Modifier.height(10.dp))
                                val blockedOff = selectedEmp?.id in offEmpIds
                                Button(
                                    onClick = {
                                        val emp = selectedEmp ?: return@Button
                                        val tpl = selectedTpl ?: return@Button
                                        scope.launch {
                                            try {
                                                container.attendanceRepo.createJadwal(
                                                    emp.id, dateStr, tpl, selectedArea, jamMulai, jamSelesai, admin.id
                                                )
                                                snackbar.showSnackbar("Jadwal ${emp.nama} tersimpan")
                                                loadAll()
                                            } catch (e: Exception) {
                                                snackbar.showSnackbar("Gagal simpan jadwal: ${e.message}")
                                            }
                                        }
                                    },
                                    enabled = selectedEmp != null && selectedTpl != null && !blockedOff,
                                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) { Text("Simpan Penugasan Shift", fontWeight = FontWeight.Bold) }
                            }
                        }

                        // Jadwal pada tanggal terpilih
                        item {
                            Text("Jadwal ${KyfeinFormat.dateDisplay(dateStr)} (${scheduledOnDate.size} shift)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                        items(scheduledOnDate, key = { it.id }) { j ->
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text(j.karyawanNama, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text("${j.displayShiftTitle} · ${j.jamMulai.take(5)} – ${j.jamSelesai.take(5)}", fontSize = 12.sp, color = KyfeinColors.TextMuted)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StatusBadge(j.areaKerja.uppercase(), KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                                        IconButton(onClick = {
                                            scope.launch {
                                                container.attendanceRepo.deleteJadwal(j.id)
                                                loadAll()
                                            }
                                        }) { Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = KyfeinColors.ErrorDark) }
                                    }
                                }
                            }
                        }
                    }

                    // ── SECTION 1: APPROVAL IZIN & OFF ──────────────────────
                    1 -> {
                        item { Text("Izin Terlambat Pending (${pendingIzinTelat.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                        items(pendingIzinTelat, key = { "izt_${it.id}" }) { iz ->
                            ApprovalIzinCard(
                                iz = iz,
                                onViewPhoto = { iz.fotoUrl?.let { viewingPhotoUrl = it } },
                                onDecision = { dec ->
                                    scope.launch {
                                        try {
                                            container.attendanceRepo.approvalIzin("izin_telat", iz.id, admin, dec)
                                            snackbar.showSnackbar("Izin telat $dec")
                                            loadAll()
                                        } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                                    }
                                }
                            )
                        }

                        item { Text("Izin Tidak Masuk Pending (${pendingIzinAbsen.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                        items(pendingIzinAbsen, key = { "izm_${it.id}" }) { iz ->
                            ApprovalIzinCard(
                                iz = iz,
                                onViewPhoto = { iz.fotoUrl?.let { viewingPhotoUrl = it } },
                                onDecision = { dec ->
                                    scope.launch {
                                        try {
                                            container.attendanceRepo.approvalIzin("izin_tidak_masuk", iz.id, admin, dec)
                                            snackbar.showSnackbar("Izin tidak masuk $dec")
                                            loadAll()
                                        } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                                    }
                                }
                            )
                        }

                        item { Text("Tukar Shift Pending (${pendingTukar.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                        items(pendingTukar, key = { "ts_${it.id}" }) { ts ->
                            val peerReady = ts.statusTarget == "disetujui"
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("${ts.namaPengaju} ⇄ ${ts.namaTarget}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    StatusBadge(
                                        if (peerReady) "✓ Kedua Pihak Setuju" else "⏳ Menunggu ${ts.namaTarget}",
                                        if (peerReady) KyfeinColors.SuccessBadgeBg else KyfeinColors.WarningBadgeBg,
                                        if (peerReady) KyfeinColors.SuccessBadgeText else KyfeinColors.WarningBadgeText
                                    )
                                }
                                Text("${KyfeinFormat.dateDisplay(ts.tanggalShift)} · ${ts.alasan}", fontSize = 12.sp, color = KyfeinColors.TextMuted)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                try {
                                                    container.attendanceRepo.approvalTukarShift(ts.id, admin, "disetujui")
                                                    snackbar.showSnackbar("Tukar shift disetujui & jadwal ditukar!")
                                                    loadAll()
                                                } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                                            }
                                        },
                                        enabled = peerReady,
                                        colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Success),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Setujui") }
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                try {
                                                    container.attendanceRepo.approvalTukarShift(ts.id, admin, "ditolak")
                                                    snackbar.showSnackbar("Tukar shift ditolak")
                                                    loadAll()
                                                } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                                            }
                                        },
                                        border = BorderStroke(1.dp, KyfeinColors.ErrorDark),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Tolak", color = KyfeinColors.ErrorDark) }
                                }
                            }
                        }

                        item { Text("Daftar Request Off (${requestOffs.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                        items(requestOffs, key = { "off_${it.id}" }) { off ->
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${off.karyawanNama} · ${KyfeinFormat.dateDisplay(off.tanggal)}", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                        Text(off.alasan, fontSize = 12.sp, color = KyfeinColors.TextMuted)
                                    }
                                    IconButton(onClick = {
                                        scope.launch {
                                            container.attendanceRepo.deleteRequestOff(off.id)
                                            snackbar.showSnackbar("Request Off dihapus")
                                            loadAll()
                                        }
                                    }) { Icon(Icons.Default.Delete, contentDescription = null, tint = KyfeinColors.ErrorDark) }
                                }
                            }
                        }
                    }

                    // ── SECTION 2: TEMPLATE SHIFT CRUD ──────────────────────
                    else -> {
                        item {
                            Button(
                                onClick = { showCreateTemplate = true },
                                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Text(" Tambah Template Shift")
                            }
                        }
                        items(templates, key = { it.id }) { tpl ->
                            KyfeinCard(contentPadding = 14) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text(tpl.displayTitle, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text("Jam: ${tpl.jamMulai.take(5)} – ${tpl.jamSelesai.take(5)} (${tpl.shift})", fontSize = 12.5.sp, color = KyfeinColors.TextMuted)
                                    }
                                    Row {
                                        IconButton(onClick = { editingTemplate = tpl }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit", tint = KyfeinColors.Primary)
                                        }
                                        if (templates.size > 1) {
                                            IconButton(onClick = {
                                                scope.launch {
                                                    try {
                                                        container.attendanceRepo.deleteShiftTemplate(tpl)
                                                        snackbar.showSnackbar("Template dihapus")
                                                        loadAll()
                                                    } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                                                }
                                            }) { Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = KyfeinColors.ErrorDark) }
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

    viewingPhotoUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { viewingPhotoUrl = null },
            title = { Text("Bukti Foto Izin", fontWeight = FontWeight.Bold) },
            text = {
                AsyncImage(
                    model = url,
                    contentDescription = "Foto Bukti",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(10.dp))
                )
            },
            confirmButton = { TextButton(onClick = { viewingPhotoUrl = null }) { Text("Tutup") } }
        )
    }

    if (showCreateTemplate || editingTemplate != null) {
        val editing = editingTemplate
        var nama by remember(editing) { mutableStateOf(editing?.displayTitle ?: "") }
        var mulai by remember(editing) { mutableStateOf(editing?.jamMulai?.take(5) ?: "08:00") }
        var selesai by remember(editing) { mutableStateOf(editing?.jamSelesai?.take(5) ?: "16:00") }

        AlertDialog(
            onDismissRequest = { showCreateTemplate = false; editingTemplate = null },
            title = { Text(if (editing == null) "Tambah Template Shift" else "Edit Template Shift", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = nama, onValueChange = { nama = it }, label = { Text("Nama Shift (mis. Shift Pagi)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            TimePickerDialog(context, { _, h, m -> mulai = String.format(Locale.US, "%02d:%02d", h, m) }, 8, 0, true).show()
                        }, modifier = Modifier.weight(1f)) { Text("Mulai: $mulai") }
                        OutlinedButton(onClick = {
                            TimePickerDialog(context, { _, h, m -> selesai = String.format(Locale.US, "%02d:%02d", h, m) }, 16, 0, true).show()
                        }, modifier = Modifier.weight(1f)) { Text("Selesai: $selesai") }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { showCreateTemplate = false; editingTemplate = null }) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                if (editing == null) container.attendanceRepo.createShiftTemplate(nama, mulai, selesai)
                                else container.attendanceRepo.updateShiftTemplate(editing.id, nama, mulai, selesai)
                                showCreateTemplate = false
                                editingTemplate = null
                                loadAll()
                            } catch (e: Exception) {
                                snackbar.showSnackbar("Gagal: ${e.message}")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                ) { Text("Simpan") }
            }
        )
    }
}

@Composable
private fun ApprovalIzinCard(
    iz: IzinRecord,
    onViewPhoto: () -> Unit,
    onDecision: (String) -> Unit
) {
    KyfeinCard(contentPadding = 12) {
        Text(iz.karyawanNama, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text("${KyfeinFormat.dateDisplay(iz.tanggalShift)} · ${iz.infoShift}", fontSize = 12.sp, color = KyfeinColors.TextMuted)
        Text("Alasan: ${iz.alasan}", fontSize = 12.5.sp, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!iz.fotoUrl.isNullOrBlank()) {
                OutlinedButton(onClick = onViewPhoto) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Bukti", fontSize = 12.sp)
                }
            }
            Button(
                onClick = { onDecision("disetujui") },
                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Success),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(" Setujui", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = { onDecision("ditolak") },
                border = BorderStroke(1.dp, KyfeinColors.ErrorDark),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Close, contentDescription = null, tint = KyfeinColors.ErrorDark, modifier = Modifier.size(16.dp))
                Text(" Tolak", color = KyfeinColors.ErrorDark, fontSize = 12.sp)
            }
        }
    }
}
