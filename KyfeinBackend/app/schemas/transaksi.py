from datetime import datetime
from typing import Optional, List, Literal
from decimal import Decimal
from pydantic import BaseModel, Field


class TransaksiDetailCreate(BaseModel):
    menu_id: str = Field(min_length=1)
    qty: int = Field(gt=0)
    catatan: Optional[str] = None


class TransaksiDetailOut(BaseModel):
    id: str
    transaksi_id: Optional[str] = ""
    nomor_transaksi: Optional[str] = ""
    nomor_meja: Optional[str] = ""
    catatan_pesanan: Optional[str] = None
    waktu_transaksi: Optional[datetime] = None
    menu_id: str
    kode_menu: Optional[str] = ""
    nama_menu: Optional[str] = ""
    area_produksi: Optional[str] = ""
    qty: int
    harga_satuan: Decimal
    hpp_satuan: Decimal = Decimal("0")
    catatan: Optional[str] = None
    subtotal: Decimal
    status_item: Literal['menunggu', 'diproses', 'selesai']

    class Config:
        from_attributes = True


class KdsStatusUpdate(BaseModel):
    status_item: Literal['menunggu', 'diproses', 'selesai']


class CheckerOrderOut(BaseModel):
    transaksi_id: str
    nomor_transaksi: str
    nomor_meja: Optional[str] = None
    tanggal: str
    jam: str
    waktu_transaksi: datetime
    nama_kasir: Optional[str] = ""
    catatan_pesanan: Optional[str] = None
    total_menu_qty: int = 0
    status_checker: Literal['menunggu', 'diproses', 'selesai'] = 'menunggu'
    items: List[TransaksiDetailOut] = []


class TransaksiCreate(BaseModel):
    jadwal_shift_id: Optional[str] = None
    nomor_meja: Optional[str] = Field(None, max_length=20)
    metode_bayar: Literal['cash', 'qris', 'debit']
    diskon: Decimal = Field(Decimal("0"), ge=0)
    uang_diterima: Optional[Decimal] = None
    catatan_pesanan: Optional[str] = None
    pesanan_meja_id: Optional[str] = None
    foto_bukti_qris_id: Optional[str] = None
    details: List[TransaksiDetailCreate]


class TransaksiOut(BaseModel):
    id: str
    jadwal_shift_id: str
    kasir_id: str
    nama_kasir: Optional[str] = ""
    nomor_transaksi: str
    nomor_meja: Optional[str] = None
    metode_bayar: Literal['cash', 'qris', 'debit']
    subtotal_harga: Decimal = Decimal("0")
    diskon: Decimal = Decimal("0")
    total_harga: Decimal
    uang_diterima: Optional[Decimal] = None
    kembalian: Optional[Decimal] = None
    catatan_pesanan: Optional[str] = None
    pesanan_meja_id: Optional[str] = None
    foto_bukti_qris_id: Optional[str] = None
    status: Literal['selesai', 'dibatalkan']
    waktu_transaksi: datetime
    details: List[TransaksiDetailOut] = []

    class Config:
        from_attributes = True


class ActiveShiftSummaryOut(BaseModel):
    jadwal_shift_id: str
    karyawan_id: str
    tanggal: str
    shift: str
    total_transaksi: int
    total_penjualan: Decimal
    total_diskon: Decimal = Decimal("0")
    total_cash: Decimal
    total_qris: Decimal
    total_debit: Decimal = Decimal("0")
    shift_locked_by_opname: bool
