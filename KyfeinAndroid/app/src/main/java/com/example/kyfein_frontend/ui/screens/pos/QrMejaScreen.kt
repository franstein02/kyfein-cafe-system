package com.example.kyfein_frontend.ui.screens.pos

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.service.ThermalPrintService
import com.example.kyfein_frontend.ui.theme.KyfeinCard
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.viewmodel.AppContainer
import kotlinx.coroutines.launch

@Composable
fun QrMejaScreen(
    container: AppContainer,
    onPreviewWebOrder: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var tables by remember { mutableStateOf(container.sessionManager.getQrTableList()) }
    var serverOrigin by remember { mutableStateOf(container.sessionManager.getQrServerOrigin()) }
    var newTableInput by remember { mutableStateOf("") }

    Scaffold(
        containerColor = KyfeinColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KyfeinCard(contentPadding = 12) {
                Text("Konfigurasi QR Menu Meja", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = serverOrigin,
                    onValueChange = {
                        serverOrigin = it
                        container.sessionManager.saveQrServerOrigin(it)
                    },
                    label = { Text("Alamat Server Menu Customer") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newTableInput,
                        onValueChange = { newTableInput = it },
                        label = { Text("Tambah Meja (mis. 11, VIP-1)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val clean = newTableInput.trim()
                            if (clean.isEmpty()) return@Button
                            if (tables.any { it.equals(clean, ignoreCase = true) }) {
                                scope.launch { snackbarHostState.showSnackbar("Meja $clean sudah ada") }
                            } else {
                                tables = tables + clean
                                container.sessionManager.saveQrTableList(tables)
                                newTableInput = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text(" Tambah")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (tables.isNotEmpty()) {
                            ThermalPrintService.printTableQrCodes(context, tables, serverOrigin)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                ) {
                    Icon(Icons.Default.Print, contentDescription = null)
                    Text(" Cetak Semua QR Meja (${tables.size} Meja)")
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 165.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(tables, key = { it }) { meja ->
                    val url = "${serverOrigin.trimEnd('/')}/order?meja=$meja"
                    val qrBmp = remember(url) { ThermalPrintService.generateQrBitmap(url, 300) }
                    KyfeinCard(contentPadding = 10) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("MEJA ${meja.uppercase()}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = KyfeinColors.Primary)
                            IconButton(
                                onClick = {
                                    tables = tables.filterNot { it == meja }
                                    container.sessionManager.saveQrTableList(tables)
                                },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Hapus", modifier = Modifier.size(16.dp))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Image(
                            bitmap = qrBmp.asImageBitmap(),
                            contentDescription = "QR Meja $meja",
                            modifier = Modifier.size(128.dp).align(Alignment.CenterHorizontally)
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("QR Meja $meja", url))
                                    scope.launch { snackbarHostState.showSnackbar("URL Meja $meja disalin") }
                                },
                                contentPadding = PaddingValues(4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text(" Salin", fontSize = 11.sp)
                            }
                            Button(
                                onClick = { ThermalPrintService.printTableQrCodes(context, listOf(meja), serverOrigin) },
                                contentPadding = PaddingValues(4.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text(" Cetak", fontSize = 11.sp)
                            }
                        }
                        if (onPreviewWebOrder != null) {
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { onPreviewWebOrder(meja) },
                                contentPadding = PaddingValues(4.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text(" Buka di WebView", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
