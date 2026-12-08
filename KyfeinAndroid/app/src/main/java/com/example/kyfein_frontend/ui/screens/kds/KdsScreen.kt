package com.example.kyfein_frontend.ui.screens.kds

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.data.model.CheckerTicketGroup
import com.example.kyfein_frontend.data.model.PrintableOrderData
import com.example.kyfein_frontend.ui.components.BillCheckerPreviewDialog
import com.example.kyfein_frontend.ui.theme.EmptyStateCard
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch

@Composable
fun KdsScreen(
    container: AppContainer,
    appState: AppUiState,
    initialArea: String = "kitchen"
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val lockedArea = if (!appState.isAdminOrOwner && appState.effectiveWorkArea in setOf("bar", "kitchen")) {
        appState.effectiveWorkArea
    } else null
    var selectedArea by remember(lockedArea, initialArea) { mutableStateOf(lockedArea ?: initialArea) }
    var statusTab by remember { mutableIntStateOf(0) } // 0 Menunggu, 1 Diproses, 2 Selesai, 3 Semua
    var busyTicketId by remember { mutableStateOf<String?>(null) }
    var printPreview by remember { mutableStateOf<PrintableOrderData?>(null) }

    val tickets by remember(selectedArea) { container.posRepo.observeKdsTickets(selectedArea) }
        .collectAsState(initial = emptyList())

    val menunggu = tickets.filter { it.statusChecker == "menunggu" }
    val diproses = tickets.filter { it.statusChecker == "diproses" }
    val selesai = tickets.filter { it.statusChecker == "selesai" }
    val displayed = when (statusTab) {
        0 -> menunggu
        1 -> diproses
        2 -> selesai
        else -> tickets
    }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header + Realtime Live Badge + Area Switcher for Admin
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    when (selectedArea) {
                        "bar" -> "Checker Bar (Minuman)"
                        "all" -> "Checker Semua Area"
                        else -> "Checker Kitchen (Makanan)"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Surface(
                    color = KyfeinColors.SuccessBadgeBg,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(Modifier.size(8.dp).background(KyfeinColors.Success, CircleShape))
                        Text("REALTIME LIVE", color = KyfeinColors.SuccessBadgeText, fontWeight = FontWeight.Bold, fontSize = 10.5.sp)
                    }
                }
            }

            if (appState.isAdminOrOwner) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = selectedArea == "kitchen", onClick = { selectedArea = "kitchen" }, label = { Text("Kitchen") })
                    FilterChip(selected = selectedArea == "bar", onClick = { selectedArea = "bar" }, label = { Text("Bar") })
                    FilterChip(selected = selectedArea == "all", onClick = { selectedArea = "all" }, label = { Text("Semua Area") })
                }
            }

            TabRow(selectedTabIndex = statusTab) {
                Tab(selected = statusTab == 0, onClick = { statusTab = 0 }, text = { Text("Menunggu (${menunggu.size})", fontSize = 11.sp) })
                Tab(selected = statusTab == 1, onClick = { statusTab = 1 }, text = { Text("Diproses (${diproses.size})", fontSize = 11.sp) })
                Tab(selected = statusTab == 2, onClick = { statusTab = 2 }, text = { Text("Selesai (${selesai.size})", fontSize = 11.sp) })
                Tab(selected = statusTab == 3, onClick = { statusTab = 3 }, text = { Text("Semua (${tickets.size})", fontSize = 11.sp) })
            }

            if (displayed.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyStateCard(
                        icon = Icons.Default.RestaurantMenu,
                        title = "Antrean Kosong",
                        subtitle = "Pesanan baru dari POS akan muncul secara realtime di sini."
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(displayed, key = { it.transaksiId }) { ticket ->
                        KdsTicketCard(
                            ticket = ticket,
                            showAreaBadge = selectedArea == "all",
                            isBusy = busyTicketId == ticket.transaksiId,
                            onPrintChecker = { printPreview = ticket.toPrintableData() },
                            onAdvanceStatus = { nextStatus ->
                                scope.launch {
                                    busyTicketId = ticket.transaksiId
                                    try {
                                        container.posRepo.updateCheckerGroupStatus(
                                            ticket.items.map { it.id },
                                            nextStatus
                                        )
                                    } catch (e: Exception) {
                                        snackbarHostState.showSnackbar("Gagal ubah status: ${e.message}")
                                    } finally {
                                        busyTicketId = null
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    printPreview?.let { data ->
        BillCheckerPreviewDialog(
            data = data,
            initialTab = 1,
            defaultKitchenOnly = selectedArea == "kitchen",
            onDismiss = { printPreview = null }
        )
    }
}

@Composable
private fun KdsTicketCard(
    ticket: CheckerTicketGroup,
    showAreaBadge: Boolean,
    isBusy: Boolean,
    onPrintChecker: () -> Unit,
    onAdvanceStatus: (String) -> Unit
) {
    val (borderColor, badgeBg, badgeFg, statusLabel) = when (ticket.statusChecker) {
        "diproses" -> Quad(KyfeinColors.InfoBlue, KyfeinColors.InfoBadgeBg, KyfeinColors.InfoBadgeText, "DIPROSES")
        "selesai" -> Quad(KyfeinColors.Success, KyfeinColors.SuccessBadgeBg, KyfeinColors.SuccessBadgeText, "SELESAI")
        else -> Quad(KyfeinColors.Warning, KyfeinColors.OrangeBadgeBg, KyfeinColors.OrangeBadgeText, "MENUNGGU")
    }

    KyfeinCard(borderColor = borderColor, contentPadding = 14) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(
                        if (ticket.nomorMeja.isNullOrBlank()) "TAKEAWAY / KASIR" else "MEJA ${ticket.nomorMeja.uppercase()}",
                        KyfeinColors.Primary,
                        Color.White
                    )
                    Text(ticket.nomorTransaksi, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${KyfeinFormat.dateTimeDisplay(ticket.waktuTransaksi)} · ${ticket.items.size} menu (${ticket.totalQty} porsi)",
                    fontSize = 11.5.sp,
                    color = KyfeinColors.TextMuted
                )
            }
            StatusBadge(statusLabel, badgeBg, badgeFg)
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        ticket.items.forEach { item ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusBadge("${item.qty}x", KyfeinColors.SurfaceTint, KyfeinColors.Primary)
                        Text(item.namaMenu, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    }
                    if (!item.catatan.isNullOrBlank()) {
                        Surface(
                            color = KyfeinColors.WarningBg,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, KyfeinColors.WarningBorder),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            Text(
                                "Note: ${item.catatan}",
                                color = KyfeinColors.WarningBadgeText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                if (showAreaBadge) {
                    StatusBadge(item.areaProduksi.uppercase(), KyfeinColors.SurfaceTint, KyfeinColors.TextMuted)
                }
            }
        }

        if (!ticket.catatanPesanan.isNullOrBlank()) {
            Surface(
                color = KyfeinColors.WarningBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, KyfeinColors.WarningBorder),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
            ) {
                Text(
                    "Note Pesanan: ${ticket.catatanPesanan}",
                    color = KyfeinColors.WarningBadgeText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = onPrintChecker) {
                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(" Cetak", fontSize = 12.sp)
            }
            when (ticket.statusChecker) {
                "menunggu" -> Button(
                    onClick = { onAdvanceStatus("diproses") },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.InfoBlue),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isBusy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    else {
                        Icon(Icons.Default.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Mulai Proses")
                    }
                }
                "diproses" -> Button(
                    onClick = { onAdvanceStatus("selesai") },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Success),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isBusy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    else {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Tandai Selesai")
                    }
                }
                else -> Text(
                    "Pesanan Selesai ✓",
                    color = KyfeinColors.SuccessDark,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
