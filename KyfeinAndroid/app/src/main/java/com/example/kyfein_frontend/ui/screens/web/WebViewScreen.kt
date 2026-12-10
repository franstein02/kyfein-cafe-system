package com.example.kyfein_frontend.ui.screens.web

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.viewmodel.AppContainer

/**
 * Native Android WebView screen integrated with Kyfein's Firebase RTDB Web Self-Order app
 * (`file:///android_asset/web_order.html`) and custom QR Meja server origin.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewScreen(
    container: AppContainer,
    initialMeja: String = "01"
) {
    val bundledUrl = "file:///android_asset/web_order.html?meja=$initialMeja"
    val customOriginUrl = "${container.sessionManager.getQrServerOrigin().trimEnd('/')}/order?meja=$initialMeja"

    var selectedMode by remember { mutableIntStateOf(0) } // 0 = Local Web App (Live RTDB), 1 = Custom Server URL
    var currentUrl by remember(initialMeja) { mutableStateOf(bundledUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = KyfeinColors.Surface, shadowElevation = 2.dp) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = selectedMode == 0,
                            onClick = {
                                selectedMode = 0
                                currentUrl = bundledUrl
                                webViewRef?.loadUrl(bundledUrl)
                            },
                            label = { Text("Web Order (Live RTDB)", fontSize = 11.5.sp) }
                        )
                        FilterChip(
                            selected = selectedMode == 1,
                            onClick = {
                                selectedMode = 1
                                currentUrl = customOriginUrl
                                webViewRef?.loadUrl(customOriginUrl)
                            },
                            label = { Text("Server QR", fontSize = 11.5.sp) }
                        )
                    }
                    Row {
                        IconButton(onClick = { if (webViewRef?.canGoBack() == true) webViewRef?.goBack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        IconButton(onClick = { if (webViewRef?.canGoForward() == true) webViewRef?.goForward() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward")
                        }
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reload")
                        }
                    }
                }
                Text(
                    currentUrl,
                    fontSize = 10.5.sp,
                    color = KyfeinColors.TextMuted,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = KyfeinColors.Primary
            )
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = true
                    settings.allowContentAccess = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (!url.isNullOrBlank()) currentUrl = url
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                        }
                    }
                    loadUrl(currentUrl)
                    webViewRef = this
                }
            }
        )
    }
}
