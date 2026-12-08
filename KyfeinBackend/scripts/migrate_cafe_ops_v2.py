"""
Migrasi idempoten MySQL (v2 - Cafe Ops Expansion):
1. `transaksi`: tambah kolom `nomor_meja`, `subtotal_harga`, `diskon`, `catatan_pesanan`,
   `pesanan_meja_id`, dan perluas ENUM `metode_bayar` -> ('cash','qris','debit').
2. `barang_keluar`: perluas ENUM `titik_tujuan` -> ('bar','kitchen','eksternal'),
   tambah `tujuan_eksternal`, `catatan`, `nilai_keluar`.
3. `barang_keluar_detail`: tambah `harga_satuan`, `subtotal_nilai`.
4. Tabel baru `pesanan_meja` & `pesanan_meja_detail` (self-order QR statis meja).
5. Tabel baru `pengeluaran_internal`, `pengeluaran_internal_item`, `pengeluaran_internal_bahan`
   (konsumsi bar/barista/kitchen/owner/keluarga + menu custom BOM sementara).
"""
import asyncio
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from sqlalchemy import text
from app.core.database import engine


async def _get_cols(conn, table_name: str) -> dict[str, str]:
    res = await conn.execute(
        text(
            """
            SELECT COLUMN_NAME, COLUMN_TYPE
            FROM INFORMATION_SCHEMA.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME = :tbl
            """
        ),
        {"tbl": table_name},
    )
    return {row[0]: row[1] for row in res.fetchall()}


async def migrate():
    async with engine.begin() as conn:
        # 1. transaksi
        trx_cols = await _get_cols(conn, "transaksi")
        if "debit" not in trx_cols.get("metode_bayar", "").lower():
            await conn.execute(
                text(
                    "ALTER TABLE transaksi MODIFY COLUMN metode_bayar ENUM('cash','qris','debit') NOT NULL"
                )
            )
            print("Expanded transaksi.metode_bayar ENUM to ('cash','qris','debit')")

        if "nomor_meja" not in trx_cols:
            await conn.execute(
                text(
                    "ALTER TABLE transaksi ADD COLUMN nomor_meja VARCHAR(20) NULL AFTER nomor_transaksi"
                )
            )
            print("Added transaksi.nomor_meja")

        if "subtotal_harga" not in trx_cols:
            await conn.execute(
                text(
                    "ALTER TABLE transaksi ADD COLUMN subtotal_harga DECIMAL(14,2) NOT NULL DEFAULT 0.00 AFTER metode_bayar"
                )
            )
            await conn.execute(
                text("UPDATE transaksi SET subtotal_harga = total_harga WHERE subtotal_harga = 0")
            )
            print("Added transaksi.subtotal_harga & backfilled from total_harga")

        if "diskon" not in trx_cols:
            await conn.execute(
                text(
                    "ALTER TABLE transaksi ADD COLUMN diskon DECIMAL(14,2) NOT NULL DEFAULT 0.00 AFTER subtotal_harga"
                )
            )
            print("Added transaksi.diskon")

        if "catatan_pesanan" not in trx_cols:
            await conn.execute(
                text(
                    "ALTER TABLE transaksi ADD COLUMN catatan_pesanan TEXT NULL AFTER kembalian"
                )
            )
            print("Added transaksi.catatan_pesanan")

        if "pesanan_meja_id" not in trx_cols:
            await conn.execute(
                text(
                    "ALTER TABLE transaksi ADD COLUMN pesanan_meja_id CHAR(36) NULL AFTER catatan_pesanan"
                )
            )
            print("Added transaksi.pesanan_meja_id")

        # 2. barang_keluar
        bk_cols = await _get_cols(conn, "barang_keluar")
        if "eksternal" not in bk_cols.get("titik_tujuan", "").lower():
            await conn.execute(
                text(
                    "ALTER TABLE barang_keluar MODIFY COLUMN titik_tujuan ENUM('bar','kitchen','eksternal') NOT NULL"
                )
            )
            print("Expanded barang_keluar.titik_tujuan ENUM to ('bar','kitchen','eksternal')")

        if "tujuan_eksternal" not in bk_cols:
            await conn.execute(
                text(
                    "ALTER TABLE barang_keluar ADD COLUMN tujuan_eksternal VARCHAR(150) NULL AFTER titik_tujuan"
                )
            )
            print("Added barang_keluar.tujuan_eksternal")

        if "catatan" not in bk_cols:
            await conn.execute(
                text(
                    "ALTER TABLE barang_keluar ADD COLUMN catatan TEXT NULL AFTER tujuan_eksternal"
                )
            )
            print("Added barang_keluar.catatan")

        if "nilai_keluar" not in bk_cols:
            await conn.execute(
                text(
                    "ALTER TABLE barang_keluar ADD COLUMN nilai_keluar DECIMAL(14,2) NOT NULL DEFAULT 0.00 AFTER catatan"
                )
            )
            print("Added barang_keluar.nilai_keluar")

        # 3. barang_keluar_detail
        bkd_cols = await _get_cols(conn, "barang_keluar_detail")
        if "harga_satuan" not in bkd_cols:
            await conn.execute(
                text(
                    "ALTER TABLE barang_keluar_detail ADD COLUMN harga_satuan DECIMAL(14,2) NOT NULL DEFAULT 0.00 AFTER jumlah"
                )
            )
            print("Added barang_keluar_detail.harga_satuan")

        if "subtotal_nilai" not in bkd_cols:
            await conn.execute(
                text(
                    "ALTER TABLE barang_keluar_detail ADD COLUMN subtotal_nilai DECIMAL(14,2) NOT NULL DEFAULT 0.00 AFTER harga_satuan"
                )
            )
            print("Added barang_keluar_detail.subtotal_nilai")

        # 4. pesanan_meja & pesanan_meja_detail
        await conn.execute(
            text(
                """
                CREATE TABLE IF NOT EXISTS pesanan_meja (
                    id CHAR(36) NOT NULL PRIMARY KEY,
                    nomor_pesanan VARCHAR(30) NOT NULL UNIQUE,
                    nomor_meja VARCHAR(20) NOT NULL,
                    nama_customer VARCHAR(100) NULL,
                    catatan TEXT NULL,
                    total_harga DECIMAL(14,2) NOT NULL DEFAULT 0.00,
                    status ENUM('menunggu_bayar','dibayar','dibatalkan') NOT NULL DEFAULT 'menunggu_bayar',
                    transaksi_id CHAR(36) NULL,
                    waktu_pesan DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                    INDEX idx_pesanan_meja_nomor (nomor_meja),
                    INDEX idx_pesanan_meja_status (status),
                    CONSTRAINT fk_pesanan_meja_trx FOREIGN KEY (transaksi_id)
                        REFERENCES transaksi(id) ON DELETE SET NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
                """
            )
        )
        await conn.execute(
            text(
                """
                CREATE TABLE IF NOT EXISTS pesanan_meja_detail (
                    id CHAR(36) NOT NULL PRIMARY KEY,
                    pesanan_meja_id CHAR(36) NOT NULL,
                    menu_id CHAR(36) NOT NULL,
                    qty INT NOT NULL DEFAULT 1,
                    harga_satuan DECIMAL(14,2) NOT NULL,
                    catatan TEXT NULL,
                    subtotal DECIMAL(14,2) NOT NULL,
                    INDEX idx_pmd_pesanan (pesanan_meja_id),
                    CONSTRAINT fk_pmd_pesanan FOREIGN KEY (pesanan_meja_id)
                        REFERENCES pesanan_meja(id) ON DELETE CASCADE,
                    CONSTRAINT fk_pmd_menu FOREIGN KEY (menu_id)
                        REFERENCES menu(id) ON DELETE RESTRICT
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
                """
            )
        )
        print("Ensured tables pesanan_meja & pesanan_meja_detail")

        # 5. pengeluaran_internal, pengeluaran_internal_item, pengeluaran_internal_bahan
        await conn.execute(
            text(
                """
                CREATE TABLE IF NOT EXISTS pengeluaran_internal (
                    id CHAR(36) NOT NULL PRIMARY KEY,
                    pihak VARCHAR(50) NOT NULL DEFAULT 'barista',
                    nama_penerima VARCHAR(100) NULL,
                    tanggal DATE NOT NULL,
                    waktu DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    catatan TEXT NULL,
                    total_biaya DECIMAL(14,2) NOT NULL DEFAULT 0.00,
                    dicatat_oleh CHAR(36) NULL,
                    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    INDEX idx_pi_tanggal (tanggal),
                    CONSTRAINT fk_pi_karyawan FOREIGN KEY (dicatat_oleh)
                        REFERENCES karyawan(id) ON DELETE SET NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
                """
            )
        )
        await conn.execute(
            text(
                """
                CREATE TABLE IF NOT EXISTS pengeluaran_internal_item (
                    id CHAR(36) NOT NULL PRIMARY KEY,
                    pengeluaran_internal_id CHAR(36) NOT NULL,
                    tipe_item ENUM('menu_resmi','menu_custom') NOT NULL DEFAULT 'menu_resmi',
                    menu_id CHAR(36) NULL,
                    nama_item VARCHAR(120) NOT NULL,
                    area_produksi ENUM('bar','kitchen') NOT NULL DEFAULT 'bar',
                    qty INT NOT NULL DEFAULT 1,
                    hpp_satuan DECIMAL(14,2) NOT NULL DEFAULT 0.00,
                    subtotal_biaya DECIMAL(14,2) NOT NULL DEFAULT 0.00,
                    INDEX idx_pii_parent (pengeluaran_internal_id),
                    CONSTRAINT fk_pii_parent FOREIGN KEY (pengeluaran_internal_id)
                        REFERENCES pengeluaran_internal(id) ON DELETE CASCADE,
                    CONSTRAINT fk_pii_menu FOREIGN KEY (menu_id)
                        REFERENCES menu(id) ON DELETE SET NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
                """
            )
        )
        await conn.execute(
            text(
                """
                CREATE TABLE IF NOT EXISTS pengeluaran_internal_bahan (
                    id CHAR(36) NOT NULL PRIMARY KEY,
                    pengeluaran_internal_item_id CHAR(36) NOT NULL,
                    bahan_id CHAR(36) NOT NULL,
                    jumlah_terpakai DECIMAL(10,3) NOT NULL,
                    harga_satuan_snapshot DECIMAL(14,2) NOT NULL DEFAULT 0.00,
                    subtotal_biaya DECIMAL(14,2) NOT NULL DEFAULT 0.00,
                    INDEX idx_pib_item (pengeluaran_internal_item_id),
                    CONSTRAINT fk_pib_item FOREIGN KEY (pengeluaran_internal_item_id)
                        REFERENCES pengeluaran_internal_item(id) ON DELETE CASCADE,
                    CONSTRAINT fk_pib_bahan FOREIGN KEY (bahan_id)
                        REFERENCES bahan(id) ON DELETE RESTRICT
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
                """
            )
        )
        print("Ensured tables pengeluaran_internal, pengeluaran_internal_item, pengeluaran_internal_bahan")
        print("Migration cafe_ops_v2 complete!")


if __name__ == "__main__":
    asyncio.run(migrate())
