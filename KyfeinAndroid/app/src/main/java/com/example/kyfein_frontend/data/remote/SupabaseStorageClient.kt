package com.example.kyfein_frontend.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.example.kyfein_frontend.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Direct Supabase Storage client mirroring supabase_storage.py & Flutter Supabase uploads:
 * - Bucket: Storage
 * - Folders: `menu/{id}.jpg` for menu images, `absensi/{jenis}_{id}.jpg` for absensi/izin/qris/profil
 * - Auto-rotates EXIF, resizes longest side <= 1280px, compresses JPEG q=85 (<= 5MB)
 */
object SupabaseStorageClient {
    private const val MAX_DIMENSION = 1280
    private const val JPEG_QUALITY = 85

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    fun objectPath(jenis: String, fotoId: String): String =
        if (jenis == "menu") "menu/$fotoId.jpg" else "absensi/${jenis}_$fotoId.jpg"

    fun buildPublicUrl(objectPath: String): String {
        val base = BuildConfig.SUPABASE_URL.trimEnd('/')
        val bucket = BuildConfig.SUPABASE_BUCKET.trim('/')
        val clean = objectPath.trimStart('/')
        return "$base/storage/v1/object/public/$bucket/$clean"
    }

    data class UploadedPhoto(
        val fotoId: String,
        val objectPath: String,
        val publicUrl: String
    )

    suspend fun uploadImageUri(
        context: Context,
        uri: Uri,
        jenis: String,
        uploaderId: String,
        claimImmediately: Boolean = false
    ): UploadedPhoto = withContext(Dispatchers.IO) {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Gagal membaca file gambar")
        uploadImageBytes(rawBytes, jenis, uploaderId, claimImmediately)
    }

    suspend fun uploadImageBytes(
        rawBytes: ByteArray,
        jenis: String,
        uploaderId: String,
        claimImmediately: Boolean = false
    ): UploadedPhoto = withContext(Dispatchers.IO) {
        val processed = normalizeAndCompressJpeg(rawBytes)
        val fotoId = UUID.randomUUID().toString()
        val path = objectPath(jenis, fotoId)
        val base = BuildConfig.SUPABASE_URL.trimEnd('/')
        val bucket = BuildConfig.SUPABASE_BUCKET.trim('/')
        val uploadUrl = "$base/storage/v1/object/$bucket/$path"

        val request = Request.Builder()
            .url(uploadUrl)
            .post(processed.toRequestBody("image/jpeg".toMediaType()))
            .header("apikey", BuildConfig.SUPABASE_KEY)
            .header("Authorization", "Bearer ${BuildConfig.SUPABASE_KEY}")
            .header("x-upsert", "true")
            .header("Cache-Control", "3600")
            .build()

        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                val err = resp.body?.string()?.take(200) ?: "HTTP ${resp.code}"
                throw RuntimeException("Upload foto Supabase gagal (${resp.code}): $err")
            }
        }

        val publicUrl = buildPublicUrl(path)
        // Store metadata record in RTDB `foto` node for cross-screen resolution
        RtdbClient.setRecord(
            "foto",
            fotoId,
            mapOf(
                "id" to fotoId,
                "jenis" to jenis,
                "path" to path,
                "supabase_url" to publicUrl,
                "uploader_id" to uploaderId,
                "dipakai" to claimImmediately,
                "created_at" to RtdbClient.nowLocalIso()
            )
        )
        UploadedPhoto(fotoId = fotoId, objectPath = path, publicUrl = publicUrl)
    }

    suspend fun deleteObjectByUrlOrPath(urlOrPath: String?): Boolean = withContext(Dispatchers.IO) {
        if (urlOrPath.isNullOrBlank()) return@withContext false
        val bucket = BuildConfig.SUPABASE_BUCKET.trim('/')
        val marker = "/storage/v1/object/public/$bucket/"
        val clean = if (urlOrPath.contains(marker)) {
            urlOrPath.substringAfter(marker).trimStart('/')
        } else if (urlOrPath.startsWith("http")) {
            return@withContext false
        } else {
            urlOrPath.trimStart('/')
        }
        val base = BuildConfig.SUPABASE_URL.trimEnd('/')
        val delUrl = "$base/storage/v1/object/$bucket/$clean"
        val req = Request.Builder()
            .url(delUrl)
            .delete()
            .header("apikey", BuildConfig.SUPABASE_KEY)
            .header("Authorization", "Bearer ${BuildConfig.SUPABASE_KEY}")
            .build()
        try {
            client.newCall(req).execute().use { it.code in listOf(200, 204, 404) }
        } catch (_: Exception) {
            false
        }
    }

    private fun normalizeAndCompressJpeg(rawBytes: ByteArray): ByteArray {
        val original = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
            ?: throw IllegalArgumentException("Format gambar tidak valid")

        val rotation = try {
            val exif = ExifInterface(ByteArrayInputStream(rawBytes))
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (_: Exception) {
            0f
        }

        val maxSide = max(original.width, original.height)
        val scale = if (maxSide > MAX_DIMENSION) MAX_DIMENSION.toFloat() / maxSide else 1f
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotation != 0f) postRotate(rotation)
        }

        val transformed = if (scale < 1f || rotation != 0f) {
            Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
        } else {
            original
        }

        val out = ByteArrayOutputStream()
        transformed.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        if (transformed !== original) original.recycle()
        transformed.recycle()
        return out.toByteArray()
    }
}
