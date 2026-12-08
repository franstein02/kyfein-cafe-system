package com.example.kyfein_frontend

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.ui.screens.auth.LoginScreen
import com.example.kyfein_frontend.ui.screens.dashboard.DashboardShell
import com.example.kyfein_frontend.ui.screens.notifications.NotificationScreen
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.example.kyfein_frontend.ui.theme.KyfeinTheme
import com.example.kyfein_frontend.viewmodel.AppViewModel

class MainActivity : ComponentActivity() {
    private val appViewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            KyfeinTheme {
                KyfeinRoot(appViewModel)
            }
        }
    }
}

@Composable
private fun KyfeinRoot(appViewModel: AppViewModel) {
    val state by appViewModel.uiState.collectAsState()
    var showNotifications by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(state.isAuthenticated) {
        if (state.isAuthenticated && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    when {
        state.isSplashLoading -> SplashScreen()
        !state.isAuthenticated -> LoginScreen(
            isLoading = state.isAuthBusy,
            errorMessage = state.authError,
            onLogin = appViewModel::loginEmailPassword,
            onGoogleIdToken = appViewModel::loginWithGoogleToken,
            onClearError = appViewModel::clearAuthError
        )
        showNotifications -> NotificationScreen(
            notifications = state.notifications,
            onMarkRead = appViewModel::markNotificationsRead,
            onClearAll = appViewModel::clearNotifications,
            onBack = { showNotifications = false }
        )
        else -> DashboardShell(
            container = appViewModel.container,
            appState = state,
            onRefreshShift = appViewModel::refreshActiveShift,
            onOpenNotifications = { showNotifications = true },
            onLogout = {
                showNotifications = false
                appViewModel.logout()
            }
        )
    }
}

@Composable
private fun SplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KyfeinColors.Primary),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Default.Coffee, contentDescription = null, tint = Color.White, modifier = Modifier.size(80.dp))
            Spacer(Modifier.height(16.dp))
            Text(
                "Kyfein",
                color = Color.White,
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
            Spacer(Modifier.height(20.dp))
            CircularProgressIndicator(color = KyfeinColors.Secondary, strokeWidth = 3.dp)
        }
    }
}
