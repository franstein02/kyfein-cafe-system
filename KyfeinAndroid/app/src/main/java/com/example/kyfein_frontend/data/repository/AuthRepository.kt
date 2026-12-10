package com.example.kyfein_frontend.data.repository

import com.example.kyfein_frontend.data.local.SessionManager
import com.example.kyfein_frontend.data.model.Karyawan
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.domain.AesCryptoHelper
import com.example.kyfein_frontend.domain.BusinessMath
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await

class AuthRepository(private val sessionManager: SessionManager) {
    private val firebaseAuth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    fun mapToKaryawan(m: Map<String, Any?>): Karyawan = Karyawan(
        id = RtdbClient.str(m, "id"),
        role = RtdbClient.str(m, "role", "karyawan"),
        divisi = RtdbClient.strOrNull(m, "divisi"),
        nama = RtdbClient.str(m, "nama"),
        email = RtdbClient.str(m, "email"),
        nomorHp = RtdbClient.decStrOrNull(m, "nomor_hp"),
        password = RtdbClient.str(m, "password"),
        fotoProfileId = RtdbClient.strOrNull(m, "foto_profile_id"),
        fcmToken = RtdbClient.strOrNull(m, "fcm_token"),
        statusAktif = RtdbClient.boolVal(m, "status_aktif", true),
        createdAt = RtdbClient.str(m, "created_at"),
        updatedAt = RtdbClient.str(m, "updated_at")
    )

    suspend fun loginWithEmailPassword(email: String, password: String): Karyawan {
        val normalized = email.trim().lowercase()
        require(normalized.isNotBlank() && password.isNotBlank()) {
            "Email dan password wajib diisi"
        }

        var firebaseAuthOk = false
        var firebaseUid: String? = null
        var firebaseDisplayName: String? = null
        try {
            val res = firebaseAuth.signInWithEmailAndPassword(normalized, password).await()
            firebaseAuthOk = res.user != null
            firebaseUid = res.user?.uid
            firebaseDisplayName = res.user?.displayName
        } catch (_: Exception) {
            firebaseAuthOk = false
        }

        val allKaryawan = RtdbClient.getList("karyawan").map(::mapToKaryawan)
        val matched = allKaryawan.firstOrNull { it.email.trim().lowercase() == normalized }

        val user = if (matched == null) {
            if (!firebaseAuthOk || firebaseUid == null) {
                throw IllegalArgumentException("Email atau password salah")
            }
            val now = RtdbClient.nowLocalIso()
            val newRole = if (allKaryawan.isEmpty()) "admin" else "karyawan"
            val newUser = Karyawan(
                id = firebaseUid,
                role = newRole,
                divisi = if (newRole == "admin") null else "kasir",
                nama = firebaseDisplayName?.takeIf { it.isNotBlank() } ?: normalized.substringBefore("@"),
                email = normalized,
                nomorHp = null,
                password = BusinessMath.hashPassword(password),
                statusAktif = true,
                createdAt = now,
                updatedAt = now
            )
            saveKaryawanToRtdb(newUser)
            newUser
        } else {
            if (!matched.statusAktif) {
                throw IllegalStateException("Akun tidak aktif, hubungi admin")
            }
            if (!firebaseAuthOk && !BusinessMath.verifyPassword(password, matched.password)) {
                throw IllegalArgumentException("Email atau password salah")
            }
            matched
        }

        sessionManager.saveSession(user)
        syncFcmToken(user.id)
        return user
    }

    suspend fun loginWithGoogleIdToken(idToken: String): Karyawan {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val authRes = firebaseAuth.signInWithCredential(credential).await()
        val fbUser = authRes.user ?: throw IllegalStateException("Login Google gagal")
        val normalized = (fbUser.email ?: "").trim().lowercase()
        require(normalized.isNotBlank()) { "Akun Google tidak memiliki email" }

        val allKaryawan = RtdbClient.getList("karyawan").map(::mapToKaryawan)
        val matched = allKaryawan.firstOrNull { it.email.trim().lowercase() == normalized }

        val user = if (matched != null) {
            if (!matched.statusAktif) {
                firebaseAuth.signOut()
                throw IllegalStateException("Akun tidak aktif, hubungi admin")
            }
            matched
        } else {
            val now = RtdbClient.nowLocalIso()
            val newRole = if (allKaryawan.isEmpty()) "admin" else "karyawan"
            val created = Karyawan(
                id = fbUser.uid,
                role = newRole,
                divisi = if (newRole == "admin") null else "kasir",
                nama = fbUser.displayName?.takeIf { it.isNotBlank() } ?: normalized.substringBefore("@"),
                email = normalized,
                nomorHp = null,
                password = "",
                statusAktif = true,
                createdAt = now,
                updatedAt = now
            )
            saveKaryawanToRtdb(created)
            created
        }

        sessionManager.saveSession(user)
        syncFcmToken(user.id)
        return user
    }

    suspend fun restoreSession(): Karyawan? {
        val saved = sessionManager.getSavedUserSnapshot() ?: return null
        return try {
            val freshMap = RtdbClient.getById("karyawan", saved.id)
            if (freshMap == null) {
                sessionManager.clearSession()
                null
            } else {
                val fresh = mapToKaryawan(freshMap)
                if (!fresh.statusAktif) {
                    logout()
                    null
                } else {
                    sessionManager.saveSession(fresh)
                    syncFcmToken(fresh.id)
                    fresh
                }
            }
        } catch (_: Exception) {
            // Offline fallback: use cached session snapshot
            saved
        }
    }

    fun logout() {
        try {
            firebaseAuth.signOut()
        } catch (_: Exception) {
        }
        sessionManager.clearSession()
    }

    private suspend fun syncFcmToken(karyawanId: String) {
        try {
            val token = FirebaseMessaging.getInstance().token.await()
            if (!token.isNullOrBlank()) {
                RtdbClient.updateRecord("karyawan", karyawanId, mapOf("fcm_token" to token))
            }
        } catch (_: Exception) {
        }
    }

    private suspend fun saveKaryawanToRtdb(user: Karyawan) {
        RtdbClient.setRecord(
            "karyawan",
            user.id,
            mapOf(
                "id" to user.id,
                "role" to user.role,
                "divisi" to user.divisi,
                "nama" to user.nama,
                "email" to user.email,
                "nomor_hp" to AesCryptoHelper.encrypt(user.nomorHp),
                "password" to user.password,
                "foto_profile_id" to user.fotoProfileId,
                "status_aktif" to user.statusAktif,
                "created_at" to user.createdAt,
                "updated_at" to user.updatedAt
            )
        )
    }
}
