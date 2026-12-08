from decimal import Decimal
from typing import List, Optional, Literal
import uuid

from fastapi import APIRouter, Depends, HTTPException, Query
from fastapi.responses import HTMLResponse
from sqlalchemy import select, and_
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.core.deps import get_db, get_current_user
from app.core.utils import now_local
from app.core.addon_helper import hitung_tambahan_addon
from app.models.karyawan import Karyawan
from app.models.master_data import KategoriMenu, Menu
from app.models.pesanan_meja import PesananMeja, PesananMejaDetail
from app.schemas.pesanan_meja import (
    PublicKategoriOut,
    PublicMenuItemOut,
    PublicMenuCatalogOut,
    PesananMejaCreate,
    PesananMejaOut,
)
from app.api.v1.endpoints.kds import kds_manager
from app.services.jadwal_service import require_on_duty_karyawan

router = APIRouter()


def _resolve_foto_url(menu_obj: Menu) -> Optional[str]:
    foto_rel = menu_obj.__dict__.get("foto_rel")
    if foto_rel is not None:
        supa = getattr(foto_rel, "supabase_url", None)
        if supa:
            return supa
    if menu_obj.foto_id:
        return f"/api/v1/foto/{menu_obj.foto_id}"
    return None


@router.get("/public/menu", response_model=PublicMenuCatalogOut)
async def get_public_menu_catalog(db: AsyncSession = Depends(get_db)):
    """
    Katalog menu publik untuk halaman Self-Order QR Meja Customer (tanpa login).
    Hanya mengembalikan data menu aktif publik (tanpa HPP/resep/biaya internal).
    """
    kat_rows = (
        await db.execute(
            select(KategoriMenu)
            .where(KategoriMenu.status_aktif == True)
            .order_by(KategoriMenu.nama.asc())
        )
    ).scalars().all()

    menu_rows = (
        await db.execute(
            select(Menu)
            .options(selectinload(Menu.kategori), selectinload(Menu.foto_rel))
            .where(Menu.status_aktif == True)
            .order_by(Menu.nama.asc())
        )
    ).scalars().all()

    kategori_out = [
        PublicKategoriOut(id=k.id, nama=k.nama, area_produksi=k.area_produksi)
        for k in kat_rows
    ]
    menu_out = []
    for m in menu_rows:
        if not m.kategori or not m.kategori.status_aktif:
            continue
        menu_out.append(
            PublicMenuItemOut(
                id=m.id,
                kode_menu=m.kode_menu,
                nama=m.nama,
                harga=Decimal(str(m.harga or 0)),
                kategori_id=m.kategori_id,
                kategori_nama=m.kategori.nama,
                area_produksi=m.kategori.area_produksi,
                foto_url=_resolve_foto_url(m),
            )
        )

    return PublicMenuCatalogOut(
        nama_cafe="Kyfein Cafe",
        kategori=kategori_out,
        menu=menu_out,
    )


@router.post("/public", response_model=PesananMejaOut)
async def create_public_pesanan_meja(
    data: PesananMejaCreate,
    db: AsyncSession = Depends(get_db),
):
    """
    Customer scan QR statis meja -> pilih menu & note -> kirim pesanan ke Kasir.
    Status awal 'menunggu_bayar'. Customer lalu menuju kasir & menyebutkan nomor meja.
    """
    nomor_meja = data.nomor_meja.strip()
    if not nomor_meja:
        raise HTTPException(status_code=400, detail="Nomor meja wajib diisi")
    if not data.details:
        raise HTTPException(status_code=400, detail="Pilih minimal 1 menu sebelum mengirim pesanan")

    now = now_local()
    nomor_pesanan = f"ORD-{now.strftime('%Y%m%d')}-{uuid.uuid4().hex[:5].upper()}"

    total_harga = Decimal("0")
    details_objs: List[PesananMejaDetail] = []

    for item in data.details:
        menu_obj = await db.get(Menu, item.menu_id)
        if not menu_obj or not menu_obj.status_aktif:
            raise HTTPException(
                status_code=404,
                detail=f"Menu ID {item.menu_id} tidak ditemukan atau tidak aktif",
            )
        addon_extra = hitung_tambahan_addon(item.catatan)
        harga = (Decimal(str(menu_obj.harga or 0)) + addon_extra).quantize(Decimal("0.01"))
        sub = (harga * item.qty).quantize(Decimal("0.01"))
        total_harga += sub
        details_objs.append(
            PesananMejaDetail(
                menu_id=menu_obj.id,
                qty=item.qty,
                harga_satuan=harga,
                catatan=(item.catatan or "").strip() or None,
                subtotal=sub,
            )
        )

    pm = PesananMeja(
        nomor_pesanan=nomor_pesanan,
        nomor_meja=nomor_meja,
        nama_customer=(data.nama_customer or "").strip() or None,
        catatan=(data.catatan or "").strip() or None,
        total_harga=total_harga.quantize(Decimal("0.01")),
        status="menunggu_bayar",
        waktu_pesan=now,
        details=details_objs,
    )
    db.add(pm)
    await db.commit()

    res = await db.execute(
        select(PesananMeja)
        .options(
            selectinload(PesananMeja.details)
            .selectinload(PesananMejaDetail.menu)
            .selectinload(Menu.kategori)
        )
        .where(PesananMeja.id == pm.id)
    )
    created = res.scalar_one()

    ws_payload = {
        "event": "new_table_order",
        "pesanan_meja_id": created.id,
        "nomor_pesanan": created.nomor_pesanan,
        "nomor_meja": created.nomor_meja,
        "nama_customer": created.nama_customer,
        "total_harga": float(created.total_harga),
        "jumlah_item": sum(d.qty for d in created.details),
        "waktu_pesan": created.waktu_pesan.isoformat(),
    }
    await kds_manager.broadcast_order("kasir", ws_payload)
    await kds_manager.broadcast_order("all", ws_payload)

    return created


@router.get("/public/{nomor_pesanan}", response_model=PesananMejaOut)
async def get_public_pesanan_status(
    nomor_pesanan: str,
    db: AsyncSession = Depends(get_db),
):
    """Cek status pesanan meja dari browser customer menggunakan nomor pesanan."""
    res = await db.execute(
        select(PesananMeja)
        .options(
            selectinload(PesananMeja.details)
            .selectinload(PesananMejaDetail.menu)
            .selectinload(Menu.kategori)
        )
        .where(PesananMeja.nomor_pesanan == nomor_pesanan)
    )
    pm = res.scalars().first()
    if not pm:
        raise HTTPException(status_code=404, detail="Nomor pesanan tidak ditemukan")
    return pm


@router.get("", response_model=List[PesananMejaOut])
@router.get("/", response_model=List[PesananMejaOut], include_in_schema=False)
async def list_pesanan_meja(
    status: Optional[Literal['menunggu_bayar', 'dibayar', 'dibatalkan', 'semua']] = Query('menunggu_bayar'),
    nomor_meja: Optional[str] = Query(None),
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user),
):
    """
    Daftar pesanan meja masuk untuk Kasir POS & Admin.
    Default hanya menampilkan pesanan berstatus 'menunggu_bayar' agar kasir tinggal klik nomor meja.
    """
    await require_on_duty_karyawan(db, current_user, now_local())

    stmt = (
        select(PesananMeja)
        .options(
            selectinload(PesananMeja.details)
            .selectinload(PesananMejaDetail.menu)
            .selectinload(Menu.kategori)
        )
        .order_by(PesananMeja.waktu_pesan.desc())
    )
    conditions = []
    if status and status != 'semua':
        conditions.append(PesananMeja.status == status)
    if nomor_meja:
        conditions.append(PesananMeja.nomor_meja == nomor_meja.strip())
    if conditions:
        stmt = stmt.where(and_(*conditions))

    rows = (await db.execute(stmt)).scalars().all()
    return rows


@router.put("/{pesanan_id}/cancel", response_model=PesananMejaOut)
async def cancel_pesanan_meja(
    pesanan_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: Karyawan = Depends(get_current_user),
):
    """Batalkan pesanan meja yang belum dibayar oleh kasir/admin."""
    await require_on_duty_karyawan(db, current_user, now_local())

    res = await db.execute(
        select(PesananMeja)
        .options(
            selectinload(PesananMeja.details)
            .selectinload(PesananMejaDetail.menu)
            .selectinload(Menu.kategori)
        )
        .where(PesananMeja.id == pesanan_id)
    )
    pm = res.scalars().first()
    if not pm:
        raise HTTPException(status_code=404, detail="Pesanan meja tidak ditemukan")
    if pm.status == "dibayar":
        raise HTTPException(status_code=409, detail="Pesanan meja sudah dibayar dan tidak dapat dibatalkan di sini")
    if pm.status == "dibatalkan":
        raise HTTPException(status_code=400, detail="Pesanan meja sudah dibatalkan sebelumnya")

    pm.status = "dibatalkan"
    await db.commit()
    await db.refresh(pm)

    ws_payload = {
        "event": "table_order_cancelled",
        "pesanan_meja_id": pm.id,
        "nomor_pesanan": pm.nomor_pesanan,
        "nomor_meja": pm.nomor_meja,
    }
    await kds_manager.broadcast_order("kasir", ws_payload)
    await kds_manager.broadcast_order("all", ws_payload)
    return pm


CUSTOMER_ORDER_HTML = """<!DOCTYPE html>
<html lang="id">
<head>
<meta charset="UTF-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
<title>Kyfein Cafe — Pesan Menu Meja</title>
<style>
  :root {
    --primary: #1B4332;
    --primary-light: #2D6A4F;
    --bg: #F6F8F6;
    --card: #FFFFFF;
    --border: #E5E7EB;
    --text: #1F2937;
    --muted: #6B7280;
    --accent: #D4A373;
  }
  * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
  body { background: var(--bg); color: var(--text); padding-bottom: 100px; }
  header {
    position: sticky; top: 0; z-index: 20; background: var(--primary); color: #fff;
    padding: 14px 16px; box-shadow: 0 2px 10px rgba(0,0,0,0.12);
  }
  .header-row { display: flex; align-items: center; justify-content: space-between; gap: 10px; max-width: 720px; margin: 0 auto; }
  .brand h1 { font-size: 18px; font-weight: 800; letter-spacing: 0.2px; }
  .brand p { font-size: 12px; opacity: 0.85; margin-top: 2px; }
  .table-badge {
    background: rgba(255,255,255,0.18); border: 1px solid rgba(255,255,255,0.35);
    padding: 6px 12px; border-radius: 999px; font-weight: 700; font-size: 13px; white-space: nowrap;
  }
  .container { max-width: 720px; margin: 0 auto; padding: 14px 14px 24px; }
  .meja-box {
    background: #FFFBEB; border: 1px solid #FDE68A; border-radius: 12px; padding: 12px;
    margin-bottom: 12px; display: flex; align-items: center; gap: 10px;
  }
  .meja-box input {
    flex: 1; padding: 8px 10px; border-radius: 8px; border: 1px solid #D1D5DB; font-size: 14px; font-weight: 600;
  }
  .search-input {
    width: 100%; padding: 11px 14px; border-radius: 12px; border: 1px solid var(--border);
    background: #fff; font-size: 14px; margin-bottom: 12px; outline: none;
  }
  .search-input:focus { border-color: var(--primary); }
  .chips { display: flex; gap: 8px; overflow-x: auto; padding-bottom: 8px; margin-bottom: 10px; scrollbar-width: none; }
  .chips::-webkit-scrollbar { display: none; }
  .chip {
    padding: 7px 14px; border-radius: 999px; border: 1px solid var(--border); background: #fff;
    font-size: 13px; font-weight: 600; color: var(--text); white-space: nowrap; cursor: pointer;
  }
  .chip.active { background: var(--primary); color: #fff; border-color: var(--primary); }
  .grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 12px; }
  @media (min-width: 600px) { .grid { grid-template-columns: repeat(3, 1fr); } }
  .card {
    background: var(--card); border: 1px solid var(--border); border-radius: 14px; overflow: hidden;
    display: flex; flex-direction: column;
  }
  .card-img {
    width: 100%; height: 115px; object-fit: cover; background: #EFECE6;
    display: flex; align-items: center; justify-content: center; color: #9CA3AF; font-size: 28px;
  }
  .card-body { padding: 10px; display: flex; flex-direction: column; flex: 1; }
  .card-cat { font-size: 10.5px; color: var(--muted); font-weight: 600; text-transform: uppercase; }
  .card-title { font-size: 14px; font-weight: 700; margin: 3px 0 4px; line-height: 1.25; }
  .card-price { font-size: 14px; font-weight: 800; color: var(--primary); margin-bottom: 10px; }
  .card-actions { margin-top: auto; display: flex; align-items: center; justify-content: space-between; gap: 6px; }
  .btn-add {
    width: 100%; background: var(--primary); color: #fff; border: none; border-radius: 10px;
    padding: 8px 10px; font-size: 13px; font-weight: 700; cursor: pointer;
  }
  .qty-ctrl { display: flex; align-items: center; justify-content: space-between; width: 100%; background: #ECFDF5; border: 1px solid #A7F3D0; border-radius: 10px; padding: 3px; }
  .qty-btn { width: 28px; height: 28px; border-radius: 8px; border: none; background: var(--primary); color: #fff; font-weight: 800; font-size: 16px; cursor: pointer; }
  .qty-val { font-weight: 800; font-size: 14px; color: var(--primary); }
  .cart-bar {
    position: fixed; bottom: 14px; left: 14px; right: 14px; max-width: 692px; margin: 0 auto;
    background: var(--primary); color: #fff; border-radius: 16px; padding: 13px 16px;
    display: flex; align-items: center; justify-content: space-between; gap: 12px;
    box-shadow: 0 8px 24px rgba(27,67,50,0.35); cursor: pointer; z-index: 30;
  }
  .cart-bar.hidden { display: none; }
  .modal-backdrop {
    position: fixed; inset: 0; background: rgba(0,0,0,0.48); z-index: 40;
    display: none; align-items: flex-end; justify-content: center;
  }
  .modal-backdrop.open { display: flex; }
  .modal {
    background: #fff; width: 100%; max-width: 560px; max-height: 88vh; overflow-y: auto;
    border-radius: 20px 20px 0 0; padding: 18px;
  }
  .modal-header { display: flex; align-items: center; justify-content: space-between; margin-bottom: 14px; }
  .modal-header h2 { font-size: 18px; font-weight: 800; }
  .close-btn { border: none; background: #F3F4F6; width: 32px; height: 32px; border-radius: 999px; font-size: 18px; cursor: pointer; }
  .cart-item { border-bottom: 1px solid var(--border); padding: 10px 0; }
  .cart-item-top { display: flex; justify-content: space-between; align-items: center; gap: 8px; }
  .note-input {
    width: 100%; margin-top: 6px; padding: 8px 10px; border-radius: 8px;
    border: 1px solid var(--border); font-size: 12.5px;
  }
  .field-label { display: block; font-size: 12.5px; font-weight: 700; margin: 12px 0 5px; color: var(--text); }
  .submit-btn {
    width: 100%; margin-top: 16px; background: var(--primary); color: #fff; border: none;
    border-radius: 12px; padding: 14px; font-size: 15px; font-weight: 800; cursor: pointer;
  }
  .submit-btn:disabled { opacity: 0.6; cursor: not-allowed; }
  .success-card {
    background: #fff; border: 1px solid var(--border); border-radius: 18px; padding: 22px 18px;
    text-align: center; margin-top: 12px;
  }
  .meja-big {
    display: inline-block; margin: 12px 0; padding: 10px 24px; border-radius: 14px;
    background: #ECFDF5; border: 2px solid var(--primary); color: var(--primary);
    font-size: 24px; font-weight: 900;
  }
  .status-pill {
    display: inline-block; padding: 5px 12px; border-radius: 999px; font-size: 12px; font-weight: 700;
    background: #FEF3C7; color: #92400E; margin-bottom: 10px;
  }
  .status-pill.paid { background: #D1FAE5; color: #065F46; }
  .summary-list { text-align: left; margin-top: 14px; border-top: 1px dashed #D1D5DB; padding-top: 12px; }
  .summary-row { display: flex; justify-content: space-between; padding: 4px 0; font-size: 13.5px; }
  .btn-outline {
    width: 100%; margin-top: 10px; background: #fff; color: var(--primary);
    border: 1.5px solid var(--primary); border-radius: 12px; padding: 11px; font-size: 14px; font-weight: 700; cursor: pointer;
  }
  .opt-group { margin-top: 12px; }
  .opt-title { font-size: 12px; font-weight: 700; color: var(--muted); text-transform: uppercase; letter-spacing: 0.3px; margin-bottom: 6px; }
  .opt-pills { display: flex; flex-wrap: wrap; gap: 7px; }
  .opt-pill {
    padding: 7px 12px; border-radius: 10px; border: 1.5px solid var(--border); background: #fff;
    font-size: 12.5px; font-weight: 600; color: var(--text); cursor: pointer;
  }
  .opt-pill.active { background: #ECFDF5; border-color: var(--primary); color: var(--primary); }
  .addon-list { display: flex; flex-direction: column; gap: 7px; }
  .addon-row {
    display: flex; align-items: center; justify-content: space-between; gap: 10px;
    padding: 9px 12px; border-radius: 10px; border: 1.5px solid var(--border); background: #fff; cursor: pointer;
  }
  .addon-row.active { background: #ECFDF5; border-color: var(--primary); }
  .addon-left { display: flex; align-items: center; gap: 8px; font-size: 13px; font-weight: 600; }
  .addon-price { font-size: 12px; font-weight: 700; color: var(--primary); white-space: nowrap; }
  .card-addon-hint { font-size: 11px; color: var(--muted); margin-bottom: 6px; }
  .card-badge-qty {
    display: inline-flex; align-items: center; justify-content: center;
    background: #ECFDF5; color: var(--primary); border: 1px solid #A7F3D0;
    border-radius: 999px; padding: 2px 8px; font-size: 11px; font-weight: 800; margin-left: 4px;
  }
  .cart-note-tag {
    display: inline-block; margin-top: 3px; padding: 3px 8px; border-radius: 6px;
    background: #FFFBEB; border: 1px solid #FDE68A; color: #92400E; font-size: 11.5px; font-weight: 600;
  }
  .link-btn {
    border: none; background: transparent; color: var(--primary); font-size: 12px; font-weight: 700;
    cursor: pointer; padding: 4px 0; text-decoration: underline;
  }
</style>
</head>
<body>
<header>
  <div class="header-row">
    <div class="brand">
      <h1>Kyfein Cafe</h1>
      <p>Pesan dari meja &amp; bayar di kasir</p>
    </div>
    <div class="table-badge" id="tableBadge">Meja -</div>
  </div>
</header>

<div class="container" id="mainView">
  <div class="meja-box" id="mejaInputBox" style="display:none;">
    <strong style="font-size:13px;">Nomor Meja:</strong>
    <input type="text" id="mejaManualInput" placeholder="Contoh: 01" />
  </div>
  <input class="search-input" id="searchInput" type="search" placeholder="Cari kopi, minuman, atau makanan..." />
  <div class="chips" id="categoryChips"></div>
  <div id="menuGrid" class="grid"></div>
</div>

<div class="container" id="successView" style="display:none;">
  <div class="success-card">
    <div style="font-size:44px;">&#9989;</div>
    <h2 style="margin-top:6px;font-size:20px;">Pesanan Terkirim ke Kasir!</h2>
    <div class="meja-big" id="resMeja">MEJA -</div>
    <div><span class="status-pill" id="resStatus">MENUNGGU PEMBAYARAN DI KASIR</span></div>
    <p style="font-size:13.5px;color:#4B5563;line-height:1.5;margin-top:6px;">
      Silakan menuju <strong>Meja Kasir</strong> dan sebutkan <strong id="resMejaText">Meja Anda</strong> untuk menyelesaikan pembayaran.
    </p>
    <p style="font-size:12px;color:#6B7280;margin-top:8px;">No. Pesanan: <strong id="resNomor">-</strong></p>
    <div class="summary-list" id="resSummary"></div>
    <button class="btn-outline" onclick="checkOrderStatus()">Cek Status Pembayaran</button>
    <button class="submit-btn" onclick="startNewOrder()">Pesan Menu Lainnya</button>
  </div>
</div>

<div class="cart-bar hidden" id="cartBar" onclick="openCartModal()">
  <div>
    <div style="font-size:12px;opacity:0.9;" id="cartCountLabel">0 item dipilih</div>
    <div style="font-size:16px;font-weight:800;" id="cartTotalLabel">Rp 0</div>
  </div>
  <div style="font-weight:800;font-size:14px;">Lihat Pesanan &rarr;</div>
</div>

<!-- Modal Varian & Add-on Menu -->
<div class="modal-backdrop" id="customModal">
  <div class="modal">
    <div class="modal-header">
      <div>
        <h2 id="cmTitle">Atur Varian &amp; Add-on</h2>
        <div id="cmBasePrice" style="font-size:13px;color:var(--primary);font-weight:700;margin-top:2px;">Rp 0</div>
      </div>
      <button class="close-btn" onclick="closeCustomModal()">&times;</button>
    </div>
    <div id="cmOptionsContainer"></div>
    <label class="field-label" for="cmExtraNote">Catatan Khusus (Opsional)</label>
    <input class="note-input" id="cmExtraNote" type="text" placeholder="Contoh: Es sedikit / tanpa daun bawang..." />
    <div style="display:flex;align-items:center;justify-content:space-between;margin-top:14px;padding-top:12px;border-top:1px solid #E5E7EB;">
      <span style="font-weight:700;font-size:13.5px;">Jumlah Porsi</span>
      <div class="qty-ctrl" style="width:110px;">
        <button class="qty-btn" onclick="changeModalQty(-1)">&minus;</button>
        <span class="qty-val" id="cmQtyVal">1</span>
        <button class="qty-btn" onclick="changeModalQty(1)">+</button>
      </div>
    </div>
    <button class="submit-btn" id="cmSaveBtn" onclick="saveCustomItem()">+ Tambah ke Pesanan</button>
  </div>
</div>

<!-- Modal Keranjang & Kirim Pesanan -->
<div class="modal-backdrop" id="cartModal">
  <div class="modal">
    <div class="modal-header">
      <h2>Konfirmasi Pesanan</h2>
      <button class="close-btn" onclick="closeCartModal()">&times;</button>
    </div>
    <div id="cartItemsContainer"></div>
    <label class="field-label" for="custName">Nama Anda (Opsional)</label>
    <input class="note-input" id="custName" type="text" placeholder="Misal: Budi" />
    <label class="field-label" for="orderNote">Catatan Tambahan Pesanan (Opsional)</label>
    <input class="note-input" id="orderNote" type="text" placeholder="Misal: Minta sedotan tambahan / sajikan bersamaan" />
    <div style="display:flex;justify-content:space-between;align-items:center;margin-top:14px;padding-top:12px;border-top:1px solid #E5E7EB;">
      <span style="font-weight:700;">Estimasi Total</span>
      <span style="font-weight:900;font-size:18px;color:var(--primary);" id="modalTotal">Rp 0</span>
    </div>
    <p style="font-size:12px;color:#6B7280;margin-top:6px;">
      Pembayaran dilakukan langsung di kasir (Cash / QRIS / Kartu Debit) dengan menyebutkan nomor meja Anda.
    </p>
    <button class="submit-btn" id="submitOrderBtn" onclick="submitOrder()">Kirim Pesanan ke Kasir</button>
  </div>
</div>

<script>
const params = new URLSearchParams(window.location.search);
let nomorMeja = (params.get('meja') || '').trim();
let catalog = { kategori: [], menu: [] };
let selectedCat = 'all';
// cartLines: array of { key, item, qty, options, extraNote, catatan, unitPrice }
let cartLines = [];
let lastOrderNo = null;

// Definisi varian & add-on (sinkron dengan POS Kasir & server)
const DRINK_ADDONS = [
  { key: 'oatMilk', label: 'Oat Milk', note: 'Oat Milk', price: 0 },
  { key: 'extraSyrup', label: 'Extra Syrup', note: 'Extra Syrup (+4000)', price: 4000 },
  { key: 'extraShot', label: 'Extra Shot', note: 'Extra Shot (+4000)', price: 4000 },
];
const FOOD_ADDONS = [
  { key: 'tambahNasi', label: 'Tambah Nasi', note: 'Tambah Nasi (+5000)', price: 5000 },
  { key: 'extraTelur', label: 'Extra Telur', note: 'Extra Telur (+4000)', price: 4000 },
  { key: 'extraSambal', label: 'Extra Sambal / Saus', note: 'Extra Sambal (+2000)', price: 2000 },
];

let cmState = null; // { item, editIdx, qty, suhu, sugar, beans, pedas, addons: Set }

function fmtRp(n) {
  return 'Rp ' + Math.round(Number(n || 0)).toLocaleString('id-ID');
}

function isDrinkMenu(m) {
  const kat = String(m.kategori_nama || '').toLowerCase();
  return m.area_produksi === 'bar' || kat.includes('minum') || kat.includes('coffee') || kat.includes('kopi') || kat.includes('drink');
}

function isFoodMenu(m) {
  const kat = String(m.kategori_nama || '').toLowerCase();
  return m.area_produksi === 'kitchen' || kat.includes('makan') || kat.includes('food') || kat.includes('snack') || kat.includes('main');
}

function updateMejaUI() {
  const badge = document.getElementById('tableBadge');
  const box = document.getElementById('mejaInputBox');
  if (nomorMeja) {
    badge.textContent = 'Meja ' + nomorMeja;
    box.style.display = 'none';
  } else {
    badge.textContent = 'Pilih Meja';
    box.style.display = 'flex';
  }
}

document.getElementById('mejaManualInput').addEventListener('input', (e) => {
  const val = e.target.value.trim();
  document.getElementById('tableBadge').textContent = val ? ('Meja ' + val) : 'Pilih Meja';
});

document.getElementById('searchInput').addEventListener('input', renderMenu);

async function loadMenu() {
  const grid = document.getElementById('menuGrid');
  grid.innerHTML = '<p style="grid-column:1/-1;text-align:center;color:#6B7280;padding:30px;">Memuat daftar menu...</p>';
  try {
    const res = await fetch('/api/v1/pesanan-meja/public/menu');
    if (!res.ok) throw new Error('HTTP ' + res.status);
    catalog = await res.json();
    renderCategories();
    renderMenu();
  } catch (err) {
    grid.innerHTML = '<p style="grid-column:1/-1;text-align:center;color:#DC2626;padding:30px;">Gagal memuat menu. Silakan muat ulang halaman.</p>';
  }
}

function renderCategories() {
  const box = document.getElementById('categoryChips');
  const allBtn = `<button class="chip ${selectedCat==='all'?'active':''}" onclick="selectCat('all')">Semua</button>`;
  const cats = catalog.kategori.map(k =>
    `<button class="chip ${selectedCat===k.id?'active':''}" onclick="selectCat('${k.id}')">${escapeHtml(k.nama)}</button>`
  ).join('');
  box.innerHTML = allBtn + cats;
}

function selectCat(id) {
  selectedCat = id;
  renderCategories();
  renderMenu();
}

function escapeHtml(s) {
  return String(s || '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
}

function getMenuQtyInCart(menuId) {
  return cartLines.filter(l => l.item.id === menuId).reduce((s, l) => s + l.qty, 0);
}

function renderMenu() {
  const q = document.getElementById('searchInput').value.trim().toLowerCase();
  const list = catalog.menu.filter(m => {
    if (selectedCat !== 'all' && m.kategori_id !== selectedCat) return false;
    if (q && !m.nama.toLowerCase().includes(q) && !m.kategori_nama.toLowerCase().includes(q)) return false;
    return true;
  });
  const grid = document.getElementById('menuGrid');
  if (!list.length) {
    grid.innerHTML = '<p style="grid-column:1/-1;text-align:center;color:#6B7280;padding:30px;">Menu tidak ditemukan.</p>';
    return;
  }
  grid.innerHTML = list.map(m => {
    const qtyInCart = getMenuQtyInCart(m.id);
    const imgHtml = m.foto_url
      ? `<img class="card-img" src="${escapeHtml(m.foto_url)}" alt="${escapeHtml(m.nama)}" loading="lazy" />`
      : `<div class="card-img">${m.area_produksi === 'kitchen' ? '&#127869;' : '&#9749;'}</div>`;
    const hintText = isDrinkMenu(m)
      ? 'Suhu · Sugar · Add-on'
      : (isFoodMenu(m) ? 'Pedas · +Nasi/Telur' : 'Bisa tambah catatan');
    const qtyBadge = qtyInCart > 0 ? `<span class="card-badge-qty">${qtyInCart}x</span>` : '';
    return `<div class="card">
      ${imgHtml}
      <div class="card-body">
        <div class="card-cat">${escapeHtml(m.kategori_nama)}</div>
        <div class="card-title">${escapeHtml(m.nama)}${qtyBadge}</div>
        <div class="card-price">${fmtRp(m.harga)}</div>
        <div class="card-addon-hint">${hintText}</div>
        <div class="card-actions">
          <button class="btn-add" onclick="openCustomModal('${m.id}', -1)">
            ${qtyInCart > 0 ? '+ Tambah / Add-on' : '+ Pilih Menu'}
          </button>
        </div>
      </div>
    </div>`;
  }).join('');
}

function openCustomModal(menuId, editIdx) {
  const item = catalog.menu.find(m => m.id === menuId);
  if (!item) return;
  if (editIdx >= 0 && cartLines[editIdx]) {
    const existing = cartLines[editIdx];
    cmState = {
      item,
      editIdx,
      qty: existing.qty,
      suhu: existing.options.suhu || null,
      sugar: existing.options.sugar || null,
      beans: existing.options.beans || null,
      pedas: existing.options.pedas || null,
      addons: new Set(existing.options.addons || []),
    };
    document.getElementById('cmExtraNote').value = existing.extraNote || '';
  } else {
    cmState = {
      item,
      editIdx: -1,
      qty: 1,
      suhu: isDrinkMenu(item) ? 'Ice' : null,
      sugar: isDrinkMenu(item) ? 'Normal Sugar' : null,
      beans: null,
      pedas: isFoodMenu(item) ? 'Sedang' : null,
      addons: new Set(),
    };
    document.getElementById('cmExtraNote').value = '';
  }
  document.getElementById('cmTitle').textContent = item.nama;
  document.getElementById('cmBasePrice').textContent = 'Harga dasar: ' + fmtRp(item.harga);
  renderCustomOptions();
  document.getElementById('customModal').classList.add('open');
}

function closeCustomModal() {
  document.getElementById('customModal').classList.remove('open');
  cmState = null;
}

function setModalOpt(field, value) {
  if (!cmState) return;
  cmState[field] = (cmState[field] === value) ? null : value;
  renderCustomOptions();
}

function toggleModalAddon(key) {
  if (!cmState) return;
  if (cmState.addons.has(key)) cmState.addons.delete(key);
  else cmState.addons.add(key);
  renderCustomOptions();
}

function changeModalQty(delta) {
  if (!cmState) return;
  cmState.qty = Math.max(1, cmState.qty + delta);
  renderCustomOptions();
}

function calcModalUnitPrice() {
  if (!cmState) return 0;
  let price = Number(cmState.item.harga || 0);
  const addonDefs = isDrinkMenu(cmState.item) ? DRINK_ADDONS : FOOD_ADDONS;
  addonDefs.forEach(a => {
    if (cmState.addons.has(a.key)) price += a.price;
  });
  return price;
}

function renderCustomOptions() {
  if (!cmState) return;
  const box = document.getElementById('cmOptionsContainer');
  const m = cmState.item;
  let html = '';
  if (isDrinkMenu(m)) {
    html += `
      <div class="opt-group">
        <div class="opt-title">Suhu</div>
        <div class="opt-pills">
          ${['Ice', 'Hot'].map(v => `<button type="button" class="opt-pill ${cmState.suhu===v?'active':''}" onclick="setModalOpt('suhu','${v}')">${v}</button>`).join('')}
        </div>
      </div>
      <div class="opt-group">
        <div class="opt-title">Tingkat Gula</div>
        <div class="opt-pills">
          ${['Normal Sugar', 'Less Sugar', 'No Sugar'].map(v => `<button type="button" class="opt-pill ${cmState.sugar===v?'active':''}" onclick="setModalOpt('sugar','${v}')">${v}</button>`).join('')}
        </div>
      </div>
      <div class="opt-group">
        <div class="opt-title">Pilihan Beans (Opsional)</div>
        <div class="opt-pills">
          ${['Arabica', 'Robusta'].map(v => `<button type="button" class="opt-pill ${cmState.beans===v?'active':''}" onclick="setModalOpt('beans','${v}')">${v}</button>`).join('')}
        </div>
      </div>
      <div class="opt-group">
        <div class="opt-title">Add-on Minuman</div>
        <div class="addon-list">
          ${DRINK_ADDONS.map(a => {
            const on = cmState.addons.has(a.key);
            return `<div class="addon-row ${on?'active':''}" onclick="toggleModalAddon('${a.key}')">
              <div class="addon-left"><span>${on ? '&#9745;' : '&#9744;'}</span><span>${escapeHtml(a.label)}</span></div>
              <span class="addon-price">${a.price > 0 ? ('+' + fmtRp(a.price)) : 'Gratis'}</span>
            </div>`;
          }).join('')}
        </div>
      </div>`;
  } else if (isFoodMenu(m)) {
    html += `
      <div class="opt-group">
        <div class="opt-title">Level Pedas</div>
        <div class="opt-pills">
          ${['Tidak Pedas', 'Sedang', 'Pedas'].map(v => `<button type="button" class="opt-pill ${cmState.pedas===v?'active':''}" onclick="setModalOpt('pedas','${v}')">${v}</button>`).join('')}
        </div>
      </div>
      <div class="opt-group">
        <div class="opt-title">Menu Add-on Makanan</div>
        <div class="addon-list">
          ${FOOD_ADDONS.map(a => {
            const on = cmState.addons.has(a.key);
            return `<div class="addon-row ${on?'active':''}" onclick="toggleModalAddon('${a.key}')">
              <div class="addon-left"><span>${on ? '&#9745;' : '&#9744;'}</span><span>${escapeHtml(a.label)}</span></div>
              <span class="addon-price">+${fmtRp(a.price)}</span>
            </div>`;
          }).join('')}
        </div>
      </div>`;
  }
  box.innerHTML = html;
  document.getElementById('cmQtyVal').textContent = cmState.qty;
  const unitPrice = calcModalUnitPrice();
  const totalLine = unitPrice * cmState.qty;
  document.getElementById('cmSaveBtn').textContent =
    (cmState.editIdx >= 0 ? 'Simpan Perubahan' : '+ Tambah ke Pesanan') + ' · ' + fmtRp(totalLine);
}

function buildCombinedCatatan(state, extraNote) {
  const parts = [];
  if (state.suhu) parts.push(state.suhu);
  if (state.sugar) parts.push(state.sugar);
  if (state.beans) parts.push(state.beans);
  if (state.pedas) parts.push(state.pedas);
  const addonDefs = isDrinkMenu(state.item) ? DRINK_ADDONS : FOOD_ADDONS;
  addonDefs.forEach(a => {
    if (state.addons.has(a.key)) parts.push(a.note);
  });
  if (extraNote && extraNote.trim()) parts.push(extraNote.trim());
  return parts.join(', ');
}

function saveCustomItem() {
  if (!cmState) return;
  const extraNote = document.getElementById('cmExtraNote').value.trim();
  const catatan = buildCombinedCatatan(cmState, extraNote);
  const unitPrice = calcModalUnitPrice();
  const key = cmState.item.id + '|' + catatan;
  const line = {
    key,
    item: cmState.item,
    qty: cmState.qty,
    options: {
      suhu: cmState.suhu,
      sugar: cmState.sugar,
      beans: cmState.beans,
      pedas: cmState.pedas,
      addons: Array.from(cmState.addons),
    },
    extraNote,
    catatan,
    unitPrice,
  };

  if (cmState.editIdx >= 0) {
    cartLines[cmState.editIdx] = line;
  } else {
    const existingIdx = cartLines.findIndex(l => l.key === key);
    if (existingIdx >= 0) {
      cartLines[existingIdx].qty += line.qty;
    } else {
      cartLines.push(line);
    }
  }
  closeCustomModal();
  renderMenu();
  updateCartBar();
  if (document.getElementById('cartModal').classList.contains('open')) renderCartModal();
}

function changeLineQty(idx, delta) {
  if (!cartLines[idx]) return;
  cartLines[idx].qty += delta;
  if (cartLines[idx].qty <= 0) cartLines.splice(idx, 1);
  renderMenu();
  updateCartBar();
  if (document.getElementById('cartModal').classList.contains('open')) renderCartModal();
}

function getCartTotals() {
  let count = 0, total = 0;
  cartLines.forEach(c => {
    count += c.qty;
    total += c.qty * Number(c.unitPrice || c.item.harga || 0);
  });
  return { count, total };
}

function updateCartBar() {
  const { count, total } = getCartTotals();
  const bar = document.getElementById('cartBar');
  if (count === 0) {
    bar.classList.add('hidden');
  } else {
    bar.classList.remove('hidden');
    document.getElementById('cartCountLabel').textContent = count + ' item dipilih';
    document.getElementById('cartTotalLabel').textContent = fmtRp(total);
  }
}

function openCartModal() {
  renderCartModal();
  document.getElementById('cartModal').classList.add('open');
}

function closeCartModal() {
  document.getElementById('cartModal').classList.remove('open');
}

function renderCartModal() {
  const box = document.getElementById('cartItemsContainer');
  if (!cartLines.length) {
    closeCartModal();
    return;
  }
  box.innerHTML = cartLines.map((c, idx) => `
    <div class="cart-item">
      <div class="cart-item-top">
        <div style="flex:1;">
          <div style="font-weight:700;font-size:14px;">${escapeHtml(c.item.nama)}</div>
          ${c.catatan ? `<div class="cart-note-tag">${escapeHtml(c.catatan)}</div>` : ''}
          <div style="font-size:12.5px;color:#6B7280;margin-top:4px;">
            ${fmtRp(c.unitPrice)} &times; ${c.qty} = <strong>${fmtRp(c.qty * c.unitPrice)}</strong>
            &nbsp;&middot;&nbsp;
            <button type="button" class="link-btn" onclick="openCustomModal('${c.item.id}', ${idx})">Ubah Varian / Add-on</button>
          </div>
        </div>
        <div class="qty-ctrl" style="width:94px;">
          <button class="qty-btn" onclick="changeLineQty(${idx}, -1)">&minus;</button>
          <span class="qty-val">${c.qty}</span>
          <button class="qty-btn" onclick="changeLineQty(${idx}, 1)">+</button>
        </div>
      </div>
    </div>
  `).join('');
  document.getElementById('modalTotal').textContent = fmtRp(getCartTotals().total);
}

async function submitOrder() {
  const mejaVal = nomorMeja || document.getElementById('mejaManualInput').value.trim();
  if (!mejaVal) {
    alert('Mohon isi nomor meja terlebih dahulu.');
    closeCartModal();
    document.getElementById('mejaManualInput').focus();
    return;
  }
  if (!cartLines.length) return;

  const btn = document.getElementById('submitOrderBtn');
  btn.disabled = true;
  btn.textContent = 'Mengirim pesanan...';
  try {
    const payload = {
      nomor_meja: mejaVal,
      nama_customer: document.getElementById('custName').value.trim() || null,
      catatan: document.getElementById('orderNote').value.trim() || null,
      details: cartLines.map(c => ({
        menu_id: c.item.id,
        qty: c.qty,
        catatan: c.catatan.trim() || null,
      })),
    };
    const res = await fetch('/api/v1/pesanan-meja/public', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
    const data = await res.json();
    if (!res.ok) throw new Error(data.detail || 'Gagal mengirim pesanan');

    lastOrderNo = data.nomor_pesanan;
    cartLines = [];
    closeCartModal();
    updateCartBar();
    showSuccess(data);
  } catch (err) {
    alert(err.message || 'Gagal mengirim pesanan ke kasir.');
  } finally {
    btn.disabled = false;
    btn.textContent = 'Kirim Pesanan ke Kasir';
  }
}

function showSuccess(data) {
  document.getElementById('mainView').style.display = 'none';
  document.getElementById('successView').style.display = 'block';
  document.getElementById('resMeja').textContent = 'MEJA ' + data.nomor_meja;
  document.getElementById('resMejaText').textContent = 'Meja ' + data.nomor_meja;
  document.getElementById('resNomor').textContent = data.nomor_pesanan;
  updateStatusPill(data.status);
  const rows = (data.details || []).map(d =>
    `<div class="summary-row">
       <span>${d.qty}x ${escapeHtml(d.nama_menu)}${d.catatan ? '<br><small style="color:#6B7280;">Note: '+escapeHtml(d.catatan)+'</small>' : ''}</span>
       <strong>${fmtRp(d.subtotal)}</strong>
     </div>`
  ).join('');
  document.getElementById('resSummary').innerHTML = rows +
    `<div class="summary-row" style="border-top:1px solid #E5E7EB;margin-top:8px;padding-top:8px;font-size:15px;">
       <strong>Total</strong><strong style="color:var(--primary);">${fmtRp(data.total_harga)}</strong>
     </div>`;
}

function updateStatusPill(st) {
  const pill = document.getElementById('resStatus');
  if (st === 'dibayar') {
    pill.textContent = 'SUDAH DIBAYAR — SEDANG DIPROSES';
    pill.className = 'status-pill paid';
  } else if (st === 'dibatalkan') {
    pill.textContent = 'DIBATALKAN';
    pill.className = 'status-pill';
  } else {
    pill.textContent = 'MENUNGGU PEMBAYARAN DI KASIR';
    pill.className = 'status-pill';
  }
}

async function checkOrderStatus() {
  if (!lastOrderNo) return;
  try {
    const res = await fetch('/api/v1/pesanan-meja/public/' + encodeURIComponent(lastOrderNo));
    if (res.ok) {
      const data = await res.json();
      updateStatusPill(data.status);
    }
  } catch (_) {}
}

function startNewOrder() {
  document.getElementById('successView').style.display = 'none';
  document.getElementById('mainView').style.display = 'block';
  document.getElementById('orderNote').value = '';
  renderMenu();
}

updateMejaUI();
loadMenu();
</script>
</body>
</html>
"""
