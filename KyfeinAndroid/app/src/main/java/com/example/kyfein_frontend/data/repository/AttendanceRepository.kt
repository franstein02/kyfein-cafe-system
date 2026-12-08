package com.example.kyfein_frontend.data.repository

import com.example.kyfein_frontend.data.model.Absensi
import com.example.kyfein_frontend.data.model.AbsensiStatusToday
import com.example.kyfein_frontend.data.model.IzinRecord
import com.example.kyfein_frontend.data.model.JadwalShift
import com.example.kyfein_frontend.data.model.Karyawan
import com.example.kyfein_frontend.data.model.KonfigurasiLokasi
import com.example.kyfein_frontend.data.model.PendingApprovalItem
import com.example.kyfein_frontend.data.model.RequestOff
import com.example.kyfein_frontend.data.model.ShiftAktif
import com.example.kyfein_frontend.data.model.ShiftTemplate
import com.example.kyfein_frontend.data.model.TukarShift
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.example.kyfein_frontend.domain.BusinessMath
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

class AttendanceRepository {

    // ── Konfigurasi Lokasi (Geofence) ───────────────────────────────────────

    suspend fun getKonfigurasiLokasi(): KonfigurasiLokasi {
        val list = RtdbClient.getList("konfigurasi_lokasi")
        val m = list.firstOrNull { RtdbClient.str(it, "id") == "lokasi-utama" } ?: list.firstOrNull()
        return if (m == null) {
            KonfigurasiLokasi()
        } else {
            KonfigurasiLokasi(
                id = RtdbClient.str(m, "id", "lokasi-utama"),
                latitude = RtdbClient.dbl(m, "latitude", -7.83344070),
                longitude = RtdbClient.dbl(m, "longitude", 112.00330990),
                radiusMeter = RtdbClient.dbl(m, "radius_meter", 100.0),
                updatedBy = RtdbClient.strOrNull(m, "updated_by"),
                updatedAt = RtdbClient.str(m, "updated_at")
            )
        }
    }

    suspend fun updateKonfigurasiLokasi(
        latitude: Double,
        longitude: Double,
        radiusMeter: Double,
        updatedBy: String
    ): KonfigurasiLokasi {
        require(radiusMeter > 0) { "Radius harus lebih dari 0 meter" }
        val old = getKonfigurasiLokasi()
        val now = RtdbClient.nowLocalIso()
        val targetId = old.id.ifBlank { "lokasi-utama" }
        RtdbClient.setRecord(
            "konfigurasi_lokasi",
            targetId,
            mapOf(
                "id" to targetId,
                "latitude" to latitude,
                "longitude" to longitude,
                "radius_meter" to radiusMeter,
                "updated_by" to updatedBy,
                "updated_at" to now
            )
        )
        // Record configuration audit trail
        val logId = RtdbClient.newId("audit")
        RtdbClient.setRecord(
            "audit_log_konfigurasi",
            logId,
            mapOf(
                "id" to logId,
                "tabel" to "konfigurasi_lokasi",
                "row_id" to targetId,
                "data_lama" to "{\"lat\":${old.latitude},\"lng\":${old.longitude},\"radius\":${old.radiusMeter}}",
                "data_baru" to "{\"lat\":$latitude,\"lng\":$longitude,\"radius\":$radiusMeter}",
                "diubah_oleh" to updatedBy,
                "diubah_at" to now
            )
        )
        return KonfigurasiLokasi(targetId, latitude, longitude, radiusMeter, updatedBy, now)
    }

    // ── Shift Template CRUD ─────────────────────────────────────────────────

    suspend fun getShiftTemplates(): List<ShiftTemplate> {
        val raw = RtdbClient.getList("shift_template")
        if (raw.isEmpty()) {
            val now = RtdbClient.nowLocalIso()
            val defaults = listOf(
                ShiftTemplate("shift_1", "shift_1", "Shift 1", "08:00:00", "16:00:00", now),
                ShiftTemplate("shift_2", "shift_2", "Shift 2", "16:00:00", "23:00:00", now)
            )
            for (d in defaults) {
                RtdbClient.setRecord(
                    "shift_template",
                    d.id,
                    mapOf(
                        "id" to d.id,
                        "shift" to d.shift,
                        "nama" to d.nama,
                        "jam_mulai" to d.jamMulai,
                        "jam_selesai" to d.jamSelesai,
                        "updated_at" to now
                    )
                )
            }
            return defaults
        }
        return raw.map { m ->
            val slug = RtdbClient.str(m, "shift", RtdbClient.str(m, "id"))
            ShiftTemplate(
                id = RtdbClient.str(m, "id", slug),
                shift = slug,
                nama = RtdbClient.str(m, "nama"),
                jamMulai = RtdbClient.str(m, "jam_mulai", "08:00:00"),
                jamSelesai = RtdbClient.str(m, "jam_selesai", "16:00:00"),
                updatedAt = RtdbClient.str(m, "updated_at")
            )
        }.sortedWith(compareBy({ it.jamMulai }, { it.shift }))
    }

    suspend fun createShiftTemplate(nama: String, jamMulai: String, jamSelesai: String): ShiftTemplate {
        val cleanNama = nama.trim()
        require(cleanNama.isNotBlank()) { "Nama shift wajib diisi" }
        val tMulai = RtdbClient.parseLocalTime(jamMulai)
        val tSelesai = RtdbClient.parseLocalTime(jamSelesai)
        require(tSelesai.isAfter(tMulai)) { "Jam selesai harus lebih besar dari jam mulai" }

        val existing = getShiftTemplates()
        require(existing.none { it.displayTitle.equals(cleanNama, ignoreCase = true) }) {
            "Nama template shift '$cleanNama' sudah ada"
        }

        val baseSlug = cleanNama.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "shift" }
        var slug = baseSlug
        var suffix = 2
        while (existing.any { it.shift == slug || it.id == slug }) {
            slug = "${baseSlug}_$suffix"
            suffix++
        }
        val now = RtdbClient.nowLocalIso()
        val jm = formatTimeHms(jamMulai)
        val js = formatTimeHms(jamSelesai)
        RtdbClient.setRecord(
            "shift_template",
            slug,
            mapOf(
                "id" to slug,
                "shift" to slug,
                "nama" to cleanNama,
                "jam_mulai" to jm,
                "jam_selesai" to js,
                "updated_at" to now
            )
        )
        return ShiftTemplate(slug, slug, cleanNama, jm, js, now)
    }

    suspend fun updateShiftTemplate(
        id: String,
        nama: String,
        jamMulai: String,
        jamSelesai: String
    ) {
        val cleanNama = nama.trim()
        require(cleanNama.isNotBlank()) { "Nama shift wajib diisi" }
        val tMulai = RtdbClient.parseLocalTime(jamMulai)
        val tSelesai = RtdbClient.parseLocalTime(jamSelesai)
        require(tSelesai.isAfter(tMulai)) { "Jam selesai harus lebih besar dari jam mulai" }

        val existing = getShiftTemplates()
        require(existing.none { it.id != id && it.displayTitle.equals(cleanNama, ignoreCase = true) }) {
            "Nama template shift '$cleanNama' sudah ada"
        }
        RtdbClient.updateRecord(
            "shift_template",
            id,
            mapOf(
                "nama" to cleanNama,
                "jam_mulai" to formatTimeHms(jamMulai),
                "jam_selesai" to formatTimeHms(jamSelesai),
                "updated_at" to RtdbClient.nowLocalIso()
            )
        )
    }

    suspend fun deleteShiftTemplate(template: ShiftTemplate) {
        val all = getShiftTemplates()
        require(all.size > 1) { "Minimal harus ada 1 template shift" }
        val jadwals = RtdbClient.getList("jadwal_shift")
        require(jadwals.none { RtdbClient.str(it, "shift") == template.shift || RtdbClient.str(it, "shift_template_id") == template.id }) {
            "Template '${template.displayTitle}' sedang dipakai oleh jadwal shift"
        }
        RtdbClient.deleteRecord("shift_template", template.id)
    }

    // ── Jadwal Shift ────────────────────────────────────────────────────────

    suspend fun listJadwal(tanggal: String? = null, karyawanId: String? = null): List<JadwalShift> {
        val raw = RtdbClient.getList("jadwal_shift")
        val karyawanMap = RtdbClient.getMap("karyawan")
        val templates = getShiftTemplates().associateBy { it.shift }

        return raw.map { m ->
            val kId = RtdbClient.str(m, "karyawan_id")
            val shiftSlug = RtdbClient.str(m, "shift")
            JadwalShift(
                id = RtdbClient.str(m, "id"),
                karyawanId = kId,
                karyawanNama = karyawanMap[kId]?.let { RtdbClient.str(it, "nama") } ?: "",
                tanggal = RtdbClient.str(m, "tanggal"),
                shift = shiftSlug,
                shiftNama = RtdbClient.str(m, "shift_nama").ifBlank { templates[shiftSlug]?.displayTitle ?: "" },
                areaKerja = RtdbClient.str(m, "area_kerja", "kasir").lowercase(),
                shiftTemplateId = RtdbClient.strOrNull(m, "shift_template_id"),
                jamMulai = RtdbClient.str(m, "jam_mulai", "08:00:00"),
                jamSelesai = RtdbClient.str(m, "jam_selesai", "16:00:00"),
                dibuatOleh = RtdbClient.strOrNull(m, "dibuat_oleh"),
                createdAt = RtdbClient.str(m, "created_at"),
                updatedAt = RtdbClient.str(m, "updated_at")
            )
        }.filter { j ->
            (tanggal.isNullOrBlank() || j.tanggal == tanggal) &&
                (karyawanId.isNullOrBlank() || j.karyawanId == karyawanId)
        }.sortedWith(compareBy({ it.tanggal }, { it.jamMulai }, { it.karyawanNama.lowercase() }))
    }

    suspend fun createJadwal(
        karyawanId: String,
        tanggal: String,
        template: ShiftTemplate,
        areaKerja: String,
        jamMulai: String,
        jamSelesai: String,
        dibuatOleh: String
    ): JadwalShift {
        val tMulai = RtdbClient.parseLocalTime(jamMulai)
        val tSelesai = RtdbClient.parseLocalTime(jamSelesai)
        require(tSelesai.isAfter(tMulai)) { "Jam selesai harus lebih besar dari jam mulai" }

        val karyawanMap = RtdbClient.getById("karyawan", karyawanId)
            ?: throw IllegalArgumentException("Karyawan tidak ditemukan")
        require(RtdbClient.boolVal(karyawanMap, "status_aktif", true)) { "Karyawan tidak aktif" }

        val reqOffs = RtdbClient.getList("request_off")
        require(reqOffs.none {
            RtdbClient.str(it, "karyawan_id") == karyawanId && RtdbClient.str(it, "tanggal") == tanggal
        }) { "Karyawan ini sedang mengajukan Request Off pada tanggal $tanggal" }

        val existing = RtdbClient.getList("jadwal_shift")
        require(existing.none {
            RtdbClient.str(it, "karyawan_id") == karyawanId && RtdbClient.str(it, "tanggal") == tanggal
        }) { "Karyawan sudah memiliki jadwal pada tanggal $tanggal" }

        val id = RtdbClient.newId("jdw")
        val now = RtdbClient.nowLocalIso()
        val jm = formatTimeHms(jamMulai)
        val js = formatTimeHms(jamSelesai)
        RtdbClient.setRecord(
            "jadwal_shift",
            id,
            mapOf(
                "id" to id,
                "karyawan_id" to karyawanId,
                "tanggal" to tanggal,
                "shift" to template.shift,
                "shift_nama" to template.displayTitle,
                "area_kerja" to areaKerja.lowercase(),
                "shift_template_id" to template.id,
                "jam_mulai" to jm,
                "jam_selesai" to js,
                "dibuat_oleh" to dibuatOleh,
                "created_at" to now,
                "updated_at" to now
            )
        )
        return JadwalShift(
            id = id,
            karyawanId = karyawanId,
            karyawanNama = RtdbClient.str(karyawanMap, "nama"),
            tanggal = tanggal,
            shift = template.shift,
            shiftNama = template.displayTitle,
            areaKerja = areaKerja.lowercase(),
            shiftTemplateId = template.id,
            jamMulai = jm,
            jamSelesai = js,
            dibuatOleh = dibuatOleh,
            createdAt = now,
            updatedAt = now
        )
    }

    suspend fun deleteJadwal(jadwalId: String) {
        RtdbClient.deleteRecord("jadwal_shift", jadwalId)
    }

    // ── Active Shift Resolution (Canonical 3-hour tolerance + yesterday spillover) ──

    suspend fun getActiveShift(user: Karyawan): ShiftAktif? {
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val yesterday = today.minusDays(1)
        val todayStr = today.format(RtdbClient.dateFmt)
        val yesterdayStr = yesterday.format(RtdbClient.dateFmt)

        val myJadwals = listJadwal(karyawanId = user.id).filter {
            it.tanggal == todayStr || it.tanggal == yesterdayStr
        }
        if (myJadwals.isEmpty()) return null

        val absensiList = listAbsensi()
        val absByJadwal = absensiList.associateBy { it.jadwalShiftId }

        data class Candidate(val j: JadwalShift, val abs: Absensi?, val start: LocalDateTime, val end: LocalDateTime)

        val valid = myJadwals.mapNotNull { j ->
            val d = RtdbClient.parseLocalDate(j.tanggal) ?: return@mapNotNull null
            val jm = RtdbClient.parseLocalTime(j.jamMulai)
            val js = RtdbClient.parseLocalTime(j.jamSelesai)
            val start = LocalDateTime.of(d, jm)
            var end = LocalDateTime.of(d, js)
            if (!end.isAfter(start)) end = end.plusDays(1)
            val windowStart = d.atStartOfDay()
            val windowEnd = end.plusHours(BusinessMath.SHIFT_TOLERANSI_JAM)
            if (!now.isBefore(windowStart) && !now.isAfter(windowEnd)) {
                Candidate(j, absByJadwal[j.id], start, end)
            } else null
        }
        if (valid.isEmpty()) return null

        // Yesterday spillover if still open (not clocked out)
        val yesterdayOpen = valid.firstOrNull {
            it.j.tanggal == yesterdayStr && (it.abs == null || it.abs.jamPulang.isNullOrBlank())
        }
        val chosen = yesterdayOpen ?: valid.sortedWith(
            compareBy<Candidate>(
                { if (!it.abs?.jamPulang.isNullOrBlank()) 1 else 0 },
                { if (now.isBefore(it.start) || now.isAfter(it.end)) 1 else 0 },
                { if (it.abs != null && it.abs.jamPulang.isNullOrBlank()) 0 else 1 },
                { it.start }
            )
        ).first()

        val opnames = RtdbClient.getList("stok_opname").filter {
            RtdbClient.str(it, "jadwal_shift_id") == chosen.j.id
        }
        val opnameAwal = opnames.any { RtdbClient.str(it, "tipe") == "awal_shift" }
        val opnameAkhir = opnames.any { RtdbClient.str(it, "tipe") == "akhir_shift" }

        return ShiftAktif(
            jadwal = chosen.j,
            absensi = chosen.abs,
            opnameAwalSubmit = opnameAwal,
            opnameAkhirSubmit = opnameAkhir
        )
    }

    // ── Absensi Check-In / Check-Out ────────────────────────────────────────

    suspend fun listAbsensi(tanggal: String? = null): List<Absensi> {
        val raw = RtdbClient.getList("absensi")
        val karyawanMap = RtdbClient.getMap("karyawan")
        val jadwalMap = RtdbClient.getMap("jadwal_shift")
        val fotoMap = RtdbClient.getMap("foto")

        return raw.map { m ->
            val kId = RtdbClient.str(m, "karyawan_id")
            val fMasukId = RtdbClient.str(m, "foto_masuk_id")
            val fPulangId = RtdbClient.strOrNull(m, "foto_pulang_id")
            Absensi(
                id = RtdbClient.str(m, "id"),
                karyawanId = kId,
                karyawanNama = karyawanMap[kId]?.let { RtdbClient.str(it, "nama") } ?: "",
                jadwalShiftId = RtdbClient.str(m, "jadwal_shift_id"),
                jamMasuk = RtdbClient.str(m, "jam_masuk"),
                jamPulang = RtdbClient.strOrNull(m, "jam_pulang"),
                latMasuk = RtdbClient.dbl(m, "lat_masuk", 0.0),
                lngMasuk = RtdbClient.dbl(m, "lng_masuk", 0.0),
                latPulang = RtdbClient.dblOrNull(m, "lat_pulang"),
                lngPulang = RtdbClient.dblOrNull(m, "lng_pulang"),
                fotoMasukId = fMasukId,
                fotoMasukUrl = resolveFotoUrl(fMasukId, fotoMap),
                fotoPulangId = fPulangId,
                fotoPulangUrl = fPulangId?.let { resolveFotoUrl(it, fotoMap) },
                menitTelat = RtdbClient.intVal(m, "menit_telat", 0),
                izinTelatId = RtdbClient.strOrNull(m, "izin_telat_id"),
                statusPulang = RtdbClient.strOrNull(m, "status_pulang"),
                createdAt = RtdbClient.str(m, "created_at")
            )
        }.filter { a ->
            if (tanggal.isNullOrBlank()) true
            else {
                val jTanggal = jadwalMap[a.jadwalShiftId]?.let { RtdbClient.str(it, "tanggal") }
                jTanggal == tanggal || a.jamMasuk.startsWith(tanggal)
            }
        }.sortedByDescending { it.jamMasuk }
    }

    suspend fun getAbsensiStatusToday(user: Karyawan): AbsensiStatusToday {
        val lokasi = getKonfigurasiLokasi()
        val active = getActiveShift(user) ?: return AbsensiStatusToday(hasShift = false, lokasiCafe = lokasi)
        val izinTelat = listIzin("izin_telat", user.id).firstOrNull { it.jadwalShiftId == active.jadwal.id }
        val izinTidakMasuk = listIzin("izin_tidak_masuk", user.id).firstOrNull { it.jadwalShiftId == active.jadwal.id }
        return AbsensiStatusToday(
            hasShift = true,
            shift = active.jadwal,
            sudahMasuk = active.sudahAbsenMasuk,
            sudahPulang = active.sudahAbsenPulang,
            absensi = active.absensi,
            izinTelat = izinTelat,
            izinTidakMasuk = izinTidakMasuk,
            lokasiCafe = lokasi
        )
    }

    suspend fun absenMasuk(
        user: Karyawan,
        jadwalShiftId: String,
        lat: Double,
        lng: Double,
        fotoMasukId: String
    ): Absensi {
        val active = getActiveShift(user)
            ?: throw IllegalStateException("Tidak ada shift aktif saat ini")
        require(active.jadwal.id == jadwalShiftId) { "Shift tidak sesuai dengan jadwal aktif Anda" }
        require(!active.sudahAbsenMasuk) { "Anda sudah melakukan absen masuk pada shift ini" }
        require(fotoMasukId.isNotBlank()) { "Foto selfie absen masuk wajib diambil" }

        val approvedLeave = listIzin("izin_tidak_masuk", user.id).any {
            it.jadwalShiftId == jadwalShiftId && it.status == "disetujui"
        }
        require(!approvedLeave) { "Anda memiliki izin tidak masuk yang sudah disetujui untuk shift ini" }

        // Haversine geofencing validation
        val lokasi = getKonfigurasiLokasi()
        val dist = BusinessMath.haversineDistanceMeters(lat, lng, lokasi.latitude, lokasi.longitude)
        require(dist <= lokasi.radiusMeter) {
            "Posisi Anda di luar radius lokasi cafe (${String.format("%.1f", dist)}m > ${lokasi.radiusMeter.toInt()}m). Absen ditolak."
        }

        val now = LocalDateTime.now()
        val shiftDate = RtdbClient.parseLocalDate(active.jadwal.tanggal) ?: LocalDate.now()
        val shiftStart = LocalDateTime.of(shiftDate, RtdbClient.parseLocalTime(active.jadwal.jamMulai))
        var menitTelat = if (now.isAfter(shiftStart)) {
            Duration.between(shiftStart, now).toMinutes().toInt().coerceAtLeast(0)
        } else 0

        val approvedIzinTelat = listIzin("izin_telat", user.id).firstOrNull {
            it.jadwalShiftId == jadwalShiftId && it.status == "disetujui"
        }
        if (approvedIzinTelat != null) {
            menitTelat = 0
        }

        // Claim photo
        try {
            RtdbClient.updateRecord("foto", fotoMasukId, mapOf("dipakai" to true))
        } catch (_: Exception) {
        }

        val id = RtdbClient.newId("abs")
        val nowIso = now.format(RtdbClient.isoLocalFmt)
        RtdbClient.setRecord(
            "absensi",
            id,
            mapOf(
                "id" to id,
                "karyawan_id" to user.id,
                "jadwal_shift_id" to jadwalShiftId,
                "jam_masuk" to nowIso,
                "jam_pulang" to null,
                "lat_masuk" to lat,
                "lng_masuk" to lng,
                "lat_pulang" to null,
                "lng_pulang" to null,
                "foto_masuk_id" to fotoMasukId,
                "foto_pulang_id" to null,
                "menit_telat" to menitTelat,
                "izin_telat_id" to approvedIzinTelat?.id,
                "status_pulang" to null,
                "created_at" to nowIso
            )
        )
        return Absensi(
            id = id,
            karyawanId = user.id,
            karyawanNama = user.nama,
            jadwalShiftId = jadwalShiftId,
            jamMasuk = nowIso,
            latMasuk = lat,
            lngMasuk = lng,
            fotoMasukId = fotoMasukId,
            menitTelat = menitTelat,
            izinTelatId = approvedIzinTelat?.id,
            createdAt = nowIso
        )
    }

    suspend fun absenPulang(
        user: Karyawan,
        absensiId: String,
        lat: Double,
        lng: Double
    ): String {
        val absMap = RtdbClient.getById("absensi", absensiId)
            ?: throw IllegalArgumentException("Data absensi tidak ditemukan")
        require(RtdbClient.str(absMap, "karyawan_id") == user.id) { "Akses ditolak" }
        require(RtdbClient.strOrNull(absMap, "jam_pulang") == null) { "Anda sudah melakukan absen pulang" }

        val lokasi = getKonfigurasiLokasi()
        val dist = BusinessMath.haversineDistanceMeters(lat, lng, lokasi.latitude, lokasi.longitude)
        require(dist <= lokasi.radiusMeter) {
            "Posisi Anda di luar radius lokasi cafe (${String.format("%.1f", dist)}m > ${lokasi.radiusMeter.toInt()}m). Absen pulang ditolak."
        }

        val jadwalId = RtdbClient.str(absMap, "jadwal_shift_id")
        val jMap = RtdbClient.getById("jadwal_shift", jadwalId)
        val now = LocalDateTime.now()
        val statusPulang = if (jMap != null) {
            val d = RtdbClient.parseLocalDate(RtdbClient.str(jMap, "tanggal")) ?: LocalDate.now()
            val jm = RtdbClient.parseLocalTime(RtdbClient.str(jMap, "jam_mulai"))
            val js = RtdbClient.parseLocalTime(RtdbClient.str(jMap, "jam_selesai"))
            var endDt = LocalDateTime.of(d, js)
            if (!endDt.isAfter(LocalDateTime.of(d, jm))) endDt = endDt.plusDays(1)
            val maxEnd = endDt.plusMinutes(BusinessMath.TOLERANSI_PULANG_MENIT)
            if (now.isAfter(maxEnd)) "telat" else "tepat_waktu"
        } else "tepat_waktu"

        val nowIso = now.format(RtdbClient.isoLocalFmt)
        RtdbClient.updateRecord(
            "absensi",
            absensiId,
            mapOf(
                "jam_pulang" to nowIso,
                "lat_pulang" to lat,
                "lng_pulang" to lng,
                "status_pulang" to statusPulang
            )
        )
        return statusPulang
    }

    // ── Request Off ─────────────────────────────────────────────────────────

    suspend fun listRequestOff(): List<RequestOff> {
        val raw = RtdbClient.getList("request_off")
        val karyawanMap = RtdbClient.getMap("karyawan")
        return raw.map { m ->
            val kId = RtdbClient.str(m, "karyawan_id")
            RequestOff(
                id = RtdbClient.str(m, "id"),
                karyawanId = kId,
                karyawanNama = karyawanMap[kId]?.let { RtdbClient.str(it, "nama") } ?: "",
                tanggal = RtdbClient.str(m, "tanggal"),
                alasan = RtdbClient.str(m, "alasan"),
                diajukanAt = RtdbClient.str(m, "diajukan_at")
            )
        }.sortedByDescending { it.tanggal }
    }

    suspend fun createRequestOff(user: Karyawan, tanggal: String, alasan: String) {
        val cleanAlasan = alasan.trim()
        require(cleanAlasan.isNotBlank()) { "Alasan request off wajib diisi" }
        val targetDate = RtdbClient.parseLocalDate(tanggal)
            ?: throw IllegalArgumentException("Tanggal tidak valid")
        require(!targetDate.isBefore(LocalDate.now())) { "Tanggal request off minimal hari ini" }

        val existingOff = RtdbClient.getList("request_off")
        require(existingOff.none {
            RtdbClient.str(it, "karyawan_id") == user.id && RtdbClient.str(it, "tanggal") == tanggal
        }) { "Anda sudah mengajukan Request Off pada tanggal $tanggal" }

        val existingJadwal = RtdbClient.getList("jadwal_shift")
        require(existingJadwal.none {
            RtdbClient.str(it, "karyawan_id") == user.id && RtdbClient.str(it, "tanggal") == tanggal
        }) { "Anda sudah dijadwalkan bekerja pada tanggal $tanggal" }

        val id = RtdbClient.newId("off")
        RtdbClient.setRecord(
            "request_off",
            id,
            mapOf(
                "id" to id,
                "karyawan_id" to user.id,
                "tanggal" to tanggal,
                "alasan" to cleanAlasan,
                "diajukan_at" to RtdbClient.nowLocalIso()
            )
        )
    }

    suspend fun deleteRequestOff(id: String) {
        RtdbClient.deleteRecord("request_off", id)
    }

    // ── 2-Stage Tukar Shift ─────────────────────────────────────────────────

    suspend fun listTukarShift(user: Karyawan? = null): List<TukarShift> {
        val raw = RtdbClient.getList("tukar_shift")
        val karyawanMap = RtdbClient.getMap("karyawan")
        val jadwalMap = RtdbClient.getMap("jadwal_shift")

        return raw.map { m ->
            val pengajuId = RtdbClient.str(m, "karyawan_pengaju_id")
            val targetId = RtdbClient.str(m, "karyawan_target_id")
            val sAId = RtdbClient.str(m, "shift_a_id")
            val sBId = RtdbClient.str(m, "shift_b_id")
            val jA = jadwalMap[sAId]
            val jB = jadwalMap[sBId]
            val tgl = RtdbClient.str(m, "tanggal_shift").ifBlank { jA?.let { RtdbClient.str(it, "tanggal") } ?: "" }
            val infoA = jA?.let { "${RtdbClient.str(it, "shift")} (${RtdbClient.str(it, "jam_mulai").take(5)}-${RtdbClient.str(it, "jam_selesai").take(5)} · ${RtdbClient.str(it, "area_kerja")})" } ?: ""
            val infoB = jB?.let { "${RtdbClient.str(it, "shift")} (${RtdbClient.str(it, "jam_mulai").take(5)}-${RtdbClient.str(it, "jam_selesai").take(5)} · ${RtdbClient.str(it, "area_kerja")})" } ?: ""

            TukarShift(
                id = RtdbClient.str(m, "id"),
                shiftAId = sAId,
                shiftBId = sBId,
                karyawanPengajuId = pengajuId,
                karyawanTargetId = targetId,
                namaPengaju = karyawanMap[pengajuId]?.let { RtdbClient.str(it, "nama") } ?: "Karyawan",
                namaTarget = karyawanMap[targetId]?.let { RtdbClient.str(it, "nama") } ?: "Karyawan",
                tanggalShift = tgl,
                infoShiftA = infoA,
                infoShiftB = infoB,
                status = RtdbClient.str(m, "status", "pending"),
                statusTarget = RtdbClient.str(m, "status_target", "pending"),
                dikonfirmasiTargetAt = RtdbClient.strOrNull(m, "dikonfirmasi_target_at"),
                alasan = RtdbClient.str(m, "alasan"),
                diajukanAt = RtdbClient.str(m, "diajukan_at"),
                diprosesOleh = RtdbClient.strOrNull(m, "diproses_oleh"),
                diprosesAt = RtdbClient.strOrNull(m, "diproses_at")
            )
        }.filter { ts ->
            user == null || user.isAdminOrOwner ||
                ts.karyawanPengajuId == user.id || ts.karyawanTargetId == user.id
        }.sortedByDescending { it.diajukanAt }
    }

    suspend fun getAvailablePeerShifts(tanggal: String, myKaryawanId: String): List<JadwalShift> =
        listJadwal(tanggal = tanggal).filter { it.karyawanId != myKaryawanId }

    suspend fun createTukarShift(
        pengaju: Karyawan,
        shiftA: JadwalShift,
        shiftB: JadwalShift,
        alasan: String
    ) {
        val cleanAlasan = alasan.trim()
        require(cleanAlasan.isNotBlank()) { "Alasan tukar shift wajib diisi" }
        require(shiftA.karyawanId == pengaju.id) { "Shift A bukan milik Anda" }
        require(shiftB.karyawanId != pengaju.id) { "Tidak dapat tukar shift dengan diri sendiri" }
        require(shiftA.tanggal == shiftB.tanggal) { "Tukar shift harus pada tanggal yang sama" }
        val d = RtdbClient.parseLocalDate(shiftA.tanggal)
            ?: throw IllegalArgumentException("Tanggal shift tidak valid")
        require(!d.isBefore(LocalDate.now())) { "Tidak bisa tukar shift yang sudah lewat" }

        val pendingSwaps = RtdbClient.getList("tukar_shift").filter { RtdbClient.str(it, "status") == "pending" }
        require(pendingSwaps.none {
            val sa = RtdbClient.str(it, "shift_a_id")
            val sb = RtdbClient.str(it, "shift_b_id")
            sa == shiftA.id || sb == shiftA.id || sa == shiftB.id || sb == shiftB.id
        }) { "Salah satu shift sedang dalam pengajuan tukar shift lain" }

        val id = RtdbClient.newId("tukar")
        RtdbClient.setRecord(
            "tukar_shift",
            id,
            mapOf(
                "id" to id,
                "shift_a_id" to shiftA.id,
                "shift_b_id" to shiftB.id,
                "karyawan_pengaju_id" to pengaju.id,
                "karyawan_target_id" to shiftB.karyawanId,
                "tanggal_shift" to shiftA.tanggal,
                "status" to "pending",
                "status_target" to "pending",
                "dikonfirmasi_target_at" to null,
                "alasan" to cleanAlasan,
                "diajukan_at" to RtdbClient.nowLocalIso(),
                "diproses_oleh" to null,
                "diproses_at" to null
            )
        )
    }

    /** Stage 1: Peer confirmation */
    suspend fun konfirmasiTargetTukarShift(id: String, targetUser: Karyawan, decision: String) {
        require(decision in setOf("disetujui", "ditolak")) { "Status keputusan tidak valid" }
        val row = RtdbClient.getById("tukar_shift", id)
            ?: throw IllegalArgumentException("Pengajuan tukar shift tidak ditemukan")
        require(RtdbClient.str(row, "karyawan_target_id") == targetUser.id) { "Bukan target pengajuan ini" }
        require(RtdbClient.str(row, "status") == "pending" && RtdbClient.str(row, "status_target", "pending") == "pending") {
            "Pengajuan ini sudah diproses sebelumnya"
        }
        val now = RtdbClient.nowLocalIso()
        val updates = mutableMapOf<String, Any?>(
            "status_target" to decision,
            "dikonfirmasi_target_at" to now
        )
        if (decision == "ditolak") {
            updates["status"] = "ditolak"
            updates["diproses_oleh"] = targetUser.id
            updates["diproses_at"] = now
        }
        RtdbClient.updateRecord("tukar_shift", id, updates)
    }

    /** Stage 2: Admin final approval + atomic swap of karyawan_id on shift_a & shift_b */
    suspend fun approvalTukarShift(id: String, admin: Karyawan, decision: String) {
        require(decision in setOf("disetujui", "ditolak")) { "Status approval tidak valid" }
        val row = RtdbClient.getById("tukar_shift", id)
            ?: throw IllegalArgumentException("Pengajuan tukar shift tidak ditemukan")
        require(RtdbClient.str(row, "status") == "pending") { "Pengajuan sudah diproses sebelumnya" }

        val now = RtdbClient.nowLocalIso()
        if (decision == "disetujui") {
            require(RtdbClient.str(row, "status_target", "pending") == "disetujui") {
                "Rekan target belum menyetujui pengajuan tukar shift ini"
            }
            val shiftAId = RtdbClient.str(row, "shift_a_id")
            val shiftBId = RtdbClient.str(row, "shift_b_id")
            val pengajuId = RtdbClient.str(row, "karyawan_pengaju_id")
            val targetId = RtdbClient.str(row, "karyawan_target_id")
            val shiftA = RtdbClient.getById("jadwal_shift", shiftAId)
                ?: throw IllegalStateException("Shift pengaju tidak ditemukan")
            val shiftB = RtdbClient.getById("jadwal_shift", shiftBId)
                ?: throw IllegalStateException("Shift target tidak ditemukan")

            require(RtdbClient.str(shiftA, "karyawan_id") == pengajuId && RtdbClient.str(shiftB, "karyawan_id") == targetId) {
                "Kepemilikan shift sudah berubah, tidak dapat disetujui"
            }
            val absList = RtdbClient.getList("absensi")
            require(absList.none {
                val jId = RtdbClient.str(it, "jadwal_shift_id")
                jId == shiftAId || jId == shiftBId
            }) { "Salah satu shift sudah tercatat absensi" }

            // Swap karyawan_id on both jadwal_shift records
            RtdbClient.updateRecord("jadwal_shift", shiftAId, mapOf("karyawan_id" to targetId, "updated_at" to now))
            RtdbClient.updateRecord("jadwal_shift", shiftBId, mapOf("karyawan_id" to pengajuId, "updated_at" to now))
        }

        RtdbClient.updateRecord(
            "tukar_shift",
            id,
            mapOf(
                "status" to decision,
                "diproses_oleh" to admin.id,
                "diproses_at" to now
            )
        )
    }

    // ── Izin Terlambat & Izin Tidak Masuk ───────────────────────────────────

    suspend fun listIzin(tipe: String, karyawanId: String? = null): List<IzinRecord> {
        val node = if (tipe == "izin_tidak_masuk") "izin_tidak_masuk" else "izin_telat"
        val raw = RtdbClient.getList(node)
        val karyawanMap = RtdbClient.getMap("karyawan")
        val jadwalMap = RtdbClient.getMap("jadwal_shift")
        val fotoMap = RtdbClient.getMap("foto")

        return raw.map { m ->
            val kId = RtdbClient.str(m, "karyawan_id")
            val jId = RtdbClient.str(m, "jadwal_shift_id")
            val j = jadwalMap[jId]
            val fId = RtdbClient.strOrNull(m, "foto_id")
            IzinRecord(
                id = RtdbClient.str(m, "id"),
                tipe = node,
                karyawanId = kId,
                karyawanNama = karyawanMap[kId]?.let { RtdbClient.str(it, "nama") } ?: "Karyawan",
                jadwalShiftId = jId,
                tanggalShift = j?.let { RtdbClient.str(it, "tanggal") } ?: "",
                infoShift = j?.let { "${RtdbClient.str(it, "shift")} (${RtdbClient.str(it, "jam_mulai").take(5)}-${RtdbClient.str(it, "jam_selesai").take(5)})" } ?: "",
                alasan = RtdbClient.str(m, "alasan"),
                fotoId = fId,
                fotoUrl = fId?.let { resolveFotoUrl(it, fotoMap) },
                status = RtdbClient.str(m, "status", "pending"),
                diajukanAt = RtdbClient.str(m, "diajukan_at"),
                diprosesOleh = RtdbClient.strOrNull(m, "diproses_oleh"),
                diprosesAt = RtdbClient.strOrNull(m, "diproses_at")
            )
        }.filter { karyawanId.isNullOrBlank() || it.karyawanId == karyawanId }
            .sortedByDescending { it.diajukanAt }
    }

    suspend fun createIzinTelat(user: Karyawan, jadwalShiftId: String, alasan: String, fotoId: String?) {
        val clean = alasan.trim()
        require(clean.isNotBlank()) { "Alasan izin terlambat wajib diisi" }
        val absList = RtdbClient.getList("absensi")
        require(absList.none { RtdbClient.str(it, "jadwal_shift_id") == jadwalShiftId }) {
            "Anda sudah melakukan absensi pada shift ini"
        }
        val existing = RtdbClient.getList("izin_telat")
        require(existing.none {
            RtdbClient.str(it, "jadwal_shift_id") == jadwalShiftId && RtdbClient.str(it, "status") == "pending"
        }) { "Pengajuan izin telat pending sudah ada untuk shift ini" }

        if (!fotoId.isNullOrBlank()) {
            try { RtdbClient.updateRecord("foto", fotoId, mapOf("dipakai" to true)) } catch (_: Exception) {}
        }

        val id = RtdbClient.newId("izt")
        RtdbClient.setRecord(
            "izin_telat",
            id,
            mapOf(
                "id" to id,
                "karyawan_id" to user.id,
                "jadwal_shift_id" to jadwalShiftId,
                "alasan" to clean,
                "foto_id" to fotoId,
                "status" to "pending",
                "diajukan_at" to RtdbClient.nowLocalIso(),
                "diproses_oleh" to null,
                "diproses_at" to null
            )
        )
    }

    suspend fun createIzinTidakMasuk(user: Karyawan, jadwalShiftId: String, alasan: String, fotoId: String) {
        val clean = alasan.trim()
        require(clean.isNotBlank()) { "Alasan izin tidak masuk wajib diisi" }
        require(fotoId.isNotBlank()) { "Bukti foto wajib dilampirkan untuk izin tidak masuk" }
        val absList = RtdbClient.getList("absensi")
        require(absList.none { RtdbClient.str(it, "jadwal_shift_id") == jadwalShiftId }) {
            "Anda sudah melakukan absensi pada shift ini"
        }
        val existing = RtdbClient.getList("izin_tidak_masuk")
        require(existing.none {
            RtdbClient.str(it, "jadwal_shift_id") == jadwalShiftId && RtdbClient.str(it, "status") == "pending"
        }) { "Pengajuan izin tidak masuk pending sudah ada untuk shift ini" }

        try { RtdbClient.updateRecord("foto", fotoId, mapOf("dipakai" to true)) } catch (_: Exception) {}

        val id = RtdbClient.newId("izm")
        RtdbClient.setRecord(
            "izin_tidak_masuk",
            id,
            mapOf(
                "id" to id,
                "karyawan_id" to user.id,
                "jadwal_shift_id" to jadwalShiftId,
                "alasan" to clean,
                "foto_id" to fotoId,
                "status" to "pending",
                "diajukan_at" to RtdbClient.nowLocalIso(),
                "diproses_oleh" to null,
                "diproses_at" to null
            )
        )
    }

    suspend fun approvalIzin(tipe: String, id: String, admin: Karyawan, decision: String) {
        require(decision in setOf("disetujui", "ditolak")) { "Keputusan tidak valid" }
        val node = if (tipe == "izin_tidak_masuk") "izin_tidak_masuk" else "izin_telat"
        val row = RtdbClient.getById(node, id)
            ?: throw IllegalArgumentException("Data izin tidak ditemukan")
        require(RtdbClient.str(row, "status") == "pending") { "Izin sudah diproses sebelumnya" }
        RtdbClient.updateRecord(
            node,
            id,
            mapOf(
                "status" to decision,
                "diproses_oleh" to admin.id,
                "diproses_at" to RtdbClient.nowLocalIso()
            )
        )
    }

    // ── Dashboard Pending Approvals Aggregator ──────────────────────────────

    suspend fun getPendingApprovals(): List<PendingApprovalItem> {
        val today = RtdbClient.todayDate()
        val list = mutableListOf<PendingApprovalItem>()

        // Swap shift only where target already approved
        listTukarShift().filter { it.status == "pending" && it.statusTarget == "disetujui" }.forEach { ts ->
            list.add(
                PendingApprovalItem(
                    id = ts.id,
                    type = "swap_shift",
                    title = "Tukar Shift · ${ts.namaPengaju} ⇄ ${ts.namaTarget}",
                    subtitle = "${ts.tanggalShift} · ${ts.infoShiftA}",
                    tanggal = ts.tanggalShift,
                    alasan = ts.alasan
                )
            )
        }
        listIzin("izin_telat").filter { it.status == "pending" }.forEach { iz ->
            list.add(
                PendingApprovalItem(
                    id = iz.id,
                    type = "izin_telat",
                    title = "Izin Terlambat · ${iz.karyawanNama}",
                    subtitle = "${iz.tanggalShift} · ${iz.infoShift}",
                    tanggal = iz.tanggalShift,
                    alasan = iz.alasan,
                    fotoUrl = iz.fotoUrl
                )
            )
        }
        listIzin("izin_tidak_masuk").filter { it.status == "pending" }.forEach { iz ->
            list.add(
                PendingApprovalItem(
                    id = iz.id,
                    type = "izin_tidak_masuk",
                    title = "Izin Tidak Masuk · ${iz.karyawanNama}",
                    subtitle = "${iz.tanggalShift} · ${iz.infoShift}",
                    tanggal = iz.tanggalShift,
                    alasan = iz.alasan,
                    fotoUrl = iz.fotoUrl
                )
            )
        }
        listRequestOff().filter { it.tanggal >= today }.forEach { off ->
            list.add(
                PendingApprovalItem(
                    id = off.id,
                    type = "request_off",
                    title = "Request Off · ${off.karyawanNama}",
                    subtitle = "Tanggal libur: ${off.tanggal}",
                    tanggal = off.tanggal,
                    alasan = off.alasan
                )
            )
        }
        return list
    }

    private fun resolveFotoUrl(fotoId: String, fotoMap: Map<String, Map<String, Any?>>): String? {
        if (fotoId.startsWith("http", ignoreCase = true)) return fotoId
        val f = fotoMap[fotoId] ?: return null
        return RtdbClient.strOrNull(f, "supabase_url")
            ?: RtdbClient.strOrNull(f, "path")?.takeIf { it.startsWith("http", ignoreCase = true) }
    }

    private fun formatTimeHms(raw: String): String {
        val clean = raw.trim()
        return when {
            clean.length == 5 -> "$clean:00"
            clean.length >= 8 -> clean.take(8)
            else -> "08:00:00"
        }
    }
}
