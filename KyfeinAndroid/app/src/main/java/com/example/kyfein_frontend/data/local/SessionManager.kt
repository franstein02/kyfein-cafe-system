package com.example.kyfein_frontend.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.kyfein_frontend.BuildConfig
import com.example.kyfein_frontend.data.model.Karyawan
import com.example.kyfein_frontend.data.model.KyfeinNotification
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class SessionManager(context: Context) {
    private val gson = Gson()

    private val securePrefs: SharedPreferences = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "kyfein_secure_session",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) {
        context.getSharedPreferences("kyfein_secure_session_fallback", Context.MODE_PRIVATE)
    }

    private val appPrefs: SharedPreferences =
        context.getSharedPreferences("kyfein_app_prefs", Context.MODE_PRIVATE)

    fun saveSession(user: Karyawan) {
        securePrefs.edit()
            .putString(KEY_ID, user.id)
            .putString(KEY_ROLE, user.role)
            .putString(KEY_DIVISI, user.divisi)
            .putString(KEY_NAMA, user.nama)
            .putString(KEY_EMAIL, user.email)
            .putString(KEY_FOTO, user.fotoProfileId)
            .apply()
    }

    fun getSavedUserId(): String? = securePrefs.getString(KEY_ID, null)

    fun getSavedUserSnapshot(): Karyawan? {
        val id = securePrefs.getString(KEY_ID, null) ?: return null
        return Karyawan(
            id = id,
            role = securePrefs.getString(KEY_ROLE, "karyawan") ?: "karyawan",
            divisi = securePrefs.getString(KEY_DIVISI, "kasir"),
            nama = securePrefs.getString(KEY_NAMA, "") ?: "",
            email = securePrefs.getString(KEY_EMAIL, "") ?: "",
            fotoProfileId = securePrefs.getString(KEY_FOTO, null),
            statusAktif = true
        )
    }

    fun clearSession() {
        securePrefs.edit()
            .remove(KEY_ID)
            .remove(KEY_ROLE)
            .remove(KEY_DIVISI)
            .remove(KEY_NAMA)
            .remove(KEY_EMAIL)
            .remove(KEY_FOTO)
            .apply()
    }

    // ── Thermal Printer Paper Width (58mm / 80mm) ───────────────────────────
    fun getThermalPaperMm(): Int = appPrefs.getInt(KEY_PAPER_MM, 58)
    fun setThermalPaperMm(mm: Int) {
        appPrefs.edit().putInt(KEY_PAPER_MM, if (mm == 80) 80 else 58).apply()
    }

    // ── QR Meja Preferences ─────────────────────────────────────────────────
    fun getQrTableList(): List<String> {
        val raw = appPrefs.getString(KEY_QR_TABLES, null)
        if (raw.isNullOrBlank()) return (1..10).map { it.toString().padStart(2, '0') }
        return try {
            val type = object : TypeToken<List<String>>() {}.type
            gson.fromJson<List<String>>(raw, type).ifEmpty { (1..10).map { it.toString().padStart(2, '0') } }
        } catch (_: Exception) {
            (1..10).map { it.toString().padStart(2, '0') }
        }
    }

    fun saveQrTableList(tables: List<String>) {
        appPrefs.edit().putString(KEY_QR_TABLES, gson.toJson(tables)).apply()
    }

    fun getQrServerOrigin(): String {
        val saved = appPrefs.getString(KEY_QR_ORIGIN, null)?.trim()?.trimEnd('/')
        return if (saved.isNullOrBlank() || saved == "https://kasir.cafe-kyfein.com") {
            BuildConfig.DEFAULT_QR_ORDER_ORIGIN
        } else saved
    }

    fun saveQrServerOrigin(origin: String) {
        appPrefs.edit().putString(KEY_QR_ORIGIN, origin.trim().trimEnd('/')).apply()
    }

    // ── Notifications Local Store ───────────────────────────────────────────
    fun getNotifications(): List<KyfeinNotification> {
        val raw = appPrefs.getString(KEY_NOTIFICATIONS, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<KyfeinNotification>>() {}.type
            gson.fromJson<List<KyfeinNotification>>(raw, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addNotification(item: KyfeinNotification): List<KyfeinNotification> {
        val updated = (listOf(item) + getNotifications()).take(100)
        appPrefs.edit()
            .putString(KEY_NOTIFICATIONS, gson.toJson(updated))
            .putBoolean(KEY_HAS_UNREAD, true)
            .apply()
        return updated
    }

    fun hasUnreadNotifications(): Boolean = appPrefs.getBoolean(KEY_HAS_UNREAD, false)

    fun markNotificationsRead() {
        appPrefs.edit().putBoolean(KEY_HAS_UNREAD, false).apply()
    }

    fun clearNotifications() {
        appPrefs.edit()
            .remove(KEY_NOTIFICATIONS)
            .putBoolean(KEY_HAS_UNREAD, false)
            .apply()
    }

    // ── Gemini AI API Key (EncryptedSharedPreferences) ──────────────────────
    fun getGeminiApiKey(): String =
        securePrefs.getString(KEY_GEMINI_API, null)?.takeIf { it.isNotBlank() }
            ?: BuildConfig.GEMINI_API_KEY

    fun saveGeminiApiKey(apiKey: String) {
        securePrefs.edit().putString(KEY_GEMINI_API, apiKey.trim()).apply()
    }

    companion object {
        private const val KEY_ID = "karyawan_id"
        private const val KEY_ROLE = "role"
        private const val KEY_DIVISI = "divisi"
        private const val KEY_NAMA = "nama"
        private const val KEY_EMAIL = "email"
        private const val KEY_FOTO = "foto_profile"
        private const val KEY_PAPER_MM = "thermal_paper_mm"
        private const val KEY_QR_TABLES = "qr_meja_list"
        private const val KEY_QR_ORIGIN = "qr_meja_server_origin"
        private const val KEY_NOTIFICATIONS = "notifications"
        private const val KEY_HAS_UNREAD = "notifications_unread"
        private const val KEY_GEMINI_API = "gemini_api_key"
    }
}
