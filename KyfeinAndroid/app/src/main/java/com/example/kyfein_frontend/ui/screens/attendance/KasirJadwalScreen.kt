package com.example.kyfein_frontend.ui.screens.attendance

import android.app.DatePickerDialog
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.data.model.IzinRecord
import com.example.kyfein_frontend.data.model.JadwalShift
import com.example.kyfein_frontend.data.model.RequestOff
import com.example.kyfein_frontend.data.model.TukarShift
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.data.remote.SupabaseStorageClient
import com.example.kyfein_frontend.ui.theme.EmptyStateCard
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KasirJadwalScreen(
    container: AppContainer,
    appState: AppUiState,
    initialSection: Int = 0, // 0 = Jadwal Kerja Saya, 1 = Pengajuan Izin & Off
    refreshTick: Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val user = appState.currentUser ?: return

    var isLoading by remember { mutableStateOf(true) }
    var myJadwals by remember { mutableStateOf<List<JadwalShift>>(emptyList()) }
    var tukarShifts by remember { mutableStateOf<List<TukarShift>>(emptyList()) }
    var izinTelatList by remember { mutableStateOf<List<IzinRecord>>(emptyList()) }
    var izinTidakMasukList by remember { mutableStateOf<List<IzinRecord>>(emptyList()) }
    var myRequestOffs by remember { mutableStateOf<List<RequestOff>>(emptyList()) }

    var showRequestOffDialog by remember { mutableStateOf(false) }
    var showTukarDialog by remember { mutableStateOf(false) }
    var showIzinDialogType by remember { mutableStateOf<String?>(null) } // "izin_telat" | "izin_tidak_masuk"

    fun loadData() {
        scope.launch {
            isLoading = true
            try {
                myJadwals = container.attendanceRepo.listJadwal(karyawanId = user.id)
                tukarShifts = container.attendanceRepo.listTukarShift(user)
                izinTelatList = container.attendanceRepo.listIzin("izin_telat", user.id)
                izinTidakMasukList = container.attendanceRepo.listIzin("izin_tidak_masuk", user.id)
                myRequestOffs = container.attendanceRepo.listRequestOff().filter { it.karyawanId == user.id }
            } catch (e: Exception) {
                snackbar.showSnackbar("Gagal memuat jadwal: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(refreshTick, initialSection) { loadData() }

    val todayStr = RtdbClient.todayDate()
    val incomingSwaps = tukarShifts.filter {
        it.karyawanTargetId == user.id && it.status == "pending" && it.statusTarget == "pending"
    }
    val upcomingJadwals = myJadwals.filter { it.tanggal >= todayStr }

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
                // Incoming Peer Swap Confirmation Banner (shown on BOTH sections)
                if (incomingSwaps.isNotEmpty()) {
                    item {
                        KyfeinCard(borderColor = KyfeinColors.Warning, containerColor = KyfeinColors.WarningBg, contentPadding = 14) {
                            Text("Permintaan Tukar Shift Masuk (${incomingSwaps.size})", fontWeight = FontWeight.Bold, color = KyfeinColors.WarningBadgeText)
                            Spacer(Modifier.height(8.dp))
                            incomingSwaps.forEach { ts ->
                                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                    Text("${ts.namaPengaju} mengajak tukar shift pada ${KyfeinFormat.dateDisplay(ts.tanggalShift)}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("Shift Pengaju: ${ts.infoShiftA}", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                                    Text("Shift Anda: ${ts.infoShiftB}", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                                    Text("Alasan: ${ts.alasan}", fontSize = 12.sp)
                                    Spacer(Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    try {
                                                        container.attendanceRepo.konfirmasiTargetTukarShift(ts.id, user, "disetujui")
                                                        snackbar.showSnackbar("Tukar shift disetujui, menunggu persetujuan Admin")
                                                        loadData()
                                                    } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Success),
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Setujui Tukar") }
                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    try {
                                                        container.attendanceRepo.konfirmasiTargetTukarShift(ts.id, user, "ditolak")
                                                        snackbar.showSnackbar("Permintaan tukar shift ditolak")
                                                        loadData()
                                                    } catch (e: Exception) { snackbar.showSnackbar("Gagal: ${e.message}") }
                                                }
                                            },
                                            border = BorderStroke(1.dp, KyfeinColors.ErrorDark),
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Tolak", color = KyfeinColors.ErrorDark) }
                                    }
                                }
                            }
                        }
                    }
                }

                if (initialSection == 0) {
                    // Section 0: Jadwal Kerja Saya
                    val todayShift = myJadwals.firstOrNull { it.tanggal == todayStr }
                    item {
                        KyfeinCard(borderColor = KyfeinColors.Primary, contentPadding = 14) {
                            Text("Jadwal Kerja Hari Ini", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = KyfeinColors.Primary)
                            Spacer(Modifier.height(6.dp))
                            if (todayShift == null) {
                                Text("Tidak ada jadwal shift hari ini (Off / Libur).", color = KyfeinColors.TextMuted, fontSize = 13.sp)
                            } else {
                                Text(
                                    "${todayShift.displayShiftTitle} · ${todayShift.jamMulai.take(5)} – ${todayShift.jamSelesai.take(5)}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                StatusBadge("Area: ${todayShift.areaKerja.uppercase()}", KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }

                    item { Text("Jadwal Mendatang (${upcomingJadwals.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                    if (upcomingJadwals.isEmpty()) {
                        item { EmptyStateCard(Icons.Default.CalendarMonth, "Belum Ada Jadwal", "Admin belum menetapkan jadwal mendatang untuk Anda.") }
                    } else {
                        items(upcomingJadwals, key = { it.id }) { j ->
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text(KyfeinFormat.dateDisplay(j.tanggal), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text("${j.displayShiftTitle} · ${j.jamMulai.take(5)} – ${j.jamSelesai.take(5)}", fontSize = 12.5.sp, color = KyfeinColors.TextMuted)
                                    }
                                    StatusBadge(j.areaKerja.uppercase(), KyfeinColors.SurfaceTint, KyfeinColors.Primary)
                                }
                            }
                        }
                    }
                } else {
                    // Section 1: Pengajuan Izin & Off
                    item {
                        KyfeinCard(contentPadding = 14) {
                            Text("Buat Pengajuan Baru", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Spacer(Modifier.height(10.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { showRequestOffDialog = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                                ) { Text("Request Off") }
                                Button(
                                    onClick = { showTukarDialog = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Info)
                                ) {
                                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(" Tukar Shift")
                                }
                                OutlinedButton(onClick = { showIzinDialogType = "izin_telat" }) { Text("Izin Terlambat") }
                                OutlinedButton(onClick = { showIzinDialogType = "izin_tidak_masuk" }) { Text("Izin Tidak Masuk") }
                            }
                        }
                    }

                    // My Request Offs
                    item { Text("Riwayat Request Off (${myRequestOffs.size})", fontWeight = FontWeight.Bold, fontSize = 14.5.sp) }
                    items(myRequestOffs, key = { it.id }) { off ->
                        KyfeinCard(contentPadding = 12) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(KyfeinFormat.dateDisplay(off.tanggal), fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                    Text(off.alasan, fontSize = 12.sp, color = KyfeinColors.TextMuted)
                                }
                                if (off.tanggal >= todayStr) {
                                    IconButton(onClick = {
                                        scope.launch {
                                            container.attendanceRepo.deleteRequestOff(off.id)
                                            snackbar.showSnackbar("Request Off dibatalkan")
                                            loadData()
                                        }
                                    }) { Icon(Icons.Default.Delete, contentDescription = "Batal", tint = KyfeinColors.ErrorDark) }
                                }
                            }
                        }
                    }

                    // My Tukar Shift History
                    item { Text("Riwayat Tukar Shift (${tukarShifts.size})", fontWeight = FontWeight.Bold, fontSize = 14.5.sp) }
                    items(tukarShifts, key = { it.id }) { ts ->
                        val (statusText, bg, fg) = when {
                            ts.status == "disetujui" -> Triple("DISETUJUI", KyfeinColors.SuccessBadgeBg, KyfeinColors.SuccessBadgeText)
                            ts.status == "ditolak" && ts.statusTarget == "ditolak" -> Triple("DITOLAK REKAN", KyfeinColors.ErrorBadgeBg, KyfeinColors.ErrorBadgeText)
                            ts.status == "ditolak" -> Triple("DITOLAK ADMIN", KyfeinColors.ErrorBadgeBg, KyfeinColors.ErrorBadgeText)
                            ts.statusTarget == "disetujui" -> Triple("MENUNGGU ADMIN", KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                            else -> Triple("MENUNGGU REKAN", KyfeinColors.WarningBadgeBg, KyfeinColors.WarningBadgeText)
                        }
                        KyfeinCard(contentPadding = 12) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${ts.namaPengaju} ⇄ ${ts.namaTarget}", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                StatusBadge(statusText, bg, fg)
                            }
                            Text("${KyfeinFormat.dateDisplay(ts.tanggalShift)} · ${ts.alasan}", fontSize = 12.sp, color = KyfeinColors.TextMuted)
                        }
                    }

                    // My Izin History
                    val allIzin = (izinTelatList + izinTidakMasukList).sortedByDescending { it.diajukanAt }
                    item { Text("Riwayat Izin (${allIzin.size})", fontWeight = FontWeight.Bold, fontSize = 14.5.sp) }
                    items(allIzin, key = { "${it.tipe}_${it.id}" }) { iz ->
                        val (bg, fg) = when (iz.status) {
                            "disetujui" -> KyfeinColors.SuccessBadgeBg to KyfeinColors.SuccessBadgeText
                            "ditolak" -> KyfeinColors.ErrorBadgeBg to KyfeinColors.ErrorBadgeText
                            else -> KyfeinColors.WarningBadgeBg to KyfeinColors.WarningBadgeText
                        }
                        KyfeinCard(contentPadding = 12) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    if (iz.tipe == "izin_telat") "Izin Terlambat" else "Izin Tidak Masuk",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp
                                )
                                StatusBadge(iz.status.uppercase(), bg, fg)
                            }
                            Text("${KyfeinFormat.dateDisplay(iz.tanggalShift)} · ${iz.infoShift}", fontSize = 12.sp, color = KyfeinColors.TextMuted)
                            Text("Alasan: ${iz.alasan}", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    // Request Off Dialog
    if (showRequestOffDialog) {
        var tanggal by remember { mutableStateOf(LocalDate.now().plusDays(1)) }
        var alasan by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showRequestOffDialog = false },
            title = { Text("Ajukan Request Off", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = {
                        DatePickerDialog(context, { _, y, m, d ->
                            tanggal = LocalDate.of(y, m + 1, d)
                        }, tanggal.year, tanggal.monthValue - 1, tanggal.dayOfMonth).show()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.EventBusy, contentDescription = null)
                        Text(" Tanggal: ${KyfeinFormat.dayDateDisplay(tanggal)}")
                    }
                    OutlinedTextField(
                        value = alasan,
                        onValueChange = { alasan = it },
                        label = { Text("Alasan Request Off (Wajib)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            dismissButton = { TextButton(onClick = { showRequestOffDialog = false }) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                container.attendanceRepo.createRequestOff(user, tanggal.format(RtdbClient.dateFmt), alasan)
                                showRequestOffDialog = false
                                snackbar.showSnackbar("Request Off berhasil diajukan")
                                loadData()
                            } catch (e: Exception) {
                                snackbar.showSnackbar("Gagal: ${e.message}")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                ) { Text("Kirim") }
            }
        )
    }

    // 2-Stage Tukar Shift Dialog
    if (showTukarDialog) {
        TukarShiftDialog(
            myUpcoming = upcomingJadwals,
            container = container,
            myId = user.id,
            onDismiss = { showTukarDialog = false },
            onSubmit = { shiftA, shiftB, alasan ->
                scope.launch {
                    try {
                        container.attendanceRepo.createTukarShift(user, shiftA, shiftB, alasan)
                        showTukarDialog = false
                        snackbar.showSnackbar("Pengajuan tukar shift terkirim ke ${shiftB.karyawanNama}")
                        loadData()
                    } catch (e: Exception) {
                        snackbar.showSnackbar("Gagal tukar shift: ${e.message}")
                    }
                }
            }
        )
    }

    // Izin Telat / Izin Tidak Masuk Dialog (uploads photo to Supabase absensi/)
    showIzinDialogType?.let { tipe ->
        IzinSubmitDialog(
            tipe = tipe,
            upcomingShifts = upcomingJadwals,
            onDismiss = { showIzinDialogType = null },
            onSubmit = { shiftId, alasan, photoUri ->
                scope.launch {
                    try {
                        val fotoId = if (photoUri != null) {
                            SupabaseStorageClient.uploadImageUri(context, photoUri, "izin", user.id).fotoId
                        } else null
                        if (tipe == "izin_telat") {
                            container.attendanceRepo.createIzinTelat(user, shiftId, alasan, fotoId)
                        } else {
                            require(!fotoId.isNullOrBlank()) { "Bukti foto wajib dilampirkan" }
                            container.attendanceRepo.createIzinTidakMasuk(user, shiftId, alasan, fotoId)
                        }
                        showIzinDialogType = null
                        snackbar.showSnackbar("Pengajuan izin berhasil dikirim")
                        loadData()
                    } catch (e: Exception) {
                        snackbar.showSnackbar("Gagal mengirim izin: ${e.message}")
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TukarShiftDialog(
    myUpcoming: List<JadwalShift>,
    container: AppContainer,
    myId: String,
    onDismiss: () -> Unit,
    onSubmit: (JadwalShift, JadwalShift, String) -> Unit
) {
    var selectedA by remember { mutableStateOf(myUpcoming.firstOrNull()) }
    var peerShifts by remember { mutableStateOf<List<JadwalShift>>(emptyList()) }
    var selectedB by remember { mutableStateOf<JadwalShift?>(null) }
    var alasan by remember { mutableStateOf("") }
    var openA by remember { mutableStateOf(false) }
    var openB by remember { mutableStateOf(false) }

    LaunchedEffect(selectedA?.id) {
        selectedB = null
        val tgl = selectedA?.tanggal ?: return@LaunchedEffect
        try { peerShifts = container.attendanceRepo.getAvailablePeerShifts(tgl, myId) } catch (_: Exception) { peerShifts = emptyList() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajukan Tukar Shift", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExposedDropdownMenuBox(expanded = openA, onExpandedChange = { openA = it }) {
                    OutlinedTextField(
                        value = selectedA?.let { "${it.tanggal} · ${it.displayShiftTitle}" } ?: "Pilih shift Anda",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Shift Anda") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = openA) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = openA, onDismissRequest = { openA = false }) {
                        myUpcoming.forEach { j ->
                            DropdownMenuItem(
                                text = { Text("${j.tanggal} · ${j.displayShiftTitle} (${j.areaKerja})") },
                                onClick = { selectedA = j; openA = false }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(expanded = openB, onExpandedChange = { openB = it }) {
                    OutlinedTextField(
                        value = selectedB?.let { "${it.karyawanNama} · ${it.displayShiftTitle}" }
                            ?: if (peerShifts.isEmpty()) "Tidak ada shift rekan di tanggal ini" else "Pilih shift rekan",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Tukar Dengan Rekan") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = openB) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = openB, onDismissRequest = { openB = false }) {
                        peerShifts.forEach { j ->
                            DropdownMenuItem(
                                text = { Text("${j.karyawanNama} · ${j.displayShiftTitle} (${j.areaKerja})") },
                                onClick = { selectedB = j; openB = false }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = alasan,
                    onValueChange = { alasan = it },
                    label = { Text("Alasan Tukar Shift") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
        confirmButton = {
            Button(
                onClick = { if (selectedA != null && selectedB != null) onSubmit(selectedA!!, selectedB!!, alasan) },
                enabled = selectedA != null && selectedB != null && alasan.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
            ) { Text("Ajukan") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IzinSubmitDialog(
    tipe: String,
    upcomingShifts: List<JadwalShift>,
    onDismiss: () -> Unit,
    onSubmit: (shiftId: String, alasan: String, photoUri: Uri?) -> Unit
) {
    val isMandatoryPhoto = tipe == "izin_tidak_masuk"
    var selectedShift by remember { mutableStateOf(upcomingShifts.firstOrNull()) }
    var alasan by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var openShift by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) photoUri = uri
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isMandatoryPhoto) "Ajukan Izin Tidak Masuk" else "Ajukan Izin Terlambat", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExposedDropdownMenuBox(expanded = openShift, onExpandedChange = { openShift = it }) {
                    OutlinedTextField(
                        value = selectedShift?.let { "${it.tanggal} · ${it.displayShiftTitle}" } ?: "Tidak ada shift mendatang",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Pilih Jadwal Shift") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = openShift) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = openShift, onDismissRequest = { openShift = false }) {
                        upcomingShifts.forEach { j ->
                            DropdownMenuItem(
                                text = { Text("${j.tanggal} · ${j.displayShiftTitle} (${j.jamMulai.take(5)}-${j.jamSelesai.take(5)})") },
                                onClick = { selectedShift = j; openShift = false }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = alasan,
                    onValueChange = { alasan = it },
                    label = { Text("Alasan") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(
                        when {
                            photoUri != null -> " Foto Bukti Terpilih ✓"
                            isMandatoryPhoto -> " Lampirkan Foto Bukti (Wajib)"
                            else -> " Lampirkan Foto Bukti (Opsional)"
                        }
                    )
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
        confirmButton = {
            Button(
                onClick = { selectedShift?.let { onSubmit(it.id, alasan, photoUri) } },
                enabled = selectedShift != null && alasan.isNotBlank() && (!isMandatoryPhoto || photoUri != null),
                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
            ) { Text("Kirim Izin") }
        }
    )
}
