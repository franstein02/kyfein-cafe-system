package com.example.kyfein_frontend.ui.screens.dashboard

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.data.model.DashboardOverviewData
import com.example.kyfein_frontend.data.model.PendingApprovalItem
import com.example.kyfein_frontend.data.model.ShiftLaporanAktif
import com.example.kyfein_frontend.data.model.StokMenipisItem
import com.example.kyfein_frontend.ui.components.OnDutyGuard
import com.example.kyfein_frontend.ui.screens.ai.AiAssistantScreen
import com.example.kyfein_frontend.ui.screens.attendance.AdminAbsensiScreen
import com.example.kyfein_frontend.ui.screens.attendance.AdminJadwalScreen
import com.example.kyfein_frontend.ui.screens.attendance.KasirAbsensiScreen
import com.example.kyfein_frontend.ui.screens.attendance.KasirJadwalScreen
import com.example.kyfein_frontend.ui.screens.kds.KdsScreen
import com.example.kyfein_frontend.ui.screens.masterdata.MasterDataScreen
import com.example.kyfein_frontend.ui.screens.pos.PosScreen
import com.example.kyfein_frontend.ui.screens.pos.QrMejaScreen
import com.example.kyfein_frontend.ui.screens.pos.TransaksiScreen
import com.example.kyfein_frontend.ui.screens.reporting.PengeluaranInternalScreen
import com.example.kyfein_frontend.ui.screens.reporting.ReportingScreen
import com.example.kyfein_frontend.ui.screens.stok.CatatOpnameScreen
import com.example.kyfein_frontend.ui.screens.stok.StokGudangScreen
import com.example.kyfein_frontend.ui.screens.stok.StokOpnameHubScreen
import com.example.kyfein_frontend.ui.screens.web.WebViewScreen
import com.example.kyfein_frontend.ui.theme.KpiCard
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.ui.theme.StatusBadge
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import com.google.firebase.inappmessaging.FirebaseInAppMessaging
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.max

data class NavItem(
    val id: String,
    val label: String,
    val requiresOnDuty: Boolean = false
)

data class NavGroup(
    val title: String,
    val items: List<NavItem>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardShell(
    container: AppContainer,
    appState: AppUiState,
    onRefreshShift: () -> Unit,
    onOpenNotifications: () -> Unit,
    onLogout: () -> Unit
) {
    val user = appState.currentUser ?: return
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbar = remember { SnackbarHostState() }

    var activeRoute by remember { mutableStateOf("dashboard") }
    var webViewMeja by remember { mutableStateOf("01") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var pendingApprovalsCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(user.id) {
        try {
            FirebaseInAppMessaging.getInstance().triggerEvent("dashboard_opened")
        } catch (_: Exception) {}
    }

    val navGroups = remember(user.role, appState.effectiveWorkArea) {
        if (user.isAdminOrOwner) {
            listOf(
                NavGroup("Utama", listOf(NavItem("dashboard", "Dashboard"))),
                NavGroup(
                    "Kasir & Pesanan",
                    listOf(
                        NavItem("pos", "Kasir POS"),
                        NavItem("transaksi", "Riwayat Transaksi"),
                        NavItem("kds_kitchen", "Checker Kitchen"),
                        NavItem("qr_meja", "QR Menu Meja")
                    )
                ),
                NavGroup(
                    "Master Data",
                    listOf(
                        NavItem("md_menu", "Menu & Resep POS"),
                        NavItem("md_kategori", "Kategori Menu"),
                        NavItem("md_bahan", "Master Bahan Baku"),
                        NavItem("md_karyawan", "Kelola Karyawan")
                    )
                ),
                NavGroup(
                    "Stok & Opname",
                    listOf(
                        NavItem("stok_gudang", "Stok Gudang & Mutasi"),
                        NavItem("opname_awal", "Opname Awal Shift"),
                        NavItem("opname_akhir", "Opname Akhir Shift"),
                        NavItem("rekap_stok", "Rekap Stok Harian"),
                        NavItem("audit_bom", "Audit Pemakaian BOM")
                    )
                ),
                NavGroup(
                    "Jadwal & Absensi",
                    listOf(
                        NavItem("admin_jadwal", "Atur Jadwal Shift"),
                        NavItem("admin_template", "Template Shift"),
                        NavItem("admin_approval", "Approval Izin & Off"),
                        NavItem("admin_absensi", "Monitoring Absensi"),
                        NavItem("admin_gps", "Titik & Radius GPS")
                    )
                ),
                NavGroup(
                    "Laporan & Biaya",
                    listOf(
                        NavItem("rep_laba_rugi", "Laba Rugi & Penjualan"),
                        NavItem("rep_stok", "Laporan Stok & Opname"),
                        NavItem("rep_absensi", "Laporan Absensi"),
                        NavItem("rep_hpp", "HPP & Margin Menu"),
                        NavItem("rep_pengeluaran", "Catat Pengeluaran"),
                        NavItem("pengeluaran_internal", "Pengeluaran Internal"),
                        NavItem("rep_kategori", "Kategori Biaya")
                    )
                ),
                NavGroup(
                    "AI, Web & Keamanan",
                    listOf(
                        NavItem("ai_gemini", "Asisten Gemini AI (LLM)"),
                        NavItem("ai_tflite", "Prediksi Stok (TFLite)"),
                        NavItem("webview_order", "Web Order Meja (WebView)"),
                        NavItem("ai_security", "AES-256 & In-App Msg")
                    )
                )
            )
        } else {
            val area = appState.effectiveWorkArea
            val groups = mutableListOf(NavGroup("Utama", listOf(NavItem("dashboard", "Dashboard"))))
            when (area) {
                "kasir" -> {
                    groups += NavGroup(
                        "Kasir & Transaksi",
                        listOf(
                            NavItem("pos", "Kasir POS", requiresOnDuty = true),
                            NavItem("transaksi", "Riwayat Transaksi", requiresOnDuty = true),
                            NavItem("kds_kitchen", "Checker Kitchen", requiresOnDuty = true),
                            NavItem("qr_meja", "QR Menu Meja", requiresOnDuty = true)
                        )
                    )
                    groups += NavGroup(
                        "Stok Gudang",
                        listOf(
                            NavItem("stok_gudang", "Ambil Barang Gudang", requiresOnDuty = true),
                            NavItem("rekap_stok", "Rekap Stok Harian", requiresOnDuty = true)
                        )
                    )
                }
                "kitchen" -> {
                    groups += NavGroup("Produksi", listOf(NavItem("kds_kitchen", "Checker Kitchen", requiresOnDuty = true)))
                    groups += NavGroup(
                        "Stok & Opname Kitchen",
                        listOf(
                            NavItem("stok_gudang", "Ambil Barang Gudang", requiresOnDuty = true),
                            NavItem("opname_awal", "Opname Awal Shift", requiresOnDuty = true),
                            NavItem("opname_akhir", "Opname Akhir Shift", requiresOnDuty = true),
                            NavItem("rekap_stok", "Rekap Stok Harian", requiresOnDuty = true)
                        )
                    )
                }
                else -> { // bar
                    groups += NavGroup("Produksi", listOf(NavItem("kds_bar", "Checker Bar", requiresOnDuty = true)))
                    groups += NavGroup(
                        "Stok & Opname Bar",
                        listOf(
                            NavItem("stok_gudang", "Ambil Barang Gudang", requiresOnDuty = true),
                            NavItem("opname_awal", "Opname Awal Shift", requiresOnDuty = true),
                            NavItem("opname_akhir", "Opname Akhir Shift", requiresOnDuty = true),
                            NavItem("rekap_stok", "Rekap Stok Harian", requiresOnDuty = true)
                        )
                    )
                }
            }
            groups += NavGroup("Konsumsi Internal", listOf(NavItem("pengeluaran_internal", "Pengeluaran Internal", requiresOnDuty = true)))
            groups += NavGroup(
                "Jadwal & Absensi",
                listOf(
                    NavItem("kasir_jadwal", "Jadwal Kerja Saya"),
                    NavItem("kasir_izin", "Pengajuan Izin & Off"),
                    NavItem("kasir_absensi", "Absensi Masuk & Pulang")
                )
            )
            groups += NavGroup(
                "AI, Web & Keamanan",
                listOf(
                    NavItem("webview_order", "Web Order Meja (WebView)"),
                    NavItem("ai_tflite", "Prediksi Stok (TFLite)"),
                    NavItem("ai_security", "AES-256 & In-App Msg")
                )
            )
            groups
        }
    }

    val activeLabel = navGroups.flatMap { it.items }.firstOrNull { it.id == activeRoute }?.label ?: "Dashboard"

    fun navigateTo(route: String, requiresOnDuty: Boolean = false) {
        if (requiresOnDuty && !appState.isOnDuty) {
            scope.launch {
                drawerState.close()
                snackbar.showSnackbar(appState.offDutyReason)
            }
            return
        }
        activeRoute = route
        scope.launch { drawerState.close() }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(290.dp)) {
                // Forest Green Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(KyfeinColors.Primary)
                        .padding(20.dp)
                ) {
                    Box(
                        modifier = Modifier.size(48.dp).background(KyfeinColors.Secondary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            user.nama.take(1).uppercase(),
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(user.nama, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(4.dp))
                    StatusBadge(user.roleBadge, KyfeinColors.Secondary.copy(alpha = 0.25f), KyfeinColors.Accent)
                }

                // Scrollable Accordion Menu
                var expandedGroups by remember { mutableStateOf(navGroups.map { it.title }.toSet()) }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 8.dp)
                ) {
                    navGroups.forEach { group ->
                        val isOpen = group.title in expandedGroups
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedGroups = if (isOpen) expandedGroups - group.title else expandedGroups + group.title
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(group.title.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = KyfeinColors.TextMuted)
                            Icon(if (isOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = KyfeinColors.TextMuted, modifier = Modifier.size(18.dp))
                        }
                        if (isOpen) {
                            group.items.forEach { item ->
                                val selected = activeRoute == item.id
                                val locked = item.requiresOnDuty && !appState.isOnDuty
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 2.dp)
                                        .background(
                                            if (selected) KyfeinColors.Primary.copy(alpha = 0.12f) else Color.Transparent,
                                            RoundedCornerShape(10.dp)
                                        )
                                        .clickable { navigateTo(item.id, item.requiresOnDuty) }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        item.label,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = when {
                                            locked -> KyfeinColors.TextMuted
                                            selected -> KyfeinColors.Primary
                                            else -> KyfeinColors.TextDark
                                        }
                                    )
                                    if (locked) {
                                        Icon(Icons.Default.Lock, contentDescription = "Terkunci", tint = KyfeinColors.TextMuted, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onLogout() }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.Logout, contentDescription = null, tint = KyfeinColors.ErrorDark)
                    Text("Keluar Akun (Logout)", color = KyfeinColors.ErrorDark, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    ) {
        Scaffold(
            containerColor = KyfeinColors.Background,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(activeLabel, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
                            Text("${user.nama} · ${user.roleBadge}", fontSize = 11.sp, color = Color.White.copy(alpha = 0.78f))
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu", tint = Color.White)
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            refreshTick++
                            onRefreshShift()
                        }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
                        }
                        IconButton(onClick = onOpenNotifications) {
                            Box {
                                Icon(Icons.Default.Notifications, contentDescription = "Notifikasi", tint = Color.White)
                                if (appState.hasUnreadNotifications || (user.isAdminOrOwner && pendingApprovalsCount > 0)) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .background(KyfeinColors.Error, CircleShape)
                                            .align(Alignment.TopEnd)
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = KyfeinColors.Primary)
                )
            }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                when (activeRoute) {
                    "dashboard" -> DashboardHomeContent(
                        container = container,
                        appState = appState,
                        refreshTick = refreshTick,
                        onPendingCountChanged = { pendingApprovalsCount = it },
                        onNavigate = { route, reqDuty -> navigateTo(route, reqDuty) }
                    )
                    "pos" -> OnDutyGuard(
                        appState = appState,
                        featureName = "Kasir POS",
                        allowedAreas = setOf("kasir"),
                        onOpenAbsensi = { navigateTo("kasir_absensi") },
                        onOpenJadwal = { navigateTo("kasir_jadwal") },
                        onRefreshStatus = onRefreshShift
                    ) {
                        PosScreen(container, appState, refreshTick, onOpenQrMeja = { navigateTo("qr_meja") })
                    }
                    "transaksi" -> OnDutyGuard(
                        appState = appState,
                        featureName = "Riwayat Transaksi",
                        onOpenAbsensi = { navigateTo("kasir_absensi") },
                        onOpenJadwal = { navigateTo("kasir_jadwal") },
                        onRefreshStatus = onRefreshShift
                    ) {
                        TransaksiScreen(container, appState, refreshTick)
                    }
                    "qr_meja" -> QrMejaScreen(
                        container = container,
                        onPreviewWebOrder = { meja ->
                            webViewMeja = meja
                            navigateTo("webview_order")
                        }
                    )
                    "kds_kitchen" -> OnDutyGuard(
                        appState = appState,
                        featureName = "Checker Kitchen",
                        onOpenAbsensi = { navigateTo("kasir_absensi") },
                        onOpenJadwal = { navigateTo("kasir_jadwal") },
                        onRefreshStatus = onRefreshShift
                    ) {
                        KdsScreen(container, appState, initialArea = "kitchen")
                    }
                    "kds_bar" -> OnDutyGuard(
                        appState = appState,
                        featureName = "Checker Bar",
                        onOpenAbsensi = { navigateTo("kasir_absensi") },
                        onOpenJadwal = { navigateTo("kasir_jadwal") },
                        onRefreshStatus = onRefreshShift
                    ) {
                        KdsScreen(container, appState, initialArea = "bar")
                    }
                    "md_menu" -> MasterDataScreen(container, appState, 0, refreshTick)
                    "md_kategori" -> MasterDataScreen(container, appState, 1, refreshTick)
                    "md_bahan" -> MasterDataScreen(container, appState, 2, refreshTick)
                    "md_karyawan" -> MasterDataScreen(container, appState, 3, refreshTick)
                    "stok_gudang" -> OnDutyGuard(
                        appState = appState,
                        featureName = "Stok Gudang",
                        onOpenAbsensi = { navigateTo("kasir_absensi") },
                        onOpenJadwal = { navigateTo("kasir_jadwal") },
                        onRefreshStatus = onRefreshShift
                    ) {
                        StokGudangScreen(container, appState, refreshTick)
                    }
                    "opname_awal" -> OnDutyGuard(
                        appState = appState,
                        featureName = "Opname Awal Shift",
                        allowedAreas = setOf("bar", "kitchen"),
                        onOpenAbsensi = { navigateTo("kasir_absensi") },
                        onOpenJadwal = { navigateTo("kasir_jadwal") },
                        onRefreshStatus = onRefreshShift
                    ) {
                        CatatOpnameScreen(container, appState, 0, refreshTick, onShiftChanged = onRefreshShift, onOpenRekapHub = { navigateTo("rekap_stok") })
                    }
                    "opname_akhir" -> OnDutyGuard(
                        appState = appState,
                        featureName = "Opname Akhir Shift",
                        allowedAreas = setOf("bar", "kitchen"),
                        onOpenAbsensi = { navigateTo("kasir_absensi") },
                        onOpenJadwal = { navigateTo("kasir_jadwal") },
                        onRefreshStatus = onRefreshShift
                    ) {
                        CatatOpnameScreen(container, appState, 1, refreshTick, onShiftChanged = onRefreshShift, onOpenRekapHub = { navigateTo("rekap_stok") })
                    }
                    "rekap_stok" -> OnDutyGuard(
                        appState = appState,
                        featureName = "Rekap Stok Harian",
                        onOpenAbsensi = { navigateTo("kasir_absensi") },
                        onOpenJadwal = { navigateTo("kasir_jadwal") },
                        onRefreshStatus = onRefreshShift
                    ) {
                        StokOpnameHubScreen(container, 0, refreshTick)
                    }
                    "audit_bom" -> StokOpnameHubScreen(container, 1, refreshTick)
                    "admin_jadwal" -> AdminJadwalScreen(container, appState, 0, refreshTick)
                    "admin_approval" -> AdminJadwalScreen(container, appState, 1, refreshTick)
                    "admin_template" -> AdminJadwalScreen(container, appState, 2, refreshTick)
                    "admin_gps" -> AdminAbsensiScreen(container, appState, 0, refreshTick)
                    "admin_absensi" -> AdminAbsensiScreen(container, appState, 1, refreshTick)
                    "kasir_jadwal" -> KasirJadwalScreen(container, appState, 0, refreshTick)
                    "kasir_izin" -> KasirJadwalScreen(container, appState, 1, refreshTick)
                    "kasir_absensi" -> KasirAbsensiScreen(container, appState, refreshTick, onShiftChanged = onRefreshShift, onOpenIzin = { navigateTo("kasir_izin") })
                    "rep_laba_rugi" -> ReportingScreen(container, appState, 0, refreshTick)
                    "rep_stok" -> ReportingScreen(container, appState, 1, refreshTick)
                    "rep_absensi" -> ReportingScreen(container, appState, 2, refreshTick)
                    "rep_pengeluaran" -> ReportingScreen(container, appState, 3, refreshTick)
                    "rep_kategori" -> ReportingScreen(container, appState, 4, refreshTick)
                    "rep_hpp" -> ReportingScreen(container, appState, 5, refreshTick)
                    "pengeluaran_internal" -> OnDutyGuard(
                        appState = appState,
                        featureName = "Pengeluaran Internal",
                        onOpenAbsensi = { navigateTo("kasir_absensi") },
                        onOpenJadwal = { navigateTo("kasir_jadwal") },
                        onRefreshStatus = onRefreshShift
                    ) {
                        PengeluaranInternalScreen(container, appState, refreshTick)
                    }
                    "ai_gemini" -> AiAssistantScreen(container, initialTab = 0)
                    "ai_tflite" -> AiAssistantScreen(container, initialTab = 1)
                    "ai_security" -> AiAssistantScreen(container, initialTab = 2)
                    "webview_order" -> WebViewScreen(container, initialMeja = webViewMeja)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DashboardHomeContent(
    container: AppContainer,
    appState: AppUiState,
    refreshTick: Int,
    onPendingCountChanged: (Int) -> Unit,
    onNavigate: (String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val user = appState.currentUser ?: return

    val greeting = remember {
        val h = LocalTime.now().hour
        when {
            h < 11 -> "Selamat Pagi"
            h < 15 -> "Selamat Siang"
            h < 18 -> "Selamat Sore"
            else -> "Selamat Malam"
        }
    }

    if (user.isAdminOrOwner) {
        var preset by remember { mutableStateOf("hari_ini") }
        var chartMode by remember { mutableStateOf("auto") } // auto | jam
        var chartMetric by remember { mutableStateOf("keduanya") } // keduanya | penjualan | profit
        var behaviorFilter by remember { mutableStateOf("semua") }
        var customStart by remember { mutableStateOf<LocalDate?>(null) }
        var customEnd by remember { mutableStateOf<LocalDate?>(null) }

        var isLoading by remember { mutableStateOf(true) }
        var overview by remember { mutableStateOf(DashboardOverviewData()) }
        var approvals by remember { mutableStateOf<List<PendingApprovalItem>>(emptyList()) }
        var lowStock by remember { mutableStateOf<List<StokMenipisItem>>(emptyList()) }
        var showCreateAdminDialog by remember { mutableStateOf(false) }

        fun loadAdmin() {
            scope.launch {
                isLoading = true
                try {
                    overview = container.reportingRepo.getDashboardOverview(preset, customStart, customEnd, chartMode)
                    approvals = container.attendanceRepo.getPendingApprovals()
                    onPendingCountChanged(approvals.size)
                    lowStock = container.masterDataRepo.getStokMenipis()
                } catch (_: Exception) {
                } finally {
                    isLoading = false
                }
            }
        }

        LaunchedEffect(preset, chartMode, customStart, customEnd, refreshTick) { loadAdmin() }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(greeting, fontSize = 13.sp, color = KyfeinColors.TextMuted)
                Text(user.nama, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = KyfeinColors.Primary)
            }

            // Period filter bar
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("hari_ini" to "Hari Ini", "7_hari" to "7 Hari", "30_hari" to "30 Hari", "bulan_ini" to "Bulan Ini").forEach { (k, l) ->
                        FilterChip(selected = preset == k, onClick = { preset = k }, label = { Text(l, fontSize = 12.sp) })
                    }
                    OutlinedButton(
                        onClick = {
                            val now = LocalDate.now()
                            DatePickerDialog(context, { _, y, m, d ->
                                customStart = LocalDate.of(y, m + 1, d)
                                customEnd = now
                                preset = "custom"
                            }, now.year, now.monthValue - 1, now.dayOfMonth).show()
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text("Rentang", fontSize = 12.sp) }
                }
                if (isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), color = KyfeinColors.Primary)
            }

            // 4 KPI Cards (2x2 Grid)
            item {
                val deltaText = overview.perubahanPenjualanPersen?.let { "${if (it >= 0) "+" else ""}$it%" }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(
                        title = "Total Penjualan",
                        value = KyfeinFormat.rupiah(overview.totalPenjualan),
                        subtitle = "Cash ${KyfeinFormat.compactRupiah(overview.totalCash)} · QRIS ${KyfeinFormat.compactRupiah(overview.totalQris)}",
                        icon = Icons.Default.TrendingUp,
                        iconTint = KyfeinColors.Success,
                        badgeText = deltaText,
                        modifier = Modifier.weight(1f)
                    )
                    KpiCard(
                        title = "Keuntungan Bersih",
                        value = KyfeinFormat.rupiah(overview.netProfit),
                        subtitle = "Setelah HPP & operasional",
                        icon = Icons.Default.Savings,
                        iconTint = KyfeinColors.Info,
                        badgeText = "Margin ${overview.marginProfitPersen}%",
                        valueColor = if (overview.netProfit >= 0) KyfeinColors.SuccessDark else KyfeinColors.ErrorDark,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(
                        title = "HPP & Biaya Ops",
                        value = KyfeinFormat.rupiah(overview.totalHpp + overview.totalPengeluaran),
                        subtitle = "HPP ${KyfeinFormat.compactRupiah(overview.totalHpp)} · Ops ${KyfeinFormat.compactRupiah(overview.totalPengeluaran)}",
                        icon = Icons.Default.ReceiptLong,
                        iconTint = KyfeinColors.WarningDark,
                        modifier = Modifier.weight(1f)
                    )
                    KpiCard(
                        title = "Transaksi Selesai",
                        value = "${overview.jumlahTransaksi}",
                        subtitle = "Rata-rata ${KyfeinFormat.rupiah(overview.rataRataTransaksi)}/trx",
                        icon = Icons.Default.PointOfSale,
                        iconTint = KyfeinColors.Primary,
                        badgeText = if (overview.jumlahTransaksiDibatalkan > 0) "${overview.jumlahTransaksiDibatalkan} batal" else null,
                        badgeBg = KyfeinColors.ErrorBadgeBg,
                        badgeFg = KyfeinColors.ErrorBadgeText,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Cashflow & Stock Asset Card
            item {
                KyfeinCard(contentPadding = 14) {
                    Text("Arus Kas Riil & Nilai Aset Stok", fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Pengeluaran Kas", fontSize = 10.5.sp, color = KyfeinColors.TextMuted)
                            Text(KyfeinFormat.compactRupiah(overview.totalPengeluaranKas), fontWeight = FontWeight.Bold, color = KyfeinColors.WarningDeep)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Arus Kas Bersih", fontSize = 10.5.sp, color = KyfeinColors.TextMuted)
                            Text(
                                KyfeinFormat.compactRupiah(overview.arusKasBersih),
                                fontWeight = FontWeight.Bold,
                                color = if (overview.arusKasBersih >= 0) KyfeinColors.SuccessDark else KyfeinColors.ErrorDark
                            )
                        }
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text("Aset Stok", fontSize = 10.5.sp, color = KyfeinColors.TextMuted)
                            Text(KyfeinFormat.compactRupiah(overview.nilaiAsetStokSaatIni), fontWeight = FontWeight.Bold, color = KyfeinColors.Primary)
                        }
                    }
                }
            }

            // Interactive Sales & Profit Bar Chart
            item {
                AdminSalesChartCard(
                    overview = overview,
                    preset = preset,
                    chartMode = chartMode,
                    chartMetric = chartMetric,
                    onToggleChartMode = { chartMode = if (chartMode == "jam") "auto" else "jam" },
                    onMetricChange = { chartMetric = it }
                )
            }

            // Pending Approvals
            item {
                KyfeinCard(contentPadding = 14) {
                    Text("Approval Menunggu (${approvals.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(8.dp))
                    if (approvals.isEmpty()) {
                        Text("Tidak ada pengajuan menunggu persetujuan ✓", fontSize = 12.5.sp, color = KyfeinColors.SuccessDark)
                    } else {
                        approvals.take(6).forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("${item.subtitle} · ${item.alasan}", fontSize = 11.5.sp, color = KyfeinColors.TextMuted)
                                }
                                Row {
                                    if (item.type != "request_off") {
                                        IconButton(onClick = {
                                            scope.launch {
                                                try {
                                                    when (item.type) {
                                                        "swap_shift" -> container.attendanceRepo.approvalTukarShift(item.id, user, "disetujui")
                                                        "izin_telat" -> container.attendanceRepo.approvalIzin("izin_telat", item.id, user, "disetujui")
                                                        "izin_tidak_masuk" -> container.attendanceRepo.approvalIzin("izin_tidak_masuk", item.id, user, "disetujui")
                                                    }
                                                    loadAdmin()
                                                } catch (_: Exception) {}
                                            }
                                        }) { Icon(Icons.Default.Check, contentDescription = "Setujui", tint = KyfeinColors.Success) }
                                    }
                                    IconButton(onClick = {
                                        scope.launch {
                                            try {
                                                when (item.type) {
                                                    "swap_shift" -> container.attendanceRepo.approvalTukarShift(item.id, user, "ditolak")
                                                    "izin_telat" -> container.attendanceRepo.approvalIzin("izin_telat", item.id, user, "ditolak")
                                                    "izin_tidak_masuk" -> container.attendanceRepo.approvalIzin("izin_tidak_masuk", item.id, user, "ditolak")
                                                    "request_off" -> container.attendanceRepo.deleteRequestOff(item.id)
                                                }
                                                loadAdmin()
                                            } catch (_: Exception) {}
                                        }
                                    }) { Icon(Icons.Default.Close, contentDescription = "Tolak", tint = KyfeinColors.ErrorDark) }
                                }
                            }
                        }
                    }
                }
            }

            // Low Stock Alert
            item {
                KyfeinCard(contentPadding = 14) {
                    Text("Stok Menipis (${lowStock.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(6.dp))
                    if (lowStock.isEmpty()) {
                        Text("Semua stok bahan aman ✓", fontSize = 12.5.sp, color = KyfeinColors.SuccessDark)
                    } else {
                        lowStock.take(8).forEach { m ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(m.nama, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                StatusBadge(
                                    "${KyfeinFormat.angka(m.totalStok)} / min ${KyfeinFormat.angka(m.stokMinimumKecil)} ${m.satuan}",
                                    KyfeinColors.ErrorBadgeBg,
                                    KyfeinColors.ErrorBadgeText
                                )
                            }
                        }
                    }
                }
            }

            // Quick Hub: AI (Gemini & TFLite), WebView & AES Security
            item {
                KyfeinCard(contentPadding = 14) {
                    Text("Pintasan AI, WebView & Keamanan", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onNavigate("ai_gemini", false) },
                            colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Gemini AI", fontSize = 12.sp)
                        }
                        Button(
                            onClick = { onNavigate("ai_tflite", false) },
                            colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Secondary),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Prediksi TFLite", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { onNavigate("webview_order", false) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Web Order", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { onNavigate("ai_security", false) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" AES & FIAM", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Employee Behavior Card
            item {
                KyfeinCard(contentPadding = 14) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Kedisiplinan Karyawan", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        StatusBadge(
                            "Tepat Waktu ${overview.tingkatKetepatanTimPersen}%",
                            if (overview.tingkatKetepatanTimPersen >= 85) KyfeinColors.SuccessBadgeBg else KyfeinColors.WarningBadgeBg,
                            if (overview.tingkatKetepatanTimPersen >= 85) KyfeinColors.SuccessBadgeText else KyfeinColors.WarningBadgeText
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("semua" to "Semua", "perlu_perhatian" to "Perlu Perhatian", "waspada" to "Waspada", "disiplin" to "Disiplin").forEach { (k, l) ->
                            FilterChip(selected = behaviorFilter == k, onClick = { behaviorFilter = k }, label = { Text(l, fontSize = 11.sp) })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val emps = overview.perilakuKaryawan.filter { behaviorFilter == "semua" || it.kategoriPerilaku == behaviorFilter }
                    if (emps.isEmpty()) {
                        Text("Tidak ada karyawan pada kategori ini.", fontSize = 12.sp, color = KyfeinColors.TextMuted)
                    } else {
                        emps.take(8).forEach { emp ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${emp.nama} (${emp.divisi.uppercase()})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(emp.ringkasanPerilaku, fontSize = 11.sp, color = KyfeinColors.TextMuted)
                                }
                                StatusBadge("Hadir ${emp.totalHadir}/${emp.totalShiftTerjadwal}", KyfeinColors.SurfaceTint, KyfeinColors.Primary)
                            }
                        }
                    }
                }
            }

            // Owner Role Management Card
            if (user.isOwner) {
                item {
                    KyfeinCard(contentPadding = 14) {
                        Text("Manajemen Role (Owner)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { showCreateAdminDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Buat Akun Admin Baru") }
                    }
                }
            }
        }

        if (showCreateAdminDialog) {
            var nama by remember { mutableStateOf("") }
            var email by remember { mutableStateOf("") }
            var pass by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showCreateAdminDialog = false },
                title = { Text("Buat Akun Admin", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = nama, onValueChange = { nama = it }, label = { Text("Nama Admin") }, singleLine = true)
                        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true)
                        OutlinedTextField(value = pass, onValueChange = { pass = it }, label = { Text("Password (Min 8)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    }
                },
                dismissButton = { TextButton(onClick = { showCreateAdminDialog = false }) { Text("Batal") } },
                confirmButton = {
                    Button(onClick = {
                        scope.launch {
                            try {
                                container.masterDataRepo.createKaryawan(nama, email, null, null, pass, role = "admin")
                                showCreateAdminDialog = false
                            } catch (_: Exception) {}
                        }
                    }, colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)) { Text("Buat") }
                }
            )
        }
    } else {
        // ── KARYAWAN HOME SCREEN ────────────────────────────────────────────
        var shiftLaporan by remember { mutableStateOf(ShiftLaporanAktif()) }
        LaunchedEffect(appState.activeShift, refreshTick) {
            if (appState.isOnDuty && appState.effectiveWorkArea == "kasir") {
                try { shiftLaporan = container.posRepo.getShiftLaporanAktif(user, appState.activeShift) } catch (_: Exception) {}
            }
        }

        val shift = appState.activeShift
        val area = appState.effectiveWorkArea

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(greeting, fontSize = 13.sp, color = KyfeinColors.TextMuted)
                Text(user.nama, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = KyfeinColors.Primary)
            }

            // Shift Card
            item {
                if (shift == null) {
                    KyfeinCard(contentPadding = 16) {
                        Text("Off-Shift / Tidak Ada Jadwal Hari Ini", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Cek halaman Jadwal Kerja Saya untuk melihat jadwal mendatang.", fontSize = 12.5.sp, color = KyfeinColors.TextMuted)
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .background(Brush.horizontalGradient(listOf(KyfeinColors.ShiftBrown, KyfeinColors.Primary)))
                                .padding(18.dp)
                        ) {
                            StatusBadge(
                                when {
                                    shift.sudahAbsenPulang -> "Shift Selesai"
                                    shift.sudahAbsenMasuk -> "On-Duty · Sudah Absen"
                                    else -> "Belum Absen Masuk"
                                },
                                Color.White.copy(alpha = 0.2f),
                                Color.White
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(shift.jadwal.displayShiftTitle.uppercase(), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                            Text(
                                "${KyfeinFormat.dateDisplay(shift.jadwal.tanggal)} · ${shift.jadwal.jamMulai.take(5)} – ${shift.jadwal.jamSelesai.take(5)} · Area ${shift.jadwal.areaKerja.uppercase()}",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }
            }

            if (!appState.isOnDuty) {
                item {
                    Surface(color = KyfeinColors.WarningBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, KyfeinColors.WarningBorder), modifier = Modifier.fillMaxWidth()) {
                        Text(appState.offDutyReason, color = KyfeinColors.WarningBadgeText, fontSize = 12.5.sp, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            // Quick Actions
            item {
                Text("Aksi Cepat", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onNavigate("kasir_absensi", false) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (shift?.sudahAbsenMasuk == true && !shift.sudahAbsenPulang) KyfeinColors.ErrorDark else KyfeinColors.Success
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (shift?.sudahAbsenMasuk == true && !shift.sudahAbsenPulang) "Absen Pulang" else "Absen Masuk")
                    }
                    if (area == "kasir") {
                        Button(
                            onClick = { onNavigate("pos", true) },
                            colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Buka POS") }
                    } else {
                        Button(
                            onClick = {
                                val opRoute = if (shift?.opnameAwalSubmit == true) "opname_akhir" else "opname_awal"
                                onNavigate(opRoute, true)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.WarningDark),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text(if (shift?.opnameAwalSubmit == true) "Opname Akhir Shift" else "Opname Awal Shift") }
                        Button(
                            onClick = { onNavigate(if (area == "bar") "kds_bar" else "kds_kitchen", true) },
                            colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Info),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Buka Checker ${area.uppercase()}") }
                    }
                    OutlinedButton(onClick = { onNavigate("kasir_jadwal", false) }, shape = RoundedCornerShape(12.dp)) {
                        Text("Jadwal Saya")
                    }
                }
            }

            // Area Specific Workspace Card
            item {
                if (area == "kasir") {
                    KyfeinCard(contentPadding = 14) {
                        Text("Laporan Shift Aktif", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(Modifier.height(6.dp))
                        if (!appState.isOnDuty) {
                            Text("Lakukan Absen Masuk untuk melihat ringkasan transaksi shift Anda.", fontSize = 12.5.sp, color = KyfeinColors.TextMuted)
                        } else {
                            Text(KyfeinFormat.rupiah(shiftLaporan.totalPenjualan), fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = KyfeinColors.Primary)
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Order: ${shiftLaporan.totalTransaksi}x", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                Text("Cash: ${KyfeinFormat.compactRupiah(shiftLaporan.totalCash)}", fontSize = 12.5.sp)
                                Text("QRIS/Debit: ${KyfeinFormat.compactRupiah(shiftLaporan.totalQris + shiftLaporan.totalDebit)}", fontSize = 12.5.sp)
                            }
                        }
                    }
                } else {
                    KyfeinCard(contentPadding = 14) {
                        Text("Ruang Kerja ${area.uppercase()}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onNavigate(if (area == "bar") "kds_bar" else "kds_kitchen", true) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Checker Pesanan ${area.uppercase()}")
                            }
                            OutlinedButton(onClick = { onNavigate("stok_gudang", true) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Ambil Barang Gudang")
                            }
                            OutlinedButton(onClick = { onNavigate("pengeluaran_internal", true) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Catat Pengeluaran Internal")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminSalesChartCard(
    overview: DashboardOverviewData,
    preset: String,
    chartMode: String,
    chartMetric: String,
    onToggleChartMode: () -> Unit,
    onMetricChange: (String) -> Unit
) {
    val points = overview.grafikPenjualan
    var selectedIdx by remember(points) {
        mutableIntStateOf(points.indexOfLast { it.totalPenjualan > 0 }.takeIf { it >= 0 } ?: points.lastIndex.coerceAtLeast(0))
    }

    KyfeinCard(contentPadding = 14) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Grafik Penjualan & Profit", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "${when (overview.chartGranularity) { "jam" -> "Per Jam"; "bulan" -> "Per Bulan"; else -> "Per Hari" }} (${overview.chartStartDate} – ${overview.chartEndDate})",
                    fontSize = 11.5.sp,
                    color = KyfeinColors.TextMuted
                )
            }
            if (preset == "hari_ini") {
                OutlinedButton(onClick = onToggleChartMode, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                    Text(if (chartMode == "jam") "Lihat 7 Hari" else "Per Jam", fontSize = 11.sp)
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("keduanya" to "Semua", "penjualan" to "Penjualan", "profit" to "Profit").forEach { (k, l) ->
                FilterChip(selected = chartMetric == k, onClick = { onMetricChange(k) }, label = { Text(l, fontSize = 11.sp) })
            }
        }

        points.getOrNull(selectedIdx)?.let { sel ->
            Surface(color = KyfeinColors.SurfaceTint, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(
                    "${sel.label} · Penjualan ${KyfeinFormat.rupiah(sel.totalPenjualan)} · Profit ${KyfeinFormat.rupiah(sel.netProfit)} · ${sel.jumlahTransaksi} trx",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = KyfeinColors.Primary,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }

        if (points.isEmpty()) {
            Text("Belum ada data grafik.", fontSize = 12.sp, color = KyfeinColors.TextMuted)
        } else {
            val maxAbs = max(
                1.0,
                points.maxOf { max(abs(it.totalPenjualan), abs(it.netProfit)) }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                points.forEachIndexed { idx, pt ->
                    val isSelected = idx == selectedIdx
                    Column(
                        modifier = Modifier
                            .width(38.dp)
                            .fillMaxHeight()
                            .clickable { selectedIdx = idx },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            val h = size.height
                            val w = size.width
                            val barW = if (chartMetric == "keduanya") w * 0.38f else w * 0.6f
                            if (chartMetric == "keduanya" || chartMetric == "penjualan") {
                                val bh = ((pt.totalPenjualan.coerceAtLeast(0.0) / maxAbs) * h * 0.92).toFloat()
                                drawRect(
                                    color = if (isSelected) KyfeinColors.PrimarySelected else KyfeinColors.Primary,
                                    topLeft = Offset(if (chartMetric == "keduanya") w * 0.1f else w * 0.2f, h - bh),
                                    size = Size(barW, bh)
                                )
                            }
                            if (chartMetric == "keduanya" || chartMetric == "profit") {
                                val bh = ((abs(pt.netProfit) / maxAbs) * h * 0.92).toFloat()
                                val color = if (pt.netProfit >= 0) KyfeinColors.Success else KyfeinColors.Error
                                drawRect(
                                    color = color,
                                    topLeft = Offset(if (chartMetric == "keduanya") w * 0.52f else w * 0.2f, h - bh),
                                    size = Size(barW, bh)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            pt.label.take(6),
                            fontSize = 9.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) KyfeinColors.Primary else KyfeinColors.TextMuted
                        )
                    }
                }
            }
        }
    }
}
