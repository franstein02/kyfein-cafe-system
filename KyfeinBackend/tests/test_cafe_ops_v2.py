"""
End-to-end backend verification for Cafe Ops v2 expansion:
1. Kitchen Checker (per-transaction grouped checker with nomor_meja, tanggal, jam, notes, status update).
2. Barang Keluar Eksternal (cabang lain) reduces warehouse stock & deducts value from belanja bahan / pengeluaran kas without corrupting Bar/Kitchen opname & BOM.
3. Transaksi Bill fields (nomor_meja, subtotal_harga, diskon, catatan_pesanan, kembalian) + Metode Pembayaran Debit (card confirmation).
4. Static QR Self-Order Meja (/order public HTML, /pesanan-meja/public/menu, /pesanan-meja/public, Kasir list & checkout linking).
5. Sales Item Recap Breakdown (total_item_terjual, total_minuman_terjual, total_makanan_terjual).
6. Pengeluaran Internal (Bar/Barista/Kitchen/Owner/Keluarga) with both official menu & temporary custom menu BOM (never saved to official `menu` table), impacting Net Profit & BOM Audit.
"""

from datetime import time
from decimal import Decimal
import pytest
from sqlalchemy import select

from app.models import (
    Absensi,
    Bahan,
    JadwalShift,
    KategoriMenu,
    Menu,
    MenuResep,
    StokGudang,
)


@pytest.mark.asyncio
async def test_debit_payment_diskon_meja_and_kitchen_checker_flow(
    client, sample_data, test_db, mock_time_at
):
    mock_time_at("20:00")
    kat_kitchen = KategoriMenu(
        id="kat-v2-kitchen",
        nama="Makanan Berat",
        area_produksi="kitchen",
        status_aktif=True,
    )
    menu_kitchen = Menu(
        id="menu-v2-nasgor",
        nama="Nasi Goreng Kyfein",
        kode_menu="MKN01",
        kategori_id="kat-v2-kitchen",
        harga=Decimal("30000.00"),
        status_aktif=True,
    )
    absen_kasir = Absensi(
        id="abs-v2-kasir",
        karyawan_id="usr-karyawan1",
        jadwal_shift_id="shift-kasir-k1",
        lat_masuk=Decimal("-6.20000000"),
        lng_masuk=Decimal("106.80000000"),
        foto_masuk_id="foto-k1",
        menit_telat=0,
    )
    test_db.add_all([kat_kitchen, menu_kitchen, absen_kasir])
    await test_db.commit()

    headers_kasir = {"Authorization": f"Bearer {sample_data['token_k1']}"}
    headers_admin = {"Authorization": f"Bearer {sample_data['token_admin']}"}

    # 1. Diskon > subtotal ditolak 400
    r_bad_disc = await client.post(
        "/api/v1/transaksi/",
        headers=headers_kasir,
        json={
            "jadwal_shift_id": "shift-kasir-k1",
            "nomor_meja": "07",
            "metode_bayar": "debit",
            "diskon": 999999,
            "details": [{"menu_id": "menu-v2-nasgor", "qty": 1}],
        },
    )
    assert r_bad_disc.status_code == 400

    # 2. Transaksi Debit Card + Diskon + Nomor Meja + Catatan Pesanan (Bar 1 + Kitchen 2)
    r_debit = await client.post(
        "/api/v1/transaksi/",
        headers=headers_kasir,
        json={
            "jadwal_shift_id": "shift-kasir-k1",
            "nomor_meja": "07",
            "metode_bayar": "debit",
            "diskon": 5000,
            "catatan_pesanan": "Sajikan bersamaan ya",
            "details": [
                {"menu_id": "menu-1", "qty": 1, "catatan": "Less ice"},
                {"menu_id": "menu-v2-nasgor", "qty": 2, "catatan": "Pedas sedang, tanpa acar"},
            ],
        },
    )
    assert r_debit.status_code == 200
    trx = r_debit.json()
    assert trx["metode_bayar"] == "debit"
    assert trx["nomor_meja"] == "07"
    assert trx["catatan_pesanan"] == "Sajikan bersamaan ya"
    assert Decimal(str(trx["subtotal_harga"])) == Decimal("80000.00")
    assert Decimal(str(trx["diskon"])) == Decimal("5000.00")
    assert Decimal(str(trx["total_harga"])) == Decimal("75000.00")
    assert Decimal(str(trx["uang_diterima"])) == Decimal("75000.00")
    assert Decimal(str(trx["kembalian"])) == Decimal("0.00")

    # 3. Active shift summary & Reporting include total_debit, total_diskon & Makanan/Minuman breakdown
    r_shift_rep = await client.get(
        "/api/v1/transaksi/shift-aktif/laporan?jadwal_shift_id=shift-kasir-k1",
        headers=headers_kasir,
    )
    assert r_shift_rep.status_code == 200
    srep = r_shift_rep.json()
    assert Decimal(str(srep["total_debit"])) == Decimal("75000.00")
    assert Decimal(str(srep["total_diskon"])) == Decimal("5000.00")

    today_str = sample_data["today"].isoformat()
    r_rep = await client.get(
        f"/api/v1/reporting/profit-periode?filter=harian&tanggal={today_str}",
        headers=headers_admin,
    )
    assert r_rep.status_code == 200
    rep = r_rep.json()
    assert Decimal(str(rep["total_debit"])) == Decimal("75000.00")
    assert Decimal(str(rep["total_diskon"])) == Decimal("5000.00")
    assert rep["total_minuman_terjual"] == 1
    assert rep["total_makanan_terjual"] == 2
    assert rep["total_item_terjual"] == 3

    # 4. Checker Kitchen grouped endpoint returns full checker format
    r_checker = await client.get("/api/v1/kds/checker?area=kitchen", headers=headers_kasir)
    assert r_checker.status_code == 200
    checkers = r_checker.json()
    assert len(checkers) == 1
    c0 = checkers[0]
    assert c0["transaksi_id"] == trx["id"]
    assert c0["nomor_meja"] == "07"
    assert c0["nomor_transaksi"] == trx["nomor_transaksi"]
    assert c0["catatan_pesanan"] == "Sajikan bersamaan ya"
    assert c0["total_menu_qty"] == 2
    assert len(c0["items"]) == 1
    assert c0["items"][0]["nama_menu"] == "Nasi Goreng Kyfein"
    assert c0["items"][0]["catatan"] == "Pedas sedang, tanpa acar"
    assert c0["status_checker"] == "menunggu"

    # 5. Update status checker sekaligus -> selesai
    r_upd = await client.put(
        f"/api/v1/kds/checker/{trx['id']}/status?area=kitchen",
        headers=headers_kasir,
        json={"status_item": "selesai"},
    )
    assert r_upd.status_code == 200
    assert r_upd.json()["updated_count"] == 1
    assert (await client.get("/api/v1/kds/checker?area=kitchen", headers=headers_kasir)).json() == []


@pytest.mark.asyncio
async def test_qr_static_table_order_to_kasir_checkout_flow(
    client, sample_data, test_db, mock_time_at
):
    mock_time_at("20:00")
    test_db.add(
        Absensi(
            id="abs-v2-qr-kasir",
            karyawan_id="usr-karyawan1",
            jadwal_shift_id="shift-kasir-k1",
            lat_masuk=Decimal("-6.20000000"),
            lng_masuk=Decimal("106.80000000"),
            foto_masuk_id="foto-k1",
            menit_telat=0,
        )
    )
    await test_db.commit()

    # 1. Public customer order HTML page serves cleanly without auth
    r_html = await client.get("/order?meja=12")
    assert r_html.status_code == 200
    assert "Kyfein Cafe" in r_html.text

    # 2. Public menu catalog works without auth and exposes no HPP
    r_pub_menu = await client.get("/api/v1/pesanan-meja/public/menu")
    assert r_pub_menu.status_code == 200
    cat = r_pub_menu.json()
    assert any(m["id"] == "menu-1" for m in cat["menu"])
    assert "hpp_satuan" not in str(cat["menu"][0])

    # 3. Customer submits self-order from Meja 12 without auth
    r_ord = await client.post(
        "/api/v1/pesanan-meja/public",
        json={
            "nomor_meja": "12",
            "nama_customer": "Andi",
            "catatan": "Meja dekat jendela",
            "details": [{"menu_id": "menu-1", "qty": 2, "catatan": "Less sugar"}],
        },
    )
    assert r_ord.status_code == 200
    ord_data = r_ord.json()
    assert ord_data["nomor_meja"] == "12"
    assert ord_data["status"] == "menunggu_bayar"
    assert Decimal(str(ord_data["total_harga"])) == Decimal("40000.00")

    # 4. Kasir sees Meja 12 in active Pesanan Meja list
    headers_kasir = {"Authorization": f"Bearer {sample_data['token_k1']}"}
    r_list = await client.get("/api/v1/pesanan-meja", headers=headers_kasir)
    assert r_list.status_code == 200
    pending_orders = r_list.json()
    assert any(p["id"] == ord_data["id"] and p["nomor_meja"] == "12" for p in pending_orders)

    # 5. Customer pays at Kasir by selecting Meja 12 -> checkout links pesanan_meja_id
    r_pay = await client.post(
        "/api/v1/transaksi/",
        headers=headers_kasir,
        json={
            "jadwal_shift_id": "shift-kasir-k1",
            "pesanan_meja_id": ord_data["id"],
            "metode_bayar": "cash",
            "uang_diterima": 50000,
            "details": [{"menu_id": "menu-1", "qty": 2, "catatan": "Less sugar"}],
        },
    )
    assert r_pay.status_code == 200
    pay_data = r_pay.json()
    assert pay_data["nomor_meja"] == "12"
    assert pay_data["pesanan_meja_id"] == ord_data["id"]
    assert Decimal(str(pay_data["kembalian"])) == Decimal("10000.00")

    # 6. Public status check now reflects 'dibayar' & duplicate payment returns 409
    r_pub_st = await client.get(f"/api/v1/pesanan-meja/public/{ord_data['nomor_pesanan']}")
    assert r_pub_st.status_code == 200
    assert r_pub_st.json()["status"] == "dibayar"

    r_dup_pay = await client.post(
        "/api/v1/transaksi/",
        headers=headers_kasir,
        json={
            "jadwal_shift_id": "shift-kasir-k1",
            "pesanan_meja_id": ord_data["id"],
            "metode_bayar": "qris",
            "details": [{"menu_id": "menu-1", "qty": 2}],
        },
    )
    assert r_dup_pay.status_code == 409


@pytest.mark.asyncio
async def test_barang_keluar_eksternal_excludes_bom_and_deducts_cash_outflow(
    client, sample_data, test_db, mock_time_at
):
    mock_time_at("10:00")
    headers_admin = {"Authorization": f"Bearer {sample_data['token_admin']}"}
    headers_k1 = {"Authorization": f"Bearer {sample_data['token_k1']}"}
    today_str = sample_data["today"].isoformat()

    # 1. Barang masuk 2 kemasan (2000g) Biji Kopi senilai Rp 300.000 (AVG Rp 150/g)
    r_bm = await client.post(
        "/api/v1/stok/barang-masuk",
        headers=headers_admin,
        json={
            "catatan": "Restock awal",
            "items": [
                {
                    "bahan_id": "b-1",
                    "jumlah_kemasan_besar": 2,
                    "jumlah_satuan_kecil": 0,
                    "harga_total": 300000,
                }
            ],
        },
    )
    assert r_bm.status_code == 200

    # 2. Karyawan biasa tidak boleh kirim barang keluar eksternal (403)
    test_db.add(
        Absensi(
            id="abs-v2-ext-k1",
            karyawan_id="usr-karyawan1",
            jadwal_shift_id="shift-bar-k1",
            lat_masuk=Decimal("-6.20000000"),
            lng_masuk=Decimal("106.80000000"),
            foto_masuk_id="foto-k1",
        )
    )
    await test_db.commit()
    r_k1_ext = await client.post(
        "/api/v1/stok/barang-keluar",
        headers=headers_k1,
        json={
            "titik_tujuan": "eksternal",
            "tujuan_eksternal": "Cafe Cabang Timur",
            "items": [{"bahan_id": "b-1", "jumlah": 500}],
        },
    )
    assert r_k1_ext.status_code == 403

    # 3. Admin mengirim 1000g Biji Kopi (Rp 150.000) ke Cafe Cabang Timur (mengkonversi kemasan otomatis!)
    r_ext = await client.post(
        "/api/v1/stok/barang-keluar",
        headers=headers_admin,
        json={
            "titik_tujuan": "eksternal",
            "tujuan_eksternal": "Cafe Cabang Timur",
            "catatan": "Bantu stok cabang",
            "items": [{"bahan_id": "b-1", "jumlah": 1000}],
        },
    )
    assert r_ext.status_code == 200
    ext_data = r_ext.json()
    assert ext_data["titik_tujuan"] == "eksternal"
    assert ext_data["tujuan_eksternal"] == "Cafe Cabang Timur"
    assert Decimal(str(ext_data["nilai_keluar"])) == Decimal("150000.00")

    # Stok gudang tersisa tepat 1 kemasan (1000g)
    sg = (await test_db.execute(select(StokGudang).where(StokGudang.bahan_id == "b-1"))).scalars().first()
    assert sg.jumlah_kemasan_besar == 1
    assert Decimal(str(sg.jumlah_satuan_kecil)) == Decimal("0")

    # 4. Reporting: Belanja bahan bruto 300k - Keluar Eksternal 150k = Belanja bersih 150k, Net Profit tidak tercemar (0)
    r_rep = await client.get(
        f"/api/v1/reporting/profit-periode?filter=harian&tanggal={today_str}",
        headers=headers_admin,
    )
    assert r_rep.status_code == 200
    rep = r_rep.json()
    assert Decimal(str(rep["total_belanja_barang_masuk"])) == Decimal("300000.00")
    assert Decimal(str(rep["total_barang_keluar_eksternal"])) == Decimal("150000.00")
    assert Decimal(str(rep["total_belanja_barang_masuk_bersih"])) == Decimal("150000.00")
    assert Decimal(str(rep["total_pengeluaran_kas"])) == Decimal("150000.00")
    assert Decimal(str(rep["net_profit"])) == Decimal("0.00")

    # 5. Opname Audit Bar TIDAK menerima transfer_masuk dari barang keluar eksternal!
    r_audit = await client.get(
        f"/api/v1/stok/opname/audit?tanggal={today_str}&titik=bar",
        headers=headers_admin,
    )
    assert r_audit.status_code == 200
    assert r_audit.json()["items"] == []


@pytest.mark.asyncio
async def test_pengeluaran_internal_official_and_custom_menu_impacts_profit_and_bom(
    client, sample_data, test_db, mock_time_at
):
    mock_time_at("10:00")
    headers_admin = {"Authorization": f"Bearer {sample_data['token_admin']}"}
    headers_k1 = {"Authorization": f"Bearer {sample_data['token_k1']}"}
    today_str = sample_data["today"].isoformat()

    # Bahan susu b-2 (Rp 20/ml), b-1 (Biji Kopi Rp 150/g), resep menu-1 = 20g b-1 (HPP Rp 3.000)
    susu = Bahan(
        id="b-v2-susu",
        nama="Susu Fresh Milk",
        satuan="ml",
        area="bar",
        isi_per_kemasan=Decimal("1000"),
        harga_rata_rata=Decimal("20.00"),
        stok_minimum=Decimal("2"),
    )
    resep_m1 = MenuResep(
        id="resep-v2-m1",
        menu_id="menu-1",
        bahan_id="b-1",
        jumlah_terpakai=Decimal("20"),
    )
    abs_k1 = Absensi(
        id="abs-v2-int-k1",
        karyawan_id="usr-karyawan1",
        jadwal_shift_id="shift-bar-k1",
        lat_masuk=Decimal("-6.20000000"),
        lng_masuk=Decimal("106.80000000"),
        foto_masuk_id="foto-k1",
    )
    test_db.add_all([susu, resep_m1, abs_k1])
    await test_db.commit()

    menus_before = (await test_db.execute(select(Menu))).scalars().all()
    count_menus_before = len(menus_before)

    # 1. Karyawan on-duty mencatat Pengeluaran Internal (Owner):
    #    - 1x Menu Resmi (Espresso: 20g kopi = Rp 3.000)
    #    - 1x Menu Custom ("Signature Racikan Owner": 15g kopi Rp 2.250 + 150ml susu Rp 3.000 = Rp 5.250)
    #    Total biaya = Rp 8.250
    r_pi = await client.post(
        "/api/v1/pengeluaran-internal/",
        headers=headers_k1,
        json={
            "pihak": "owner",
            "nama_penerima": "Owner & Keluarga",
            "catatan": "Minuman sore owner",
            "items": [
                {"tipe_item": "menu_resmi", "menu_id": "menu-1", "qty": 1},
                {
                    "tipe_item": "menu_custom",
                    "nama_item": "Signature Racikan Owner",
                    "area_produksi": "bar",
                    "qty": 1,
                    "bahan_items": [
                        {"bahan_id": "b-1", "jumlah_terpakai": 15},
                        {"bahan_id": "b-v2-susu", "jumlah_terpakai": 150},
                    ],
                },
            ],
        },
    )
    assert r_pi.status_code == 200
    # Karyawan response menyembunyikan harga modal
    assert Decimal(str(r_pi.json()["total_biaya"])) == Decimal("0")

    # 2. Menu Custom TIDAK tersimpan di tabel `menu` resmi!
    menus_after = (await test_db.execute(select(Menu))).scalars().all()
    assert len(menus_after) == count_menus_before

    # 3. Admin melihat rincian lengkap beserta biaya bahan Rp 8.250
    r_admin_list = await client.get("/api/v1/pengeluaran-internal/", headers=headers_admin)
    assert r_admin_list.status_code == 200
    rows = r_admin_list.json()
    assert len(rows) == 1
    assert Decimal(str(rows[0]["total_biaya"])) == Decimal("8250.00")

    # 4. Tercatat di Laporan Keuangan (Net Profit berkurang -8250 sehingga terlihat rugi/untungnya!)
    r_rep = await client.get(
        f"/api/v1/reporting/profit-periode?filter=harian&tanggal={today_str}",
        headers=headers_admin,
    )
    assert r_rep.status_code == 200
    rep = r_rep.json()
    assert Decimal(str(rep["pengeluaran_internal"])) == Decimal("8250.00")
    assert Decimal(str(rep["net_profit"])) == Decimal("-8250.00")

    # Breakdown pengeluaran juga menyertakan Pengeluaran Internal
    r_bd = await client.get(
        f"/api/v1/reporting/pengeluaran/breakdown?filter=harian&tanggal={today_str}",
        headers=headers_admin,
    )
    assert r_bd.status_code == 200
    assert Decimal(str(r_bd.json()["total_pengeluaran_internal"])) == Decimal("8250.00")
    assert any(it["kategori_id"] == "pengeluaran-internal" for it in r_bd.json()["items"])

    # 5. Audit BOM Bar otomatis memasukkan 35g kopi (20g resmi + 15g custom) & 150ml susu!
    r_audit = await client.get(
        f"/api/v1/stok/opname/audit?tanggal={today_str}&titik=bar",
        headers=headers_admin,
    )
    assert r_audit.status_code == 200
    audit_items = {i["bahan_id"]: i for i in r_audit.json()["items"]}
    assert Decimal(str(audit_items["b-1"]["pemakaian_bom"])) == Decimal("35")
    assert Decimal(str(audit_items["b-v2-susu"]["pemakaian_bom"])) == Decimal("150")


@pytest.mark.asyncio
async def test_qr_web_addons_pricing_and_pos_checkout_sync(
    client, sample_data, test_db, mock_time_at
):
    mock_time_at("11:00")
    headers_admin = {"Authorization": f"Bearer {sample_data['token_admin']}"}

    # 1. Halaman web /order harus memuat add-on minuman & makanan (termasuk Tambah Nasi)
    r_html = await client.get("/order?meja=04")
    assert r_html.status_code == 200
    assert "Extra Shot" in r_html.text
    assert "Extra Syrup" in r_html.text
    assert "Oat Milk" in r_html.text
    assert "Tambah Nasi" in r_html.text
    assert "Extra Telur" in r_html.text

    # Tambah menu makanan (harga Rp 30.000)
    kat_kitchen = KategoriMenu(id="kat-addon-k", nama="Makanan", area_produksi="kitchen", status_aktif=True)
    menu_mkn = Menu(
        id="menu-addon-mkn",
        kode_menu="MKN09",
        nama="Ayam Geprek",
        harga=Decimal("30000"),
        kategori_id="kat-addon-k",
        status_aktif=True,
    )
    test_db.add_all([kat_kitchen, menu_mkn])
    await test_db.commit()

    # 2. Customer pesan dari QR meja dengan add-on minuman (+8.000) & add-on makanan (+5.000 Tambah Nasi)
    # menu-1 dasar Rp 20.000 + Extra Shot (+4000) + Extra Syrup (+4000) = Rp 28.000 x 1
    # menu-addon-mkn dasar Rp 30.000 + Tambah Nasi (+5000) = Rp 35.000 x 2 = Rp 70.000
    # Total ekspektasi = Rp 98.000
    r_pm = await client.post(
        "/api/v1/pesanan-meja/public",
        json={
            "nomor_meja": "04",
            "details": [
                {
                    "menu_id": "menu-1",
                    "qty": 1,
                    "catatan": "Ice, Less Sugar, Extra Shot (+4000), Extra Syrup (+4000)",
                },
                {
                    "menu_id": "menu-addon-mkn",
                    "qty": 2,
                    "catatan": "Pedas, Tambah Nasi (+5000)",
                },
            ],
        },
    )
    assert r_pm.status_code == 200
    pm = r_pm.json()
    assert Decimal(str(pm["total_harga"])) == Decimal("98000.00")

    # 3. Checkout di POS Kasir dengan catatan yang sama -> total transaksi sinkron 100% Rp 98.000
    r_trx = await client.post(
        "/api/v1/transaksi/",
        headers=headers_admin,
        json={
            "metode_bayar": "debit",
            "uang_diterima": 98000,
            "nomor_meja": "04",
            "pesanan_meja_id": pm["id"],
            "details": [
                {
                    "menu_id": "menu-1",
                    "qty": 1,
                    "catatan": "Ice, Less Sugar, Extra Shot (+4000), Extra Syrup (+4000)",
                },
                {
                    "menu_id": "menu-addon-mkn",
                    "qty": 2,
                    "catatan": "Pedas, Tambah Nasi (+5000)",
                },
            ],
        },
    )
    assert r_trx.status_code == 200
    trx = r_trx.json()
    assert Decimal(str(trx["total_harga"])) == Decimal("98000.00")
    by_menu = {d["menu_id"]: d for d in trx["details"]}
    assert Decimal(str(by_menu["menu-1"]["harga_satuan"])) == Decimal("28000.00")
    assert Decimal(str(by_menu["menu-addon-mkn"]["harga_satuan"])) == Decimal("35000.00")


@pytest.mark.asyncio
async def test_barang_keluar_per_kemasan_and_audit_history_rbac(
    client, sample_data, test_db, mock_time_at
):
    mock_time_at("09:30")
    headers_admin = {"Authorization": f"Bearer {sample_data['token_admin']}"}
    headers_k1 = {"Authorization": f"Bearer {sample_data['token_k1']}"}

    # Karyawan k1 (bar) absen masuk
    abs_k1 = Absensi(
        id="abs-v2-bk-pack",
        karyawan_id="usr-karyawan1",
        jadwal_shift_id="shift-bar-k1",
        lat_masuk=Decimal("-6.20000000"),
        lng_masuk=Decimal("106.80000000"),
        foto_masuk_id="foto-k1",
    )
    test_db.add(abs_k1)
    await test_db.commit()

    # Admin isi stok gudang b-1: 12 kemasan (12 x 1000g = 12.000g, Rp 1.800.000 -> AVG Rp 150/g)
    r_bm = await client.post(
        "/api/v1/stok/barang-masuk",
        headers=headers_admin,
        json={
            "catatan": "Restock 12 pack biji kopi",
            "items": [
                {
                    "bahan_id": "b-1",
                    "jumlah_kemasan_besar": 12,
                    "jumlah_satuan_kecil": 0,
                    "harga_total": 1800000,
                }
            ],
        },
    )
    assert r_bm.status_code == 200

    # Karyawan bar ambil langsung per kemasan: 10 kemasan (tanpa hitung gram manual!)
    r_bk = await client.post(
        "/api/v1/stok/barang-keluar",
        headers=headers_k1,
        json={
            "titik_tujuan": "bar",
            "catatan": "Ambil 10 pack untuk bar",
            "items": [
                {
                    "bahan_id": "b-1",
                    "jumlah_kemasan_besar": 10,
                    "jumlah_satuan_kecil": 0,
                }
            ],
        },
    )
    assert r_bk.status_code == 200
    bk = r_bk.json()
    assert bk["details"][0]["jumlah_kemasan_besar"] == 10
    assert Decimal(str(bk["details"][0]["jumlah"])) == Decimal("10000")
    # Karyawan tidak melihat nominal rupiah
    assert Decimal(str(bk["nilai_keluar"])) == Decimal("0")

    # Sisa stok gudang tepat 2 kemasan
    sg = (await test_db.execute(select(StokGudang).where(StokGudang.bahan_id == "b-1"))).scalars().first()
    assert sg.jumlah_kemasan_besar == 2
    assert Decimal(str(sg.jumlah_satuan_kecil)) == Decimal("0")

    # History audit barang keluar untuk Admin menampilkan 10 kemasan & nilai AVG Rp 1.500.000
    r_hist_admin = await client.get("/api/v1/stok/barang-keluar", headers=headers_admin)
    assert r_hist_admin.status_code == 200
    hist_a = r_hist_admin.json()
    assert hist_a["total_transaksi"] == 1
    assert hist_a["total_item_keluar"] == 1
    assert Decimal(str(hist_a["total_nilai_keluar"])) == Decimal("1500000.00")
    assert hist_a["items"][0]["details"][0]["jumlah_kemasan_besar"] == 10

    # Karyawan on-duty juga bisa cek history audit barang keluar (qty kemasan tampil, nominal rupiah disembunyikan)
    r_hist_k1 = await client.get("/api/v1/stok/barang-keluar", headers=headers_k1)
    assert r_hist_k1.status_code == 200
    hist_k = r_hist_k1.json()
    assert hist_k["total_transaksi"] == 1
    assert hist_k["items"][0]["details"][0]["jumlah_kemasan_besar"] == 10
    assert Decimal(str(hist_k["total_nilai_keluar"])) == Decimal("0")

