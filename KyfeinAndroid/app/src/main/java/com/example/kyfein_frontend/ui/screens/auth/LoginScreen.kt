package com.example.kyfein_frontend.ui.screens.auth

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.BuildConfig
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(
    isLoading: Boolean,
    errorMessage: String?,
    onLogin: (String, String) -> Unit,
    onGoogleIdToken: (String) -> Unit,
    onClearError: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val googleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            try {
                val account = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                    .getResult(ApiException::class.java)
                val token = account?.idToken
                if (!token.isNullOrBlank()) {
                    onGoogleIdToken(token)
                } else {
                    localError = "Token Google tidak ditemukan"
                }
            } catch (e: Exception) {
                localError = "Login Google gagal: ${e.localizedMessage ?: "dibatalkan"}"
            }
        }
    }

    fun launchGoogleSignIn() {
        localError = null
        onClearError()
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .requestEmail()
            .build()
        val client = GoogleSignIn.getClient(context, gso)
        client.signOut()
        googleLauncher.launch(client.signInIntent)
    }

    fun submitLogin() {
        localError = null
        val trimmed = email.trim()
        if (!Regex("^[^@]+@[^@]+\\.[^@]+$").matches(trimmed)) {
            localError = "Masukkan alamat email yang valid"
            return
        }
        if (password.isBlank()) {
            localError = "Password wajib diisi"
            return
        }
        onLogin(trimmed, password)
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val isWide = maxWidth > 800.dp
            val gradient = Brush.verticalGradient(listOf(KyfeinColors.PrimaryDark, KyfeinColors.Primary))

            if (isWide) {
                Row(modifier = Modifier.fillMaxSize()) {
                    // Left branding pane
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(gradient)
                            .padding(48.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        BrandHeader()
                        Spacer(Modifier.height(24.dp))
                        val pills = listOf("POS Kasir & QR Meja", "KDS Checker Realtime", "Audit Stok & BOM", "Absensi GPS & Laporan")
                        pills.forEach { pill ->
                            Surface(
                                color = Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.padding(vertical = 4.dp)
                            ) {
                                Text(
                                    "✓  $pill",
                                    color = Color.White,
                                    fontSize = 13.5.sp,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                    // Right login pane
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(KyfeinColors.LoginRightBg)
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LoginCardForm(
                            email = email,
                            onEmailChange = { email = it; localError = null; onClearError() },
                            password = password,
                            onPasswordChange = { password = it; localError = null; onClearError() },
                            showPassword = showPassword,
                            onTogglePassword = { showPassword = !showPassword },
                            errorText = localError ?: errorMessage,
                            isLoading = isLoading,
                            onSubmit = ::submitLogin,
                            onGoogleClick = ::launchGoogleSignIn,
                            onForgotPassword = {
                                scope.launch {
                                    snackbarHostState.showSnackbar("Hubungi Admin untuk mereset password.")
                                }
                            }
                        )
                    }
                }
            } else {
                // Mobile single-column layout
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(gradient)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    BrandHeader(centered = true)
                    Spacer(Modifier.height(28.dp))
                    LoginCardForm(
                        email = email,
                        onEmailChange = { email = it; localError = null; onClearError() },
                        password = password,
                        onPasswordChange = { password = it; localError = null; onClearError() },
                        showPassword = showPassword,
                        onTogglePassword = { showPassword = !showPassword },
                        errorText = localError ?: errorMessage,
                        isLoading = isLoading,
                        onSubmit = ::submitLogin,
                        onGoogleClick = ::launchGoogleSignIn,
                        onForgotPassword = {
                            scope.launch {
                                snackbarHostState.showSnackbar("Hubungi Admin untuk mereset password.")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BrandHeader(centered: Boolean = false) {
    Column(horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        Surface(
            color = Color.White.copy(alpha = 0.16f),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.size(72.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Coffee, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "Kyfein",
            color = Color.White,
            fontSize = 36.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp
        )
        Text(
            "POS & Operations System",
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 14.sp
        )
    }
}

@Composable
private fun LoginCardForm(
    email: String,
    onEmailChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    showPassword: Boolean,
    onTogglePassword: () -> Unit,
    errorText: String?,
    isLoading: Boolean,
    onSubmit: () -> Unit,
    onGoogleClick: () -> Unit,
    onForgotPassword: () -> Unit
) {
    Surface(
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = KyfeinColors.Surface,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Masuk ke Akun", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = KyfeinColors.TextDark)
            Text("Gunakan akun karyawan atau admin Kyfein", fontSize = 12.5.sp, color = KyfeinColors.TextMuted)

            if (!errorText.isNullOrBlank()) {
                Surface(
                    color = KyfeinColors.ErrorBadgeBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, KyfeinColors.ErrorBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        errorText,
                        color = KyfeinColors.ErrorBadgeText,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedTextField(
                value = email,
                onValueChange = onEmailChange,
                label = { Text("Email") },
                placeholder = { Text("nama@kyfein.com") },
                leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = password,
                onValueChange = onPasswordChange,
                label = { Text("Password") },
                placeholder = { Text("••••••••") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = onTogglePassword) {
                        Icon(
                            if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "Lihat password"
                        )
                    }
                },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(4.dp))

            Button(
                onClick = onSubmit,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else {
                    Text("Masuk", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }

            OutlinedButton(
                onClick = onGoogleClick,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, KyfeinColors.Border)
            ) {
                Text("Masuk dengan Google", color = KyfeinColors.TextDark, fontWeight = FontWeight.SemiBold)
            }

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(onClick = onForgotPassword) {
                    Text("Lupa password? Hubungi Admin", color = KyfeinColors.Primary, fontSize = 12.5.sp)
                }
            }
        }
    }
}
