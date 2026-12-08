package com.example.kyfein_frontend.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.kyfein_frontend.data.local.SessionManager
import com.example.kyfein_frontend.data.model.PrintableOrderData
import com.example.kyfein_frontend.service.ThermalPrintService
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinFormat

@Composable
fun BillCheckerPreviewDialog(
    data: PrintableOrderData,
    initialTab: Int = 0, // 0 = Bill Customer, 1 = Checker Kitchen
    defaultKitchenOnly: Boolean = true,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val session = remember { SessionManager(context) }
    var paperMm by remember { mutableIntStateOf(session.getThermalPaperMm()) }
    var activeTab by remember { mutableIntStateOf(initialTab) }
    var kitchenOnly by remember { mutableStateOf(defaultKitchenOnly && data.kitchenItems.isNotEmpty()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f),
            shape = RoundedCornerShape(20.dp),
            color = KyfeinColors.Surface
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                // Header + Paper width toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Bill & Checker Printer", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = paperMm == 58,
                            onClick = { paperMm = 58; session.setThermalPaperMm(58) },
                            label = { Text("58mm", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = paperMm == 80,
                            onClick = { paperMm = 80; session.setThermalPaperMm(80) },
                            label = { Text("80mm", fontSize = 11.sp) }
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Tutup")
                        }
                    }
                }

                TabRow(selectedTabIndex = activeTab, containerColor = Color.Transparent) {
                    Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("Bill Customer") })
                    Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("Checker Kitchen") })
                }

                Spacer(Modifier.height(10.dp))

                if (activeTab == 1 && data.kitchenItems.isNotEmpty() && data.kitchenItems.size < data.items.size) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = kitchenOnly,
                            onClick = { kitchenOnly = true },
                            label = { Text("Kitchen Saja (${data.kitchenItems.size})") }
                        )
                        FilterChip(
                            selected = !kitchenOnly,
                            onClick = { kitchenOnly = false },
                            label = { Text("Semua Menu (${data.items.size})") }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }

                // Monospace Receipt Preview Card
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    color = KyfeinColors.ReceiptPaper,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, KyfeinColors.Border)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (activeTab == 0) {
                            ReceiptBillPreview(data)
                        } else {
                            ReceiptCheckerPreview(data, kitchenOnly)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { ThermalPrintService.printKitchenChecker(context, data, paperMm, kitchenOnly) },
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, KyfeinColors.WarningDeep)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, tint = KyfeinColors.WarningDeep)
                        Text(" Cetak Checker", color = KyfeinColors.WarningDeep, fontSize = 12.5.sp)
                    }
                    Button(
                        onClick = { ThermalPrintService.printCustomerBill(context, data, paperMm) },
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                    ) {
                        Icon(Icons.Default.ReceiptLong, contentDescription = null)
                        Text(" Cetak Bill", fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiptBillPreview(data: PrintableOrderData) {
    Text(
        "KYFEIN CAFE",
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
    Text(
        "BILL CUSTOMER",
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        color = KyfeinColors.TextMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
    MonoKv("No. Bill", data.nomorTransaksi)
    MonoKv("Tanggal", KyfeinFormat.dateTimeDisplay(data.waktuTransaksi))
    MonoKv("No. Meja", if (data.nomorMeja.isNullOrBlank()) "Takeaway / Kasir" else "Meja ${data.nomorMeja}", bold = true)
    MonoKv("Kasir", data.namaKasir)
    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

    for (item in data.items) {
        Text(item.namaMenu, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        MonoKv("${item.qty} x ${KyfeinFormat.rupiah(item.hargaSatuan)}", KyfeinFormat.rupiah(item.subtotal))
        if (!item.catatan.isNullOrBlank()) {
            Text("  * ${item.catatan}", fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, color = KyfeinColors.TextMuted)
        }
    }

    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
    MonoKv("Subtotal", KyfeinFormat.rupiah(data.subtotalHarga))
    if (data.diskon > 0) MonoKv("Diskon", "- ${KyfeinFormat.rupiah(data.diskon)}")
    MonoKv("TOTAL", KyfeinFormat.rupiah(data.totalHarga), bold = true)
    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
    MonoKv("Metode", data.metodeBayarLabel, bold = true)
    if (data.metodeBayar.equals("cash", ignoreCase = true)) {
        data.uangDiterima?.let { MonoKv("Tunai", KyfeinFormat.rupiah(it)) }
        data.kembalian?.let { MonoKv("Kembalian", KyfeinFormat.rupiah(it), bold = true) }
    } else {
        MonoKv("Status", "LUNAS (Terkonfirmasi)", bold = true)
    }
    if (!data.catatanPesanan.isNullOrBlank()) {
        Text("Catatan: ${data.catatanPesanan}", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
    }
}

@Composable
private fun ReceiptCheckerPreview(data: PrintableOrderData, kitchenOnly: Boolean) {
    val items = if (kitchenOnly && data.kitchenItems.isNotEmpty()) data.kitchenItems else data.items
    val isKitchen = kitchenOnly && data.kitchenItems.isNotEmpty()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.2.dp, Color.Black),
        color = Color.Transparent
    ) {
        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (isKitchen) "CHECKER KITCHEN" else "CHECKER PESANAN",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp
            )
            Text(
                if (data.nomorMeja.isNullOrBlank()) "TAKEAWAY / KASIR" else "MEJA ${data.nomorMeja.uppercase()}",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp
            )
        }
    }
    Spacer(Modifier.height(6.dp))
    MonoKv("No. Pesanan", data.nomorTransaksi)
    MonoKv("Waktu", KyfeinFormat.dateTimeDisplay(data.waktuTransaksi))
    MonoKv("Jumlah Menu", "${items.size} menu (${items.sumOf { it.qty }} porsi)")
    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
    for (item in items) {
        Text(
            "${item.qty}x ${item.namaMenu}",
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
        )
        if (!item.catatan.isNullOrBlank()) {
            Text(
                "  NOTE: ${item.catatan}",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = KyfeinColors.WarningDeep
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 3.dp), color = KyfeinColors.Divider)
    }
    if (!data.catatanPesanan.isNullOrBlank()) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            color = KyfeinColors.WarningBg,
            border = BorderStroke(1.dp, KyfeinColors.WarningBorder)
        ) {
            Text(
                "NOTE PESANAN: ${data.catatanPesanan}",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                modifier = Modifier.padding(6.dp)
            )
        }
    }
}

@Composable
private fun MonoKv(label: String, value: String, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(value, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    }
}
