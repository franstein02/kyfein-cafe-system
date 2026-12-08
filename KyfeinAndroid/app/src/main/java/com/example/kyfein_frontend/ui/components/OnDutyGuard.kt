package com.example.kyfein_frontend.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.viewmodel.AppUiState

@Composable
fun OnDutyGuard(
    appState: AppUiState,
    featureName: String,
    allowedAreas: Set<String> = emptySet(),
    onOpenAbsensi: () -> Unit,
    onOpenJadwal: () -> Unit,
    onRefreshStatus: () -> Unit,
    content: @Composable () -> Unit
) {
    val user = appState.currentUser
    if (user == null || user.isAdminOrOwner) {
        content()
        return
    }

    val shift = appState.activeShift
    val blockReason: BlockUi? = when {
        shift == null -> BlockUi(
            icon = Icons.Default.EventBusy,
            accent = Color(0xFF616161),
            title = "Sedang Off-Shift / Libur",
            message = "Fitur $featureName hanya tersedia saat Anda sedang bertugas (on-duty). Tidak ada jadwal shift aktif hari ini.",
            showAbsensiCta = false
        )
        !shift.sudahAbsenMasuk -> BlockUi(
            icon = Icons.Default.Fingerprint,
            accent = KyfeinColors.WarningDark,
            title = "Absen Masuk Diperlukan",
            message = "Jadwal Anda hari ini: ${shift.jadwal.displayShiftTitle} (${shift.jadwal.jamMulai.take(5)}–${shift.jadwal.jamSelesai.take(5)} · ${shift.jadwal.areaKerja.uppercase()}). Silakan lakukan Absen Masuk untuk membuka $featureName.",
            showAbsensiCta = true
        )
        shift.sudahAbsenPulang -> BlockUi(
            icon = Icons.Default.CheckCircleOutline,
            accent = KyfeinColors.Primary,
            title = "Shift Anda Sudah Selesai",
            message = "Anda sudah melakukan absen pulang untuk shift hari ini. Akses $featureName telah dikunci.",
            showAbsensiCta = false
        )
        allowedAreas.isNotEmpty() && shift.jadwal.areaKerja.lowercase() !in allowedAreas -> BlockUi(
            icon = Icons.Default.Block,
            accent = KyfeinColors.ErrorDark,
            title = "Area Kerja Tidak Sesuai",
            message = "Shift aktif Anda adalah area ${shift.jadwal.areaKerja.uppercase()}, sedangkan $featureName khusus area ${allowedAreas.joinToString(" / ") { it.uppercase() }}.",
            showAbsensiCta = false
        )
        else -> null
    }

    if (blockReason == null) {
        content()
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KyfeinColors.Background)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = KyfeinColors.Surface),
            border = BorderStroke(1.dp, KyfeinColors.Border)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(blockReason.accent.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(blockReason.icon, contentDescription = null, tint = blockReason.accent, modifier = Modifier.size(34.dp))
                }
                Text(
                    blockReason.title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = KyfeinColors.TextDark,
                    textAlign = TextAlign.Center
                )
                Text(
                    blockReason.message,
                    fontSize = 13.5.sp,
                    color = KyfeinColors.TextMuted,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                if (blockReason.showAbsensiCta) {
                    Button(
                        onClick = onOpenAbsensi,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Success)
                    ) {
                        Text("Buka Absensi Masuk", fontWeight = FontWeight.SemiBold)
                    }
                }
                OutlinedButton(
                    onClick = onOpenJadwal,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Lihat Jadwal Saya")
                }
                TextButton(onClick = onRefreshStatus) {
                    Text("Muat Ulang Status", color = KyfeinColors.Primary)
                }
            }
        }
    }
}

private data class BlockUi(
    val icon: ImageVector,
    val accent: Color,
    val title: String,
    val message: String,
    val showAbsensiCta: Boolean
)
