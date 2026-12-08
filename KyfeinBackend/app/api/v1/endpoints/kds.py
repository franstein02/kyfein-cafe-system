from datetime import date, datetime, time
from typing import List, Dict, Optional, Literal
from fastapi import APIRouter, Body, Depends, Query, WebSocket, WebSocketDisconnect, HTTPException
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select, and_
from sqlalchemy.orm import selectinload

from app.core.deps import get_db, get_current_user
from app.core.utils import now_local
from app.models.karyawan import Karyawan
from app.models.transaksi import Transaksi, TransaksiDetail
from app.models.master_data import Menu, KategoriMenu
from app.schemas.transaksi import TransaksiDetailOut, KdsStatusUpdate, CheckerOrderOut
from app.services.jadwal_service import require_on_duty_karyawan

router = APIRouter()


class KDSConnectionManager:
    def __init__(self):
        self.active_connections: Dict[str, List[WebSocket]] = {
            "kitchen": [],
            "bar": [],
            "kasir": [],
            "all": [],
        }

    async def connect(self, websocket: WebSocket, area_produksi: str):
        await websocket.accept()
        if area_produksi not in self.active_connections:
            self.active_connections[area_produksi] = []
        self.active_connections[area_produksi].append(websocket)

    def disconnect(self, websocket: WebSocket, area_produksi: str):
        if area_produksi in self.active_connections:
            if websocket in self.active_connections[area_produksi]:
                self.active_connections[area_produksi].remove(websocket)

    async def broadcast_order(self, area_produksi: str, message: dict):
        """Broadcast new transaction item, table order, or status update to targeted channels."""
        if area_produksi in self.active_connections:
            dead_connections: List[WebSocket] = []
            for connection in list(self.active_connections[area_produksi]):
                try:
                    await connection.send_json(message)
                except Exception:
                    dead_connections.append(connection)
            for dead in dead_connections:
                self.disconnect(dead, area_produksi)


kds_manager = KDSConnectionManager()


@router.websocket("/ws/{area_produksi}")
async def websocket_kds_endpoint(websocket: WebSocket, area_produksi: str):
    """
    WebSocket realtime channel untuk Checker Kitchen / KDS / Kasir Pesanan Meja.
    """
    if area_produksi not in ["kitchen", "bar", "kasir", "all"]:
        await websocket.close(code=4000)
        return

    await kds_manager.connect(websocket, area_produksi)
    try:
        while True:
            await websocket.receive_text()
    except WebSocketDisconnect:
        kds_manager.disconnect(websocket, area_produksi)


@router.get("/orders/{area_produksi}", response_model=List[TransaksiDetailOut])
async def get_kds_orders_by_area(
    area_produksi: str,
    include_selesai: bool = Query(False),
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user),
):
    """
    REST API antrian pesanan per area produksi ('kitchen', 'bar', atau 'all').
    Karyawan wajib on-duty (memiliki shift aktif dan sudah absen masuk).
    """
    if area_produksi not in ["kitchen", "bar", "all"]:
        raise HTTPException(status_code=400, detail="Area produksi harus 'kitchen', 'bar', atau 'all'")

    active_shift = await require_on_duty_karyawan(db, current_user, now_local())
    if active_shift and active_shift.area_kerja in ["kitchen", "bar"]:
        if area_produksi != active_shift.area_kerja:
            raise HTTPException(
                status_code=403,
                detail=f"Akses KDS ditolak: shift aktif Anda adalah area {active_shift.area_kerja.upper()}.",
            )

    statuses = ["menunggu", "diproses", "selesai"] if include_selesai else ["menunggu", "diproses"]

    conditions = [
        Transaksi.status == "selesai",
        TransaksiDetail.status_item.in_(statuses),
    ]
    if area_produksi != "all":
        conditions.append(KategoriMenu.area_produksi == area_produksi)

    result = await db.execute(
        select(TransaksiDetail)
        .join(Transaksi, TransaksiDetail.transaksi_id == Transaksi.id)
        .join(Menu, TransaksiDetail.menu_id == Menu.id)
        .join(KategoriMenu, Menu.kategori_id == KategoriMenu.id)
        .options(
            selectinload(TransaksiDetail.menu).selectinload(Menu.kategori),
            selectinload(TransaksiDetail.transaksi),
        )
        .where(and_(*conditions))
        .order_by(Transaksi.waktu_transaksi.desc(), TransaksiDetail.id.asc())
    )
    return result.scalars().all()


@router.get("/checker", response_model=List[CheckerOrderOut])
async def get_checker_orders(
    area: Literal['kitchen', 'bar', 'all'] = Query('kitchen'),
    include_selesai: bool = Query(False),
    tanggal: Optional[date] = Query(None),
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user),
):
    """
    CHECKER KITCHEN (PER TRANSAKSI / PESANAN):
    Mengelompokkan pesanan menjadi 1 lembar checker per transaksi berisi:
    no meja, tanggal, jam, nomor pesanan/transaksi, jumlah menu, daftar menu & catatan request.
    Dapat diakses oleh Admin, Kasir (on-duty), dan Kitchen/Bar (on-duty).
    """
    await require_on_duty_karyawan(db, current_user, now_local())

    statuses = ["menunggu", "diproses", "selesai"] if include_selesai else ["menunggu", "diproses"]
    conditions = [
        Transaksi.status == "selesai",
        TransaksiDetail.status_item.in_(statuses),
    ]
    if area != "all":
        conditions.append(KategoriMenu.area_produksi == area)
    if tanggal is not None:
        start_dt = datetime.combine(tanggal, time.min)
        end_dt = datetime.combine(tanggal, time.max)
        conditions.append(Transaksi.waktu_transaksi >= start_dt)
        conditions.append(Transaksi.waktu_transaksi <= end_dt)

    result = await db.execute(
        select(TransaksiDetail)
        .join(Transaksi, TransaksiDetail.transaksi_id == Transaksi.id)
        .join(Menu, TransaksiDetail.menu_id == Menu.id)
        .join(KategoriMenu, Menu.kategori_id == KategoriMenu.id)
        .options(
            selectinload(TransaksiDetail.menu).selectinload(Menu.kategori),
            selectinload(TransaksiDetail.transaksi).selectinload(Transaksi.kasir),
        )
        .where(and_(*conditions))
        .order_by(Transaksi.waktu_transaksi.desc(), TransaksiDetail.id.asc())
    )
    details = result.scalars().all()

    grouped: Dict[str, dict] = {}
    order_ids: List[str] = []
    for d in details:
        trx = d.transaksi
        if not trx:
            continue
        if trx.id not in grouped:
            order_ids.append(trx.id)
            grouped[trx.id] = {
                "trx": trx,
                "items": [],
            }
        grouped[trx.id]["items"].append(d)

    out: List[CheckerOrderOut] = []
    for tid in order_ids:
        trx = grouped[tid]["trx"]
        items: List[TransaksiDetail] = grouped[tid]["items"]
        item_statuses = {it.status_item for it in items}
        if item_statuses == {"selesai"}:
            st_checker = "selesai"
        elif "diproses" in item_statuses or (
            "selesai" in item_statuses and "menunggu" in item_statuses
        ):
            st_checker = "diproses"
        else:
            st_checker = "menunggu"

        waktu = trx.waktu_transaksi or now_local()
        out.append(
            CheckerOrderOut(
                transaksi_id=trx.id,
                nomor_transaksi=trx.nomor_transaksi,
                nomor_meja=trx.nomor_meja,
                tanggal=waktu.strftime("%Y-%m-%d"),
                jam=waktu.strftime("%H:%M"),
                waktu_transaksi=waktu,
                nama_kasir=trx.nama_kasir,
                catatan_pesanan=trx.catatan_pesanan,
                total_menu_qty=sum(int(it.qty or 0) for it in items),
                status_checker=st_checker,
                items=[TransaksiDetailOut.model_validate(it) for it in items],
            )
        )
    return out


@router.put("/checker/{transaksi_id}/status")
async def update_checker_order_status(
    transaksi_id: str,
    area: Literal['kitchen', 'bar', 'all'] = Query('kitchen'),
    payload: KdsStatusUpdate = Body(...),
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user),
):
    """Update status semua item pada 1 lembar Checker sekaligus (menunggu -> diproses -> selesai)."""
    await require_on_duty_karyawan(db, current_user, now_local())

    q = (
        select(TransaksiDetail)
        .join(Menu, TransaksiDetail.menu_id == Menu.id)
        .join(KategoriMenu, Menu.kategori_id == KategoriMenu.id)
        .options(
            selectinload(TransaksiDetail.menu).selectinload(Menu.kategori),
            selectinload(TransaksiDetail.transaksi),
        )
        .where(TransaksiDetail.transaksi_id == transaksi_id)
    )
    if area != "all":
        q = q.where(KategoriMenu.area_produksi == area)

    items = (await db.execute(q)).scalars().all()
    if not items:
        raise HTTPException(status_code=404, detail="Item checker tidak ditemukan untuk transaksi ini")

    for det in items:
        det.status_item = payload.status_item
    await db.commit()

    for det in items:
        item_area = det.area_produksi or "kitchen"
        ws_msg = {
            "event": "status_updated",
            "id": det.id,
            "detail_id": det.id,
            "transaksi_id": det.transaksi_id,
            "nomor_transaksi": det.nomor_transaksi,
            "nomor_meja": det.nomor_meja,
            "menu_id": det.menu_id,
            "kode_menu": det.kode_menu,
            "nama_menu": det.nama_menu,
            "area_produksi": item_area,
            "qty": det.qty,
            "catatan": det.catatan,
            "status_item": payload.status_item,
        }
        if item_area in ["kitchen", "bar"]:
            await kds_manager.broadcast_order(item_area, ws_msg)
        await kds_manager.broadcast_order("all", ws_msg)

    return {
        "message": "Status checker berhasil diperbarui",
        "transaksi_id": transaksi_id,
        "updated_count": len(items),
        "status_item": payload.status_item,
    }


@router.put("/orders/detail/{detail_id}/status")
async def update_item_status(
    detail_id: str,
    status_item: Optional[str] = Query(None),
    payload: Optional[KdsStatusUpdate] = Body(None),
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user),
):
    """
    Update status_item oleh staff kitchen/bar/kasir/admin (menunggu -> diproses -> selesai).
    Karyawan wajib on-duty (memiliki shift aktif dan sudah absen masuk).
    """
    active_shift = await require_on_duty_karyawan(db, current_user, now_local())

    target_status = status_item or (payload.status_item if payload else None)
    if target_status not in ["menunggu", "diproses", "selesai"]:
        raise HTTPException(status_code=400, detail="Status item tidak valid")

    res = await db.execute(
        select(TransaksiDetail)
        .options(
            selectinload(TransaksiDetail.menu).selectinload(Menu.kategori),
            selectinload(TransaksiDetail.transaksi),
        )
        .where(TransaksiDetail.id == detail_id)
    )
    detail = res.scalars().first()
    if not detail:
        raise HTTPException(status_code=404, detail="Detail pesanan tidak ditemukan")

    area = detail.area_produksi or "kitchen"
    if active_shift and active_shift.area_kerja in ["kitchen", "bar"] and area != active_shift.area_kerja:
        raise HTTPException(
            status_code=403,
            detail=f"Akses KDS ditolak: item ini milik area {area.upper()}, bukan {active_shift.area_kerja.upper()}.",
        )

    detail.status_item = target_status
    await db.commit()

    ws_msg = {
        "event": "status_updated",
        "id": detail.id,
        "detail_id": detail.id,
        "transaksi_id": detail.transaksi_id,
        "nomor_transaksi": detail.nomor_transaksi,
        "nomor_meja": detail.nomor_meja,
        "menu_id": detail.menu_id,
        "kode_menu": detail.kode_menu,
        "nama_menu": detail.nama_menu,
        "area_produksi": area,
        "qty": detail.qty,
        "catatan": detail.catatan,
        "status_item": target_status,
    }
    if area in ["kitchen", "bar"]:
        await kds_manager.broadcast_order(area, ws_msg)
    await kds_manager.broadcast_order("all", ws_msg)

    return {
        "message": "Status item berhasil diperbarui",
        "id": detail_id,
        "status_item": target_status,
    }
