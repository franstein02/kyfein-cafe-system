package com.example.kyfein_frontend.ui.screens.attendance

import android.Manifest
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.kyfein_frontend.data.model.AbsensiStatusToday
import com.example.kyfein_frontend.data.remote.SupabaseStorageClient
import com.example.kyfein_frontend.domain.BusinessMath
import com.example.kyfein_frontend.service.LocationHelper
import com.example.kyfein_frontend.ui.theme.EmptyStateCard
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

fun createTempCameraUri(context: Context): Uri {
    val dir = File(context.cacheDir, "images").apply { mkdirs() }
    val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

@Composable
fun KasirAbsensiScreen(
    container: AppContainer,
    appState: AppUiState,
    refreshTick: Int,
    onShiftChanged: () -> Unit,
    onOpenIzin: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var isLoading by remember { mutableStateOf(true) }
    var isBusy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(AbsensiStatusToday()) }
    var currentLat by remember { mutableStateOf<Double?>(null) }
    var currentLng by remember { mutableStateOf<Double?>(null) }
    var selfieUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun fetchLocation() {
        scope.launch {
            val loc = LocationHelper.getCurrentLocation(context)
            if (loc != null) {
                currentLat = loc.latitude
                currentLng = loc.longitude
            } else {
                snackbar.showSnackbar("Gagal memperoleh GPS. Pastikan lokasi/GPS aktif.")
            }
        }
    }

    val locPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms.values.any { it }) fetchLocation()
        else scope.launch { snackbar.showSnackbar("Izin lokasi diperlukan untuk absensi GPS") }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok && pendingCameraUri != null) selfieUri = pendingCameraUri
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val uri = createTempCameraUri(context)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } else {
            scope.launch { snackbar.showSnackbar("Izin kamera diperlukan untuk foto selfie absen") }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) selfieUri = uri
    }

    fun loadStatus() {
        val user = appState.currentUser ?: return
        scope.launch {
            isLoading = true
            try {
                status = container.attendanceRepo.getAbsensiStatusToday(user)
            } catch (e: Exception) {
                snackbar.showSnackbar("Gagal memuat status absensi: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(refreshTick) {
        loadStatus()
        locPermLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    val distanceMeters = remember(currentLat, currentLng, status.lokasiCafe) {
        if (currentLat != null && currentLng != null) {
            BusinessMath.haversineDistanceMeters(
                currentLat!!, currentLng!!,
                status.lokasiCafe.latitude, status.lokasiCafe.longitude
            )
        } else null
    }
    val inRadius = distanceMeters != null && distanceMeters <= status.lokasiCafe.radiusMeter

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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // GPS Geofence Status Card
                item {
                    KyfeinCard(
                        borderColor = if (inRadius) KyfeinColors.Success else KyfeinColors.Warning,
                        contentPadding = 14
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.LocationOn, contentDescription = null, tint = if (inRadius) KyfeinColors.Success else KyfeinColors.WarningDark)
                                Column {
                                    Text("Status Lokasi GPS", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(
                                        when {
                                            distanceMeters == null -> "Mencari koordinat GPS..."
                                            inRadius -> "Dalam radius cafe (${String.format(Locale.US, "%.1f", distanceMeters)}m / ${status.lokasiCafe.radiusMeter.toInt()}m)"
                                            else -> "Di luar radius cafe (${String.format(Locale.US, "%.1f", distanceMeters)}m > ${status.lokasiCafe.radiusMeter.toInt()}m)"
                                        },
                                        fontSize = 12.sp,
                                        color = if (inRadius) KyfeinColors.SuccessDark else KyfeinColors.ErrorDark
                                    )
                                }
                            }
                            OutlinedButton(onClick = {
                                locPermLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                            }) {
                                Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" GPS", fontSize = 11.5.sp)
                            }
                        }
                    }
                }

                if (!status.hasShift || status.shift == null) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Default.Fingerprint,
                            title = "Tidak Ada Shift Aktif Hari Ini",
                            subtitle = "Anda tidak memiliki jadwal kerja hari ini atau jendela shift sudah berakhir."
                        )
                    }
                } else {
                    val shift = status.shift!!
                    item {
                        KyfeinCard(contentPadding = 16) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text(shift.displayShiftTitle.uppercase(), fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = KyfeinColors.Primary)
                                    Text("${KyfeinFormat.dateDisplay(shift.tanggal)} · ${shift.jamMulai.take(5)} – ${shift.jamSelesai.take(5)}", fontSize = 13.sp, color = KyfeinColors.TextMuted)
                                }
                                StatusBadge(shift.areaKerja.uppercase(), KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText)
                            }

                            Spacer(Modifier.height(14.dp))

                            when {
                                status.sudahPulang -> {
                                    Surface(color = KyfeinColors.SuccessBadgeBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = KyfeinColors.SuccessDark)
                                            Column {
                                                Text("Shift Hari Ini Selesai", fontWeight = FontWeight.Bold, color = KyfeinColors.SuccessBadgeText)
                                                Text(
                                                    "Masuk: ${KyfeinFormat.timeDisplay(status.absensi?.jamMasuk)} · Pulang: ${KyfeinFormat.timeDisplay(status.absensi?.jamPulang)}",
                                                    fontSize = 12.sp,
                                                    color = KyfeinColors.SuccessBadgeText
                                                )
                                            }
                                        }
                                    }
                                }

                                status.sudahMasuk -> {
                                    val abs = status.absensi!!
                                    Surface(color = KyfeinColors.SuccessBadgeBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text("Sudah Absen Masuk ✓", fontWeight = FontWeight.Bold, color = KyfeinColors.SuccessBadgeText)
                                            Text(
                                                "Jam Masuk: ${KyfeinFormat.timeDisplay(abs.jamMasuk)}" +
                                                    if (abs.menitTelat > 0) " (Terlambat ${abs.menitTelat} menit)" else " (Tepat Waktu)",
                                                fontSize = 12.5.sp,
                                                color = KyfeinColors.SuccessBadgeText
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    Button(
                                        onClick = {
                                            val user = appState.currentUser ?: return@Button
                                            val lat = currentLat
                                            val lng = currentLng
                                            if (lat == null || lng == null) {
                                                scope.launch { snackbar.showSnackbar("Koordinat GPS belum ditemukan") }
                                                return@Button
                                            }
                                            scope.launch {
                                                isBusy = true
                                                try {
                                                    val stPulang = container.attendanceRepo.absenPulang(user, abs.id, lat, lng)
                                                    snackbar.showSnackbar("Absen pulang berhasil ($stPulang)")
                                                    onShiftChanged()
                                                    loadStatus()
                                                } catch (e: Exception) {
                                                    snackbar.showSnackbar("Gagal absen pulang: ${e.message}")
                                                } finally {
                                                    isBusy = false
                                                }
                                            }
                                        },
                                        enabled = !isBusy,
                                        colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.ErrorDark),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().height(50.dp)
                                    ) {
                                        if (isBusy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                        else {
                                            Icon(Icons.Default.Logout, contentDescription = null)
                                            Text(" Absen Pulang Sekarang", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                else -> {
                                    // Check-In Form: Selfie -> Supabase Storage absensi/ + GPS
                                    Text("Ambil Foto Selfie Absen Masuk (Upload ke Supabase)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Spacer(Modifier.height(8.dp))
                                    selfieUri?.let { uri ->
                                        AsyncImage(
                                            model = uri,
                                            contentDescription = "Selfie Absen",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(12.dp))
                                        )
                                        Spacer(Modifier.height(8.dp))
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { cameraPermLauncher.launch(Manifest.permission.CAMERA) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Text(" Kamera Selfie")
                                        }
                                        OutlinedButton(
                                            onClick = { galleryLauncher.launch("image/*") },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Dari Galeri") }
                                    }

                                    Spacer(Modifier.height(12.dp))
                                    Button(
                                        onClick = {
                                            val user = appState.currentUser ?: return@Button
                                            val lat = currentLat
                                            val lng = currentLng
                                            val uri = selfieUri
                                            if (lat == null || lng == null) {
                                                scope.launch { snackbar.showSnackbar("Lokasi GPS belum terdeteksi") }
                                                return@Button
                                            }
                                            if (uri == null) {
                                                scope.launch { snackbar.showSnackbar("Ambil foto selfie terlebih dahulu") }
                                                return@Button
                                            }
                                            scope.launch {
                                                isBusy = true
                                                try {
                                                    val uploaded = SupabaseStorageClient.uploadImageUri(context, uri, "absensi", user.id)
                                                    container.attendanceRepo.absenMasuk(user, shift.id, lat, lng, uploaded.fotoId)
                                                    selfieUri = null
                                                    snackbar.showSnackbar("Absen masuk berhasil!")
                                                    onShiftChanged()
                                                    loadStatus()
                                                } catch (e: Exception) {
                                                    snackbar.showSnackbar("Absen masuk ditolak: ${e.message}")
                                                } finally {
                                                    isBusy = false
                                                }
                                            }
                                        },
                                        enabled = !isBusy,
                                        colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Success),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().height(50.dp)
                                    ) {
                                        if (isBusy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                        else Text("Kirim Absen Masuk", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    }

                                    Spacer(Modifier.height(10.dp))
                                    OutlinedButton(
                                        onClick = onOpenIzin,
                                        border = BorderStroke(1.dp, KyfeinColors.WarningDark),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Ajukan Izin Terlambat / Tidak Masuk", color = KyfeinColors.WarningDeep)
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
