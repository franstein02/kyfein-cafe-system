from datetime import date, datetime
from decimal import Decimal
from typing import List, Literal, Optional
from pydantic import BaseModel, Field, model_validator


class CustomBahanInput(BaseModel):
    bahan_id: str = Field(min_length=1)
    jumlah_terpakai: Decimal = Field(gt=0)


class PengeluaranInternalItemCreate(BaseModel):
    tipe_item: Literal['menu_resmi', 'menu_custom'] = 'menu_resmi'
    menu_id: Optional[str] = None
    nama_item: Optional[str] = Field(None, max_length=120)
    area_produksi: Literal['bar', 'kitchen'] = 'bar'
    qty: int = Field(1, gt=0)
    bahan_items: List[CustomBahanInput] = []

    @model_validator(mode='after')
    def validate_item(self):
        if self.tipe_item == 'menu_resmi':
            if not self.menu_id or not self.menu_id.strip():
                raise ValueError("menu_id wajib diisi untuk tipe_item 'menu_resmi'")
        else:
            if not self.nama_item or not self.nama_item.strip():
                raise ValueError("nama_item wajib diisi untuk menu custom")
            if not self.bahan_items:
                raise ValueError("Minimal 1 bahan & takaran wajib dipilih untuk menu custom")
        return self


class PengeluaranInternalCreate(BaseModel):
    pihak: Literal['barista', 'bar', 'kitchen', 'owner', 'keluarga', 'karyawan', 'lainnya'] = 'barista'
    nama_penerima: Optional[str] = Field(None, max_length=100)
    tanggal: Optional[date] = None
    catatan: Optional[str] = None
    items: List[PengeluaranInternalItemCreate] = Field(min_length=1)


class PengeluaranInternalBahanOut(BaseModel):
    id: str
    bahan_id: str
    nama_bahan: str
    satuan: str
    jumlah_terpakai: Decimal
    harga_satuan_snapshot: Decimal = Decimal("0")
    subtotal_biaya: Decimal = Decimal("0")


class PengeluaranInternalItemOut(BaseModel):
    id: str
    tipe_item: Literal['menu_resmi', 'menu_custom']
    menu_id: Optional[str] = None
    nama_item: str
    area_produksi: Literal['bar', 'kitchen']
    qty: int
    hpp_satuan: Decimal = Decimal("0")
    subtotal_biaya: Decimal = Decimal("0")
    bahan_details: List[PengeluaranInternalBahanOut] = []


class PengeluaranInternalOut(BaseModel):
    id: str
    pihak: str
    nama_penerima: Optional[str] = None
    tanggal: date
    waktu: datetime
    catatan: Optional[str] = None
    total_biaya: Decimal = Decimal("0")
    dicatat_oleh: Optional[str] = None
    nama_pencatat: str = "-"
    created_at: datetime
    items: List[PengeluaranInternalItemOut] = []
