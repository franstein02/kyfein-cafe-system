from sqlalchemy import Column, String, Integer, Date, DateTime, Numeric, Enum as SQLEnum, ForeignKey, Text
from sqlalchemy.orm import relationship
from app.models.base import Base, generate_uuid
from app.core.utils import now_local


class PengeluaranInternal(Base):
    __tablename__ = "pengeluaran_internal"

    id = Column(String(36), primary_key=True, default=generate_uuid)
    pihak = Column(String(50), nullable=False, default='barista')
    nama_penerima = Column(String(100), nullable=True)
    tanggal = Column(Date, nullable=False, index=True)
    waktu = Column(DateTime, nullable=False, default=now_local)
    catatan = Column(Text, nullable=True)
    total_biaya = Column(Numeric(14, 2), nullable=False, default=0)
    dicatat_oleh = Column(String(36), ForeignKey("karyawan.id", ondelete="SET NULL"), nullable=True)
    created_at = Column(DateTime, nullable=False, default=now_local)

    pencatat = relationship("Karyawan")
    items = relationship(
        "PengeluaranInternalItem",
        back_populates="pengeluaran_internal",
        cascade="all, delete-orphan",
    )


class PengeluaranInternalItem(Base):
    __tablename__ = "pengeluaran_internal_item"

    id = Column(String(36), primary_key=True, default=generate_uuid)
    pengeluaran_internal_id = Column(
        String(36),
        ForeignKey("pengeluaran_internal.id", ondelete="CASCADE"),
        nullable=False,
    )
    tipe_item = Column(
        SQLEnum('menu_resmi', 'menu_custom', name='enum_tipe_internal_item'),
        nullable=False,
        default='menu_resmi',
    )
    menu_id = Column(String(36), ForeignKey("menu.id", ondelete="SET NULL"), nullable=True)
    nama_item = Column(String(120), nullable=False)
    area_produksi = Column(
        SQLEnum('bar', 'kitchen', name='enum_area_produksi'),
        nullable=False,
        default='bar',
    )
    qty = Column(Integer, nullable=False, default=1)
    hpp_satuan = Column(Numeric(14, 2), nullable=False, default=0)
    subtotal_biaya = Column(Numeric(14, 2), nullable=False, default=0)

    pengeluaran_internal = relationship("PengeluaranInternal", back_populates="items")
    menu = relationship("Menu")
    bahan_details = relationship(
        "PengeluaranInternalBahan",
        back_populates="item",
        cascade="all, delete-orphan",
    )


class PengeluaranInternalBahan(Base):
    __tablename__ = "pengeluaran_internal_bahan"

    id = Column(String(36), primary_key=True, default=generate_uuid)
    pengeluaran_internal_item_id = Column(
        String(36),
        ForeignKey("pengeluaran_internal_item.id", ondelete="CASCADE"),
        nullable=False,
    )
    bahan_id = Column(String(36), ForeignKey("bahan.id", ondelete="RESTRICT"), nullable=False)
    jumlah_terpakai = Column(Numeric(10, 3), nullable=False)
    harga_satuan_snapshot = Column(Numeric(14, 2), nullable=False, default=0)
    subtotal_biaya = Column(Numeric(14, 2), nullable=False, default=0)

    item = relationship("PengeluaranInternalItem", back_populates="bahan_details")
    bahan = relationship("Bahan")
