from sqlalchemy import Column, String, Integer, DateTime, Numeric, Enum as SQLEnum, ForeignKey, Text, CheckConstraint
from sqlalchemy.orm import relationship
from app.models.base import Base, generate_uuid
from app.core.utils import now_local

class Transaksi(Base):
    __tablename__ = "transaksi"

    id = Column(String(36), primary_key=True, default=generate_uuid)
    jadwal_shift_id = Column(String(36), ForeignKey("jadwal_shift.id", ondelete="RESTRICT"), nullable=False)
    kasir_id = Column(String(36), ForeignKey("karyawan.id", ondelete="RESTRICT"), nullable=False)
    nomor_transaksi = Column(String(30), nullable=False, unique=True)
    nomor_meja = Column(String(20), nullable=True)
    metode_bayar = Column(SQLEnum('cash', 'qris', 'debit', name='enum_metode_bayar'), nullable=False)
    subtotal_harga = Column(Numeric(14, 2), nullable=False, default=0)
    diskon = Column(Numeric(14, 2), nullable=False, default=0)
    total_harga = Column(Numeric(14, 2), nullable=False, default=0)
    uang_diterima = Column(Numeric(14, 2), nullable=True)
    kembalian = Column(Numeric(14, 2), nullable=True)
    catatan_pesanan = Column(Text, nullable=True)
    pesanan_meja_id = Column(String(36), nullable=True)
    foto_bukti_qris_id = Column(String(36), ForeignKey("foto.id", ondelete="SET NULL"), nullable=True)
    status = Column(SQLEnum('selesai', 'dibatalkan', name='enum_status_transaksi'), nullable=False, default='selesai')
    waktu_transaksi = Column(DateTime, nullable=False, default=now_local)
    created_at = Column(DateTime, nullable=False, default=now_local)

    jadwal_shift = relationship("JadwalShift")
    kasir = relationship("Karyawan")
    foto_bukti_qris = relationship("Foto", foreign_keys=[foto_bukti_qris_id])
    details = relationship("TransaksiDetail", back_populates="transaksi", cascade="all, delete-orphan")

    @property
    def nama_kasir(self) -> str:
        return self.kasir.nama if self.kasir else ""

class TransaksiDetail(Base):
    __tablename__ = "transaksi_detail"
    __table_args__ = (
        CheckConstraint("hpp_satuan >= 0", name="chk_hpp_satuan_nonneg"),
    )

    id = Column(String(36), primary_key=True, default=generate_uuid)
    transaksi_id = Column(String(36), ForeignKey("transaksi.id", ondelete="CASCADE"), nullable=False)
    menu_id = Column(String(36), ForeignKey("menu.id", ondelete="RESTRICT"), nullable=False)
    qty = Column(Integer, nullable=False, default=1)
    harga_satuan = Column(Numeric(14, 2), nullable=False)
    hpp_satuan = Column(Numeric(14, 2), nullable=False, default=0)
    catatan = Column(Text, nullable=True)
    subtotal = Column(Numeric(14, 2), nullable=False)
    status_item = Column(SQLEnum('menunggu', 'diproses', 'selesai', name='enum_status_item'), nullable=False, default='menunggu')

    transaksi = relationship("Transaksi", back_populates="details")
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

    @property
    def nomor_transaksi(self) -> str:
        t = self.__dict__.get("transaksi")
        return t.nomor_transaksi if t else ""

    @property
    def waktu_transaksi(self):
        t = self.__dict__.get("transaksi")
        return t.waktu_transaksi if t else None

    @property
    def nomor_meja(self) -> str:
        t = self.__dict__.get("transaksi")
        return (t.nomor_meja or "") if t else ""

    @property
    def catatan_pesanan(self):
        t = self.__dict__.get("transaksi")
        return t.catatan_pesanan if t else None
