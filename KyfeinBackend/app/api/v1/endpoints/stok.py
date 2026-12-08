from datetime import datetime, date, time, timedelta
from typing import List, Optional, Literal, Union
from decimal import Decimal

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select, and_, or_, func
from sqlalchemy.orm import selectinload

from app.core.deps import get_db, get_current_user, require_roles
from app.core.utils import now_local
from app.models.stok import (
    StokGudang, StokTitik, BarangKeluar, BarangKeluarDetail,
    BarangMasuk, BarangMasukDetail, StokOpname, StokOpnameDetail, MutasiStok
)
from app.services.jadwal_service import get_shift_berjalan, require_on_duty_karyawan
from app.models.jadwal import JadwalShift
from app.models.absensi import Absensi
from app.models.master_data import Bahan, Menu, MenuResep, KategoriMenu
from app.models.transaksi import Transaksi, TransaksiDetail
from app.models.pengeluaran_internal import (
    PengeluaranInternal, PengeluaranInternalItem, PengeluaranInternalBahan
)
from app.models.karyawan import Karyawan
from app.schemas.stok import (
    StokOpnameCreate, StokOpnameOut,
    BarangKeluarCreate, BarangKeluarOut, BarangKeluarDetailOut, BarangKeluarRekapResponse,
    BarangMasukCreate, BarangMasukOut,
    BarangMasukRekapDetailOut, BarangMasukRekapItemOut, BarangMasukRekapResponse,
    StokGudangOut, StokGudangAdminOut, StokGudangBomItemOut, StokGudangUpdate,
    StokTitikOut, MutasiStokOut, OpnameTertundaOut,
    ShiftOpnameSnapshotOut, ShiftComparisonItemOut,
    OpnameHarianResponse, OpnameAuditResponse,
    OpnameHarianItemOut, OpnameHarianSesiOut,
    BOMItemDetailOut, OpnameAuditItemOut, OpnameAuditSummaryOut
)

router = APIRouter()


@router.post("/barang-masuk", response_model=BarangMasukOut)
async def record_barang_masuk(
    data: BarangMasukCreate,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user)
):
    """
    RECEIVING GOODS AT WAREHOUSE (BARANG MASUK):
    - Input list items (bahan_id, jumlah_kemasan_besar, jumlah_satuan_kecil, harga_total)
    - Updates stok_gudang (jumlah_kemasan_besar & jumlah_satuan_kecil)
    - Recalculates bahan.harga_rata_rata using Moving Weighted Average based on stock BEFORE addition
    """
    await require_on_duty_karyawan(db, current_user, now_local())
    if not data.items:
        raise HTTPException(status_code=400, detail="List items barang masuk tidak boleh kosong")

    new_bm = BarangMasuk(
        karyawan_id=current_user.id,
        catatan=data.catatan
    )
    db.add(new_bm)
    await db.flush()

    for item in data.items:
        bahan = await db.get(Bahan, item.bahan_id)
        if not bahan:
            raise HTTPException(status_code=404, detail=f"Bahan ID {item.bahan_id} tidak ditemukan")

        isi_per_kemasan = Decimal(str(bahan.isi_per_kemasan or 1))
        total_satuan_kecil_masuk = Decimal(str(item.jumlah_kemasan_besar)) * isi_per_kemasan + Decimal(str(item.jumlah_satuan_kecil))

        if total_satuan_kecil_masuk <= 0:
            raise HTTPException(status_code=400, detail=f"Jumlah barang masuk untuk bahan '{bahan.nama}' harus > 0")

        # Fetch or create StokGudang
        sg_res = await db.execute(select(StokGudang).where(StokGudang.bahan_id == item.bahan_id))
        sg = sg_res.scalars().first()
        if not sg:
            sg = StokGudang(
                bahan_id=item.bahan_id,
                jumlah_kemasan_besar=0,
                jumlah_satuan_kecil=Decimal('0')
            )
            db.add(sg)
            await db.flush()

        # Stock before addition
        total_satuan_kecil_lama = Decimal(str(sg.jumlah_kemasan_besar)) * isi_per_kemasan + Decimal(str(sg.jumlah_satuan_kecil))
        harga_rata_rata_lama = Decimal(str(bahan.harga_rata_rata or 0))
        harga_total_masuk = Decimal(str(item.harga_total))

        if total_satuan_kecil_lama <= 0:
            harga_satuan_masuk = harga_total_masuk / total_satuan_kecil_masuk if total_satuan_kecil_masuk > 0 else Decimal('0')
            harga_rata_rata_baru = harga_satuan_masuk
        else:
            harga_rata_rata_baru = (total_satuan_kecil_lama * harga_rata_rata_lama + harga_total_masuk) / (total_satuan_kecil_lama + total_satuan_kecil_masuk)

        bahan.harga_rata_rata = harga_rata_rata_baru

        # Update StokGudang
        sg.jumlah_kemasan_besar += item.jumlah_kemasan_besar
        sg.jumlah_satuan_kecil = Decimal(str(sg.jumlah_satuan_kecil)) + Decimal(str(item.jumlah_satuan_kecil))

        detail = BarangMasukDetail(
            barang_masuk_id=new_bm.id,
            bahan_id=item.bahan_id,
            jumlah_kemasan_besar=item.jumlah_kemasan_besar,
            jumlah_satuan_kecil=item.jumlah_satuan_kecil,
            harga_total=item.harga_total
        )
        db.add(detail)

    await db.commit()
    bm_res = await db.execute(
        select(BarangMasuk)
        .options(selectinload(BarangMasuk.details))
        .where(BarangMasuk.id == new_bm.id)
    )
    return bm_res.scalars().first()


@router.get("/barang-masuk", response_model=BarangMasukRekapResponse)
async def list_barang_masuk(
    tanggal_mulai: Optional[date] = None,
    tanggal_selesai: Optional[date] = None,
    area: Optional[Literal['bar', 'kitchen', 'semua']] = None,
    bahan_id: Optional[str] = None,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(require_roles(["admin"])),
):
    """
    Rekap riwayat barang masuk gudang beserta rincian kuantitas, harga per satuan/kemasan,
    total nilai belanja, serta perbandingan terhadap harga rata-rata (AVG) terkini.
    """
    stmt = (
        select(BarangMasuk)
        .options(
            selectinload(BarangMasuk.karyawan),
            selectinload(BarangMasuk.details).selectinload(BarangMasukDetail.bahan),
        )
        .order_by(BarangMasuk.waktu.desc(), BarangMasuk.created_at.desc())
    )
    if tanggal_mulai:
        stmt = stmt.where(BarangMasuk.waktu >= datetime.combine(tanggal_mulai, datetime.min.time()))
    if tanggal_selesai:
        stmt = stmt.where(BarangMasuk.waktu <= datetime.combine(tanggal_selesai, datetime.max.time()))

    batches = (await db.execute(stmt)).scalars().all()

    items_out: List[BarangMasukRekapItemOut] = []
    grand_total_nilai = Decimal("0.00")
    grand_total_items = 0

    for bm in batches:
        details_out: List[BarangMasukRekapDetailOut] = []
        batch_nilai = Decimal("0.00")

        for det in bm.details:
            b = det.bahan
            if not b:
                continue
            b_area = getattr(b, "area", "semua") or "semua"
            if bahan_id and det.bahan_id != bahan_id:
                continue
            if area and area != "semua" and b_area not in (area, "semua"):
                continue

            isi_raw = Decimal(str(b.isi_per_kemasan or 0))
            isi_eff = isi_raw if isi_raw > 0 else Decimal("1")
            total_kecil = (
                Decimal(str(det.jumlah_kemasan_besar or 0)) * isi_eff
                + Decimal(str(det.jumlah_satuan_kecil or 0))
            )
            harga_tot = Decimal(str(det.harga_total or 0)).quantize(Decimal("0.01"))
            harga_per_kecil = (
                (harga_tot / total_kecil).quantize(Decimal("0.01"))
                if total_kecil > 0
                else Decimal("0.00")
            )
            harga_per_kem = (
                ((harga_tot * isi_raw) / total_kecil).quantize(Decimal("0.01"))
                if (isi_raw > 0 and total_kecil > 0)
                else None
            )
            avg_now = Decimal(str(b.harga_rata_rata or 0)).quantize(Decimal("0.01"))
            selisih = (
                (harga_per_kecil - avg_now).quantize(Decimal("0.01"))
                if total_kecil > 0
                else None
            )

            details_out.append(
                BarangMasukRekapDetailOut(
                    id=det.id,
                    bahan_id=det.bahan_id,
                    nama_bahan=b.nama,
                    satuan=b.satuan,
                    area=b_area,
                    isi_per_kemasan=isi_raw,
                    jumlah_kemasan_besar=int(det.jumlah_kemasan_besar or 0),
                    jumlah_satuan_kecil=Decimal(str(det.jumlah_satuan_kecil or 0)),
                    total_satuan_kecil=total_kecil,
                    harga_total=harga_tot,
                    harga_per_satuan_kecil=harga_per_kecil,
                    harga_per_kemasan=harga_per_kem,
                    harga_rata_rata_saat_ini=avg_now,
                    selisih_vs_avg=selisih,
                )
            )
            batch_nilai += harga_tot

        if not details_out:
            continue

        details_out.sort(key=lambda x: x.nama_bahan.lower())
        batch_nilai_q = batch_nilai.quantize(Decimal("0.01"))
        items_out.append(
            BarangMasukRekapItemOut(
                id=bm.id,
                waktu=bm.waktu,
                karyawan_id=bm.karyawan_id,
                nama_karyawan=bm.karyawan.nama if bm.karyawan else "-",
                catatan=bm.catatan,
                jumlah_item=len(details_out),
                total_nilai=batch_nilai_q,
                details=details_out,
            )
        )
        grand_total_nilai += batch_nilai_q
        grand_total_items += len(details_out)

    return BarangMasukRekapResponse(
        total_transaksi=len(items_out),
        total_item_masuk=grand_total_items,
        total_nilai_pembelian=grand_total_nilai.quantize(Decimal("0.01")),
        items=items_out,
    )


@router.post("/opname", response_model=StokOpnameOut)
async def submit_stok_opname(
    data: StokOpnameCreate,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user)
):
    from app.core.config import settings
    from datetime import datetime, timedelta, time
    from app.services.jadwal_service import get_shift_berjalan
    from sqlalchemy import or_

    now = now_local()
    today = now.date()

    # 1. Resolve JadwalShift
    shift = None
    if data.jadwal_shift_id:
        shift = await db.get(JadwalShift, data.jadwal_shift_id)
        if not shift:
            raise HTTPException(status_code=404, detail="Jadwal shift tidak ditemukan")

    if not shift:
        active_shift = await get_shift_berjalan(db, current_user.id, now)
        if active_shift:
            shift = active_shift

    # Karyawan biasa TIDAK boleh meminjam shift orang lain atau membuat shift fiktif
    if not shift and current_user.role not in ["admin", "owner"]:
        raise HTTPException(
            status_code=403,
            detail="Akses ditolak: Anda sedang off-shift / libur (tidak memiliki jadwal shift aktif saat ini)."
        )

    # Fallback hanya untuk Admin/Owner
    if not shift and current_user.role in ["admin", "owner"]:
        shift_q = select(JadwalShift).where(
            and_(
                JadwalShift.tanggal == today,
                JadwalShift.area_kerja == data.titik
            )
        )
        shift_res = await db.execute(shift_q)
        shift = shift_res.scalars().first()

    if not shift and current_user.role in ["admin", "owner"]:
        any_shift_q = select(JadwalShift).where(JadwalShift.tanggal == today)
        any_shift_res = await db.execute(any_shift_q)
        shift = any_shift_res.scalars().first()

    if not shift and current_user.role in ["admin", "owner"]:
        test_shift_id = f"shift-{data.titik}-{today.strftime('%Y%m%d')}"
        shift = await db.get(JadwalShift, test_shift_id)
        if not shift:
            shift = JadwalShift(
                id=test_shift_id,
                karyawan_id=current_user.id,
                tanggal=today,
                shift='shift_1',
                area_kerja=data.titik,
                jam_mulai=time(0, 0),
                jam_selesai=time(23, 59, 59),
                dibuat_oleh=current_user.id,
                created_at=now,
                updated_at=now
            )
            db.add(shift)
            await db.flush()

    data.jadwal_shift_id = shift.id

    if shift.area_kerja == "kasir":
        raise HTTPException(
            status_code=400,
            detail="Shift kasir tidak memerlukan stok opname"
        )
    if shift.area_kerja != data.titik:
        raise HTTPException(
            status_code=400,
            detail="Titik opname harus sesuai dengan area_kerja shift"
        )

    is_susulan = False
    active_shift = await get_shift_berjalan(db, shift.karyawan_id, now)
    if active_shift and active_shift.id == shift.id:
        if current_user.role not in ["admin", "owner"] and shift.karyawan_id != current_user.id:
            raise HTTPException(
                status_code=403,
                detail="Tidak dapat mengisi opname untuk shift milik karyawan lain."
            )
        # Karyawan wajib sudah Absen Masuk (dan belum Absen Pulang) sebelum isi opname
        if current_user.role not in ["admin", "owner"]:
            abs_res = await db.execute(
                select(Absensi).where(
                    and_(
                        Absensi.jadwal_shift_id == shift.id,
                        Absensi.karyawan_id == current_user.id,
                    )
                )
            )
            abs_obj = abs_res.scalars().first()
            if not abs_obj:
                raise HTTPException(
                    status_code=403,
                    detail="Akses ditolak: Anda wajib melakukan Absen Masuk terlebih dahulu sebelum mengisi stok opname."
                )
            if abs_obj.jam_pulang is not None:
                raise HTTPException(
                    status_code=403,
                    detail="Akses ditolak: Anda sudah melakukan Absen Pulang pada shift ini."
                )
    else:
        toleransi_hours = getattr(settings, "SHIFT_TOLERANSI_JAM", 3)
        shift_end_datetime = datetime.combine(shift.tanggal, shift.jam_selesai)
        if shift.jam_selesai < shift.jam_mulai:
            shift_end_datetime += timedelta(days=1)
        window_end = shift_end_datetime + timedelta(hours=toleransi_hours)
        if now > window_end:
            if current_user.role not in ["admin", "owner"]:
                raise HTTPException(
                    status_code=403,
                    detail="Jendela shift sudah habis, hanya admin yang dapat menyusulkan opname"
                )
            is_susulan = True
        else:
            if current_user.role not in ["admin", "owner"]:
                raise HTTPException(
                    status_code=400,
                    detail="Shift belum berjalan"
                )

    if is_susulan:
        if not data.catatan or not data.catatan.strip():
            data.catatan = "Opname susulan otomatis"
        data.metode = 'hitung_manual'

    # Hapus opname yang sudah ada untuk shift & tipe ini jika user ingin mengupdate / menghitung ulang
    existing_opname = await db.execute(
        select(StokOpname).where(
            and_(
                StokOpname.jadwal_shift_id == shift.id,
                StokOpname.titik == data.titik,
                StokOpname.tipe == data.tipe
            )
        )
    )
    existing_obj = existing_opname.scalars().first()
    if existing_obj:
        await db.delete(existing_obj)
        await db.flush()

    prev_shift_query = await db.execute(
        select(JadwalShift)
        .where(
            and_(
                JadwalShift.area_kerja == data.titik,
                or_(
                    JadwalShift.tanggal < shift.tanggal,
                    and_(JadwalShift.tanggal == shift.tanggal, JadwalShift.jam_mulai < shift.jam_mulai)
                )
            )
        )
        .order_by(JadwalShift.tanggal.desc(), JadwalShift.jam_mulai.desc())
        .limit(1)
    )
    prev_shift = prev_shift_query.scalars().first()
    
    last_opname = None
    if prev_shift:
        last_opname_query = await db.execute(
            select(StokOpname)
            .where(
                and_(
                    StokOpname.jadwal_shift_id == prev_shift.id,
                    StokOpname.titik == data.titik,
                    StokOpname.tipe == 'akhir_shift'
                )
            )
        )
        last_opname = last_opname_query.scalars().first()

    if is_susulan:
        metode = 'hitung_manual'
    else:
        if data.tipe == 'akhir_shift':
            metode = 'hitung_manual'
        else:
            if last_opname and prev_shift and prev_shift.tanggal == shift.tanggal:
                metode = 'carry_forward'
            else:
                metode = 'hitung_manual'

    if data.tipe == 'akhir_shift':
        awal_opname = await db.execute(
            select(StokOpname).where(
                and_(
                    StokOpname.jadwal_shift_id == data.jadwal_shift_id,
                    StokOpname.titik == data.titik,
                    StokOpname.tipe == 'awal_shift'
                )
            )
        )
        if not awal_opname.scalars().first():
            raise HTTPException(
                status_code=400,
                detail="Opname awal_shift harus ada sebelum opname akhir_shift pada shift yang sama"
            )

    aggregated_client_items = {}
    if data.items:
        for it in data.items:
            aggregated_client_items[it.bahan_id] = aggregated_client_items.get(it.bahan_id, Decimal('0')) + Decimal(str(it.jumlah))

    opname_items = []
    if metode == 'carry_forward':
        prev_details_query = await db.execute(
            select(StokOpnameDetail).where(StokOpnameDetail.stok_opname_id == last_opname.id)
        )
        prev_details = prev_details_query.scalars().all()
        stok_map = {d.bahan_id: Decimal(str(d.jumlah)) for d in prev_details}

        bk_query = await db.execute(
            select(BarangKeluarDetail.bahan_id, BarangKeluarDetail.jumlah)
            .join(BarangKeluar, BarangKeluarDetail.barang_keluar_id == BarangKeluar.id)
            .where(
                and_(
                    BarangKeluar.titik_tujuan == data.titik,
                    BarangKeluar.waktu >= last_opname.waktu_opname
                )
            )
        )
        for b_id, b_jml in bk_query.all():
            stok_map[b_id] = stok_map.get(b_id, Decimal('0')) + Decimal(str(b_jml))

        for b_id, b_jml in stok_map.items():
            opname_items.append({"bahan_id": b_id, "jumlah": b_jml})

    else:
        if not aggregated_client_items:
            raise HTTPException(
                status_code=400,
                detail="Items opname fisik wajib diisi untuk hitung_manual."
            )
        for b_id, b_jml in aggregated_client_items.items():
            opname_items.append({"bahan_id": b_id, "jumlah": b_jml})

        if data.tipe == 'awal_shift' and last_opname:
            prev_details_query = await db.execute(
                select(StokOpnameDetail).where(StokOpnameDetail.stok_opname_id == last_opname.id)
            )
            prev_details = prev_details_query.scalars().all()
            exp_map = {d.bahan_id: Decimal(str(d.jumlah)) for d in prev_details}

            bk_query = await db.execute(
                select(BarangKeluarDetail.bahan_id, BarangKeluarDetail.jumlah)
                .join(BarangKeluar, BarangKeluarDetail.barang_keluar_id == BarangKeluar.id)
                .where(
                    and_(
                        BarangKeluar.titik_tujuan == data.titik,
                        BarangKeluar.waktu >= last_opname.waktu_opname
                    )
                )
            )
            for b_id, b_jml in bk_query.all():
                exp_map[b_id] = exp_map.get(b_id, Decimal('0')) + Decimal(str(b_jml))

            for b_id, phys_val in aggregated_client_items.items():
                exp_val = exp_map.get(b_id, Decimal('0'))
                if phys_val != exp_val:
                    mutasi = MutasiStok(
                        bahan_id=b_id,
                        titik=data.titik,
                        jadwal_shift_id=data.jadwal_shift_id,
                        tipe='selisih_handover',
                        jumlah_selisih=phys_val - exp_val,
                        keterangan=f"Selisih handover awal shift {data.titik} (fisik={phys_val}, ekspektasi={exp_val})"
                    )
                    db.add(mutasi)

    new_opname = StokOpname(
        jadwal_shift_id=data.jadwal_shift_id,
        titik=data.titik,
        tipe=data.tipe,
        metode=metode,
        karyawan_id=shift.karyawan_id,
        susulan=is_susulan,
        diinput_oleh=current_user.id if is_susulan else shift.karyawan_id,
        catatan=data.catatan,
        waktu_opname=now_local()
    )
    db.add(new_opname)
    await db.flush()

    # Cek shift yang lebih baru (apakah stok_titik perlu ditimpa?)
    newer_shift_query = await db.execute(
        select(JadwalShift)
        .join(StokOpname, StokOpname.jadwal_shift_id == JadwalShift.id)
        .where(
            and_(
                StokOpname.titik == data.titik,
                or_(
                    JadwalShift.tanggal > shift.tanggal,
                    and_(JadwalShift.tanggal == shift.tanggal, JadwalShift.jam_mulai > shift.jam_mulai)
                )
            )
        )
        .limit(1)
    )
    has_newer_opname = newer_shift_query.scalars().first() is not None

    stok_titik_diperbarui = not has_newer_opname

    for item in opname_items:
        detail = StokOpnameDetail(
            stok_opname_id=new_opname.id,
            bahan_id=item["bahan_id"],
            jumlah=item["jumlah"]
        )
        db.add(detail)

        if stok_titik_diperbarui:
            stok_titik_res = await db.execute(
                select(StokTitik).where(
                    and_(
                        StokTitik.bahan_id == item["bahan_id"],
                        StokTitik.titik == data.titik
                    )
                )
            )
            stok_titik_item = stok_titik_res.scalars().first()

            if stok_titik_item:
                stok_titik_item.jumlah = item["jumlah"]
            else:
                new_stok_titik = StokTitik(
                    bahan_id=item["bahan_id"],
                    titik=data.titik,
                    jumlah=item["jumlah"]
                )
                db.add(new_stok_titik)

    await db.commit()
    op_res = await db.execute(
        select(StokOpname)
        .options(selectinload(StokOpname.details))
        .where(StokOpname.id == new_opname.id)
    )
    
    opname_out = op_res.scalars().first()
    setattr(opname_out, 'stok_titik_diperbarui', stok_titik_diperbarui)
    return opname_out

@router.post("/barang-keluar", response_model=BarangKeluarOut)
async def record_barang_keluar(
    data: BarangKeluarCreate,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user)
):
    """
    TRANSFER GUDANG -> TITIK (BAR / KITCHEN / EKSTERNAL):
    - Karyawan wajib on-duty (punya jadwal shift berjalan dan sudah absen masuk).
    - Jika titik_tujuan='eksternal' (mis. cafe cabang lain):
      * Hanya Admin/Owner yang dapat mencatat transfer eksternal.
      * Wajib mengisi nama tujuan_eksternal.
      * Nilai barang keluar (qty x harga_rata_rata) dicatat agar dikeluarkan dari beban belanja bahan
        & arus kas cafe ini sehingga TIDAK merusak perhitungan BOM, HPP, maupun laba bersih.
    - Mengurangi stok_gudang secara presisi (konversi kemasan besar otomatis jika eceran tidak cukup).
    """
    now = now_local()
    active_shift = await require_on_duty_karyawan(db, current_user, now)

    if not data.items:
        raise HTTPException(status_code=400, detail="List items barang keluar tidak boleh kosong")

    if data.titik_tujuan == "eksternal":
        if current_user.role not in ["admin", "owner"]:
            raise HTTPException(
                status_code=403,
                detail="Hanya Admin/Owner yang dapat mencatat barang keluar ke pihak eksternal (cabang lain).",
            )
        if not data.tujuan_eksternal or not data.tujuan_eksternal.strip():
            raise HTTPException(
                status_code=400,
                detail="Nama tujuan eksternal (misal: Cafe Cabang Lain) wajib diisi.",
            )
    elif current_user.role == "karyawan" and active_shift:
        if active_shift.area_kerja in ["bar", "kitchen"] and active_shift.area_kerja != data.titik_tujuan:
            raise HTTPException(
                status_code=400,
                detail=f"Titik tujuan barang keluar ('{data.titik_tujuan}') harus sesuai dengan area_kerja shift aktif Anda ('{active_shift.area_kerja}')."
            )

    new_bk = BarangKeluar(
        titik_tujuan=data.titik_tujuan,
        tujuan_eksternal=(data.tujuan_eksternal or "").strip() or None if data.titik_tujuan == "eksternal" else None,
        catatan=(data.catatan or "").strip() or None,
        nilai_keluar=Decimal("0.00"),
        karyawan_id=current_user.id,
        waktu=now
    )
    db.add(new_bk)
    await db.flush()

    total_nilai_keluar = Decimal("0.00")
    for item in data.items:
        bahan = await db.get(Bahan, item.bahan_id)
        if not bahan:
            raise HTTPException(status_code=404, detail=f"Bahan ID {item.bahan_id} tidak ditemukan")

        isi_raw = Decimal(str(bahan.isi_per_kemasan or 0))
        isi_eff = isi_raw if isi_raw > 0 else Decimal("1")

        req_kemasan = int(item.jumlah_kemasan_besar or 0)
        req_kecil = Decimal(str(item.jumlah_satuan_kecil or 0))
        if req_kemasan > 0 or req_kecil > 0:
            qty_keluar = Decimal(req_kemasan) * isi_eff + req_kecil
        else:
            qty_keluar = Decimal(str(item.jumlah or 0))

        if qty_keluar <= 0:
            raise HTTPException(
                status_code=400,
                detail=f"Jumlah keluar untuk bahan '{bahan.nama}' harus lebih dari 0.",
            )

        harga_avg = Decimal(str(bahan.harga_rata_rata or 0)).quantize(Decimal("0.01"))
        sub_nilai = (qty_keluar * harga_avg).quantize(Decimal("0.01"))
        total_nilai_keluar += sub_nilai

        detail = BarangKeluarDetail(
            barang_keluar_id=new_bk.id,
            bahan_id=item.bahan_id,
            jumlah=qty_keluar,
            harga_satuan=harga_avg,
            subtotal_nilai=sub_nilai,
        )
        db.add(detail)

        sg_res = await db.execute(select(StokGudang).where(StokGudang.bahan_id == item.bahan_id))
        sg = sg_res.scalars().first()
        if sg:
            total_kecil = (
                Decimal(str(sg.jumlah_kemasan_besar or 0)) * isi_eff
                + Decimal(str(sg.jumlah_satuan_kecil or 0))
            )
            if total_kecil < qty_keluar:
                raise HTTPException(
                    status_code=400,
                    detail=f"Stok gudang untuk bahan '{bahan.nama}' tidak mencukupi"
                )
            if (
                req_kemasan > 0
                and int(sg.jumlah_kemasan_besar or 0) >= req_kemasan
                and Decimal(str(sg.jumlah_satuan_kecil or 0)) >= req_kecil
            ):
                sg.jumlah_kemasan_besar = int(sg.jumlah_kemasan_besar or 0) - req_kemasan
                sg.jumlah_satuan_kecil = Decimal(str(sg.jumlah_satuan_kecil or 0)) - req_kecil
            elif req_kemasan == 0 and Decimal(str(sg.jumlah_satuan_kecil or 0)) >= qty_keluar:
                sg.jumlah_satuan_kecil = Decimal(str(sg.jumlah_satuan_kecil)) - qty_keluar
            else:
                sisa_total = total_kecil - qty_keluar
                if isi_raw > 0:
                    new_kemasan = int(sisa_total // isi_raw)
                    sg.jumlah_kemasan_besar = new_kemasan
                    sg.jumlah_satuan_kecil = sisa_total - (Decimal(new_kemasan) * isi_raw)
                else:
                    sg.jumlah_kemasan_besar = 0
                    sg.jumlah_satuan_kecil = sisa_total

    new_bk.nilai_keluar = total_nilai_keluar.quantize(Decimal("0.01"))
    await db.commit()
    bk_res = await db.execute(
        select(BarangKeluar)
        .options(
            selectinload(BarangKeluar.karyawan),
            selectinload(BarangKeluar.details).selectinload(BarangKeluarDetail.bahan),
        )
        .where(BarangKeluar.id == new_bk.id)
    )
    saved = bk_res.scalars().first()
    return _serialize_barang_keluar(saved, include_pricing=current_user.role in ["admin", "owner"])


def _serialize_barang_keluar(r: BarangKeluar, include_pricing: bool = True) -> BarangKeluarOut:
    details_out: List[BarangKeluarDetailOut] = []
    for d in r.details:
        b = d.bahan
        isi_raw = Decimal(str(b.isi_per_kemasan or 0)) if b else Decimal("0")
        qty_tot = Decimal(str(d.jumlah or 0))
        if isi_raw > 0:
            jml_kemasan = int(qty_tot // isi_raw)
            sisa_kecil = qty_tot - (Decimal(jml_kemasan) * isi_raw)
        else:
            jml_kemasan = 0
            sisa_kecil = qty_tot
        details_out.append(
            BarangKeluarDetailOut(
                id=d.id,
                bahan_id=d.bahan_id,
                nama_bahan=b.nama if b else "-",
                satuan=b.satuan if b else "",
                isi_per_kemasan=isi_raw,
                jumlah_kemasan_besar=jml_kemasan,
                jumlah_satuan_kecil=sisa_kecil,
                jumlah=qty_tot,
                harga_satuan=Decimal(str(d.harga_satuan or 0)) if include_pricing else Decimal("0"),
                subtotal_nilai=Decimal(str(d.subtotal_nilai or 0)) if include_pricing else Decimal("0"),
            )
        )
    nilai = Decimal(str(r.nilai_keluar or 0)).quantize(Decimal("0.01")) if include_pricing else Decimal("0.00")
    return BarangKeluarOut(
        id=r.id,
        titik_tujuan=r.titik_tujuan,
        tujuan_eksternal=r.tujuan_eksternal,
        catatan=r.catatan,
        nilai_keluar=nilai,
        karyawan_id=r.karyawan_id,
        nama_karyawan=r.karyawan.nama if r.karyawan else "-",
        waktu=r.waktu,
        details=details_out,
    )


@router.get("/barang-keluar", response_model=BarangKeluarRekapResponse)
async def list_barang_keluar(
    titik_tujuan: Optional[Literal['bar', 'kitchen', 'eksternal']] = None,
    tanggal_mulai: Optional[date] = None,
    tanggal_selesai: Optional[date] = None,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user),
):
    """
    Rekap riwayat barang keluar gudang (Bar, Kitchen, dan Transfer Eksternal) untuk audit.
    - Admin/Owner melihat seluruh riwayat beserta nilai AVG rupiah.
    - Karyawan on-duty dapat melihat riwayat keluar (qty kemasan & satuan) tanpa nominal rupiah.
    """
    is_admin = current_user.role in ["admin", "owner"]
    if not is_admin:
        await require_on_duty_karyawan(db, current_user, now_local())

    stmt = (
        select(BarangKeluar)
        .options(
            selectinload(BarangKeluar.karyawan),
            selectinload(BarangKeluar.details).selectinload(BarangKeluarDetail.bahan),
        )
        .order_by(BarangKeluar.waktu.desc(), BarangKeluar.created_at.desc())
    )
    if titik_tujuan:
        stmt = stmt.where(BarangKeluar.titik_tujuan == titik_tujuan)
    if tanggal_mulai:
        stmt = stmt.where(BarangKeluar.waktu >= datetime.combine(tanggal_mulai, datetime.min.time()))
    if tanggal_selesai:
        stmt = stmt.where(BarangKeluar.waktu <= datetime.combine(tanggal_selesai, datetime.max.time()))

    rows = (await db.execute(stmt)).scalars().all()
    items_out: List[BarangKeluarOut] = []
    tot_keluar = Decimal("0.00")
    tot_eksternal = Decimal("0.00")
    tot_items = 0

    for r in rows:
        out_item = _serialize_barang_keluar(r, include_pricing=is_admin)
        tot_items += len(out_item.details)
        if is_admin:
            tot_keluar += out_item.nilai_keluar
            if r.titik_tujuan == "eksternal":
                tot_eksternal += out_item.nilai_keluar
        items_out.append(out_item)

    return BarangKeluarRekapResponse(
        total_transaksi=len(items_out),
        total_item_keluar=tot_items,
        total_nilai_keluar=tot_keluar.quantize(Decimal("0.01")),
        total_nilai_eksternal=tot_eksternal.quantize(Decimal("0.01")),
        items=items_out,
    )

async def _build_stok_gudang_admin_list(
    db: AsyncSession,
    items: List[StokGudang],
) -> List[StokGudangAdminOut]:
    """Bangun respons StokGudang khusus admin/owner lengkap dengan harga AVG & biaya per BOM."""
    if not items:
        return []

    bahan_ids = [item.bahan_id for item in items if item.bahan_id]
    bom_map: dict[str, List[MenuResep]] = {}
    if bahan_ids:
        resep_res = await db.execute(
            select(MenuResep)
            .join(Menu, MenuResep.menu_id == Menu.id)
            .options(selectinload(MenuResep.menu).selectinload(Menu.kategori))
            .where(
                and_(
                    MenuResep.bahan_id.in_(bahan_ids),
                    Menu.status_aktif == True,
                )
            )
            .order_by(Menu.kode_menu.asc(), Menu.nama.asc())
        )
        for mr in resep_res.scalars().all():
            bom_map.setdefault(mr.bahan_id, []).append(mr)

    out: List[StokGudangAdminOut] = []
    for item in items:
        b = item.bahan
        avg = Decimal(str(b.harga_rata_rata or 0)).quantize(Decimal("0.01")) if b else Decimal("0.00")
        isi_raw = Decimal(str(b.isi_per_kemasan or 0)) if b else Decimal("0")
        isi_eff = isi_raw if isi_raw > 0 else Decimal("1")
        avg_kemasan = (avg * isi_raw).quantize(Decimal("0.01")) if isi_raw > 0 else None
        total_kecil = (
            Decimal(str(item.jumlah_kemasan_besar or 0)) * isi_eff
            + Decimal(str(item.jumlah_satuan_kecil or 0))
        )
        nilai_persediaan = (total_kecil * avg).quantize(Decimal("0.01"))

        bom_list: List[StokGudangBomItemOut] = []
        for mr in bom_map.get(item.bahan_id, []):
            menu = mr.menu
            if not menu:
                continue
            qty = Decimal(str(mr.jumlah_terpakai or 0))
            biaya_porsi = (qty * avg).quantize(Decimal("0.01"))
            est_porsi = int(total_kecil // qty) if qty > 0 else None
            bom_list.append(
                StokGudangBomItemOut(
                    menu_id=menu.id,
                    kode_menu=menu.kode_menu,
                    nama_menu=menu.nama,
                    area_produksi=menu.kategori.area_produksi if menu.kategori else None,
                    jumlah_terpakai=qty,
                    biaya_per_porsi=biaya_porsi,
                    estimasi_porsi=est_porsi,
                )
            )

        out.append(
            StokGudangAdminOut(
                id=item.id,
                bahan_id=item.bahan_id,
                nama_bahan=b.nama if b else None,
                jumlah_kemasan_besar=int(item.jumlah_kemasan_besar or 0),
                jumlah_satuan_kecil=Decimal(str(item.jumlah_satuan_kecil or 0)),
                updated_at=item.updated_at,
                bahan=b,
                harga_rata_rata=avg,
                harga_rata_rata_per_kemasan=avg_kemasan,
                nilai_persediaan=nilai_persediaan,
                bom_pemakaian=bom_list,
            )
        )
    return out


# --- VIEW ENDPOINTS ---
@router.get("/stok-gudang", response_model=Union[List[StokGudangAdminOut], List[StokGudangOut]])
@router.get("/gudang", response_model=Union[List[StokGudangAdminOut], List[StokGudangOut]], include_in_schema=False)
async def list_stok_gudang(
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user)
):
    await require_on_duty_karyawan(db, current_user, now_local())
    result = await db.execute(
        select(StokGudang)
        .join(Bahan, StokGudang.bahan_id == Bahan.id)
        .options(selectinload(StokGudang.bahan))
        .order_by(Bahan.nama.asc())
    )
    items = result.scalars().all()
    if current_user.role in ["admin", "owner"]:
        return await _build_stok_gudang_admin_list(db, items)
    for item in items:
        if item.bahan:
            setattr(item, 'nama_bahan', item.bahan.nama)
    return [StokGudangOut.model_validate(item) for item in items]

@router.put("/stok-gudang/{id_or_bahan_id}", response_model=StokGudangAdminOut)
@router.patch("/stok-gudang/{id_or_bahan_id}", response_model=StokGudangAdminOut)
@router.put("/gudang/{id_or_bahan_id}", response_model=StokGudangAdminOut, include_in_schema=False)
@router.patch("/gudang/{id_or_bahan_id}", response_model=StokGudangAdminOut, include_in_schema=False)
async def update_stok_gudang(
    id_or_bahan_id: str,
    payload: StokGudangUpdate,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(require_roles(["admin"]))
):
    """
    Update stok gudang langsung (jumlah kemasan besar, eceran, isi per kemasan, stok minimum).
    """
    stmt = (
        select(StokGudang)
        .options(selectinload(StokGudang.bahan))
        .where(or_(StokGudang.id == id_or_bahan_id, StokGudang.bahan_id == id_or_bahan_id))
    )
    result = await db.execute(stmt)
    stok = result.scalars().first()

    if not stok:
        b_res = await db.execute(select(Bahan).where(Bahan.id == id_or_bahan_id))
        bahan = b_res.scalars().first()
        if not bahan:
            raise HTTPException(status_code=404, detail="Bahan tidak ditemukan")
        stok = StokGudang(
            bahan_id=bahan.id,
            jumlah_kemasan_besar=payload.jumlah_kemasan_besar if payload.jumlah_kemasan_besar is not None else 0,
            jumlah_satuan_kecil=payload.jumlah_satuan_kecil if payload.jumlah_satuan_kecil is not None else Decimal('0'),
            updated_at=now_local()
        )
        db.add(stok)
        await db.flush()
        stok.bahan = bahan
    else:
        if payload.jumlah_kemasan_besar is not None:
            stok.jumlah_kemasan_besar = payload.jumlah_kemasan_besar
        if payload.jumlah_satuan_kecil is not None:
            stok.jumlah_satuan_kecil = payload.jumlah_satuan_kecil
        stok.updated_at = now_local()

    if stok.bahan:
        if payload.stok_minimum is not None:
            stok.bahan.stok_minimum = payload.stok_minimum
        if payload.isi_per_kemasan is not None:
            stok.bahan.isi_per_kemasan = payload.isi_per_kemasan
        setattr(stok, 'nama_bahan', stok.bahan.nama)

    await db.commit()
    refreshed_res = await db.execute(
        select(StokGudang)
        .options(selectinload(StokGudang.bahan))
        .where(StokGudang.id == stok.id)
    )
    refreshed = refreshed_res.scalars().first()
    return (await _build_stok_gudang_admin_list(db, [refreshed]))[0]

@router.get("/stok-titik", response_model=List[StokTitikOut])
async def list_stok_titik(
    titik: Optional[Literal['bar', 'kitchen']] = None,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user)
):
    await require_on_duty_karyawan(db, current_user, now_local())
    query = select(StokTitik).join(Bahan, StokTitik.bahan_id == Bahan.id).options(selectinload(StokTitik.bahan))
    if titik:
        query = query.where(StokTitik.titik == titik, Bahan.area.in_([titik, 'semua']))
    result = await db.execute(query.order_by(Bahan.nama.asc()))
    items = result.scalars().all()
    for item in items:
        if item.bahan:
            setattr(item, 'nama_bahan', item.bahan.nama)
    return items

@router.get("/mutasi-stok", response_model=List[MutasiStokOut])
async def list_mutasi_stok(
    titik: Optional[Literal['bar', 'kitchen']] = None,
    tanggal_mulai: Optional[date] = None,
    tanggal_selesai: Optional[date] = None,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(require_roles(["admin"]))
):
    query = select(MutasiStok).options(selectinload(MutasiStok.bahan))
    if titik:
        query = query.where(MutasiStok.titik == titik)
    if tanggal_mulai:
        start_dt = datetime.combine(tanggal_mulai, datetime.min.time())
        query = query.where(MutasiStok.created_at >= start_dt)
    if tanggal_selesai:
        end_dt = datetime.combine(tanggal_selesai, datetime.max.time())
        query = query.where(MutasiStok.created_at <= end_dt)

    result = await db.execute(query.order_by(MutasiStok.created_at.desc()))
    items = result.scalars().all()
    for item in items:
        if item.bahan:
            setattr(item, 'nama_bahan', item.bahan.nama)
    return items

@router.get("/opname-tertunda", response_model=List[OpnameTertundaOut])
async def list_opname_tertunda(
    tanggal_mulai: Optional[date] = None,
    tanggal_selesai: Optional[date] = None,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(require_roles(["admin"]))
):
    from app.core.config import settings
    from datetime import datetime, timedelta

    if not tanggal_mulai:
        tanggal_mulai = (now_local() - timedelta(days=14)).date()
    if not tanggal_selesai:
        tanggal_selesai = now_local().date()

    query = select(JadwalShift).options(selectinload(JadwalShift.karyawan)).where(
        and_(
            JadwalShift.area_kerja.in_(['bar', 'kitchen']),
            JadwalShift.tanggal >= tanggal_mulai,
            JadwalShift.tanggal <= tanggal_selesai
        )
    ).order_by(JadwalShift.tanggal.desc(), JadwalShift.jam_mulai.desc())

    shifts = (await db.execute(query)).scalars().all()

    now = now_local()
    toleransi_hours = getattr(settings, "SHIFT_TOLERANSI_JAM", 3)

    result = []
    for shift in shifts:
        shift_end_datetime = datetime.combine(shift.tanggal, shift.jam_selesai)
        if shift.jam_selesai < shift.jam_mulai:
            shift_end_datetime += timedelta(days=1)
        window_end = shift_end_datetime + timedelta(hours=toleransi_hours)

        if now > window_end:
            # Check opname
            opname_query = await db.execute(
                select(StokOpname.tipe).where(StokOpname.jadwal_shift_id == shift.id)
            )
            existing_tipes = [r for r in opname_query.scalars().all()]

            belum_ada = []
            if 'awal_shift' not in existing_tipes:
                belum_ada.append('awal_shift')
            if 'akhir_shift' not in existing_tipes:
                belum_ada.append('akhir_shift')

            if belum_ada:
                result.append({
                    "jadwal_shift_id": shift.id,
                    "tanggal": str(shift.tanggal),
                    "shift": shift.shift,
                    "titik": shift.area_kerja,
                    "nama_karyawan": shift.karyawan.nama if shift.karyawan else "Unknown",
                    "belum_ada": belum_ada
                })

    return result


def _fmt_dec(val: Decimal) -> str:
    q = val.quantize(Decimal("0.01"))
    s = format(q, "f")
    if "." in s:
        s = s.rstrip("0").rstrip(".")
    return s or "0"


def _shift_label(shift_key: Optional[str]) -> str:
    if not shift_key:
        return "Shift"
    return shift_key.replace("_", " ").title()


def _to_time_obj(val) -> time:
    if isinstance(val, time):
        return val
    if isinstance(val, datetime):
        return val.time()
    parts = str(val).strip().split(":")
    return time(int(parts[0]), int(parts[1]), int(parts[2]) if len(parts) > 2 else 0)


def _diagnosa_bom_vs_aktual(
    stok_awal: Optional[Decimal],
    transfer_masuk: Decimal,
    stok_akhir: Optional[Decimal],
    pemakaian_bom: Decimal,
    satuan: str,
) -> tuple[
    Optional[Decimal],
    Optional[Decimal],
    Optional[Decimal],
    Optional[Decimal],
    str,
    str,
    str,
]:
    """
    Hitung ekspektasi stok sistem & perbandingan pemakaian aktual vs BOM:
    - ekspektasi_stok = (stok_awal + transfer_masuk) - pemakaian_bom
    - pemakaian_fisik = (stok_awal + transfer_masuk) - stok_akhir
    - selisih_vs_bom = stok_akhir - ekspektasi_stok == pemakaian_bom - pemakaian_fisik
      * Negatif (-): stok aktual lebih sedikit dari ekspektasi sistem -> indikasi tumpah/susut/over-portion
      * Nol (0): sesuai ekspektasi sistem (klop)
      * Positif (+): stok aktual lebih banyak dari ekspektasi sistem -> surplus/takaran kurang
    """
    ekspektasi = (
        (stok_awal + transfer_masuk) - pemakaian_bom
        if stok_awal is not None
        else None
    )
    pemakaian_fisik = None
    varians = None
    persentase = None

    if stok_awal is not None and stok_akhir is not None and ekspektasi is not None:
        pemakaian_fisik = (stok_awal + transfer_masuk) - stok_akhir
        varians = stok_akhir - ekspektasi  # identik dengan pemakaian_bom - pemakaian_fisik
        if pemakaian_bom > 0:
            persentase = ((varians / pemakaian_bom) * Decimal("100")).quantize(Decimal("0.01"))
        elif pemakaian_fisik > 0:
            persentase = Decimal("-100.00")
        else:
            persentase = Decimal("0.00")

        if varians == 0:
            status_audit = "sesuai"
            diagnosa = "Sesuai Ekspektasi BOM"
            penjelasan = (
                f"Stok akhir aktual ({_fmt_dec(stok_akhir)} {satuan}) klop dengan ekspektasi sistem "
                f"({_fmt_dec(ekspektasi)} {satuan}) setelah pemakaian BOM {_fmt_dec(pemakaian_bom)} {satuan}."
            )
        elif varians < 0:
            kurang = abs(varians)
            status_audit = "lebih_boros"
            diagnosa = "Indikasi Tumpah / Susut / Over-portion"
            penjelasan = (
                f"Stok akhir aktual ({_fmt_dec(stok_akhir)} {satuan}) kurang {_fmt_dec(kurang)} {satuan} "
                f"dari ekspektasi sistem ({_fmt_dec(ekspektasi)} {satuan}). "
                f"Pemakaian aktual {_fmt_dec(pemakaian_fisik)} vs BOM {_fmt_dec(pemakaian_bom)} {satuan} "
                f"— indikasi tumpah, susut, atau takaran berlebih."
            )
        else:
            status_audit = "lebih_hemat"
            diagnosa = "Surplus / Takaran Kurang"
            penjelasan = (
                f"Stok akhir aktual ({_fmt_dec(stok_akhir)} {satuan}) lebih +{_fmt_dec(varians)} {satuan} "
                f"dari ekspektasi sistem ({_fmt_dec(ekspektasi)} {satuan}). "
                f"Pemakaian aktual {_fmt_dec(pemakaian_fisik)} vs BOM {_fmt_dec(pemakaian_bom)} {satuan} "
                f"— indikasi takaran kurang atau salah hitung opname."
            )
    elif stok_awal is not None and ekspektasi is not None:
        status_audit = "belum_lengkap"
        diagnosa = "Menunggu Opname Akhir Shift"
        penjelasan = (
            f"Ekspektasi stok sistem saat ini {_fmt_dec(ekspektasi)} {satuan} "
            f"(Awal {_fmt_dec(stok_awal)} + Masuk {_fmt_dec(transfer_masuk)} - BOM {_fmt_dec(pemakaian_bom)}). "
            f"Lengkapi opname akhir shift untuk melihat selisih aktual."
        )
    else:
        status_audit = "belum_lengkap"
        diagnosa = "Belum Ada Opname Awal"
        penjelasan = (
            f"Pemakaian BOM tercatat {_fmt_dec(pemakaian_bom)} {satuan}, namun stok awal shift belum diopname."
        )

    return ekspektasi, pemakaian_fisik, varians, persentase, status_audit, diagnosa, penjelasan


async def _compute_opname_bom_and_shift_data(
    db: AsyncSession,
    tanggal: date,
    titik: Optional[Literal['bar', 'kitchen']] = None,
) -> dict:
    start_dt = datetime.combine(tanggal, datetime.min.time())
    end_dt = datetime.combine(tanggal, datetime.max.time())

    # 1. Semua bahan aktif
    bahan_res = await db.execute(select(Bahan).order_by(Bahan.nama.asc()))
    semua_bahan_list = list(bahan_res.scalars().all())
    semua_bahan = {b.id: b for b in semua_bahan_list}

    # 2. Semua jadwal shift pada tanggal ini (termasuk kasir untuk mapping transaksi -> shift)
    shift_res = await db.execute(
        select(JadwalShift)
        .options(selectinload(JadwalShift.karyawan))
        .where(JadwalShift.tanggal == tanggal)
        .order_by(JadwalShift.jam_mulai.asc(), JadwalShift.shift.asc())
    )
    shifts = list(shift_res.scalars().all())
    shift_by_id = {s.id: s for s in shifts}
    shift_ids = list(shift_by_id.keys())

    # Grup shift produksi per titik: shift_1 & shift_2 (fallback urut jam_mulai jika custom)
    area_shifts: dict[str, List[JadwalShift]] = {"bar": [], "kitchen": []}
    for s in shifts:
        if s.area_kerja in area_shifts:
            area_shifts[s.area_kerja].append(s)

    def _pick_s1_s2(t: str) -> tuple[Optional[JadwalShift], Optional[JadwalShift]]:
        slist = area_shifts.get(t, [])
        if not slist:
            return None, None
        s1 = next((s for s in slist if s.shift == "shift_1"), None)
        s2 = next((s for s in slist if s.shift == "shift_2"), None)
        if s1 is None and slist:
            s1 = slist[0]
        if s2 is None and len(slist) > 1:
            s2 = next((s for s in slist if s.id != (s1.id if s1 else None)), None)
        return s1, s2

    def _resolve_shift_id(t: str, event_dt: datetime, trx_shift_key: Optional[str] = None) -> Optional[str]:
        slist = area_shifts.get(t, [])
        if not slist:
            return None
        if trx_shift_key:
            matched = next((s for s in slist if s.shift == trx_shift_key), None)
            if matched:
                return matched.id
        ev_time = event_dt.time()
        for s in slist:
            jm = _to_time_obj(s.jam_mulai)
            js = _to_time_obj(s.jam_selesai)
            if jm <= js:
                if jm <= ev_time <= js:
                    return s.id
            else:
                if ev_time >= jm or ev_time <= js:
                    return s.id
        # Fallback: jika setelah jam selesai shift pertama, arahkan ke shift terakhir
        if len(slist) >= 2 and ev_time >= _to_time_obj(slist[0].jam_selesai):
            return slist[-1].id
        return slist[0].id

    # 3. Semua StokOpname pada tanggal ini
    opname_query = select(StokOpname).options(
        selectinload(StokOpname.details),
        selectinload(StokOpname.karyawan),
    )
    if shift_ids:
        opname_query = opname_query.where(
            or_(
                StokOpname.jadwal_shift_id.in_(shift_ids),
                and_(StokOpname.waktu_opname >= start_dt, StokOpname.waktu_opname <= end_dt),
            )
        )
    else:
        opname_query = opname_query.where(
            and_(StokOpname.waktu_opname >= start_dt, StokOpname.waktu_opname <= end_dt)
        )
    if titik:
        opname_query = opname_query.where(StokOpname.titik == titik)
    opname_list = list((await db.execute(opname_query.order_by(StokOpname.waktu_opname.asc()))).scalars().all())

    # Map opname harian & per-shift
    stok_awal_map: dict[tuple[str, str], Decimal] = {}
    stok_akhir_map: dict[tuple[str, str], Decimal] = {}
    shift_awal_map: dict[tuple[str, str, str], Decimal] = {}
    shift_akhir_map: dict[tuple[str, str, str], Decimal] = {}
    shift_karyawan_map: dict[str, str] = {}

    for s in shifts:
        if s.karyawan:
            shift_karyawan_map[s.id] = s.karyawan.nama

    for op in opname_list:
        t = op.titik
        if op.karyawan and op.jadwal_shift_id not in shift_karyawan_map:
            shift_karyawan_map[op.jadwal_shift_id] = op.karyawan.nama
        if op.tipe == "awal_shift":
            for d in op.details:
                k = (d.bahan_id, t)
                if k not in stok_awal_map:
                    stok_awal_map[k] = Decimal(str(d.jumlah))
                shift_awal_map[(op.jadwal_shift_id, d.bahan_id, t)] = Decimal(str(d.jumlah))
        elif op.tipe == "akhir_shift":
            for d in op.details:
                k = (d.bahan_id, t)
                stok_akhir_map[k] = Decimal(str(d.jumlah))
                shift_akhir_map[(op.jadwal_shift_id, d.bahan_id, t)] = Decimal(str(d.jumlah))

    # 4. Transfer masuk (BarangKeluar gudang -> titik bar/kitchen SAJA; eksternal dikecualikan agar tidak merusak BOM/opname!)
    bk_query = select(BarangKeluar).options(selectinload(BarangKeluar.details)).where(
        and_(
            BarangKeluar.waktu >= start_dt,
            BarangKeluar.waktu <= end_dt,
            BarangKeluar.titik_tujuan.in_(["bar", "kitchen"]),
        )
    )
    if titik:
        bk_query = bk_query.where(BarangKeluar.titik_tujuan == titik)
    bk_list = list((await db.execute(bk_query.order_by(BarangKeluar.waktu.asc()))).scalars().all())

    transfer_map: dict[tuple[str, str], Decimal] = {}
    shift_transfer_map: dict[tuple[str, str, str], Decimal] = {}
    for bk in bk_list:
        t_titik = bk.titik_tujuan
        target_sid = _resolve_shift_id(t_titik, bk.waktu)
        for d in bk.details:
            qty_dec = Decimal(str(d.jumlah))
            key = (d.bahan_id, t_titik)
            transfer_map[key] = transfer_map.get(key, Decimal("0")) + qty_dec
            if target_sid:
                sk = (target_sid, d.bahan_id, t_titik)
                shift_transfer_map[sk] = shift_transfer_map.get(sk, Decimal("0")) + qty_dec

    # 5. Transaksi POS selesai & resep BOM
    trx_query = select(Transaksi).options(
        selectinload(Transaksi.details).selectinload(TransaksiDetail.menu)
    ).where(
        and_(
            Transaksi.waktu_transaksi >= start_dt,
            Transaksi.waktu_transaksi <= end_dt,
            Transaksi.status == "selesai",
        )
    )
    transaksi_list = list((await db.execute(trx_query)).scalars().all())
    total_trx = len(transaksi_list)
    total_item_terjual = sum(sum(d.qty for d in t.details) for t in transaksi_list)

    resep_res = await db.execute(
        select(MenuResep).options(
            selectinload(MenuResep.bahan),
            selectinload(MenuResep.menu).selectinload(Menu.kategori),
        )
    )
    menu_resep_map: dict[str, list] = {}
    for r in resep_res.scalars().all():
        menu_resep_map.setdefault(r.menu_id, []).append(r)

    bom_usage: dict[tuple[str, str], Decimal] = {}
    shift_bom_usage: dict[tuple[str, str, str], Decimal] = {}
    bom_menu_map: dict[tuple[str, str, str], dict] = {}

    for trx in transaksi_list:
        trx_shift_obj = shift_by_id.get(trx.jadwal_shift_id) if trx.jadwal_shift_id else None
        trx_shift_key = trx_shift_obj.shift if trx_shift_obj else None
        trx_dt = trx.waktu_transaksi or start_dt
        for d in trx.details:
            for r in menu_resep_map.get(d.menu_id, []):
                r_titik = "bar"
                if r.menu and r.menu.kategori and r.menu.kategori.area_produksi:
                    r_titik = r.menu.kategori.area_produksi
                if titik and r_titik != titik:
                    continue

                b_id = r.bahan_id
                subtotal_bom = Decimal(str(d.qty)) * Decimal(str(r.jumlah_terpakai))
                key = (b_id, r_titik)
                bom_usage[key] = bom_usage.get(key, Decimal("0")) + subtotal_bom

                target_sid = _resolve_shift_id(r_titik, trx_dt, trx_shift_key=trx_shift_key)
                if target_sid:
                    sk = (target_sid, b_id, r_titik)
                    shift_bom_usage[sk] = shift_bom_usage.get(sk, Decimal("0")) + subtotal_bom

                menu_key = (b_id, r_titik, d.menu_id)
                if menu_key not in bom_menu_map:
                    bom_menu_map[menu_key] = {
                        "menu_id": d.menu_id,
                        "nama_menu": r.menu.nama if r.menu else "Menu",
                        "qty_terjual": 0,
                        "takaran": Decimal(str(r.jumlah_terpakai)),
                        "subtotal_bom": Decimal("0"),
                    }
                bom_menu_map[menu_key]["qty_terjual"] += d.qty
                bom_menu_map[menu_key]["subtotal_bom"] += subtotal_bom

    # 5b. Pengeluaran Internal (konsumsi Bar/Barista/Kitchen/Owner/Keluarga + menu custom)
    # Ikut dihitung sebagai pemakaian bahan sah (BOM internal) agar tidak terdeteksi sebagai tumpah/susut!
    pi_rows = (
        await db.execute(
            select(PengeluaranInternal)
            .options(
                selectinload(PengeluaranInternal.items)
                .selectinload(PengeluaranInternalItem.bahan_details)
            )
            .where(PengeluaranInternal.tanggal == tanggal)
        )
    ).scalars().all()
    for pi in pi_rows:
        pi_dt = pi.waktu or start_dt
        for pi_item in pi.items:
            r_titik = pi_item.area_produksi or "bar"
            if titik and r_titik != titik:
                continue
            target_sid = _resolve_shift_id(r_titik, pi_dt)
            pihak_lbl = (pi.pihak or "internal").capitalize()
            for bd in pi_item.bahan_details:
                b_id = bd.bahan_id
                used_qty = Decimal(str(bd.jumlah_terpakai or 0))
                if used_qty <= 0:
                    continue
                key = (b_id, r_titik)
                bom_usage[key] = bom_usage.get(key, Decimal("0")) + used_qty
                if target_sid:
                    sk = (target_sid, b_id, r_titik)
                    shift_bom_usage[sk] = shift_bom_usage.get(sk, Decimal("0")) + used_qty

                tag_id = f"internal-{pi_item.id}"
                menu_key = (b_id, r_titik, tag_id)
                per_unit = (used_qty / Decimal(max(int(pi_item.qty or 1), 1))).quantize(Decimal("0.001"))
                if menu_key not in bom_menu_map:
                    bom_menu_map[menu_key] = {
                        "menu_id": tag_id,
                        "nama_menu": f"[Internal · {pihak_lbl}] {pi_item.nama_item}",
                        "qty_terjual": 0,
                        "takaran": per_unit,
                        "subtotal_bom": Decimal("0"),
                    }
                bom_menu_map[menu_key]["qty_terjual"] += int(pi_item.qty or 1)
                bom_menu_map[menu_key]["subtotal_bom"] += used_qty

    # 6. Bangun perbandingan Shift 1 vs Shift 2 per bahan & titik
    titik_list = [titik] if titik else ["bar", "kitchen"]
    perbandingan_shift: List[ShiftComparisonItemOut] = []
    handover_selisih_count = 0

    def _build_shift_snapshot(
        s_obj: Optional[JadwalShift],
        b_obj: Bahan,
        t: str,
    ) -> Optional[ShiftOpnameSnapshotOut]:
        if s_obj is None:
            return None
        sa = shift_awal_map.get((s_obj.id, b_obj.id, t))
        sk_akhir = shift_akhir_map.get((s_obj.id, b_obj.id, t))
        trf = shift_transfer_map.get((s_obj.id, b_obj.id, t), Decimal("0"))
        bom = shift_bom_usage.get((s_obj.id, b_obj.id, t), Decimal("0"))
        if sa is None and sk_akhir is None and trf == 0 and bom == 0:
            return None
        eksp, pem_aktual, sel_bom, _, st_audit, diag, _ = _diagnosa_bom_vs_aktual(
            sa, trf, sk_akhir, bom, b_obj.satuan
        )
        return ShiftOpnameSnapshotOut(
            shift_key=s_obj.shift,
            shift_label=_shift_label(s_obj.shift),
            jadwal_shift_id=s_obj.id,
            karyawan_nama=shift_karyawan_map.get(s_obj.id),
            stok_awal=sa,
            transfer_masuk=trf,
            pemakaian_bom=bom,
            ekspektasi_stok=eksp,
            stok_akhir=sk_akhir,
            pemakaian_aktual=pem_aktual,
            selisih_vs_bom=sel_bom,
            status_audit=st_audit,
            diagnosa=diag,
        )

    for b in semua_bahan_list:
        for t in titik_list:
            s1_obj, s2_obj = _pick_s1_s2(t)
            if s1_obj is None and s2_obj is None:
                continue
            snap1 = _build_shift_snapshot(s1_obj, b, t)
            snap2 = _build_shift_snapshot(s2_obj, b, t)
            if snap1 is None and snap2 is None:
                continue

            sel_handover = None
            status_handover = "belum_lengkap"
            notes: List[str] = []

            if snap1 and snap2 and snap1.stok_akhir is not None and snap2.stok_awal is not None:
                sel_handover = snap2.stok_awal - snap1.stok_akhir
                if sel_handover == 0:
                    status_handover = "sesuai"
                    notes.append("Serah terima Akhir S1 → Awal S2 klop (0)")
                elif sel_handover < 0:
                    status_handover = "kurang"
                    handover_selisih_count += 1
                    notes.append(
                        f"Selisih serah terima S1→S2 kurang {_fmt_dec(sel_handover)} {b.satuan} "
                        f"(Akhir S1: {_fmt_dec(snap1.stok_akhir)} vs Awal S2: {_fmt_dec(snap2.stok_awal)})"
                    )
                else:
                    status_handover = "lebih"
                    handover_selisih_count += 1
                    notes.append(
                        f"Selisih serah terima S1→S2 lebih +{_fmt_dec(sel_handover)} {b.satuan} "
                        f"(Akhir S1: {_fmt_dec(snap1.stok_akhir)} vs Awal S2: {_fmt_dec(snap2.stok_awal)})"
                    )

            sel_akhir_s1_s2 = (
                snap2.stok_akhir - snap1.stok_akhir
                if (snap1 and snap2 and snap1.stok_akhir is not None and snap2.stok_akhir is not None)
                else None
            )
            sel_pakai_s1_s2 = (
                snap2.pemakaian_aktual - snap1.pemakaian_aktual
                if (snap1 and snap2 and snap1.pemakaian_aktual is not None and snap2.pemakaian_aktual is not None)
                else None
            )
            sel_var_s1_s2 = (
                snap2.selisih_vs_bom - snap1.selisih_vs_bom
                if (snap1 and snap2 and snap1.selisih_vs_bom is not None and snap2.selisih_vs_bom is not None)
                else None
            )

            if snap1 and snap1.selisih_vs_bom is not None and snap1.selisih_vs_bom != 0:
                sign1 = "+" if snap1.selisih_vs_bom > 0 else ""
                notes.append(f"S1 vs BOM: {sign1}{_fmt_dec(snap1.selisih_vs_bom)} {b.satuan}")
            if snap2 and snap2.selisih_vs_bom is not None and snap2.selisih_vs_bom != 0:
                sign2 = "+" if snap2.selisih_vs_bom > 0 else ""
                notes.append(f"S2 vs BOM: {sign2}{_fmt_dec(snap2.selisih_vs_bom)} {b.satuan}")
            if not notes:
                notes.append("Menunggu kelengkapan opname Shift 1 & Shift 2")

            perbandingan_shift.append(
                ShiftComparisonItemOut(
                    bahan_id=b.id,
                    nama_bahan=b.nama,
                    satuan=b.satuan,
                    titik=t,
                    shift_1=snap1,
                    shift_2=snap2,
                    selisih_akhir_s1_vs_awal_s2=sel_handover,
                    selisih_stok_akhir_s1_vs_s2=sel_akhir_s1_s2,
                    selisih_pemakaian_s1_vs_s2=sel_pakai_s1_s2,
                    selisih_varians_s1_vs_s2=sel_var_s1_s2,
                    status_handover=status_handover,
                    catatan_perbandingan=" · ".join(notes),
                )
            )

    perbandingan_shift.sort(
        key=lambda x: (
            0 if x.status_handover in ["kurang", "lebih"] else 1,
            -abs(x.selisih_akhir_s1_vs_awal_s2 or Decimal("0")),
            x.nama_bahan.lower(),
        )
    )

    return {
        "semua_bahan_list": semua_bahan_list,
        "semua_bahan": semua_bahan,
        "shift_by_id": shift_by_id,
        "opname_list": opname_list,
        "stok_awal_map": stok_awal_map,
        "stok_akhir_map": stok_akhir_map,
        "transfer_map": transfer_map,
        "bom_usage": bom_usage,
        "bom_menu_map": bom_menu_map,
        "total_trx": total_trx,
        "total_item_terjual": total_item_terjual,
        "perbandingan_shift": perbandingan_shift,
        "handover_selisih_count": handover_selisih_count,
    }


@router.get("/opname/harian", response_model=OpnameHarianResponse)
async def get_opname_harian(
    tanggal: Optional[date] = None,
    titik: Optional[Literal['bar', 'kitchen']] = None,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user)
):
    """
    TAB 1: STOK HARIAN (STOK AWAL, EKSPEKTASI BOM, STOK AKHIR & PERBANDINGAN SHIFT 1 vs SHIFT 2)
    - Karyawan wajib on-duty (sedang bekerja hari ini dan sudah absen masuk).
    """
    await require_on_duty_karyawan(db, current_user, now_local())

    if not tanggal:
        tanggal = now_local().date()

    data_ctx = await _compute_opname_bom_and_shift_data(db, tanggal, titik)
    semua_bahan = data_ctx["semua_bahan_list"]
    shift_by_id = data_ctx["shift_by_id"]
    opname_list = data_ctx["opname_list"]
    stok_awal_map = data_ctx["stok_awal_map"]
    stok_akhir_map = data_ctx["stok_akhir_map"]
    transfer_map = data_ctx["transfer_map"]
    bom_usage = data_ctx["bom_usage"]

    sesi_list = []
    for op in opname_list:
        s_obj = shift_by_id.get(op.jadwal_shift_id)
        s_key = s_obj.shift if s_obj else None
        sesi_list.append(OpnameHarianSesiOut(
            id=op.id,
            jadwal_shift_id=op.jadwal_shift_id,
            shift_key=s_key,
            shift_label=_shift_label(s_key) if s_key else None,
            titik=op.titik,
            tipe=op.tipe,
            metode=op.metode,
            karyawan_nama=op.karyawan.nama if op.karyawan else None,
            waktu_opname=op.waktu_opname,
            catatan=op.catatan,
            items_count=len(op.details)
        ))

    titik_list = [titik] if titik else ['bar', 'kitchen']
    st_res = await db.execute(select(StokTitik.bahan_id, StokTitik.titik))
    titik_bahan_set = set(st_res.all())
    for k in stok_awal_map.keys():
        titik_bahan_set.add(k)
    for k in stok_akhir_map.keys():
        titik_bahan_set.add(k)
    for k in transfer_map.keys():
        titik_bahan_set.add(k)
    for k in bom_usage.keys():
        titik_bahan_set.add(k)

    items_out = []
    for b in semua_bahan:
        b_area = getattr(b, 'area', 'semua') or 'semua'
        allowed_titiks = ['bar', 'kitchen'] if b_area == 'semua' else [b_area]
        for t in titik_list:
            key = (b.id, t)
            stok_awal = stok_awal_map.get(key)
            stok_akhir = stok_akhir_map.get(key)
            transfer = transfer_map.get(key, Decimal('0'))
            bom_val = bom_usage.get(key, Decimal('0'))
            has_activity = (
                stok_awal is not None
                or stok_akhir is not None
                or transfer != 0
                or bom_val != 0
            )
            if (t not in allowed_titiks or key not in titik_bahan_set) and not has_activity:
                continue

            eksp, pem_fisik, sel_vs_bom, _, _, diag, _ = _diagnosa_bom_vs_aktual(
                stok_awal, transfer, stok_akhir, bom_val, b.satuan
            )

            if stok_awal is None and stok_akhir is None and transfer == 0 and bom_val == 0:
                status_harian = 'belum_opname'
                selisih = None
            elif stok_awal is not None and stok_akhir is not None:
                status_harian = 'lengkap'
                selisih = pem_fisik
            elif stok_awal is not None:
                status_harian = 'hanya_awal'
                selisih = None
            else:
                status_harian = 'hanya_akhir'
                selisih = None

            items_out.append(OpnameHarianItemOut(
                bahan_id=b.id,
                nama_bahan=b.nama,
                satuan=b.satuan,
                titik=t,
                stok_awal=stok_awal,
                transfer_masuk=transfer,
                pemakaian_bom=bom_val,
                ekspektasi_stok=eksp,
                stok_akhir=stok_akhir,
                selisih=selisih,
                selisih_vs_bom=sel_vs_bom,
                diagnosa=diag if has_activity else None,
                status=status_harian
            ))

    return OpnameHarianResponse(
        tanggal=str(tanggal),
        titik=titik,
        items=items_out,
        sesi=sesi_list,
        perbandingan_shift=data_ctx["perbandingan_shift"],
    )


@router.get("/opname/audit", response_model=OpnameAuditResponse)
async def get_opname_audit(
    tanggal: Optional[date] = None,
    titik: Optional[Literal['bar', 'kitchen']] = None,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user)
):
    """
    TAB 2: AUDIT PEMAKAIAN (BOM POS vs OPNAME FISIK) + PERBANDINGAN SHIFT 1 vs SHIFT 2
    - Menghitung ekspektasi stok sistem = (stok_awal + transfer_masuk) - pemakaian_bom
    - Membandingkan stok akhir aktual dengan ekspektasi sistem untuk mendeteksi tumpah/susut/surplus
    - Menyertakan perbandingan opname Shift 1 vs Shift 2 (serah terima & selisih BOM per shift)
    """
    await require_on_duty_karyawan(db, current_user, now_local())

    if not tanggal:
        tanggal = now_local().date()

    data_ctx = await _compute_opname_bom_and_shift_data(db, tanggal, titik)
    semua_bahan = data_ctx["semua_bahan"]
    stok_awal_map = data_ctx["stok_awal_map"]
    stok_akhir_map = data_ctx["stok_akhir_map"]
    transfer_map = data_ctx["transfer_map"]
    bom_usage = data_ctx["bom_usage"]
    bom_menu_map = data_ctx["bom_menu_map"]
    perbandingan_shift = data_ctx["perbandingan_shift"]

    titik_list = [titik] if titik else ['bar', 'kitchen']
    audit_items = []
    cnt_sesuai = 0
    cnt_selisih = 0
    cnt_belum = 0
    cnt_tumpah = 0
    cnt_surplus = 0

    for b_id, b in semua_bahan.items():
        for t in titik_list:
            key = (b_id, t)
            stok_awal = stok_awal_map.get(key)
            stok_akhir = stok_akhir_map.get(key)
            transfer = transfer_map.get(key, Decimal('0'))
            pemakaian_bom = bom_usage.get(key, Decimal('0'))

            if pemakaian_bom == 0 and stok_awal is None and stok_akhir is None and transfer == 0:
                continue

            eksp, pemakaian_fisik, varians, persentase, status_audit, diagnosa, penjelasan = (
                _diagnosa_bom_vs_aktual(stok_awal, transfer, stok_akhir, pemakaian_bom, b.satuan)
            )

            if status_audit == 'sesuai':
                cnt_sesuai += 1
            elif status_audit == 'lebih_boros':
                cnt_selisih += 1
                cnt_tumpah += 1
            elif status_audit == 'lebih_hemat':
                cnt_selisih += 1
                cnt_surplus += 1
            else:
                cnt_belum += 1

            detail_menu = []
            for m_k, m_v in bom_menu_map.items():
                if m_k[0] == b_id and m_k[1] == t:
                    detail_menu.append(BOMItemDetailOut(
                        menu_id=m_v["menu_id"],
                        nama_menu=m_v["nama_menu"],
                        qty_terjual=m_v["qty_terjual"],
                        takaran=m_v["takaran"],
                        subtotal_bom=m_v["subtotal_bom"]
                    ))

            audit_items.append(OpnameAuditItemOut(
                bahan_id=b.id,
                nama_bahan=b.nama,
                satuan=b.satuan,
                titik=t,
                stok_awal=stok_awal,
                transfer_masuk=transfer,
                stok_akhir=stok_akhir,
                pemakaian_fisik=pemakaian_fisik,
                pemakaian_bom=pemakaian_bom,
                ekspektasi_stok=eksp,
                selisih_stok_akhir_vs_ekspektasi=varians,
                varians=varians,
                persentase_selisih=persentase,
                status_audit=status_audit,
                diagnosa=diagnosa,
                penjelasan_diagnosa=penjelasan,
                detail_menu=detail_menu
            ))

    def _sort_key(item):
        if item.status_audit in ['lebih_boros', 'lebih_hemat']:
            return (0, -abs(item.varians or 0))
        if item.status_audit == 'belum_lengkap':
            return (1, 0)
        return (2, item.nama_bahan)

    audit_items.sort(key=_sort_key)

    summary = OpnameAuditSummaryOut(
        total_transaksi=data_ctx["total_trx"],
        total_item_terjual=data_ctx["total_item_terjual"],
        total_bahan_diaudit=len(audit_items),
        bahan_sesuai=cnt_sesuai,
        bahan_selisih=cnt_selisih,
        bahan_belum_lengkap=cnt_belum,
        bahan_indikasi_tumpah=cnt_tumpah,
        bahan_surplus=cnt_surplus,
        total_shift_dibandingkan=len(perbandingan_shift),
        handover_selisih_count=data_ctx["handover_selisih_count"],
    )

    return OpnameAuditResponse(
        tanggal=str(tanggal),
        titik=titik,
        summary=summary,
        items=audit_items,
        perbandingan_shift=perbandingan_shift,
    )
