from datetime import datetime, date, time
from typing import List, Optional
from decimal import Decimal
import uuid

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select, func, and_
from sqlalchemy.orm import selectinload

from app.core.deps import get_db, get_current_user
from app.core.utils import now_local
from app.core.foto_helper import validate_and_claim_foto
from app.core.addon_helper import hitung_tambahan_addon
from app.core.transaksi_helper import is_transaksi_locked, hitung_hpp_satuan
from app.core.firebase_config import send_push_notification
from app.models.transaksi import Transaksi, TransaksiDetail
from app.models.pesanan_meja import PesananMeja
from app.models.master_data import Menu, KategoriMenu
from app.models.jadwal import JadwalShift
from app.models.stok import StokOpname
from app.models.absensi import Absensi
from app.models.karyawan import Karyawan
from app.schemas.transaksi import TransaksiCreate, TransaksiOut, ActiveShiftSummaryOut
from app.api.v1.endpoints.kds import kds_manager
from app.services.jadwal_service import get_shift_berjalan, require_on_duty_karyawan

router = APIRouter()


@router.get("", response_model=List[TransaksiOut])
@router.get("/", response_model=List[TransaksiOut], include_in_schema=False)
async def list_transaksi(
    tanggal: Optional[date] = None,
    tanggal_mulai: Optional[date] = None,
    tanggal_selesai: Optional[date] = None,
    status: Optional[str] = None,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user)
):
    """
    List riwayat transaksi POS.
    Karyawan wajib sedang on-duty (memiliki shift berjalan dan sudah absen masuk).
    """
    await require_on_duty_karyawan(db, current_user, now_local())

    query = (
        select(Transaksi)
        .options(
            selectinload(Transaksi.details).selectinload(TransaksiDetail.menu).selectinload(Menu.kategori),
            selectinload(Transaksi.details).selectinload(TransaksiDetail.transaksi),
            selectinload(Transaksi.kasir)
        )
        .order_by(Transaksi.created_at.desc())
    )
    if tanggal:
        start_dt = datetime.combine(tanggal, time.min)
        end_dt = datetime.combine(tanggal, time.max)
        query = query.where(and_(Transaksi.waktu_transaksi >= start_dt, Transaksi.waktu_transaksi <= end_dt))
    elif tanggal_mulai and tanggal_selesai:
        start_dt = datetime.combine(tanggal_mulai, time.min)
        end_dt = datetime.combine(tanggal_selesai, time.max)
        query = query.where(and_(Transaksi.waktu_transaksi >= start_dt, Transaksi.waktu_transaksi <= end_dt))
    if status:
        query = query.where(Transaksi.status == status)
    result = await db.execute(query)
    return result.scalars().all()


@router.get("/shift-aktif/laporan", response_model=ActiveShiftSummaryOut)
async def get_active_shift_report(
    jadwal_shift_id: Optional[str] = None,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user)
):
    """
    LAPORAN SHIFT AKTIF KARYAWAN:
    Read-only query on-demand dari tabel transaksi & detail WHERE jadwal_shift_id = shift aktif
    untuk sanity check mandiri kasir sebelum submit opname akhir shift.
    """
    now = now_local()
    if jadwal_shift_id:
        shift = await db.get(JadwalShift, jadwal_shift_id)
        if not shift:
            raise HTTPException(status_code=404, detail="Jadwal shift tidak ditemukan")
        active_shift = await get_shift_berjalan(db, shift.karyawan_id, now)
        if not active_shift or shift.id != active_shift.id:
            raise HTTPException(
                status_code=400,
                detail="Laporan shift aktif hanya untuk shift yang sedang berjalan"
            )
    else:
        shift = await get_shift_berjalan(db, current_user.id, now)
        if not shift:
            raise HTTPException(
                status_code=404,
                detail="Tidak ada jadwal shift yang sedang berjalan"
            )
        jadwal_shift_id = shift.id

    if shift.karyawan_id != current_user.id and current_user.role == "karyawan":
        raise HTTPException(
            status_code=403,
            detail="Tidak dapat melihat laporan shift milik karyawan lain."
        )

    # Ambil transaksi berstatus selesai pada shift ini
    result = await db.execute(
        select(Transaksi).where(
            and_(
                Transaksi.jadwal_shift_id == jadwal_shift_id,
                Transaksi.status == "selesai"
            )
        )
    )
    transactions = result.scalars().all()

    total_trx = len(transactions)
    total_penjualan = Decimal("0")
    total_diskon = Decimal("0")
    total_cash = Decimal("0")
    total_qris = Decimal("0")
    total_debit = Decimal("0")

    for t in transactions:
        total_penjualan += Decimal(str(t.total_harga or 0))
        total_diskon += Decimal(str(t.diskon or 0))
        if t.metode_bayar == "cash":
            total_cash += Decimal(str(t.total_harga or 0))
        elif t.metode_bayar == "qris":
            total_qris += Decimal(str(t.total_harga or 0))
        elif t.metode_bayar == "debit":
            total_debit += Decimal(str(t.total_harga or 0))

    is_locked = await is_transaksi_locked(db, jadwal_shift_id)

    return ActiveShiftSummaryOut(
        jadwal_shift_id=shift.id,
        karyawan_id=shift.karyawan_id,
        tanggal=shift.tanggal.isoformat(),
        shift=shift.shift,
        total_transaksi=total_trx,
        total_penjualan=total_penjualan,
        total_diskon=total_diskon,
        total_cash=total_cash,
        total_qris=total_qris,
        total_debit=total_debit,
        shift_locked_by_opname=is_locked
    )


@router.get("/{transaksi_id}", response_model=TransaksiOut)
async def get_transaksi_detail(
    transaksi_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user),
):
    await require_on_duty_karyawan(db, current_user, now_local())
    res = await db.execute(
        select(Transaksi)
        .options(
            selectinload(Transaksi.details).selectinload(TransaksiDetail.menu).selectinload(Menu.kategori),
            selectinload(Transaksi.details).selectinload(TransaksiDetail.transaksi),
            selectinload(Transaksi.kasir),
        )
        .where(Transaksi.id == transaksi_id)
    )
    trx = res.scalars().first()
    if not trx:
        raise HTTPException(status_code=404, detail="Transaksi tidak ditemukan")
    return trx


@router.post("", response_model=TransaksiOut)
@router.post("/", response_model=TransaksiOut, include_in_schema=False)
async def create_transaksi(
    data: TransaksiCreate,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user)
):
    """
    Input transaksi POS baru oleh kasir / admin:
    - Mendukung metode bayar cash, qris (statis), dan debit (kartu EDC konfirmasi).
    - Mendukung nomor_meja, diskon, catatan_pesanan, dan penautan pesanan_meja_id (dari QR self-order).
    - Karyawan wajib memiliki shift berjalan dengan area_kerja='kasir' serta sudah absen masuk (dan belum pulang).
    """
    now = now_local()
    today = now.date()

    if not data.details:
        raise HTTPException(status_code=400, detail="Daftar menu transaksi tidak boleh kosong")

    # 1. Cek shift aktif
    shift = None
    explicit_shift = bool(data.jadwal_shift_id)
    if explicit_shift:
        shift = await db.get(JadwalShift, data.jadwal_shift_id)
        if not shift:
            raise HTTPException(status_code=404, detail="Jadwal shift tidak ditemukan")
        if current_user.role == "karyawan" and shift.karyawan_id != current_user.id:
            raise HTTPException(
                status_code=403,
                detail="Tidak dapat membuat transaksi menggunakan jadwal shift milik karyawan lain"
            )
        if shift.area_kerja != "kasir":
            raise HTTPException(
                status_code=400,
                detail="Hanya shift dengan area_kerja kasir yang dapat membuat transaksi"
            )
        active_shift = await get_shift_berjalan(db, shift.karyawan_id, now)
        if not active_shift or active_shift.id != shift.id:
            raise HTTPException(
                status_code=400,
                detail="Jadwal shift tidak sedang dalam shift berjalan"
            )
        absen_res = await db.execute(
            select(Absensi).where(Absensi.jadwal_shift_id == shift.id)
        )
        absen_obj = absen_res.scalars().first()
        if not absen_obj:
            raise HTTPException(
                status_code=400,
                detail="Kasir wajib melakukan absen masuk terlebih dahulu"
            )
        if absen_obj.jam_pulang is not None:
            raise HTTPException(
                status_code=403,
                detail="Akses ditolak: Anda sudah melakukan Absen Pulang pada shift ini."
            )
    elif current_user.role == "karyawan":
        shift = await require_on_duty_karyawan(
            db, current_user, now, allowed_areas=["kasir"]
        )

    # Fallback hanya untuk admin/owner saat jadwal_shift_id tidak dikirim
    if not shift and current_user.role in ["admin", "owner"]:
        active_shift = await get_shift_berjalan(db, current_user.id, now)
        if active_shift:
            shift = active_shift

    if not shift and current_user.role in ["admin", "owner"]:
        shift_q = select(JadwalShift).where(
            and_(
                JadwalShift.tanggal == today,
                JadwalShift.area_kerja == 'kasir'
            )
        )
        shift_res = await db.execute(shift_q)
        shift = shift_res.scalars().first()

    if not shift and current_user.role in ["admin", "owner"]:
        any_shift_q = select(JadwalShift).where(JadwalShift.tanggal == today)
        any_res = await db.execute(any_shift_q)
        shift = any_res.scalars().first()

    if not shift and current_user.role in ["admin", "owner"]:
        test_shift_id = f"shift-kasir-{today.strftime('%Y%m%d')}"
        shift = await db.get(JadwalShift, test_shift_id)
        if not shift:
            shift = JadwalShift(
                id=test_shift_id,
                karyawan_id=current_user.id,
                tanggal=today,
                shift='shift_1',
                area_kerja='kasir',
                jam_mulai=time(0, 0),
                jam_selesai=time(23, 59, 59),
                dibuat_oleh=current_user.id,
                created_at=now,
                updated_at=now
            )
            db.add(shift)
            await db.flush()

    # Cek apakah transaksi terkunci (hanya jika sudah opname akhir_shift selesai)
    if await is_transaksi_locked(db, shift.id):
        raise HTTPException(
            status_code=403,
            detail="Transaksi terkunci untuk shift ini (opname akhir_shift selesai / shift selesai)."
        )

    # 2. Validasi pesanan meja jika ditautkan
    pesanan_meja_obj: Optional[PesananMeja] = None
    if data.pesanan_meja_id:
        pesanan_meja_obj = await db.get(PesananMeja, data.pesanan_meja_id)
        if not pesanan_meja_obj:
            raise HTTPException(status_code=404, detail="Pesanan meja tidak ditemukan")
        if pesanan_meja_obj.status == "dibayar":
            raise HTTPException(status_code=409, detail="Pesanan meja ini sudah dibayar sebelumnya")
        if pesanan_meja_obj.status == "dibatalkan":
            raise HTTPException(status_code=400, detail="Pesanan meja ini sudah dibatalkan")

    resolved_nomor_meja = (data.nomor_meja or "").strip() or (
        pesanan_meja_obj.nomor_meja if pesanan_meja_obj else None
    )
    resolved_catatan = (data.catatan_pesanan or "").strip() or (
        pesanan_meja_obj.catatan if pesanan_meja_obj else None
    )

    # 3. Generate nomor transaksi unik (TRX-YYYYMMDD-XXXX)
    date_str = now_local().strftime("%Y%m%d")
    random_code = str(uuid.uuid4().hex[:6]).upper()
    nomor_trx = f"TRX-{date_str}-{random_code}"

    # 4. Hitung detail, subtotal, diskon & total akhir
    subtotal_harga = Decimal("0")
    details_to_add = []
    kds_items = []

    for item in data.details:
        menu_item = await db.get(Menu, item.menu_id)
        if not menu_item:
            raise HTTPException(status_code=404, detail=f"Menu ID {item.menu_id} tidak ditemukan")

        addon_extra = hitung_tambahan_addon(item.catatan)
        harga_satuan_eff = (Decimal(str(menu_item.harga)) + addon_extra).quantize(Decimal("0.01"))
        subtotal = (harga_satuan_eff * item.qty).quantize(Decimal("0.01"))
        subtotal_harga += subtotal

        hpp_satuan = await hitung_hpp_satuan(db, item.menu_id)

        detail_id = str(uuid.uuid4())
        trx_detail = TransaksiDetail(
            id=detail_id,
            menu_id=item.menu_id,
            qty=item.qty,
            harga_satuan=harga_satuan_eff,
            hpp_satuan=hpp_satuan,
            catatan=item.catatan,
            subtotal=subtotal,
            status_item="menunggu"
        )
        details_to_add.append(trx_detail)

        kat = await db.get(KategoriMenu, menu_item.kategori_id) if menu_item.kategori_id else None
        if kat and kat.area_produksi in ["kitchen", "bar"]:
            kds_items.append({
                "detail_id": detail_id,
                "menu_id": menu_item.id,
                "kode_menu": menu_item.kode_menu,
                "nama_menu": menu_item.nama,
                "qty": item.qty,
                "catatan": item.catatan,
                "area_produksi": kat.area_produksi
            })

    diskon = Decimal(str(data.diskon or 0)).quantize(Decimal("0.01"))
    if diskon < 0:
        raise HTTPException(status_code=400, detail="Diskon tidak boleh negatif")
    if diskon > subtotal_harga:
        raise HTTPException(status_code=400, detail="Diskon tidak boleh melebihi subtotal pesanan")

    total_harga = (subtotal_harga - diskon).quantize(Decimal("0.01"))

    # 5. Validasi pembayaran cash vs qris vs debit
    kembalian = None
    uang_diterima = data.uang_diterima
    if data.metode_bayar == "cash":
        if uang_diterima is None or uang_diterima < total_harga:
            raise HTTPException(status_code=400, detail="Uang diterima kurang dari total harga")
        kembalian = (uang_diterima - total_harga).quantize(Decimal("0.01"))
    elif data.metode_bayar == "qris":
        # QRIS statis cafe: bukti foto opsional, kasir memvalidasi dana sudah masuk
        if data.foto_bukti_qris_id:
            await validate_and_claim_foto(
                db, data.foto_bukti_qris_id, current_user.id, "qris", required=False
            )
        if uang_diterima is not None and uang_diterima < total_harga:
            raise HTTPException(status_code=400, detail="Nominal konfirmasi QRIS kurang dari total harga")
        uang_diterima = uang_diterima if uang_diterima is not None else total_harga
        kembalian = Decimal("0.00")
    elif data.metode_bayar == "debit":
        # Kartu Debit EDC: konsep sama seperti QRIS statis — konfirmasi pembayaran di aplikasi
        if uang_diterima is not None and uang_diterima < total_harga:
            raise HTTPException(status_code=400, detail="Nominal konfirmasi Debit kurang dari total harga")
        uang_diterima = uang_diterima if uang_diterima is not None else total_harga
        kembalian = Decimal("0.00")

    new_trx = Transaksi(
        jadwal_shift_id=shift.id,
        kasir_id=current_user.id,
        nomor_transaksi=nomor_trx,
        nomor_meja=resolved_nomor_meja,
        metode_bayar=data.metode_bayar,
        subtotal_harga=subtotal_harga.quantize(Decimal("0.01")),
        diskon=diskon,
        total_harga=total_harga,
        uang_diterima=uang_diterima,
        kembalian=kembalian,
        catatan_pesanan=resolved_catatan,
        pesanan_meja_id=pesanan_meja_obj.id if pesanan_meja_obj else None,
        foto_bukti_qris_id=data.foto_bukti_qris_id,
        status="selesai",
        details=details_to_add
    )

    db.add(new_trx)
    await db.flush()

    if pesanan_meja_obj:
        pesanan_meja_obj.status = "dibayar"
        pesanan_meja_obj.transaksi_id = new_trx.id

    await db.commit()
    await db.refresh(new_trx)

    if current_user.fcm_token:
        import asyncio
        asyncio.create_task(
            asyncio.to_thread(
                send_push_notification,
                fcm_token=current_user.fcm_token,
                title="Transaksi Berhasil ☕",
                body=f"Transaksi {nomor_trx} senilai Rp{total_harga:,.0f} telah berhasil dicatat.",
                data={"transaksi_id": str(new_trx.id), "type": "transaksi"}
            )
        )

    # Broadcast Checker / KDS Realtime Event
    waktu_iso = (new_trx.waktu_transaksi or now).isoformat()
    created_iso = (new_trx.created_at or now).isoformat()
    for kds in kds_items:
        message = {
            "event": "new_order",
            "id": kds["detail_id"],
            "detail_id": kds["detail_id"],
            "transaksi_id": new_trx.id,
            "nomor_transaksi": new_trx.nomor_transaksi,
            "nomor_meja": new_trx.nomor_meja or "",
            "catatan_pesanan": new_trx.catatan_pesanan,
            "menu_id": kds["menu_id"],
            "kode_menu": kds["kode_menu"],
            "nama_menu": kds["nama_menu"],
            "area_produksi": kds["area_produksi"],
            "qty": kds["qty"],
            "catatan": kds["catatan"],
            "status_item": "menunggu",
            "waktu_transaksi": waktu_iso,
            "waktu": created_iso,
        }
        await kds_manager.broadcast_order(kds["area_produksi"], message)
        await kds_manager.broadcast_order("all", message)

    if pesanan_meja_obj:
        paid_msg = {
            "event": "table_order_paid",
            "pesanan_meja_id": pesanan_meja_obj.id,
            "nomor_pesanan": pesanan_meja_obj.nomor_pesanan,
            "nomor_meja": pesanan_meja_obj.nomor_meja,
            "transaksi_id": new_trx.id,
        }
        await kds_manager.broadcast_order("kasir", paid_msg)
        await kds_manager.broadcast_order("all", paid_msg)

    res = await db.execute(
        select(Transaksi)
        .options(
            selectinload(Transaksi.details).selectinload(TransaksiDetail.menu).selectinload(Menu.kategori),
            selectinload(Transaksi.details).selectinload(TransaksiDetail.transaksi),
            selectinload(Transaksi.kasir)
        )
        .where(Transaksi.id == new_trx.id)
    )
    return res.scalar_one()


@router.put("/{transaksi_id}/cancel", response_model=TransaksiOut)
@router.post("/{transaksi_id}/void", response_model=TransaksiOut)
async def cancel_transaksi(
    transaksi_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user)
):
    """
    CANCEL TRANSAKSI:
    - Kasir hanya boleh cancel transaksi buatan sendiri pada shift aktif miliknya SEBELUM terkunci.
    - Admin juga ditolak dengan status 403 setelah transaksi terkunci.
    - Menolak cancel transaksi kasir lain dengan status 403.
    """
    trx = await db.get(Transaksi, transaksi_id)
    if not trx:
        raise HTTPException(status_code=404, detail="Transaksi tidak ditemukan")

    shift = await db.get(JadwalShift, trx.jadwal_shift_id)
    if not shift:
        raise HTTPException(status_code=404, detail="Jadwal shift transaksi tidak ditemukan")

    # 1. Lock Check (Terkunci -> 403 untuk SEMUA role, termasuk admin)
    if await is_transaksi_locked(db, trx.jadwal_shift_id):
        raise HTTPException(
            status_code=403,
            detail="Transaksi tidak dapat dibatalkan karena shift sudah terkunci (opname akhir_shift selesai / shift selesai)."
        )

    # 2. Authorization Check (Kasir hanya boleh cancel transaksi buatan sendiri saat on-duty)
    if current_user.role == "karyawan":
        active_shift = await require_on_duty_karyawan(db, current_user, now_local(), allowed_areas=["kasir"])
        if trx.kasir_id != current_user.id or not active_shift or shift.id != active_shift.id:
            raise HTTPException(
                status_code=403,
                detail="Anda hanya dapat membatalkan transaksi buatan sendiri pada shift aktif milik Anda."
            )

    if trx.status == "dibatalkan":
        raise HTTPException(status_code=400, detail="Transaksi ini sudah dibatalkan sebelumnya")

    trx.status = "dibatalkan"
    await db.commit()

    res = await db.execute(
        select(Transaksi)
        .options(
            selectinload(Transaksi.details).selectinload(TransaksiDetail.menu).selectinload(Menu.kategori),
            selectinload(Transaksi.details).selectinload(TransaksiDetail.transaksi),
            selectinload(Transaksi.kasir)
        )
        .where(Transaksi.id == trx.id)
    )
    cancelled_trx = res.scalar_one()

    for detail in cancelled_trx.details:
        area = detail.area_produksi or "kitchen"
        cancel_msg = {
            "event": "order_cancelled",
            "id": detail.id,
            "detail_id": detail.id,
            "transaksi_id": cancelled_trx.id,
            "nomor_transaksi": cancelled_trx.nomor_transaksi,
            "area_produksi": area,
        }
        if area in ["kitchen", "bar"]:
            await kds_manager.broadcast_order(area, cancel_msg)
        await kds_manager.broadcast_order("all", cancel_msg)

    return cancelled_trx
