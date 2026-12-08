package com.example.kyfein_frontend.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.kyfein_frontend.data.local.NotificationBus
import com.example.kyfein_frontend.data.local.SessionManager
import com.example.kyfein_frontend.data.model.Karyawan
import com.example.kyfein_frontend.data.model.KyfeinNotification
import com.example.kyfein_frontend.data.model.ShiftAktif
import com.example.kyfein_frontend.data.repository.AttendanceRepository
import com.example.kyfein_frontend.data.repository.AuthRepository
import com.example.kyfein_frontend.data.repository.MasterDataRepository
import com.example.kyfein_frontend.data.repository.PosRepository
import com.example.kyfein_frontend.data.repository.ReportingRepository
import com.example.kyfein_frontend.data.repository.StokRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val sessionManager = SessionManager(application)
    val authRepo = AuthRepository(sessionManager)
    val masterDataRepo = MasterDataRepository()
    val attendanceRepo = AttendanceRepository()
    val posRepo = PosRepository(attendanceRepo, masterDataRepo)
    val stokRepo = StokRepository(masterDataRepo, attendanceRepo)
    val reportingRepo = ReportingRepository(masterDataRepo)
}

data class AppUiState(
    val isSplashLoading: Boolean = true,
    val isAuthBusy: Boolean = false,
    val authError: String? = null,
    val currentUser: Karyawan? = null,
    val activeShift: ShiftAktif? = null,
    val notifications: List<KyfeinNotification> = emptyList(),
    val hasUnreadNotifications: Boolean = false
) {
    val isAuthenticated: Boolean get() = currentUser != null
    val isAdminOrOwner: Boolean get() = currentUser?.isAdminOrOwner == true
    val isOwner: Boolean get() = currentUser?.isOwner == true

    val isOnDuty: Boolean
        get() {
            val u = currentUser ?: return false
            if (u.isAdminOrOwner) return true
            return activeShift?.isOnDuty == true
        }

    val effectiveWorkArea: String
        get() = activeShift?.jadwal?.areaKerja?.takeIf { it.isNotBlank() }
            ?: currentUser?.effectiveDivisi
            ?: "kasir"

    val offDutyReason: String
        get() {
            val u = currentUser ?: return "Silakan login terlebih dahulu."
            if (u.isAdminOrOwner) return ""
            val s = activeShift
            return when {
                s == null -> "Anda sedang off-shift / tidak memiliki jadwal kerja aktif hari ini."
                !s.sudahAbsenMasuk -> "Silakan lakukan Absen Masuk terlebih dahulu untuk membuka menu operasional."
                s.sudahAbsenPulang -> "Shift Anda hari ini sudah selesai (sudah absen pulang)."
                else -> ""
            }
        }
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    val container = AppContainer(application)

    private val _uiState = MutableStateFlow(
        AppUiState(
            notifications = container.sessionManager.getNotifications(),
            hasUnreadNotifications = container.sessionManager.hasUnreadNotifications()
        )
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private var shiftPollJob: Job? = null

    init {
        restoreSession()
        observeNotifications()
    }

    private fun observeNotifications() {
        viewModelScope.launch {
            NotificationBus.incoming.collect {
                _uiState.update {
                    it.copy(
                        notifications = container.sessionManager.getNotifications(),
                        hasUnreadNotifications = true
                    )
                }
            }
        }
    }

    private fun restoreSession() {
        viewModelScope.launch {
            val user = container.authRepo.restoreSession()
            _uiState.update { it.copy(isSplashLoading = false, currentUser = user) }
            if (user != null) {
                refreshActiveShift()
                startShiftPolling()
            }
        }
    }

    fun loginEmailPassword(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authError = null) }
            try {
                val user = container.authRepo.loginWithEmailPassword(email, password)
                _uiState.update { it.copy(isAuthBusy = false, currentUser = user, authError = null) }
                refreshActiveShift()
                startShiftPolling()
            } catch (e: Exception) {
                _uiState.update { it.copy(isAuthBusy = false, authError = e.message ?: "Login gagal") }
            }
        }
    }

    fun loginWithGoogleToken(idToken: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authError = null) }
            try {
                val user = container.authRepo.loginWithGoogleIdToken(idToken)
                _uiState.update { it.copy(isAuthBusy = false, currentUser = user, authError = null) }
                refreshActiveShift()
                startShiftPolling()
            } catch (e: Exception) {
                _uiState.update { it.copy(isAuthBusy = false, authError = e.message ?: "Login Google gagal") }
            }
        }
    }

    fun clearAuthError() {
        _uiState.update { it.copy(authError = null) }
    }

    fun refreshActiveShift() {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            try {
                val shift = container.attendanceRepo.getActiveShift(user)
                _uiState.update { it.copy(activeShift = shift) }
            } catch (_: Exception) {
            }
        }
    }

    private fun startShiftPolling() {
        shiftPollJob?.cancel()
        shiftPollJob = viewModelScope.launch {
            while (isActive) {
                delay(30_000L)
                val user = _uiState.value.currentUser
                if (user != null && !user.isAdminOrOwner) {
                    try {
                        val shift = container.attendanceRepo.getActiveShift(user)
                        _uiState.update { it.copy(activeShift = shift) }
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    fun markNotificationsRead() {
        container.sessionManager.markNotificationsRead()
        _uiState.update { it.copy(hasUnreadNotifications = false) }
    }

    fun clearNotifications() {
        container.sessionManager.clearNotifications()
        _uiState.update { it.copy(notifications = emptyList(), hasUnreadNotifications = false) }
    }

    fun logout() {
        shiftPollJob?.cancel()
        container.authRepo.logout()
        _uiState.update {
            it.copy(
                currentUser = null,
                activeShift = null,
                authError = null
            )
        }
    }
}
