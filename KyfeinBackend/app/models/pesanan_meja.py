from sqlalchemy import Column, String, Integer, DateTime, Numeric, Enum as SQLEnum, ForeignKey, Text
from sqlalchemy.orm import relationship
from app.models.base import Base, generate_uuid
from app.core.utils import now_local


class PesananMeja(Base):
    __tablename__ = "pesanan_meja"

    id = Column(String(36), primary_key=True, default=generate_uuid)
    nomor_pesanan = Column(String(30), nullable=False, unique=True)
    nomor_meja = Column(String(20), nullable=False, index=True)
    nama_customer = Column(String(100), nullable=True)
    catatan = Column(Text, nullable=True)
    total_harga = Column(Numeric(14, 2), nullable=False, default=0)
    status = Column(
        SQLEnum('menunggu_bayar', 'dibayar', 'dibatalkan', name='enum_status_pesanan_meja'),
        nullable=False,
        default='menunggu_bayar',
        index=True,
    )
    transaksi_id = Column(String(36), ForeignKey("transaksi.id", ondelete="SET NULL"), nullable=True)
    waktu_pesan = Column(DateTime, nullable=False, default=now_local)
    created_at = Column(DateTime, nullable=False, default=now_local)
    updated_at = Column(DateTime, nullable=False, default=now_local, onupdate=now_local)

    transaksi = relationship("Transaksi", foreign_keys=[transaksi_id])
    details = relationship("PesananMejaDetail", back_populates="pesanan_meja", cascade="all, delete-orphan")


class PesananMejaDetail(Base):
    __tablename__ = "pesanan_meja_detail"

    id = Column(String(36), primary_key=True, default=generate_uuid)
    pesanan_meja_id = Column(String(36), ForeignKey("pesanan_meja.id", ondelete="CASCADE"), nullable=False)
    menu_id = Column(String(36), ForeignKey("menu.id", ondelete="RESTRICT"), nullable=False)
    qty = Column(Integer, nullable=False, default=1)
    harga_satuan = Column(Numeric(14, 2), nullable=False)
    catatan = Column(Text, nullable=True)
    subtotal = Column(Numeric(14, 2), nullable=False)

    pesanan_meja = relationship("PesananMeja", back_populates="details")
    menu = relationship("Menu")

    @property
    def nama_menu(self) -> str:
        m = self.__dict__.get("menu")
        return m.nama if m else ""

    @property
    def kode_menu(self) -> str:
        m = self.__dict__.get("menu")
        return m.kode_menu if m else ""

    @property
    def area_produksi(self) -> str:
        m = self.__dict__.get("menu")
        if m and "kategori" in m.__dict__ and m.kategori:
            return m.kategori.area_produksi
        return ""
