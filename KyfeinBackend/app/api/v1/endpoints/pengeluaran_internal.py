from datetime import date, datetime
from decimal import Decimal
from typing import List, Optional

from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy import select, and_
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.core.deps import get_db, get_current_user, require_roles
from app.core.utils import now_local
from app.models.karyawan import Karyawan
from app.models.master_data import Bahan, Menu, MenuResep
from app.models.pengeluaran_internal import (
    PengeluaranInternal,
    PengeluaranInternalItem,
    PengeluaranInternalBahan,
)
from app.schemas.pengeluaran_internal import (
    PengeluaranInternalCreate,
    PengeluaranInternalOut,
    PengeluaranInternalItemOut,
    PengeluaranInternalBahanOut,
)
from app.services.jadwal_service import require_on_duty_karyawan

router = APIRouter()


def _serialize_internal(row: PengeluaranInternal, hide_pricing: bool = False) -> PengeluaranInternalOut:
    items_out: List[PengeluaranInternalItemOut] = []
    for it in row.items:
        bahan_out: List[PengeluaranInternalBahanOut] = []
        for bd in it.bahan_details:
            b = bd.bahan
            bahan_out.append(
                PengeluaranInternalBahanOut(
                    id=bd.id,
                    bahan_id=bd.bahan_id,
                    nama_bahan=b.nama if b else "-",
                    satuan=b.satuan if b else "",
                    jumlah_terpakai=Decimal(str(bd.jumlah_terpakai or 0)),
                    harga_satuan_snapshot=Decimal("0") if hide_pricing else Decimal(str(bd.harga_satuan_snapshot or 0)),
                    subtotal_biaya=Decimal("0") if hide_pricing else Decimal(str(bd.subtotal_biaya or 0)),
                )
            )
        items_out.append(
            PengeluaranInternalItemOut(
                id=it.id,
                tipe_item=it.tipe_item,
                menu_id=it.menu_id,
                nama_item=it.nama_item,
                area_produksi=it.area_produksi,
                qty=int(it.qty or 1),
                hpp_satuan=Decimal("0") if hide_pricing else Decimal(str(it.hpp_satuan or 0)),
                subtotal_biaya=Decimal("0") if hide_pricing else Decimal(str(it.subtotal_biaya or 0)),
                bahan_details=bahan_out,
            )
        )

    return PengeluaranInternalOut(
        id=row.id,
        pihak=row.pihak,
        nama_penerima=row.nama_penerima,
        tanggal=row.tanggal,
        waktu=row.waktu,
        catatan=row.catatan,
        total_biaya=Decimal("0") if hide_pricing else Decimal(str(row.total_biaya or 0)),
        dicatat_oleh=row.dicatat_oleh,
        nama_pencatat=row.pencatat.nama if row.pencatat else "-",
        created_at=row.created_at,
        items=items_out,
    )


@router.get("", response_model=List[PengeluaranInternalOut])
@router.get("/", response_model=List[PengeluaranInternalOut], include_in_schema=False)
async def list_pengeluaran_internal(
    tanggal_mulai: Optional[date] = Query(None),
    tanggal_selesai: Optional[date] = Query(None),
    pihak: Optional[str] = Query(None),
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user),
):
    """
    Daftar catatan pengeluaran internal (konsumsi bar/barista/kitchen/owner/keluarga).
    - Admin/Owner melihat seluruh catatan beserta nominal biaya bahan.
    - Karyawan on-duty melihat catatan (tanpa expose harga modal bahan).
    """
    await require_on_duty_karyawan(db, current_user, now_local())

    stmt = (
        select(PengeluaranInternal)
        .options(
            selectinload(PengeluaranInternal.pencatat),
            selectinload(PengeluaranInternal.items)
            .selectinload(PengeluaranInternalItem.bahan_details)
            .selectinload(PengeluaranInternalBahan.bahan),
        )
        .order_by(PengeluaranInternal.waktu.desc(), PengeluaranInternal.created_at.desc())
    )
    conditions = []
    if tanggal_mulai:
        conditions.append(PengeluaranInternal.tanggal >= tanggal_mulai)
    if tanggal_selesai:
        conditions.append(PengeluaranInternal.tanggal <= tanggal_selesai)
    if pihak and pihak != "semua":
        conditions.append(PengeluaranInternal.pihak == pihak)
    if current_user.role == "karyawan" and not tanggal_mulai and not tanggal_selesai:
        conditions.append(PengeluaranInternal.tanggal == now_local().date())

    if conditions:
        stmt = stmt.where(and_(*conditions))

    rows = (await db.execute(stmt)).scalars().all()
    hide_pricing = current_user.role not in ["admin", "owner"]
    return [_serialize_internal(r, hide_pricing=hide_pricing) for r in rows]


@router.post("", response_model=PengeluaranInternalOut)
@router.post("/", response_model=PengeluaranInternalOut, include_in_schema=False)
async def create_pengeluaran_internal(
    data: PengeluaranInternalCreate,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user),
):
    """
    Catat pengeluaran internal (konsumsi bar/barista/kitchen/owner/keluarga):
    - Mendukung input menu resmi (otomatis hitung BOM & biaya bahan)
    - Mendukung input menu custom (atur bahan & takaran sendiri; TIDAK tersimpan ke tabel menu resmi)
    - Tercatat ke laporan keuangan (Laba Rugi) dan audit pemakaian bahan BOM harian.
    """
    now = now_local()
    await require_on_duty_karyawan(db, current_user, now)

    target_date = data.tanggal or now.date()
    grand_total_biaya = Decimal("0")
    item_models: List[PengeluaranInternalItem] = []

    for item_in in data.items:
        qty = int(item_in.qty)
        bahan_models: List[PengeluaranInternalBahan] = []

        if item_in.tipe_item == "menu_resmi":
            m_res = await db.execute(
                select(Menu)
                .options(
                    selectinload(Menu.kategori),
                    selectinload(Menu.resep).selectinload(MenuResep.bahan),
                )
                .where(Menu.id == item_in.menu_id)
            )
            menu_obj = m_res.scalars().first()
            if not menu_obj:
                raise HTTPException(
                    status_code=404,
                    detail=f"Menu ID {item_in.menu_id} tidak ditemukan",
                )
            area_prod = (
                menu_obj.kategori.area_produksi
                if menu_obj.kategori and menu_obj.kategori.area_produksi in ["bar", "kitchen"]
                else "bar"
            )
            unit_hpp = Decimal("0")
            for resep in menu_obj.resep or []:
                b = resep.bahan
                if not b:
                    continue
                takaran_unit = Decimal(str(resep.jumlah_terpakai or 0))
                harga_avg = Decimal(str(b.harga_rata_rata or 0))
                unit_hpp += takaran_unit * harga_avg
                total_qty_bahan = takaran_unit * Decimal(qty)
                sub_bahan = (total_qty_bahan * harga_avg).quantize(Decimal("0.01"))
                bahan_models.append(
                    PengeluaranInternalBahan(
                        bahan_id=b.id,
                        jumlah_terpakai=total_qty_bahan,
                        harga_satuan_snapshot=harga_avg.quantize(Decimal("0.01")),
                        subtotal_biaya=sub_bahan,
                    )
                )

            hpp_satuan = unit_hpp.quantize(Decimal("0.01"))
            subtotal_item = (unit_hpp * Decimal(qty)).quantize(Decimal("0.01"))
            grand_total_biaya += subtotal_item

            item_models.append(
                PengeluaranInternalItem(
                    tipe_item="menu_resmi",
                    menu_id=menu_obj.id,
                    nama_item=menu_obj.nama,
                    area_produksi=area_prod,
                    qty=qty,
                    hpp_satuan=hpp_satuan,
                    subtotal_biaya=subtotal_item,
                    bahan_details=bahan_models,
                )
            )
        else:
            # Menu Custom (TIDAK disimpan ke tabel menu resmi — hanya catatan bahan & biaya)
            agg_bahan: dict[str, Decimal] = {}
            for bi in item_in.bahan_items:
                agg_bahan[bi.bahan_id] = agg_bahan.get(bi.bahan_id, Decimal("0")) + Decimal(
                    str(bi.jumlah_terpakai)
                )

            unit_hpp = Decimal("0")
            for b_id, takaran_unit in agg_bahan.items():
                b = await db.get(Bahan, b_id)
                if not b:
                    raise HTTPException(
                        status_code=404,
                        detail=f"Bahan ID {b_id} tidak ditemukan",
                    )
                harga_avg = Decimal(str(b.harga_rata_rata or 0))
                unit_hpp += takaran_unit * harga_avg
                total_qty_bahan = takaran_unit * Decimal(qty)
                sub_bahan = (total_qty_bahan * harga_avg).quantize(Decimal("0.01"))
                bahan_models.append(
                    PengeluaranInternalBahan(
                        bahan_id=b.id,
                        jumlah_terpakai=total_qty_bahan,
                        harga_satuan_snapshot=harga_avg.quantize(Decimal("0.01")),
                        subtotal_biaya=sub_bahan,
                    )
                )

            hpp_satuan = unit_hpp.quantize(Decimal("0.01"))
            subtotal_item = (unit_hpp * Decimal(qty)).quantize(Decimal("0.01"))
            grand_total_biaya += subtotal_item

            item_models.append(
                PengeluaranInternalItem(
                    tipe_item="menu_custom",
                    menu_id=None,
                    nama_item=item_in.nama_item.strip(),
                    area_produksi=item_in.area_produksi,
                    qty=qty,
                    hpp_satuan=hpp_satuan,
                    subtotal_biaya=subtotal_item,
                    bahan_details=bahan_models,
                )
            )

    record = PengeluaranInternal(
        pihak=data.pihak,
        nama_penerima=(data.nama_penerima or "").strip() or None,
        tanggal=target_date,
        waktu=now,
        catatan=(data.catatan or "").strip() or None,
        total_biaya=grand_total_biaya.quantize(Decimal("0.01")),
        dicatat_oleh=current_user.id,
        items=item_models,
    )
    db.add(record)
    await db.commit()

    res = await db.execute(
        select(PengeluaranInternal)
        .options(
            selectinload(PengeluaranInternal.pencatat),
            selectinload(PengeluaranInternal.items)
            .selectinload(PengeluaranInternalItem.bahan_details)
            .selectinload(PengeluaranInternalBahan.bahan),
        )
        .where(PengeluaranInternal.id == record.id)
    )
    saved = res.scalar_one()
    hide_pricing = current_user.role not in ["admin", "owner"]
    return _serialize_internal(saved, hide_pricing=hide_pricing)


@router.delete("/{record_id}")
async def delete_pengeluaran_internal(
    record_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(require_roles(["admin"])),
):
    obj = await db.get(PengeluaranInternal, record_id)
    if not obj:
        raise HTTPException(status_code=404, detail="Catatan pengeluaran internal tidak ditemukan")
    await db.delete(obj)
    await db.commit()
    return {"message": "Catatan pengeluaran internal berhasil dihapus"}
