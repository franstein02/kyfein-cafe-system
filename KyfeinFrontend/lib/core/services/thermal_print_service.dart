import 'dart:typed_data';
import 'package:intl/intl.dart';
import 'package:pdf/pdf.dart';
import 'package:pdf/widgets.dart' as pw;
import 'package:printing/printing.dart';
import 'package:shared_preferences/shared_preferences.dart';

class PrintableOrderItem {
  final String namaMenu;
  final int qty;
  final double hargaSatuan;
  final double subtotal;
  final String? catatan;
  final String areaProduksi; // 'kitchen' | 'bar' | ''

  const PrintableOrderItem({
    required this.namaMenu,
    required this.qty,
    required this.hargaSatuan,
    required this.subtotal,
    this.catatan,
    this.areaProduksi = '',
  });
}

class PrintableOrderData {
  final String nomorTransaksi;
  final String? nomorMeja;
  final DateTime waktuTransaksi;
  final String namaKasir;
  final String metodeBayar; // 'cash' | 'qris' | 'debit'
  final double subtotalHarga;
  final double diskon;
  final double totalHarga;
  final double? uangDiterima;
  final double? kembalian;
  final String? catatanPesanan;
  final List<PrintableOrderItem> items;

  const PrintableOrderData({
    required this.nomorTransaksi,
    this.nomorMeja,
    required this.waktuTransaksi,
    required this.namaKasir,
    required this.metodeBayar,
    required this.subtotalHarga,
    this.diskon = 0,
    required this.totalHarga,
    this.uangDiterima,
    this.kembalian,
    this.catatanPesanan,
    required this.items,
  });

  List<PrintableOrderItem> get kitchenItems =>
      items.where((i) => i.areaProduksi.toLowerCase() == 'kitchen').toList();

  String get metodeBayarLabel {
    switch (metodeBayar.toLowerCase()) {
      case 'qris':
        return 'QRIS Statis';
      case 'debit':
        return 'Kartu Debit (EDC)';
      default:
        return 'Tunai (Cash)';
    }
  }

  factory PrintableOrderData.fromTransaksiJson(Map<String, dynamic> j) {
    DateTime waktu;
    try {
      waktu = DateTime.parse((j['waktu_transaksi'] ?? j['created_at']).toString());
    } catch (_) {
      waktu = DateTime.now();
    }

    final rawDetails = (j['details'] as List?) ?? const [];
    final items = rawDetails.map((d) {
      final map = d as Map<String, dynamic>;
      final qty = int.tryParse((map['qty'] ?? 1).toString()) ?? 1;
      final harga = double.tryParse((map['harga_satuan'] ?? 0).toString()) ?? 0;
      final sub = double.tryParse((map['subtotal'] ?? (harga * qty)).toString()) ?? (harga * qty);
      return PrintableOrderItem(
        namaMenu: (map['nama_menu'] ?? map['menu']?['nama'] ?? 'Menu').toString(),
        qty: qty,
        hargaSatuan: harga,
        subtotal: sub,
        catatan: map['catatan']?.toString(),
        areaProduksi: (map['area_produksi'] ?? '').toString(),
      );
    }).toList();

    final total = double.tryParse((j['total_harga'] ?? 0).toString()) ?? 0;
    final diskon = double.tryParse((j['diskon'] ?? 0).toString()) ?? 0;
    final rawSub = double.tryParse((j['subtotal_harga'] ?? 0).toString()) ?? 0;
    final subtotal = rawSub > 0 ? rawSub : (total + diskon);

    return PrintableOrderData(
      nomorTransaksi: (j['nomor_transaksi'] ?? '-').toString(),
      nomorMeja: j['nomor_meja']?.toString(),
      waktuTransaksi: waktu,
      namaKasir: (j['nama_kasir'] ?? 'Kasir').toString(),
      metodeBayar: (j['metode_bayar'] ?? 'cash').toString(),
      subtotalHarga: subtotal,
      diskon: diskon,
      totalHarga: total,
      uangDiterima: j['uang_diterima'] != null
          ? double.tryParse(j['uang_diterima'].toString())
          : null,
      kembalian: j['kembalian'] != null
          ? double.tryParse(j['kembalian'].toString())
          : null,
      catatanPesanan: j['catatan_pesanan']?.toString(),
      items: items,
    );
  }
}

class ThermalPrintService {
  static const _paperPrefKey = 'thermal_paper_mm';
  static final _rp = NumberFormat.currency(
    locale: 'id_ID',
    symbol: 'Rp ',
    decimalDigits: 0,
  );
  static final _tglFmt = DateFormat('dd/MM/yyyy');
  static final _jamFmt = DateFormat('HH:mm');

  static Future<int> loadPaperWidthMm() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      final mm = prefs.getInt(_paperPrefKey);
      return (mm == 80) ? 80 : 58;
    } catch (_) {
      return 58;
    }
  }

  static Future<void> savePaperWidthMm(int mm) async {
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setInt(_paperPrefKey, mm == 80 ? 80 : 58);
    } catch (_) {}
  }

  static PdfPageFormat _rollFormat(int paperWidthMm) {
    final width = (paperWidthMm == 80 ? 80.0 : 58.0) * PdfPageFormat.mm;
    return PdfPageFormat(
      width,
      double.infinity,
      marginAll: 4 * PdfPageFormat.mm,
    );
  }

  /// Cetak Bill Customer ke mesin bill printer (58mm / 80mm).
  static Future<Uint8List> buildCustomerBillPdf(
    PrintableOrderData data, {
    int paperWidthMm = 58,
  }) async {
    final doc = pw.Document();
    final is80 = paperWidthMm == 80;
    final baseSize = is80 ? 9.5 : 8.0;
    final smallSize = is80 ? 8.2 : 7.0;
    final bold = pw.TextStyle(fontSize: baseSize, fontWeight: pw.FontWeight.bold);
    final reg = pw.TextStyle(fontSize: baseSize);
    final small = pw.TextStyle(fontSize: smallSize);

    final mejaDisplay = (data.nomorMeja != null && data.nomorMeja!.trim().isNotEmpty)
        ? 'Meja ${data.nomorMeja!.trim()}'
        : 'Takeaway / Kasir';

    doc.addPage(
      pw.Page(
        pageFormat: _rollFormat(paperWidthMm),
        build: (ctx) => pw.Column(
          crossAxisAlignment: pw.CrossAxisAlignment.stretch,
          children: [
            pw.Text(
              'KYFEIN CAFE',
              textAlign: pw.TextAlign.center,
              style: pw.TextStyle(
                fontSize: is80 ? 14 : 12,
                fontWeight: pw.FontWeight.bold,
              ),
            ),
            pw.Text(
              'BILL CUSTOMER',
              textAlign: pw.TextAlign.center,
              style: small,
            ),
            pw.SizedBox(height: 6),
            _dashedLine(),
            pw.SizedBox(height: 4),
            _kvRow('No. Bill', data.nomorTransaksi, small),
            _kvRow('Tanggal', '${_tglFmt.format(data.waktuTransaksi)} ${_jamFmt.format(data.waktuTransaksi)}', small),
            _kvRow('No. Meja', mejaDisplay, pw.TextStyle(fontSize: smallSize, fontWeight: pw.FontWeight.bold)),
            _kvRow('Kasir', data.namaKasir, small),
            pw.SizedBox(height: 4),
            _dashedLine(),
            pw.SizedBox(height: 4),
            ...data.items.map((it) {
              return pw.Padding(
                padding: const pw.EdgeInsets.only(bottom: 4),
                child: pw.Column(
                  crossAxisAlignment: pw.CrossAxisAlignment.start,
                  children: [
                    pw.Text(it.namaMenu, style: bold),
                    pw.Row(
                      mainAxisAlignment: pw.MainAxisAlignment.spaceBetween,
                      children: [
                        pw.Text('${it.qty} x ${_rp.format(it.hargaSatuan)}', style: small),
                        pw.Text(_rp.format(it.subtotal), style: reg),
                      ],
                    ),
                    if (it.catatan != null && it.catatan!.trim().isNotEmpty)
                      pw.Text('  * ${it.catatan!.trim()}', style: small),
                  ],
                ),
              );
            }),
            pw.SizedBox(height: 2),
            _dashedLine(),
            pw.SizedBox(height: 4),
            _kvRow('Subtotal', _rp.format(data.subtotalHarga), reg),
            if (data.diskon > 0)
              _kvRow('Diskon', '- ${_rp.format(data.diskon)}', reg),
            pw.SizedBox(height: 3),
            pw.Row(
              mainAxisAlignment: pw.MainAxisAlignment.spaceBetween,
              children: [
                pw.Text('TOTAL', style: pw.TextStyle(fontSize: baseSize + 1.5, fontWeight: pw.FontWeight.bold)),
                pw.Text(
                  _rp.format(data.totalHarga),
                  style: pw.TextStyle(fontSize: baseSize + 1.5, fontWeight: pw.FontWeight.bold),
                ),
              ],
            ),
            pw.SizedBox(height: 4),
            _dashedLine(),
            pw.SizedBox(height: 4),
            _kvRow('Metode Bayar', data.metodeBayarLabel, bold),
            if (data.metodeBayar.toLowerCase() == 'cash') ...[
              _kvRow('Tunai', _rp.format(data.uangDiterima ?? data.totalHarga), reg),
              _kvRow('Kembalian', _rp.format(data.kembalian ?? 0), bold),
            ] else ...[
              _kvRow('Status', 'LUNAS (Terkonfirmasi)', reg),
            ],
            if (data.catatanPesanan != null && data.catatanPesanan!.trim().isNotEmpty) ...[
              pw.SizedBox(height: 4),
              pw.Text('Catatan: ${data.catatanPesanan!.trim()}', style: small),
            ],
            pw.SizedBox(height: 8),
            _dashedLine(),
            pw.SizedBox(height: 6),
            pw.Text(
              'Terima kasih telah berkunjung!\nSelamat menikmati pesanan Anda.',
              textAlign: pw.TextAlign.center,
              style: small,
            ),
          ],
        ),
      ),
    );
    return doc.save();
  }

  /// Cetak Checker Kitchen (no meja, tanggal, jam, nomor pesanan, jumlah menu & pesanan, note pesanan).
  static Future<Uint8List> buildKitchenCheckerPdf(
    PrintableOrderData data, {
    int paperWidthMm = 58,
    bool kitchenOnly = true,
  }) async {
    final doc = pw.Document();
    final is80 = paperWidthMm == 80;
    final baseSize = is80 ? 10.0 : 8.5;
    final smallSize = is80 ? 8.5 : 7.5;

    final selectedItems = kitchenOnly && data.kitchenItems.isNotEmpty
        ? data.kitchenItems
        : data.items;
    final totalQty = selectedItems.fold<int>(0, (s, i) => s + i.qty);
    final mejaDisplay = (data.nomorMeja != null && data.nomorMeja!.trim().isNotEmpty)
        ? 'MEJA ${data.nomorMeja!.trim().toUpperCase()}'
        : 'TAKEAWAY / KASIR';

    doc.addPage(
      pw.Page(
        pageFormat: _rollFormat(paperWidthMm),
        build: (ctx) => pw.Column(
          crossAxisAlignment: pw.CrossAxisAlignment.stretch,
          children: [
            pw.Container(
              padding: const pw.EdgeInsets.symmetric(vertical: 4, horizontal: 6),
              decoration: pw.BoxDecoration(
                border: pw.Border.all(width: 1.2),
              ),
              child: pw.Column(
                children: [
                  pw.Text(
                    kitchenOnly ? 'CHECKER KITCHEN' : 'CHECKER PESANAN',
                    textAlign: pw.TextAlign.center,
                    style: pw.TextStyle(
                      fontSize: is80 ? 13 : 11,
                      fontWeight: pw.FontWeight.bold,
                    ),
                  ),
                  pw.SizedBox(height: 2),
                  pw.Text(
                    mejaDisplay,
                    textAlign: pw.TextAlign.center,
                    style: pw.TextStyle(
                      fontSize: is80 ? 16 : 13,
                      fontWeight: pw.FontWeight.bold,
                    ),
                  ),
                ],
              ),
            ),
            pw.SizedBox(height: 6),
            _kvRow('No. Pesanan', data.nomorTransaksi, pw.TextStyle(fontSize: smallSize, fontWeight: pw.FontWeight.bold)),
            _kvRow('Tanggal', _tglFmt.format(data.waktuTransaksi), pw.TextStyle(fontSize: smallSize)),
            _kvRow('Jam', _jamFmt.format(data.waktuTransaksi), pw.TextStyle(fontSize: smallSize)),
            _kvRow(
              'Jumlah Menu',
              '${selectedItems.length} menu ($totalQty porsi)',
              pw.TextStyle(fontSize: smallSize, fontWeight: pw.FontWeight.bold),
            ),
            pw.SizedBox(height: 5),
            _dashedLine(),
            pw.SizedBox(height: 5),
            ...selectedItems.map((it) {
              return pw.Container(
                margin: const pw.EdgeInsets.only(bottom: 6),
                padding: const pw.EdgeInsets.only(bottom: 4),
                decoration: const pw.BoxDecoration(
                  border: pw.Border(
                    bottom: pw.BorderSide(color: PdfColors.grey400, width: 0.5),
                  ),
                ),
                child: pw.Column(
                  crossAxisAlignment: pw.CrossAxisAlignment.start,
                  children: [
                    pw.Row(
                      crossAxisAlignment: pw.CrossAxisAlignment.start,
                      children: [
                        pw.Container(
                          width: is80 ? 28 : 22,
                          child: pw.Text(
                            '${it.qty}x',
                            style: pw.TextStyle(
                              fontSize: baseSize + 1,
                              fontWeight: pw.FontWeight.bold,
                            ),
                          ),
                        ),
                        pw.Expanded(
                          child: pw.Text(
                            it.namaMenu,
                            style: pw.TextStyle(
                              fontSize: baseSize + 0.5,
                              fontWeight: pw.FontWeight.bold,
                            ),
                          ),
                        ),
                      ],
                    ),
                    if (it.catatan != null && it.catatan!.trim().isNotEmpty)
                      pw.Padding(
                        padding: pw.EdgeInsets.only(left: is80 ? 28 : 22, top: 2),
                        child: pw.Text(
                          'NOTE: ${it.catatan!.trim()}',
                          style: pw.TextStyle(
                            fontSize: smallSize,
                            fontWeight: pw.FontWeight.bold,
                          ),
                        ),
                      ),
                  ],
                ),
              );
            }),
            if (data.catatanPesanan != null && data.catatanPesanan!.trim().isNotEmpty) ...[
              pw.SizedBox(height: 4),
              pw.Container(
                padding: const pw.EdgeInsets.all(5),
                decoration: pw.BoxDecoration(
                  border: pw.Border.all(color: PdfColors.black, width: 0.8),
                ),
                child: pw.Column(
                  crossAxisAlignment: pw.CrossAxisAlignment.start,
                  children: [
                    pw.Text(
                      'NOTE PESANAN:',
                      style: pw.TextStyle(fontSize: smallSize, fontWeight: pw.FontWeight.bold),
                    ),
                    pw.Text(
                      data.catatanPesanan!.trim(),
                      style: pw.TextStyle(fontSize: baseSize),
                    ),
                  ],
                ),
              ),
            ],
            pw.SizedBox(height: 8),
            _dashedLine(),
            pw.SizedBox(height: 4),
            pw.Text(
              'Kasir: ${data.namaKasir}',
              textAlign: pw.TextAlign.center,
              style: pw.TextStyle(fontSize: smallSize),
            ),
          ],
        ),
      ),
    );
    return doc.save();
  }

  /// Cetak stiker / kartu QR Statis per Meja (bisa 1 meja atau banyak meja sekaligus).
  static Future<Uint8List> buildTableQrPdf({
    required List<MapEntry<String, String>> tableUrls, // meja -> url
  }) async {
    final doc = pw.Document();
    const perPage = 4;
    for (int i = 0; i < tableUrls.length; i += perPage) {
      final chunk = tableUrls.sublist(
        i,
        (i + perPage > tableUrls.length) ? tableUrls.length : i + perPage,
      );
      doc.addPage(
        pw.Page(
          pageFormat: PdfPageFormat.a4,
          margin: const pw.EdgeInsets.all(24),
          build: (ctx) => pw.Wrap(
            spacing: 18,
            runSpacing: 18,
            children: chunk.map((entry) {
              return pw.Container(
                width: 255,
                height: 360,
                padding: const pw.EdgeInsets.all(16),
                decoration: pw.BoxDecoration(
                  border: pw.Border.all(color: PdfColors.grey700, width: 1.5),
                  borderRadius: const pw.BorderRadius.all(pw.Radius.circular(12)),
                ),
                child: pw.Column(
                  mainAxisAlignment: pw.MainAxisAlignment.spaceBetween,
                  children: [
                    pw.Column(
                      children: [
                        pw.Text(
                          'KYFEIN CAFE',
                          style: const pw.TextStyle(
                            fontSize: 16,
                            fontWeight: pw.FontWeight.bold,
                          ),
                        ),
                        pw.SizedBox(height: 3),
                        pw.Text(
                          'SCAN QR UNTUK LIHAT & PESAN MENU',
                          textAlign: pw.TextAlign.center,
                          style: const pw.TextStyle(fontSize: 8.5),
                        ),
                      ],
                    ),
                    pw.BarcodeWidget(
                      barcode: pw.Barcode.qrCode(),
                      data: entry.value,
                      width: 175,
                      height: 175,
                    ),
                    pw.Column(
                      children: [
                        pw.Container(
                          padding: const pw.EdgeInsets.symmetric(horizontal: 18, vertical: 6),
                          decoration: const pw.BoxDecoration(
                            color: PdfColors.grey200,
                            borderRadius: pw.BorderRadius.all(pw.Radius.circular(8)),
                          ),
                          child: pw.Text(
                            'MEJA ${entry.key}',
                            style: const pw.TextStyle(
                              fontSize: 18,
                              fontWeight: pw.FontWeight.bold,
                            ),
                          ),
                        ),
                        pw.SizedBox(height: 6),
                        pw.Text(
                          'Pembayaran dilakukan di Kasir\ndengan menyebutkan nomor meja',
                          textAlign: pw.TextAlign.center,
                          style: const pw.TextStyle(fontSize: 8.5, color: PdfColors.grey700),
                        ),
                      ],
                    ),
                  ],
                ),
              );
            }).toList(),
          ),
        ),
      );
    }
    return doc.save();
  }

  static Future<void> printCustomerBill(
    PrintableOrderData data, {
    int? paperWidthMm,
  }) async {
    final mm = paperWidthMm ?? await loadPaperWidthMm();
    await Printing.layoutPdf(
      name: 'Bill_${data.nomorTransaksi}',
      onLayout: (_) => buildCustomerBillPdf(data, paperWidthMm: mm),
    );
  }

  static Future<void> printKitchenChecker(
    PrintableOrderData data, {
    int? paperWidthMm,
    bool kitchenOnly = true,
  }) async {
    final mm = paperWidthMm ?? await loadPaperWidthMm();
    await Printing.layoutPdf(
      name: 'Checker_${data.nomorTransaksi}',
      onLayout: (_) => buildKitchenCheckerPdf(
        data,
        paperWidthMm: mm,
        kitchenOnly: kitchenOnly,
      ),
    );
  }

  static Future<void> printTableQrCodes(
    List<MapEntry<String, String>> tableUrls,
  ) async {
    await Printing.layoutPdf(
      name: 'QR_Meja_Kyfein',
      onLayout: (_) => buildTableQrPdf(tableUrls: tableUrls),
    );
  }

  static pw.Widget _dashedLine() {
    return pw.Divider(
      height: 1,
      thickness: 0.7,
      borderStyle: pw.BorderStyle.dashed,
      color: PdfColors.grey700,
    );
  }

  static pw.Widget _kvRow(String label, String value, pw.TextStyle style) {
    return pw.Padding(
      padding: const pw.EdgeInsets.symmetric(vertical: 1),
      child: pw.Row(
        mainAxisAlignment: pw.MainAxisAlignment.spaceBetween,
        crossAxisAlignment: pw.CrossAxisAlignment.start,
        children: [
          pw.Text(label, style: style),
          pw.SizedBox(width: 6),
          pw.Flexible(
            child: pw.Text(value, textAlign: pw.TextAlign.right, style: style),
          ),
        ],
      ),
    );
  }
}
