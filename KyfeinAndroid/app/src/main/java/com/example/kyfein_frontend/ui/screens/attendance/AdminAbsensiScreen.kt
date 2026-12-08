package com.example.kyfein_frontend.ui.screens.attendance

import android.app.DatePickerDialog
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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.kyfein_frontend.data.model.Absensi
import com.example.kyfein_frontend.data.model.IzinRecord
import com.example.kyfein_frontend.data.model.KonfigurasiLokasi
import com.example.kyfein_frontend.data.model.TukarShift
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.service.LocationHelper
import com.example.kyfein_frontend.ui.components.MapLokasiPickerDialog
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminAbsensiScreen(
    container: AppContainer,
    appState: AppUiState,
    initialSection: Int = 1, // 0 = Titik & Radius GPS, 1 = Monitoring Absensi
    refreshTick: Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val admin = appState.currentUser ?: return

    var isLoading by remember { mutableStateOf(true) }
    var lokasi by remember { mutableStateOf(KonfigurasiLokasi()) }
    var latText by remember { mutableStateOf("") }
    var lngText by remember { mutableStateOf("") }
    var radiusText by remember { mutableStateOf("100") }
    var showMapPicker by remember { mutableStateOf(false) }

    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var absensiList by remember { mutableStateOf<List<Absensi>>(emptyList()) }
    var izinTelatList by remember { mutableStateOf<List<IzinRecord>>(emptyList()) }
    var izinAbsenList by remember { mutableStateOf<List<IzinRecord>>(emptyList()) }
    var tukarList by remember { mutableStateOf<List<TukarShift>>(emptyList()) }
    var viewingPhoto by remember { mutableStateOf<String?>(null) }

    fun loadData() {
        scope.launch {
            isLoading = true
            try {
                val loc = container.attendanceRepo.getKonfigurasiLokasi()
                lokasi = loc
                latText = String.format(Locale.US, "%.8f", loc.latitude)
                lngText = String.format(Locale.US, "%.8f", loc.longitude)
                radiusText = loc.radiusMeter.toInt().toString()

                val dateStr = selectedDate.format(RtdbClient.dateFmt)
                absensiList = container.attendanceRepo.listAbsensi(dateStr)
                izinTelatList = container.attendanceRepo.listIzin("izin_telat").filter { it.tanggalShift == dateStr }
                izinAbsenList = container.attendanceRepo.listIzin("izin_tidak_masuk").filter { it.tanggalShift == dateStr }
                tukarList = container.attendanceRepo.listTukarShift().filter { it.tanggalShift == dateStr }
            } catch (e: Exception) {
                snackbar.showSnackbar("Gagal memuat data absensi: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(selectedDate, initialSection, refreshTick) { loadData() }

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
                if (initialSection == 0) {
                    // ── SECTION 0: TITIK & RADIUS GPS ───────────────────────
                    item {
                        KyfeinCard(contentPadding = 16) {
                            Text("Konfigurasi Titik & Radius Geofence Cafe", fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                            Text("Diperbarui: ${KyfeinFormat.dateTimeDisplay(lokasi.updatedAt)}", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                            Spacer(Modifier.height(12.dp))

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { showMapPicker = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(" Pilih Lewat Peta", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            val gps = LocationHelper.getCurrentLocation(context)
                                            if (gps != null) {
                                                latText = String.format(Locale.US, "%.8f", gps.latitude)
                                                lngText = String.format(Locale.US, "%.8f", gps.longitude)
                                                snackbar.showSnackbar("Koordinat GPS saat ini berhasil diisi")
                                            } else {
                                                snackbar.showSnackbar("GPS tidak tersedia")
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(" GPS Saat Ini", fontSize = 12.sp)
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = latText,
                                onValueChange = { latText = it },
                                label = { Text("Latitude") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = lngText,
                                onValueChange = { lngText = it },
                                label = { Text("Longitude") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = radiusText,
                                onValueChange = { radiusText = it.filter { c -> c.isDigit() } },
                                label = { Text("Radius Toleransi Absensi (Meter)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(25, 50, 100, 150, 200, 300).forEach { r ->
                                    FilterChip(
                                        selected = radiusText == r.toString(),
                                        onClick = { radiusText = r.toString() },
                                        label = { Text("${r}m") }
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    val lat = latText.toDoubleOrNull()
                                    val lng = lngText.toDoubleOrNull()
                                    val rad = radiusText.toDoubleOrNull()
                                    if (lat == null || lng == null || rad == null || rad <= 0) {
                                        scope.launch { snackbar.showSnackbar("Masukkan koordinat dan radius yang valid") }
                                        return@Button
                                    }
                                    scope.launch {
                                        try {
                                            lokasi = container.attendanceRepo.updateKonfigurasiLokasi(lat, lng, rad, admin.id)
                                            snackbar.showSnackbar("Konfigurasi lokasi cafe berhasil disimpan")
                                        } catch (e: Exception) {
                                            snackbar.showSnackbar("Gagal simpan lokasi: ${e.message}")
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) { Text("Simpan Konfigurasi Lokasi", fontWeight = FontWeight.Bold) }
                        }
                    }
                } else {
                    // ── SECTION 1: MONITORING ABSENSI HARIAN ────────────────
                    item {
                        OutlinedButton(
                            onClick = {
                                DatePickerDialog(context, { _, y, m, d ->
                                    selectedDate = LocalDate.of(y, m + 1, d)
                                }, selectedDate.year, selectedDate.monthValue - 1, selectedDate.dayOfMonth).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.CalendarMonth, contentDescription = null)
                            Text(" Tanggal Monitoring: ${KyfeinFormat.dayDateDisplay(selectedDate)}")
                        }
                    }

                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusBadge("Hadir Masuk: ${absensiList.size}", KyfeinColors.SuccessBadgeBg, KyfeinColors.SuccessBadgeText)
                            StatusBadge("Sudah Pulang: ${absensiList.count { !it.jamPulang.isNullOrBlank() }}", KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                            StatusBadge("Terlambat: ${absensiList.count { it.menitTelat > 0 }}", KyfeinColors.ErrorBadgeBg, KyfeinColors.ErrorBadgeText)
                            StatusBadge("Izin Telat: ${izinTelatList.size}", KyfeinColors.WarningBadgeBg, KyfeinColors.WarningBadgeText)
                            StatusBadge("Tidak Masuk: ${izinAbsenList.size}", KyfeinColors.OrangeBadgeBg, KyfeinColors.OrangeBadgeText)
                            StatusBadge("Tukar Shift: ${tukarList.size}", KyfeinColors.SurfaceTint, KyfeinColors.Primary)
                        }
                    }

                    item { Text("Rekap Absensi (${absensiList.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                    items(absensiList, key = { it.id }) { a ->
                        KyfeinCard(contentPadding = 12) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(a.karyawanNama, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(
                                        "Masuk: ${KyfeinFormat.timeDisplay(a.jamMasuk)} · Pulang: ${a.jamPulang?.let { KyfeinFormat.timeDisplay(it) } ?: "Belum Pulang"}",
                                        fontSize = 12.sp,
                                        color = KyfeinColors.TextMuted
                                    )
                                    a.statusPulang?.let { Text("Status Pulang: $it", fontSize = 11.5.sp, color = KyfeinColors.TextMuted) }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!a.fotoMasukUrl.isNullOrBlank()) {
                                        IconButton(onClick = { viewingPhoto = a.fotoMasukUrl }) {
                                            Icon(Icons.Default.Image, contentDescription = "Selfie", tint = KyfeinColors.Primary)
                                        }
                                    }
                                    StatusBadge(
                                        if (a.menitTelat > 0) "Telat ${a.menitTelat}m" else "Tepat Waktu",
                                        if (a.menitTelat > 0) KyfeinColors.ErrorBadgeBg else KyfeinColors.SuccessBadgeBg,
                                        if (a.menitTelat > 0) KyfeinColors.ErrorBadgeText else KyfeinColors.SuccessBadgeText
                                    )
                                }
                            }
                        }
                    }

                    val allIzin = izinTelatList + izinAbsenList
                    if (allIzin.isNotEmpty()) {
                        item { Text("Izin Hari Ini (${allIzin.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                        items(allIzin, key = { "${it.tipe}_${it.id}" }) { iz ->
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${iz.karyawanNama} · ${if (iz.tipe == "izin_telat") "Izin Telat" else "Izin Tidak Masuk"}", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                    StatusBadge(iz.status.uppercase(), KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                                }
                                Text("Alasan: ${iz.alasan}", fontSize = 12.sp, color = KyfeinColors.TextMuted)
                            }
                        }
                    }

                    if (tukarList.isNotEmpty()) {
                        item { Text("Pertukaran Shift (${tukarList.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                        items(tukarList, key = { it.id }) { ts ->
                            KyfeinCard(contentPadding = 12) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${ts.namaPengaju} ⇄ ${ts.namaTarget}", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                    StatusBadge(ts.status.uppercase(), KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                                }
                                Text("Alasan: ${ts.alasan}", fontSize = 12.sp, color = KyfeinColors.TextMuted)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMapPicker) {
        MapLokasiPickerDialog(
            initialLat = latText.toDoubleOrNull() ?: lokasi.latitude,
            initialLng = lngText.toDoubleOrNull() ?: lokasi.longitude,
            radiusMeter = radiusText.toDoubleOrNull() ?: lokasi.radiusMeter,
            onDismiss = { showMapPicker = false },
            onLocationSelected = { lat, lng ->
                latText = String.format(Locale.US, "%.8f", lat)
                lngText = String.format(Locale.US, "%.8f", lng)
                showMapPicker = false
            }
        )
    }

    viewingPhoto?.let { url ->
        AlertDialog(
            onDismissRequest = { viewingPhoto = null },
            title = { Text("Foto Selfie Absensi", fontWeight = FontWeight.Bold) },
            text = {
                AsyncImage(
                    model = url,
                    contentDescription = "Selfie",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(10.dp))
                )
            },
            confirmButton = { TextButton(onClick = { viewingPhoto = null }) { Text("Tutup") } }
        )
    }
}
