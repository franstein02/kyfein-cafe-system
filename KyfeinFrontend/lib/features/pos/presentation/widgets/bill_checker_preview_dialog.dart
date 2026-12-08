import 'package:flutter/material.dart';
import 'package:google_fonts/google_fonts.dart';
import 'package:intl/intl.dart';
import '../../../../core/services/thermal_print_service.dart';
import '../../../../core/theme/app_theme.dart';

/// Dialog preview & cetak Bill Customer dan Checker Kitchen (58mm / 80mm).
class BillCheckerPreviewDialog extends StatefulWidget {
  final PrintableOrderData data;
  final int initialTab; // 0 = Bill Customer, 1 = Checker Kitchen
  final bool defaultKitchenOnly;

  const BillCheckerPreviewDialog({
    super.key,
    required this.data,
    this.initialTab = 0,
    this.defaultKitchenOnly = true,
  });

  static Future<void> show(
    BuildContext context, {
    required PrintableOrderData data,
    int initialTab = 0,
    bool defaultKitchenOnly = true,
  }) {
    return showDialog(
      context: context,
      builder: (_) => BillCheckerPreviewDialog(
        data: data,
        initialTab: initialTab,
        defaultKitchenOnly: defaultKitchenOnly,
      ),
    );
  }

  @override
  State<BillCheckerPreviewDialog> createState() => _BillCheckerPreviewDialogState();
}

class _BillCheckerPreviewDialogState extends State<BillCheckerPreviewDialog> {
  late int _tabIndex;
  late bool _kitchenOnly;
  int _paperMm = 58;
  bool _isPrinting = false;

  final _rp = NumberFormat.currency(
    locale: 'id_ID',
    symbol: 'Rp ',
    decimalDigits: 0,
  );
  final _tglFmt = DateFormat('dd/MM/yyyy');
  final _jamFmt = DateFormat('HH:mm');

  @override
  void initState() {
    super.initState();
    _tabIndex = widget.initialTab;
    _kitchenOnly = widget.defaultKitchenOnly && widget.data.kitchenItems.isNotEmpty;
    ThermalPrintService.loadPaperWidthMm().then((mm) {
      if (mounted) setState(() => _paperMm = mm);
    });
  }

  Future<void> _setPaper(int mm) async {
    setState(() => _paperMm = mm);
    await ThermalPrintService.savePaperWidthMm(mm);
  }

  Future<void> _printBill() async {
    setState(() => _isPrinting = true);
    try {
      await ThermalPrintService.printCustomerBill(widget.data, paperWidthMm: _paperMm);
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text('Gagal membuka dialog print: $e'), backgroundColor: Colors.red),
        );
      }
    } finally {
      if (mounted) setState(() => _isPrinting = false);
    }
  }

  Future<void> _printChecker() async {
    setState(() => _isPrinting = true);
    try {
      await ThermalPrintService.printKitchenChecker(
        widget.data,
        paperWidthMm: _paperMm,
        kitchenOnly: _kitchenOnly,
      );
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text('Gagal membuka dialog print: $e'), backgroundColor: Colors.red),
        );
      }
    } finally {
      if (mounted) setState(() => _isPrinting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final data = widget.data;
    final checkerItems = _kitchenOnly && data.kitchenItems.isNotEmpty
        ? data.kitchenItems
        : data.items;
    final totalCheckerQty = checkerItems.fold<int>(0, (s, i) => s + i.qty);

    return Dialog(
      insetPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 20),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(18)),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 440, maxHeight: 680),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            // Header
            Padding(
              padding: const EdgeInsets.fromLTRB(18, 14, 10, 8),
              child: Row(
                children: [
                  const Icon(Icons.print_rounded, color: AppTheme.primaryColor),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(
                      'Bill & Checker Printer',
                      style: GoogleFonts.outfit(fontSize: 17, fontWeight: FontWeight.w700),
                    ),
                  ),
                  // 58mm / 80mm toggle
                  SegmentedButton<int>(
                    segments: const [
                      ButtonSegment(value: 58, label: Text('58mm', style: TextStyle(fontSize: 11))),
                      ButtonSegment(value: 80, label: Text('80mm', style: TextStyle(fontSize: 11))),
                    ],
                    selected: {_paperMm},
                    showSelectedIcon: false,
                    style: ButtonStyle(
                      visualDensity: VisualDensity.compact,
                      tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                      padding: WidgetStateProperty.all(const EdgeInsets.symmetric(horizontal: 8)),
                    ),
                    onSelectionChanged: (v) => _setPaper(v.first),
                  ),
                  IconButton(
                    icon: const Icon(Icons.close_rounded, size: 20),
                    onPressed: () => Navigator.pop(context),
                  ),
                ],
              ),
            ),
            // Tab Switcher
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              child: Row(
                children: [
                  Expanded(
                    child: _tabBtn(
                      label: 'Bill Customer',
                      icon: Icons.receipt_long_rounded,
                      selected: _tabIndex == 0,
                      onTap: () => setState(() => _tabIndex = 0),
                    ),
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: _tabBtn(
                      label: 'Checker Kitchen',
                      icon: Icons.soup_kitchen_rounded,
                      selected: _tabIndex == 1,
                      onTap: () => setState(() => _tabIndex = 1),
                    ),
                  ),
                ],
              ),
            ),
            if (_tabIndex == 1 && data.kitchenItems.isNotEmpty && data.kitchenItems.length != data.items.length)
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 8, 16, 0),
                child: Wrap(
                  spacing: 8,
                  runSpacing: 6,
                  children: [
                    ChoiceChip(
                      label: Text('Kitchen Saja (${data.kitchenItems.length})', style: const TextStyle(fontSize: 11.5)),
                      selected: _kitchenOnly,
                      onSelected: (_) => setState(() => _kitchenOnly = true),
                    ),
                    ChoiceChip(
                      label: Text('Semua Menu (${data.items.length})', style: const TextStyle(fontSize: 11.5)),
                      selected: !_kitchenOnly,
                      onSelected: (_) => setState(() => _kitchenOnly = false),
                    ),
                  ],
                ),
              ),
            const SizedBox(height: 10),
            // Paper Preview Body
            Flexible(
              child: SingleChildScrollView(
                padding: const EdgeInsets.symmetric(horizontal: 18),
                child: Container(
                  width: double.infinity,
                  padding: const EdgeInsets.all(14),
                  decoration: BoxDecoration(
                    color: const Color(0xFFFCFBF8),
                    borderRadius: BorderRadius.circular(10),
                    border: Border.all(color: Colors.grey.shade300),
                  ),
                  child: _tabIndex == 0
                      ? _buildBillPreview(data)
                      : _buildCheckerPreview(data, checkerItems, totalCheckerQty),
                ),
              ),
            ),
            // Bottom Action Buttons
            Padding(
              padding: const EdgeInsets.all(16),
              child: Row(
                children: [
                  Expanded(
                    child: OutlinedButton.icon(
                      onPressed: _isPrinting ? null : _printChecker,
                      icon: const Icon(Icons.soup_kitchen_rounded, size: 17),
                      label: const Text('Cetak Checker', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
                      style: OutlinedButton.styleFrom(
                        foregroundColor: const Color(0xFFB45309),
                        side: const BorderSide(color: Color(0xFFB45309)),
                        padding: const EdgeInsets.symmetric(vertical: 12),
                      ),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: FilledButton.icon(
                      onPressed: _isPrinting ? null : _printBill,
                      icon: const Icon(Icons.receipt_rounded, size: 17),
                      label: const Text('Cetak Bill', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
                      style: FilledButton.styleFrom(
                        backgroundColor: AppTheme.primaryColor,
                        padding: const EdgeInsets.symmetric(vertical: 12),
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _tabBtn({
    required String label,
    required IconData icon,
    required bool selected,
    required VoidCallback onTap,
  }) {
    return InkWell(
      borderRadius: BorderRadius.circular(10),
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(vertical: 9, horizontal: 10),
        decoration: BoxDecoration(
          color: selected ? AppTheme.primaryColor : Colors.grey.shade100,
          borderRadius: BorderRadius.circular(10),
          border: Border.all(color: selected ? AppTheme.primaryColor : Colors.grey.shade300),
        ),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Icon(icon, size: 15, color: selected ? Colors.white : Colors.grey.shade700),
            const SizedBox(width: 6),
            Flexible(
              child: Text(
                label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.w700,
                  color: selected ? Colors.white : Colors.grey.shade800,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildBillPreview(PrintableOrderData data) {
    final mono = GoogleFonts.robotoMono(fontSize: 12, color: Colors.black87);
    final monoBold = GoogleFonts.robotoMono(fontSize: 12, fontWeight: FontWeight.w700, color: Colors.black);
    final meja = (data.nomorMeja != null && data.nomorMeja!.trim().isNotEmpty)
        ? 'Meja ${data.nomorMeja!.trim()}'
        : 'Takeaway / Kasir';

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text('KYFEIN CAFE', textAlign: TextAlign.center, style: GoogleFonts.robotoMono(fontSize: 15, fontWeight: FontWeight.w800)),
        Text('BILL CUSTOMER', textAlign: TextAlign.center, style: GoogleFonts.robotoMono(fontSize: 11, color: Colors.grey.shade700)),
        const Divider(height: 14),
        _pvRow('No. Bill', data.nomorTransaksi, mono),
        _pvRow('Tanggal', '${_tglFmt.format(data.waktuTransaksi)} ${_jamFmt.format(data.waktuTransaksi)}', mono),
        _pvRow('No. Meja', meja, monoBold),
        _pvRow('Kasir', data.namaKasir, mono),
        const Divider(height: 14),
        ...data.items.map((it) => Padding(
              padding: const EdgeInsets.only(bottom: 6),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(it.namaMenu, style: monoBold),
                  Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      Text('${it.qty} x ${_rp.format(it.hargaSatuan)}', style: mono),
                      Text(_rp.format(it.subtotal), style: mono),
                    ],
                  ),
                  if (it.catatan != null && it.catatan!.trim().isNotEmpty)
                    Text('  * ${it.catatan!.trim()}', style: GoogleFonts.robotoMono(fontSize: 11, color: Colors.grey.shade700)),
                ],
              ),
            )),
        const Divider(height: 14),
        _pvRow('Subtotal', _rp.format(data.subtotalHarga), mono),
        if (data.diskon > 0) _pvRow('Diskon', '- ${_rp.format(data.diskon)}', mono),
        const SizedBox(height: 2),
        _pvRow('TOTAL', _rp.format(data.totalHarga), GoogleFonts.robotoMono(fontSize: 14, fontWeight: FontWeight.w800)),
        const Divider(height: 14),
        _pvRow('Metode', data.metodeBayarLabel, monoBold),
        if (data.metodeBayar.toLowerCase() == 'cash') ...[
          _pvRow('Tunai', _rp.format(data.uangDiterima ?? data.totalHarga), mono),
          _pvRow('Kembalian', _rp.format(data.kembalian ?? 0), monoBold),
        ] else
          _pvRow('Status', 'LUNAS (Terkonfirmasi)', mono),
        if (data.catatanPesanan != null && data.catatanPesanan!.trim().isNotEmpty) ...[
          const SizedBox(height: 6),
          Text('Catatan: ${data.catatanPesanan!.trim()}', style: GoogleFonts.robotoMono(fontSize: 11)),
        ],
      ],
    );
  }

  Widget _buildCheckerPreview(
    PrintableOrderData data,
    List<PrintableOrderItem> items,
    int totalQty,
  ) {
    final mono = GoogleFonts.robotoMono(fontSize: 12, color: Colors.black87);
    final monoBold = GoogleFonts.robotoMono(fontSize: 12.5, fontWeight: FontWeight.w700, color: Colors.black);
    final meja = (data.nomorMeja != null && data.nomorMeja!.trim().isNotEmpty)
        ? 'MEJA ${data.nomorMeja!.trim().toUpperCase()}'
        : 'TAKEAWAY / KASIR';

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Container(
          padding: const EdgeInsets.symmetric(vertical: 8, horizontal: 10),
          decoration: BoxDecoration(
            border: Border.all(color: Colors.black87, width: 1.5),
            borderRadius: BorderRadius.circular(6),
          ),
          child: Column(
            children: [
              Text(
                _kitchenOnly ? 'CHECKER KITCHEN' : 'CHECKER PESANAN',
                textAlign: TextAlign.center,
                style: GoogleFonts.robotoMono(fontSize: 12.5, fontWeight: FontWeight.w800),
              ),
              Text(
                meja,
                textAlign: TextAlign.center,
                style: GoogleFonts.robotoMono(fontSize: 18, fontWeight: FontWeight.w900),
              ),
            ],
          ),
        ),
        const SizedBox(height: 10),
        _pvRow('No. Pesanan', data.nomorTransaksi, monoBold),
        _pvRow('Tanggal', _tglFmt.format(data.waktuTransaksi), mono),
        _pvRow('Jam', _jamFmt.format(data.waktuTransaksi), mono),
        _pvRow('Jumlah Menu', '${items.length} menu ($totalQty porsi)', monoBold),
        const Divider(height: 14),
        ...items.map((it) => Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      SizedBox(
                        width: 34,
                        child: Text('${it.qty}x', style: GoogleFonts.robotoMono(fontSize: 14, fontWeight: FontWeight.w800)),
                      ),
                      Expanded(
                        child: Text(it.namaMenu, style: GoogleFonts.robotoMono(fontSize: 13.5, fontWeight: FontWeight.w700)),
                      ),
                    ],
                  ),
                  if (it.catatan != null && it.catatan!.trim().isNotEmpty)
                    Padding(
                      padding: const EdgeInsets.only(left: 34, top: 2),
                      child: Text(
                        'NOTE: ${it.catatan!.trim()}',
                        style: GoogleFonts.robotoMono(fontSize: 11.5, fontWeight: FontWeight.w700, color: const Color(0xFFB45309)),
                      ),
                    ),
                ],
              ),
            )),
        if (data.catatanPesanan != null && data.catatanPesanan!.trim().isNotEmpty) ...[
          const Divider(height: 12),
          Container(
            padding: const EdgeInsets.all(8),
            decoration: BoxDecoration(
              color: const Color(0xFFFFFBEB),
              border: Border.all(color: const Color(0xFFD97706)),
              borderRadius: BorderRadius.circular(6),
            ),
            child: Text(
              'NOTE PESANAN: ${data.catatanPesanan!.trim()}',
              style: GoogleFonts.robotoMono(fontSize: 11.5, fontWeight: FontWeight.w700),
            ),
          ),
        ],
      ],
    );
  }

  Widget _pvRow(String label, String value, TextStyle style) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 1.5),
      child: Row(
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(label, style: style),
          const SizedBox(width: 8),
          Flexible(child: Text(value, textAlign: TextAlign.right, style: style)),
        ],
      ),
    );
  }
}
