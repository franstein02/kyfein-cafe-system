from datetime import datetime
from decimal import Decimal
from typing import List, Literal, Optional
from pydantic import BaseModel, Field


class PublicMenuItemOut(BaseModel):
    id: str
    kode_menu: str
    nama: str
    harga: Decimal
    kategori_id: str
    kategori_nama: str
    area_produksi: Literal['bar', 'kitchen']
    foto_url: Optional[str] = None


class PublicKategoriOut(BaseModel):
    id: str
    nama: str
    area_produksi: Literal['bar', 'kitchen']


class PublicMenuCatalogOut(BaseModel):
    nama_cafe: str = "Kyfein Cafe"
    kategori: List[PublicKategoriOut] = []
    menu: List[PublicMenuItemOut] = []


class PesananMejaDetailCreate(BaseModel):
    menu_id: str = Field(min_length=1)
    qty: int = Field(gt=0)
    catatan: Optional[str] = None


class PesananMejaCreate(BaseModel):
    nomor_meja: str = Field(min_length=1, max_length=20)
    nama_customer: Optional[str] = Field(None, max_length=100)
    catatan: Optional[str] = None
    details: List[PesananMejaDetailCreate] = Field(min_length=1)


class PesananMejaDetailOut(BaseModel):
    id: str
    menu_id: str
    kode_menu: Optional[str] = ""
    nama_menu: Optional[str] = ""
    area_produksi: Optional[str] = ""
    qty: int
    harga_satuan: Decimal
    catatan: Optional[str] = None
    subtotal: Decimal

    class Config:
        from_attributes = True


class PesananMejaOut(BaseModel):
    id: str
    nomor_pesanan: str
    nomor_meja: str
    nama_customer: Optional[str] = None
    catatan: Optional[str] = None
    total_harga: Decimal
    status: Literal['menunggu_bayar', 'dibayar', 'dibatalkan']
    transaksi_id: Optional[str] = None
    waktu_pesan: datetime
    details: List[PesananMejaDetailOut] = []

    class Config:
        from_attributes = True
