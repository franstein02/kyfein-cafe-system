package com.example.kyfein_frontend.ui.screens.pos

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.kyfein_frontend.data.model.CartItem
import com.example.kyfein_frontend.data.model.KategoriMenu
import com.example.kyfein_frontend.data.model.MenuItemModel
import com.example.kyfein_frontend.data.model.PesananMeja
import com.example.kyfein_frontend.data.model.PrintableOrderData
import com.example.kyfein_frontend.data.model.Transaksi
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.data.remote.SupabaseStorageClient
import com.example.kyfein_frontend.ui.components.BillCheckerPreviewDialog
import com.example.kyfein_frontend.ui.components.CameraXCaptureDialog
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat
import com.example.kyfein_frontend.viewmodel.AppContainer
import com.example.kyfein_frontend.viewmodel.AppUiState
import kotlinx.coroutines.launch
import kotlin.math.round

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PosScreen(
    container: AppContainer,
    appState: AppUiState,
    refreshTick: Int,
    onOpenQrMeja: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var isLoading by remember { mutableStateOf(true) }
    var isSubmitting by remember { mutableStateOf(false) }
    var categories by remember { mutableStateOf<List<KategoriMenu>>(emptyList()) }
    var menus by remember { mutableStateOf<List<MenuItemModel>>(emptyList()) }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    var cart by remember { mutableStateOf<List<CartItem>>(emptyList()) }
    var nomorMeja by remember { mutableStateOf("") }
    var catatanPesanan by remember { mutableStateOf("") }
    var activePesananMeja by remember { mutableStateOf<PesananMeja?>(null) }

    var showCartSheet by remember { mutableStateOf(false) }
    var showPaymentDialog by remember { mutableStateOf(false) }
    var editingVariantItem by remember { mutableStateOf<CartItem?>(null) }
    var bomPreviewMenu by remember { mutableStateOf<MenuItemModel?>(null) }
    var lastSuccessTrx by remember { mutableStateOf<Transaksi?>(null) }
    var printPreviewData by remember { mutableStateOf<Pair<PrintableOrderData, Int>?>(null) }

    val pendingPesananMeja by remember { container.posRepo.observePendingPesananMeja() }
        .collectAsState(initial = emptyList())

    fun loadCatalog() {
        scope.launch {
            isLoading = true
            try {
                categories = container.masterDataRepo.listKategoriMenu(includeNonaktif = false)
                menus = container.masterDataRepo.listMenus(includeNonaktif = false)
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Gagal memuat menu: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(refreshTick) { loadCatalog() }

    val filteredMenus = remember(menus, selectedCategoryId, searchQuery) {
        menus.filter { m ->
            (selectedCategoryId == null || m.kategoriId == selectedCategoryId) &&
                (searchQuery.isBlank() ||
                    m.nama.contains(searchQuery, ignoreCase = true) ||
                    m.kodeMenu.contains(searchQuery, ignoreCase = true))
        }
    }

    val cartTotalQty = cart.sumOf { it.qty }
    val cartSubtotal = cart.sumOf { it.subtotal }

    fun addToCart(menu: MenuItemModel) {
        val existingIdx = cart.indexOfFirst { it.menu.id == menu.id && it.combinedCatatan.isBlank() }
        cart = if (existingIdx >= 0) {
            cart.toMutableList().also { list ->
                val cur = list[existingIdx]
                list[existingIdx] = cur.copy(qty = cur.qty + 1)
            }
        } else {
            cart + CartItem(localKey = RtdbClient.newId("ci"), menu = menu, qty = 1)
        }
    }

    fun loadPesananMejaIntoCart(pm: PesananMeja) {
        val menuById = menus.associateBy { it.id }
        val loaded = pm.details.map { d ->
            val menu = menuById[d.menuId] ?: MenuItemModel(
                id = d.menuId,
                nama = d.namaMenu,
                kodeMenu = d.kodeMenu,
                harga = d.hargaSatuan,
                areaProduksi = d.areaProduksi
            )
            CartItem.fromIncomingCatatan(RtdbClient.newId("pmci"), menu, d.qty, d.catatan)
        }
        cart = loaded
        nomorMeja = pm.nomorMeja
        catatanPesanan = pm.catatan ?: ""
        activePesananMeja = pm
        showCartSheet = true
    }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (cart.isNotEmpty()) {
                FloatingActionButton(
                    onClick = { showCartSheet = true },
                    containerColor = KyfeinColors.Primary,
                    contentColor = Color.White
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BadgedBox(badge = { Badge { Text("$cartTotalQty") } }) {
                            Icon(Icons.Default.ShoppingCart, contentDescription = "Keranjang")
                        }
                        Text(KyfeinFormat.rupiah(cartSubtotal), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Incoming QR Pesanan Meja Strip
            Surface(
                color = if (pendingPesananMeja.isNotEmpty()) KyfeinColors.WarningBg else KyfeinColors.Surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (pendingPesananMeja.isNotEmpty()) KyfeinColors.WarningBorder else KyfeinColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (pendingPesananMeja.isNotEmpty())
                                "Pesanan Meja Masuk (${pendingPesananMeja.size}) — Ketuk untuk bayar"
                            else "Pesanan Meja QR (Realtime)",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = if (pendingPesananMeja.isNotEmpty()) KyfeinColors.WarningBadgeText else KyfeinColors.TextMuted
                        )
                        OutlinedButton(
                            onClick = onOpenQrMeja,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text(" QR Meja", fontSize = 11.sp)
                        }
                    }
                    if (pendingPesananMeja.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(pendingPesananMeja, key = { it.id }) { pm ->
                                InputChip(
                                    selected = activePesananMeja?.id == pm.id,
                                    onClick = { loadPesananMejaIntoCart(pm) },
                                    label = {
                                        Text(
                                            "Meja ${pm.nomorMeja} · ${pm.totalQty} item (${KyfeinFormat.rupiah(pm.totalHarga)})",
                                            fontSize = 11.5.sp
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Batalkan",
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable {
                                                    scope.launch {
                                                        try {
                                                            container.posRepo.cancelPesananMeja(pm.id)
                                                            if (activePesananMeja?.id == pm.id) {
                                                                activePesananMeja = null
                                                                cart = emptyList()
                                                            }
                                                            snackbarHostState.showSnackbar("Pesanan Meja ${pm.nomorMeja} dibatalkan")
                                                        } catch (e: Exception) {
                                                            snackbarHostState.showSnackbar("Gagal batal: ${e.message}")
                                                        }
                                                    }
                                                }
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari nama atau kode menu...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = null)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Category Chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = { selectedCategoryId = null },
                        label = { Text("Semua (${menus.size})") }
                    )
                }
                items(categories, key = { it.id }) { cat ->
                    FilterChip(
                        selected = selectedCategoryId == cat.id,
                        onClick = { selectedCategoryId = cat.id },
                        label = { Text(cat.nama) }
                    )
                }
            }

            // Menu Grid
            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = KyfeinColors.Primary)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 84.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filteredMenus, key = { it.id }) { menu ->
                        val qtyInCart = cart.filter { it.menu.id == menu.id }.sumOf { it.qty }
                        PosMenuCard(
                            menu = menu,
                            qtyInCart = qtyInCart,
                            onAdd = { addToCart(menu) },
                            onBomClick = { bomPreviewMenu = menu }
                        )
                    }
                }
            }
        }
    }

    // BOM Preview Dialog
    bomPreviewMenu?.let { menu ->
        AlertDialog(
            onDismissRequest = { bomPreviewMenu = null },
            title = { Text("Resep BOM · ${menu.nama}", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                if (menu.resep.isEmpty()) {
                    Text("Menu ini belum memiliki resep BOM.", color = KyfeinColors.TextMuted)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        menu.resep.forEach { r ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(r.namaBahan, fontSize = 13.sp)
                                Text("${KyfeinFormat.angka(r.jumlahTerpakai)} ${r.satuan}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { bomPreviewMenu = null }) { Text("Tutup") } }
        )
    }

    // Cart Bottom Sheet
    if (showCartSheet) {
        ModalBottomSheet(onDismissRequest = { showCartSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Keranjang Pesanan ($cartTotalQty item)", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    TextButton(onClick = {
                        cart = emptyList()
                        activePesananMeja = null
                        nomorMeja = ""
                        catatanPesanan = ""
                        showCartSheet = false
                    }) {
                        Text("Kosongkan", color = KyfeinColors.ErrorDark)
                    }
                }

                activePesananMeja?.let { pm ->
                    Surface(
                        color = KyfeinColors.SuccessBadgeBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Dari QR Meja ${pm.nomorMeja} (${pm.nomorPesanan})",
                                color = KyfeinColors.SuccessBadgeText,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Lepas",
                                tint = KyfeinColors.SuccessBadgeText,
                                modifier = Modifier.size(18.dp).clickable { activePesananMeja = null }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nomorMeja,
                        onValueChange = { nomorMeja = it },
                        label = { Text("No. Meja") },
                        placeholder = { Text("Takeaway") },
                        singleLine = true,
                        modifier = Modifier.weight(0.4f)
                    )
                    OutlinedTextField(
                        value = catatanPesanan,
                        onValueChange = { catatanPesanan = it },
                        label = { Text("Catatan Pesanan") },
                        singleLine = true,
                        modifier = Modifier.weight(0.6f)
                    )
                }

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(cart, key = { it.localKey }) { item ->
                        KyfeinCard(contentPadding = 10) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.menu.nama, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                    Text(
                                        "${KyfeinFormat.rupiah(item.hargaSatuan)} × ${item.qty} = ${KyfeinFormat.rupiah(item.subtotal)}",
                                        fontSize = 12.sp,
                                        color = KyfeinColors.Primary
                                    )
                                    if (item.combinedCatatan.isNotBlank()) {
                                        Text(
                                            item.combinedCatatan,
                                            fontSize = 11.sp,
                                            color = KyfeinColors.WarningDeep
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { editingVariantItem = item }) {
                                        Icon(Icons.Default.Tune, contentDescription = "Varian & Addon", tint = KyfeinColors.Primary)
                                    }
                                    IconButton(onClick = {
                                        cart = if (item.qty <= 1) cart.filterNot { it.localKey == item.localKey }
                                        else cart.map { if (it.localKey == item.localKey) it.copy(qty = it.qty - 1) else it }
                                    }) {
                                        Icon(if (item.qty <= 1) Icons.Default.Delete else Icons.Default.Remove, contentDescription = null, tint = KyfeinColors.ErrorDark)
                                    }
                                    Text("${item.qty}", fontWeight = FontWeight.Bold)
                                    IconButton(onClick = {
                                        cart = cart.map { if (it.localKey == item.localKey) it.copy(qty = it.qty + 1) else it }
                                    }) {
                                        Icon(Icons.Default.Add, contentDescription = null, tint = KyfeinColors.Primary)
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Subtotal", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(KyfeinFormat.rupiah(cartSubtotal), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = KyfeinColors.Primary)
                }

                Button(
                    onClick = {
                        showCartSheet = false
                        showPaymentDialog = true
                    },
                    enabled = cart.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                ) {
                    Text("Lanjut ke Pembayaran", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }

    // Variant & Add-on Editor Dialog
    editingVariantItem?.let { item ->
        VariantAddonDialog(
            item = item,
            onDismiss = { editingVariantItem = null },
            onSave = { updated ->
                cart = cart.map { if (it.localKey == updated.localKey) updated else it }
                editingVariantItem = null
            }
        )
    }

    // Payment Dialog (Discount Rp/% + Cash presets / QRIS + optional Supabase Proof / Debit EDC)
    if (showPaymentDialog) {
        PaymentCheckoutDialog(
            subtotal = cartSubtotal,
            isSubmitting = isSubmitting,
            onDismiss = { if (!isSubmitting) showPaymentDialog = false },
            onConfirm = { metode, diskonNominal, uangDiterima, qrisUri ->
                val user = appState.currentUser ?: return@PaymentCheckoutDialog
                scope.launch {
                    isSubmitting = true
                    try {
                        val fotoId = if (metode == "qris" && qrisUri != null) {
                            SupabaseStorageClient.uploadImageUri(context, qrisUri, "qris", user.id, claimImmediately = true).fotoId
                        } else null
                        val trx = container.posRepo.createTransaksi(
                            user = user,
                            activeShift = appState.activeShift,
                            cartItems = cart,
                            metodeBayar = metode,
                            diskonNominal = diskonNominal,
                            uangDiterima = uangDiterima,
                            nomorMeja = nomorMeja,
                            catatanPesanan = catatanPesanan,
                            pesananMejaId = activePesananMeja?.id,
                            fotoBuktiQrisId = fotoId
                        )
                        cart = emptyList()
                        nomorMeja = ""
                        catatanPesanan = ""
                        activePesananMeja = null
                        showPaymentDialog = false
                        lastSuccessTrx = trx
                    } catch (e: Exception) {
                        snackbarHostState.showSnackbar("Transaksi gagal: ${e.message}")
                    } finally {
                        isSubmitting = false
                    }
                }
            }
        )
    }

    // Post-Checkout Struk Dialog
    lastSuccessTrx?.let { trx ->
        AlertDialog(
            onDismissRequest = { lastSuccessTrx = null },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = KyfeinColors.Success, modifier = Modifier.size(44.dp)) },
            title = { Text("Transaksi Berhasil!", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${trx.nomorTransaksi}${trx.nomorMeja?.let { " · Meja $it" } ?: ""}", fontWeight = FontWeight.SemiBold)
                    Text("Metode: ${trx.toPrintableData().metodeBayarLabel}")
                    if (trx.diskon > 0) Text("Diskon: - ${KyfeinFormat.rupiah(trx.diskon)}", color = KyfeinColors.ErrorDark)
                    Text("Total: ${KyfeinFormat.rupiah(trx.totalHarga)}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = KyfeinColors.Primary)
                    if (trx.metodeBayar == "cash" && trx.uangDiterima != null) {
                        Text("Tunai: ${KyfeinFormat.rupiah(trx.uangDiterima)}")
                        Text("Kembalian: ${KyfeinFormat.rupiah(trx.kembalian ?: 0.0)}", fontWeight = FontWeight.Bold, color = KyfeinColors.SuccessDark)
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        printPreviewData = trx.toPrintableData() to 1
                    }) { Text("Checker") }
                    Button(
                        onClick = { printPreviewData = trx.toPrintableData() to 0 },
                        colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                    ) { Text("Bill") }
                    TextButton(onClick = { lastSuccessTrx = null }) { Text("Baru") }
                }
            }
        )
    }

    printPreviewData?.let { (printable, tab) ->
        BillCheckerPreviewDialog(
            data = printable,
            initialTab = tab,
            onDismiss = { printPreviewData = null }
        )
    }
}

@Composable
private fun PosMenuCard(
    menu: MenuItemModel,
    qtyInCart: Int,
    onAdd: () -> Unit,
    onBomClick: () -> Unit
) {
    KyfeinCard(
        modifier = Modifier.clickable { onAdd() },
        borderColor = if (qtyInCart > 0) KyfeinColors.Primary else KyfeinColors.Border,
        contentPadding = 10
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(KyfeinColors.SurfaceTint),
            contentAlignment = Alignment.Center
        ) {
            val url = menu.resolvedFotoUrl
            if (!url.isNullOrBlank()) {
                AsyncImage(
                    model = url,
                    contentDescription = menu.nama,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    if (menu.isDrinkCategory) Icons.Default.Coffee else Icons.Default.Restaurant,
                    contentDescription = null,
                    tint = KyfeinColors.Primary.copy(alpha = 0.5f),
                    modifier = Modifier.size(34.dp)
                )
            }
            if (qtyInCart > 0) {
                Surface(
                    color = KyfeinColors.Primary,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                ) {
                    Text(
                        "${qtyInCart}x",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Surface(
                color = Color.Black.copy(alpha = 0.6f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).clickable { onBomClick() }
            ) {
                Text(
                    "${menu.resep.size} BOM",
                    color = Color.White,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(menu.nama, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(menu.namaKategori, fontSize = 11.sp, color = KyfeinColors.TextMuted, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(KyfeinFormat.rupiah(menu.harga), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = KyfeinColors.Primary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VariantAddonDialog(
    item: CartItem,
    onDismiss: () -> Unit,
    onSave: (CartItem) -> Unit
) {
    var suhu by remember { mutableStateOf(item.suhu) }
    var sugar by remember { mutableStateOf(item.sugarLevel) }
    var beans by remember { mutableStateOf(item.beansType) }
    var extraShot by remember { mutableStateOf(item.extraShot) }
    var extraSyrup by remember { mutableStateOf(item.extraSyrup) }
    var oatMilk by remember { mutableStateOf(item.oatMilk) }
    var pedas by remember { mutableStateOf(item.levelPedas) }
    var tambahNasi by remember { mutableStateOf(item.tambahNasi) }
    var extraTelur by remember { mutableStateOf(item.extraTelur) }
    var extraSambal by remember { mutableStateOf(item.extraSambal) }
    var catatan by remember { mutableStateOf(item.catatanBebas) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Varian & Add-on · ${item.menu.nama}", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (item.menu.isDrinkCategory) {
                    Text("Suhu", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Hot", "Ice").forEach { opt ->
                            FilterChip(selected = suhu == opt, onClick = { suhu = if (suhu == opt) null else opt }, label = { Text(opt) })
                        }
                    }
                    Text("Gula", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("No Sugar", "Less Sugar", "Normal Sugar").forEach { opt ->
                            FilterChip(selected = sugar == opt, onClick = { sugar = if (sugar == opt) null else opt }, label = { Text(opt) })
                        }
                    }
                    Text("Beans", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Robusta", "Arabica").forEach { opt ->
                            FilterChip(selected = beans == opt, onClick = { beans = if (beans == opt) null else opt }, label = { Text(opt) })
                        }
                    }
                    Text("Add-on Minuman", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = oatMilk, onClick = { oatMilk = !oatMilk }, label = { Text("Oat Milk (+0)") })
                        FilterChip(selected = extraSyrup, onClick = { extraSyrup = !extraSyrup }, label = { Text("Extra Syrup (+4rb)") })
                        FilterChip(selected = extraShot, onClick = { extraShot = !extraShot }, label = { Text("Extra Shot (+4rb)") })
                    }
                } else {
                    Text("Level Pedas", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Tidak Pedas", "Sedang", "Pedas").forEach { opt ->
                            FilterChip(selected = pedas == opt, onClick = { pedas = if (pedas == opt) null else opt }, label = { Text(opt) })
                        }
                    }
                    Text("Add-on Makanan", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = tambahNasi, onClick = { tambahNasi = !tambahNasi }, label = { Text("Tambah Nasi (+5rb)") })
                        FilterChip(selected = extraTelur, onClick = { extraTelur = !extraTelur }, label = { Text("Extra Telur (+4rb)") })
                        FilterChip(selected = extraSambal, onClick = { extraSambal = !extraSambal }, label = { Text("Extra Sambal (+2rb)") })
                    }
                }
                OutlinedTextField(
                    value = catatan,
                    onValueChange = { catatan = it },
                    label = { Text("Catatan Khusus") },
                    placeholder = { Text("Contoh: Tanpa bawang, es sedikit...") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        item.copy(
                            suhu = suhu,
                            sugarLevel = sugar,
                            beansType = beans,
                            extraShot = extraShot,
                            extraSyrup = extraSyrup,
                            oatMilk = oatMilk,
                            levelPedas = pedas,
                            tambahNasi = tambahNasi,
                            extraTelur = extraTelur,
                            extraSambal = extraSambal,
                            catatanBebas = catatan
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
            ) { Text("Simpan") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaymentCheckoutDialog(
    subtotal: Double,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (metode: String, diskonNominal: Double, uangDiterima: Double?, qrisProofUri: Uri?) -> Unit
) {
    var metode by remember { mutableStateOf("cash") }
    var discountInPercent by remember { mutableStateOf(false) }
    var discountText by remember { mutableStateOf("") }
    var uangDiterimaText by remember { mutableStateOf("") }
    var nonCashConfirmed by remember { mutableStateOf(false) }
    var qrisUri by remember { mutableStateOf<Uri?>(null) }

    val qrisPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) qrisUri = uri
    }
    var showQrisCameraX by remember { mutableStateOf(false) }
    val qrisCamPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) showQrisCameraX = true
    }

    val rawDiscount = discountText.toDoubleOrNull() ?: 0.0
    val diskonNominal = if (discountInPercent) {
        round(subtotal * (rawDiscount.coerceIn(0.0, 100.0) / 100.0))
    } else {
        rawDiscount.coerceIn(0.0, subtotal)
    }
    val totalAkhir = (subtotal - diskonNominal).coerceAtLeast(0.0)
    val uangDiterima = uangDiterimaText.toDoubleOrNull() ?: 0.0
    val kembalian = (uangDiterima - totalAkhir).coerceAtLeast(0.0)
    val canSubmit = !isSubmitting && when (metode) {
        "cash" -> uangDiterima + 0.01 >= totalAkhir
        else -> nonCashConfirmed
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pembayaran POS", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Discount input
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = discountText,
                        onValueChange = { discountText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text(if (discountInPercent) "Diskon (%)" else "Diskon (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(selected = !discountInPercent, onClick = { discountInPercent = false }, label = { Text("Rp") })
                    FilterChip(selected = discountInPercent, onClick = { discountInPercent = true }, label = { Text("%") })
                }

                Surface(color = KyfeinColors.SurfaceTint, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Subtotal", fontSize = 12.5.sp)
                            Text(KyfeinFormat.rupiah(subtotal), fontSize = 12.5.sp)
                        }
                        if (diskonNominal > 0) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Diskon", fontSize = 12.5.sp, color = KyfeinColors.ErrorDark)
                                Text("- ${KyfeinFormat.rupiah(diskonNominal)}", fontSize = 12.5.sp, color = KyfeinColors.ErrorDark)
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("TOTAL BAYAR", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(KyfeinFormat.rupiah(totalAkhir), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = KyfeinColors.Primary)
                        }
                    }
                }

                // Payment method selector
                Text("Metode Pembayaran", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = metode == "cash", onClick = { metode = "cash" }, label = { Text("Tunai") })
                    FilterChip(selected = metode == "qris", onClick = { metode = "qris"; nonCashConfirmed = false }, label = { Text("QRIS Statis") })
                    FilterChip(selected = metode == "debit", onClick = { metode = "debit"; nonCashConfirmed = false }, label = { Text("Debit EDC") })
                }

                if (metode == "cash") {
                    OutlinedTextField(
                        value = uangDiterimaText,
                        onValueChange = { uangDiterimaText = it.filter { c -> c.isDigit() } },
                        label = { Text("Uang Diterima (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = false,
                            onClick = { uangDiterimaText = totalAkhir.toLong().toString() },
                            label = { Text("Uang Pas", fontSize = 11.sp) }
                        )
                        listOf(20000L, 50000L, 100000L, 150000L).forEach { amt ->
                            FilterChip(
                                selected = false,
                                onClick = { uangDiterimaText = amt.toString() },
                                label = { Text(KyfeinFormat.compactRupiah(amt.toDouble()), fontSize = 11.sp) }
                            )
                        }
                    }
                    if (uangDiterima >= totalAkhir && totalAkhir > 0) {
                        Text(
                            "Kembalian: ${KyfeinFormat.rupiah(kembalian)}",
                            fontWeight = FontWeight.Bold,
                            color = KyfeinColors.SuccessDark
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { nonCashConfirmed = !nonCashConfirmed }
                    ) {
                        Checkbox(checked = nonCashConfirmed, onCheckedChange = { nonCashConfirmed = it })
                        Text(
                            if (metode == "qris") "Dana QRIS sudah masuk & terverifikasi"
                            else "Pembayaran Kartu Debit EDC sudah berhasil & terverifikasi",
                            fontSize = 12.5.sp
                        )
                    }
                    if (metode == "qris") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { qrisCamPerm.launch(Manifest.permission.CAMERA) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" CameraX", fontSize = 11.5.sp)
                            }
                            OutlinedButton(onClick = { qrisPicker.launch("image/*") }, modifier = Modifier.weight(1f)) {
                                Text(if (qrisUri != null) "Bukti ✓" else "Galeri", fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !isSubmitting) { Text("Batal") } },
        confirmButton = {
            Button(
                onClick = { onConfirm(metode, diskonNominal, if (metode == "cash") uangDiterima else totalAkhir, qrisUri) },
                enabled = canSubmit,
                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
            ) {
                if (isSubmitting) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Text("Bayar & Simpan")
            }
        }
    )

    if (showQrisCameraX) {
        CameraXCaptureDialog(
            title = "Foto Bukti QRIS (CameraX)",
            preferFrontCamera = false,
            onDismiss = { showQrisCameraX = false },
            onImageCaptured = { uri ->
                qrisUri = uri
                showQrisCameraX = false
            }
        )
    }
}
