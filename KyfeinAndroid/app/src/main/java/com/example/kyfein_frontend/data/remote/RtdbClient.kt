package com.example.kyfein_frontend.data.remote

import com.example.kyfein_frontend.BuildConfig
import com.example.kyfein_frontend.domain.AesCryptoHelper
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Centralized Firebase Realtime Database (RTDB) helper.
 * Skips `_template` placeholders and handles mixed MySQL-migrated types (1/0 vs true/false).
 */
object RtdbClient {
    private val db: FirebaseDatabase by lazy {
        FirebaseDatabase.getInstance(BuildConfig.FIREBASE_RTDB_URL)
    }

    private val rand = SecureRandom()
    val localZone: ZoneId = ZoneId.systemDefault()
    val dateFmt: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    val isoLocalFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

    fun ref(path: String): DatabaseReference = db.getReference(path)

    fun newId(prefix: String = "id"): String {
        val ts = System.currentTimeMillis().toString(36)
        val r = rand.nextInt(0xFFFFFF).toString(36).padStart(4, '0')
        return "$prefix-$ts-$r"
    }

    fun nowLocalIso(): String = LocalDateTime.now().format(isoLocalFmt)

    fun todayDate(): String = LocalDate.now().format(dateFmt)

    fun parseLocalDateTime(raw: String?): LocalDateTime? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim()
        return try {
            OffsetDateTime.parse(s).atZoneSameInstant(localZone).toLocalDateTime()
        } catch (_: Exception) {
            try {
                Instant.parse(s).atZone(localZone).toLocalDateTime()
            } catch (_: Exception) {
                try {
                    LocalDateTime.parse(s.replace(" ", "T").take(19))
                } catch (_: Exception) {
                    try {
                        LocalDate.parse(s.take(10)).atStartOfDay()
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        }
    }

    fun parseLocalDate(raw: String?): LocalDate? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim()
        return try {
            LocalDate.parse(s.take(10))
        } catch (_: Exception) {
            parseLocalDateTime(s)?.toLocalDate()
        }
    }

    fun parseLocalTime(raw: String?): LocalTime {
        if (raw.isNullOrBlank()) return LocalTime.MIDNIGHT
        val clean = raw.trim()
        return try {
            LocalTime.parse(if (clean.length == 5) "$clean:00" else clean.take(8))
        } catch (_: Exception) {
            LocalTime.MIDNIGHT
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun snapshotToMap(snap: DataSnapshot): Map<String, Map<String, Any?>> {
        if (!snap.exists()) return emptyMap()
        val out = LinkedHashMap<String, Map<String, Any?>>()
        for (child in snap.children) {
            val key = child.key ?: continue
            if (key == "_template") continue
            val raw = child.value as? Map<*, *> ?: continue
            val map = LinkedHashMap<String, Any?>()
            for ((k, v) in raw) {
                if (k != null) map[k.toString()] = v
            }
            if (!map.containsKey("id") || map["id"].toString().isBlank()) {
                map["id"] = key
            }
            out[key] = map
        }
        return out
    }

    suspend fun getMap(node: String): Map<String, Map<String, Any?>> = withContext(Dispatchers.IO) {
        val snap = ref(node).get().await()
        snapshotToMap(snap)
    }

    suspend fun getList(node: String): List<Map<String, Any?>> = withContext(Dispatchers.IO) {
        getMap(node).values.toList()
    }

    suspend fun getById(node: String, id: String): Map<String, Any?>? = withContext(Dispatchers.IO) {
        val snap = ref("$node/$id").get().await()
        if (!snap.exists()) return@withContext null
        val raw = snap.value as? Map<*, *> ?: return@withContext null
        val map = LinkedHashMap<String, Any?>()
        for ((k, v) in raw) {
            if (k != null) map[k.toString()] = v
        }
        if (!map.containsKey("id") || map["id"].toString().isBlank()) {
            map["id"] = id
        }
        map
    }

    suspend fun setRecord(node: String, id: String, data: Map<String, Any?>): Unit = withContext(Dispatchers.IO) {
        ref("$node/$id").setValue(data).await()
    }

    suspend fun updateRecord(node: String, id: String, data: Map<String, Any?>): Unit = withContext(Dispatchers.IO) {
        ref("$node/$id").updateChildren(data).await()
    }

    suspend fun deleteRecord(node: String, id: String): Unit = withContext(Dispatchers.IO) {
        ref("$node/$id").removeValue().await()
    }

    fun observeNode(node: String): Flow<List<Map<String, Any?>>> = callbackFlow {
        val query = ref(node)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(snapshotToMap(snapshot).values.toList())
            }

            override fun onCancelled(error: DatabaseError) {
                // Keep channel open; caller can fall back or retry
            }
        }
        query.addValueEventListener(listener)
        awaitClose { query.removeEventListener(listener) }
    }

    // ── Safe Type Coercion Helpers ──────────────────────────────────────────

    fun str(map: Map<String, Any?>, key: String, fallback: String = ""): String =
        map[key]?.toString() ?: fallback

    fun strOrNull(map: Map<String, Any?>, key: String): String? {
        val v = map[key]?.toString()?.trim()
        return if (v.isNullOrEmpty() || v.equals("null", ignoreCase = true)) null else v
    }

    fun decStrOrNull(map: Map<String, Any?>, key: String): String? {
        val raw = strOrNull(map, key) ?: return null
        return AesCryptoHelper.decrypt(raw)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun decDbl(map: Map<String, Any?>, key: String, fallback: Double = 0.0): Double =
        AesCryptoHelper.decryptDouble(map[key], fallback)

    fun decDblOrNull(map: Map<String, Any?>, key: String): Double? =
        AesCryptoHelper.decryptDoubleOrNull(map[key])

    fun dbl(map: Map<String, Any?>, key: String, fallback: Double = 0.0): Double {
        val v = map[key] ?: return fallback
        return when (v) {
            is Number -> v.toDouble()
            is String -> v.trim().replace(",", ".").toDoubleOrNull() ?: fallback
            else -> fallback
        }
    }

    fun dblOrNull(map: Map<String, Any?>, key: String): Double? {
        val v = map[key] ?: return null
        return when (v) {
            is Number -> v.toDouble()
            is String -> v.trim().replace(",", ".").toDoubleOrNull()
            else -> null
        }
    }

    fun intVal(map: Map<String, Any?>, key: String, fallback: Int = 0): Int {
        val v = map[key] ?: return fallback
        return when (v) {
            is Number -> v.toInt()
            is String -> v.trim().toDoubleOrNull()?.toInt() ?: fallback
            else -> fallback
        }
    }

    fun boolVal(map: Map<String, Any?>, key: String, fallback: Boolean = true): Boolean {
        val v = map[key] ?: return fallback
        return when (v) {
            is Boolean -> v
            is Number -> v.toInt() != 0
            is String -> when (v.trim().lowercase()) {
                "true", "1", "yes" -> true
                "false", "0", "no" -> false
                else -> fallback
            }
            else -> fallback
        }
    }
}
