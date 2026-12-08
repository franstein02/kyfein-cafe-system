import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:google_fonts/google_fonts.dart';
import 'package:http/http.dart' as http;
import 'package:intl/intl.dart';
import 'package:provider/provider.dart';
import '../../../../core/constants/api_endpoints.dart';
import '../../../../core/theme/app_theme.dart';
import '../../../../core/widgets/on_duty_guard.dart';
import '../../../../core/widgets/page_refresh_scope.dart';
import '../../../auth/providers/auth_provider.dart';

class _DraftCustomBahan {
  String? bahanId;
  final TextEditingController qtyCtrl = TextEditingController();
  double get qty =>
      double.tryParse(qtyCtrl.text.trim().replaceAll(',', '.')) ?? 0;
  void dispose() => qtyCtrl.dispose();
}

class _DraftInternalItem {
  final String tipeItem; // 'menu_resmi' | 'menu_custom'
  final String? menuId;
  final String namaItem;
  final String areaProduksi;
  final int qty;
  final double estimasiBiaya;
  final List<Map<String, dynamic>> customBahan;

  _DraftInternalItem({
    required this.tipeItem,
    this.menuId,
    required this.namaItem,
    required this.areaProduksi,
    required this.qty,
    required this.estimasiBiaya,
    this.customBahan = const [],
  });
}

/// Layar Pengeluaran Internal (Konsumsi Bar / Barista / Kitchen / Owner / Keluarga):
/// - Input Menu Resmi (otomatis hitung BOM & HPP)
/// - Tombol tegas 'Menu Custom' tepat di bawah pilihan Menu + Qty yang membuka
///   builder inline (tanpa dialog crash) untuk atur bahan & takaran sendiri.
/// - Menu custom TIDAK tersimpan sebagai menu resmi POS, hanya masuk Laba Rugi & audit BOM.
class PengeluaranInternalScreen extends StatefulWidget {
  const PengeluaranInternalScreen({super.key});

  @override
  State<PengeluaranInternalScreen> createState() =>
      _PengeluaranInternalScreenState();
}

class _PengeluaranInternalScreenState extends State<PengeluaranInternalScreen> {
  static const _pihakOptions = <MapEntry<String, String>>[
    MapEntry('barista', 'Barista / Bar'),
    MapEntry('kitchen', 'Kitchen'),
    MapEntry('owner', 'Owner'),
    MapEntry('keluarga', 'Keluarga Owner'),
    MapEntry('karyawan', 'Karyawan'),
    MapEntry('lainnya', 'Lainnya'),
  ];

  final _rp =
      NumberFormat.currency(locale: 'id_ID', symbol: 'Rp ', decimalDigits: 0);

  bool _isLoading = false;
  bool _isSubmitting = false;
  bool _showCustomBuilder = false;
  String? _errorMsg;

  List<Map<String, dynamic>> _menus = [];
  List<Map<String, dynamic>> _bahans = [];
  List<Map<String, dynamic>> _records = [];

  // Form state
  String _pihak = 'barista';
  final _namaPenerimaCtrl = TextEditingController();
  final _catatanCtrl = TextEditingController();
  final List<_DraftInternalItem> _draftItems = [];

  // Picker menu resmi
  String? _selectedMenuId;
  final _qtyMenuCtrl = TextEditingController(text: '1');

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) => _loadAll());
  }

  @override
  void dispose() {
    _namaPenerimaCtrl.dispose();
    _catatanCtrl.dispose();
    _qtyMenuCtrl.dispose();
    super.dispose();
  }

  bool get _isAdmin {
    final role = context.read<AuthProvider>().role?.toLowerCase();
    return role == 'admin' || role == 'owner';
  }

  Future<void> _loadAll() async {
    final auth = context.read<AuthProvider>();
    setState(() {
      _isLoading = true;
      _errorMsg = null;
    });
    try {
      final results = await Future.wait([
        http
            .get(Uri.parse(ApiEndpoints.menu), headers: auth.authHeaders)
            .timeout(const Duration(seconds: 10)),
        http
            .get(Uri.parse(ApiEndpoints.bahan), headers: auth.authHeaders)
            .timeout(const Duration(seconds: 10)),
        http
            .get(Uri.parse(ApiEndpoints.pengeluaranInternal),
                headers: auth.authHeaders)
            .timeout(const Duration(seconds: 10)),
      ]);
      if (!mounted) return;
      if (results[0].statusCode == 200) {
        _menus = (jsonDecode(results[0].body) as List)
            .cast<Map<String, dynamic>>()
            .where((m) => m['status_aktif'] == true || m['status_aktif'] == 1)
            .toList();
      }
      if (results[1].statusCode == 200) {
        _bahans =
            (jsonDecode(results[1].body) as List).cast<Map<String, dynamic>>();
      }
      if (results[2].statusCode == 200) {
        _records =
            (jsonDecode(results[2].body) as List).cast<Map<String, dynamic>>();
      } else {
        _errorMsg =
            'Gagal memuat riwayat pengeluaran internal (${results[2].statusCode})';
      }
    } catch (e) {
      _errorMsg = 'Tidak dapat terhubung ke server: $e';
    } finally {
      if (mounted) setState(() => _isLoading = false);
    }
  }

  double _estimateMenuCost(Map<String, dynamic> menu) {
    final resep = (menu['resep'] as List?) ?? const [];
    double sum = 0;
    for (final r in resep) {
      final bId = r['bahan_id']?.toString() ?? '';
      final qty = double.tryParse((r['jumlah_terpakai'] ?? 0).toString()) ?? 0;
      final bahan = _bahans.cast<Map<String, dynamic>?>().firstWhere(
            (b) => b?['id']?.toString() == bId,
            orElse: () => null,
          );
      final avg =
          double.tryParse((bahan?['harga_rata_rata'] ?? 0).toString()) ?? 0;
      sum += qty * avg;
    }
    return sum;
  }

  void _addOfficialMenu() {
    if (_selectedMenuId == null) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Pilih menu resmi terlebih dahulu')),
      );
      return;
    }
    final qty = int.tryParse(_qtyMenuCtrl.text.trim()) ?? 0;
    if (qty <= 0) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Jumlah porsi minimal 1')),
      );
      return;
    }
    final menu =
        _menus.firstWhere((m) => m['id'].toString() == _selectedMenuId);
    final estUnit = _estimateMenuCost(menu);
    setState(() {
      _draftItems.add(
        _DraftInternalItem(
          tipeItem: 'menu_resmi',
          menuId: menu['id'].toString(),
          namaItem: (menu['nama'] ?? 'Menu').toString(),
          areaProduksi: 'bar',
          qty: qty,
          estimasiBiaya: estUnit * qty,
        ),
      );
      _selectedMenuId = null;
      _qtyMenuCtrl.text = '1';
    });
  }

  void _onCustomItemAdded(_DraftInternalItem item) {
    setState(() {
      _draftItems.add(item);
      _showCustomBuilder = false;
    });
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text('Menu custom "${item.namaItem}" ditambahkan ke daftar'),
        backgroundColor: AppTheme.primaryColor,
      ),
    );
  }

  Future<void> _submit() async {
    if (_draftItems.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
            content: Text('Tambahkan minimal 1 menu resmi atau menu custom')),
      );
      return;
    }

    final auth = context.read<AuthProvider>();
    setState(() => _isSubmitting = true);
    try {
      final body = {
        'pihak': _pihak,
        'nama_penerima': _namaPenerimaCtrl.text.trim().isEmpty
            ? null
            : _namaPenerimaCtrl.text.trim(),
        'catatan':
            _catatanCtrl.text.trim().isEmpty ? null : _catatanCtrl.text.trim(),
        'items': _draftItems.map((it) {
          if (it.tipeItem == 'menu_resmi') {
            return {
              'tipe_item': 'menu_resmi',
              'menu_id': it.menuId,
              'qty': it.qty,
            };
          }
          return {
            'tipe_item': 'menu_custom',
            'nama_item': it.namaItem,
            'area_produksi': it.areaProduksi,
            'qty': it.qty,
            'bahan_items': it.customBahan
                .map((b) => {
                      'bahan_id': b['bahan_id'],
                      'jumlah_terpakai': b['jumlah_terpakai'],
                    })
                .toList(),
          };
        }).toList(),
      };

      final resp = await http
          .post(
            Uri.parse(ApiEndpoints.pengeluaranInternal),
            headers: auth.authHeaders,
            body: jsonEncode(body),
          )
          .timeout(const Duration(seconds: 12));

      if (!mounted) return;
      if (resp.statusCode == 200 || resp.statusCode == 201) {
        setState(() {
          _draftItems.clear();
          _namaPenerimaCtrl.clear();
          _catatanCtrl.clear();
          _showCustomBuilder = false;
        });
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text(
                'Pengeluaran internal berhasil dicatat ke laporan keuangan & BOM.'),
            backgroundColor: Colors.green,
          ),
        );
        await _loadAll();
      } else {
        String msg =
            'Gagal mencatat pengeluaran internal (${resp.statusCode})';
        try {
          msg = jsonDecode(resp.body)['detail']?.toString() ?? msg;
        } catch (_) {}
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text(msg), backgroundColor: Colors.red),
        );
      }
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
              content: Text('Gagal terhubung ke server: $e'),
              backgroundColor: Colors.red),
        );
      }
    } finally {
      if (mounted) setState(() => _isSubmitting = false);
    }
  }

  Future<void> _deleteRecord(String id) async {
    final auth = context.read<AuthProvider>();
    try {
      final resp = await http
          .delete(Uri.parse(ApiEndpoints.pengeluaranInternalById(id)),
              headers: auth.authHeaders)
          .timeout(const Duration(seconds: 10));
      if (resp.statusCode == 200 && mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Catatan pengeluaran internal dihapus')),
        );
        await _loadAll();
      }
    } catch (_) {}
  }

  @override
  Widget build(BuildContext context) {
    final isAdmin = _isAdmin;
    final totalDraftCost =
        _draftItems.fold<double>(0, (s, i) => s + i.estimasiBiaya);
    final totalHistoryCost = _records.fold<double>(
      0,
      (s, r) => s + (double.tryParse((r['total_biaya'] ?? 0).toString()) ?? 0),
    );

    return OnDutyGuard(
      featureName: 'Pengeluaran Internal',
      child: PageRefreshRegistrar(
        onRefresh: _loadAll,
        child: Scaffold(
          backgroundColor: AppTheme.backgroundColor,
          appBar: buildStandaloneAppBar(
            context,
            title: 'Pengeluaran Internal',
            onRefresh: _loadAll,
          ),
          body: _isLoading
              ? const Center(child: CircularProgressIndicator())
              : RefreshIndicator(
                  onRefresh: _loadAll,
                  child: ListView(
                    padding: const EdgeInsets.all(16),
                    children: [
                      // Form Input Card
                      Container(
                        padding: const EdgeInsets.all(16),
                        decoration: BoxDecoration(
                          color: Colors.white,
                          borderRadius: BorderRadius.circular(14),
                          border: Border.all(color: AppTheme.borderColor),
                        ),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Row(
                              children: [
                                const Icon(Icons.coffee_maker_rounded,
                                    color: AppTheme.primaryColor),
                                const SizedBox(width: 8),
                                Expanded(
                                  child: Text(
                                    'Catat Konsumsi Internal (Tim / Owner / Keluarga)',
                                    style: GoogleFonts.outfit(
                                        fontSize: 15.5,
                                        fontWeight: FontWeight.w700),
                                  ),
                                ),
                              ],
                            ),
                            const SizedBox(height: 6),
                            Text(
                              'Catat minuman/makanan tanpa bayar untuk barista, kitchen, owner, atau keluarga. '
                              'Biaya bahan otomatis masuk perhitungan Laba Rugi & audit BOM harian.',
                              style: TextStyle(
                                  fontSize: 12,
                                  color: Colors.grey.shade600,
                                  height: 1.35),
                            ),
                            const SizedBox(height: 14),
                            // Pihak & Penerima
                            Row(
                              children: [
                                Expanded(
                                  child: DropdownButtonFormField<String>(
                                    initialValue: _pihak,
                                    isExpanded: true,
                                    decoration: InputDecoration(
                                      labelText: 'Pihak / Bagian',
                                      contentPadding:
                                          const EdgeInsets.symmetric(
                                              horizontal: 10, vertical: 11),
                                      border: OutlineInputBorder(
                                          borderRadius:
                                              BorderRadius.circular(10)),
                                      isDense: true,
                                    ),
                                    items: _pihakOptions
                                        .map((e) => DropdownMenuItem(
                                              value: e.key,
                                              child: Text(e.value,
                                                  overflow:
                                                      TextOverflow.ellipsis),
                                            ))
                                        .toList(),
                                    onChanged: (v) {
                                      if (v != null) {
                                        setState(() => _pihak = v);
                                      }
                                    },
                                  ),
                                ),
                                const SizedBox(width: 10),
                                Expanded(
                                  child: TextField(
                                    controller: _namaPenerimaCtrl,
                                    decoration: InputDecoration(
                                      labelText: 'Nama Penerima',
                                      hintText: 'Owner / Rina',
                                      contentPadding:
                                          const EdgeInsets.symmetric(
                                              horizontal: 10, vertical: 11),
                                      border: OutlineInputBorder(
                                          borderRadius:
                                              BorderRadius.circular(10)),
                                      isDense: true,
                                    ),
                                  ),
                                ),
                              ],
                            ),
                            const SizedBox(height: 10),
                            TextField(
                              controller: _catatanCtrl,
                              decoration: InputDecoration(
                                labelText: 'Catatan (Opsional)',
                                hintText:
                                    'Contoh: Testing resep baru / konsumsi shift',
                                contentPadding: const EdgeInsets.symmetric(
                                    horizontal: 12, vertical: 11),
                                border: OutlineInputBorder(
                                    borderRadius: BorderRadius.circular(10)),
                                isDense: true,
                              ),
                            ),
                            const Divider(height: 24),
                            // 1. Pilih Menu Resmi
                            Text(
                              'Pilih Menu Resmi atau Menu Custom',
                              style: GoogleFonts.outfit(
                                  fontWeight: FontWeight.w700, fontSize: 13.5),
                            ),
                            const SizedBox(height: 8),
                            Row(
                              children: [
                                Expanded(
                                  flex: 3,
                                  child: DropdownButtonFormField<String>(
                                    initialValue: _selectedMenuId,
                                    isExpanded: true,
                                    decoration: InputDecoration(
                                      labelText: 'Menu Cafe',
                                      contentPadding:
                                          const EdgeInsets.symmetric(
                                              horizontal: 10, vertical: 11),
                                      border: OutlineInputBorder(
                                          borderRadius:
                                              BorderRadius.circular(10)),
                                      isDense: true,
                                    ),
                                    items: _menus
                                        .map((m) => DropdownMenuItem(
                                              value: m['id'].toString(),
                                              child: Text(
                                                (m['nama'] ?? 'Menu')
                                                    .toString(),
                                                overflow: TextOverflow.ellipsis,
                                              ),
                                            ))
                                        .toList(),
                                    onChanged: (v) =>
                                        setState(() => _selectedMenuId = v),
                                  ),
                                ),
                                const SizedBox(width: 8),
                                SizedBox(
                                  width: 62,
                                  child: TextField(
                                    controller: _qtyMenuCtrl,
                                    keyboardType: TextInputType.number,
                                    decoration: InputDecoration(
                                      labelText: 'Qty',
                                      contentPadding:
                                          const EdgeInsets.symmetric(
                                              horizontal: 10, vertical: 11),
                                      border: OutlineInputBorder(
                                          borderRadius:
                                              BorderRadius.circular(10)),
                                      isDense: true,
                                    ),
                                  ),
                                ),
                                const SizedBox(width: 8),
                                FilledButton(
                                  onPressed: _addOfficialMenu,
                                  style: FilledButton.styleFrom(
                                    backgroundColor: AppTheme.primaryColor,
                                    shape: RoundedRectangleBorder(
                                      borderRadius: BorderRadius.circular(10),
                                    ),
                                    padding: const EdgeInsets.symmetric(
                                        horizontal: 12, vertical: 13),
                                  ),
                                  child: const Text('+ Menu',
                                      style: TextStyle(
                                          fontWeight: FontWeight.w700)),
                                ),
                              ],
                            ),
                            const SizedBox(height: 10),
                            // Tombol tegas Menu Custom tepat di bawah pilihan menu + qty
                            SizedBox(
                              width: double.infinity,
                              height: 44,
                              child: FilledButton.icon(
                                onPressed: () => setState(() =>
                                    _showCustomBuilder = !_showCustomBuilder),
                                icon: Icon(
                                  _showCustomBuilder
                                      ? Icons.keyboard_arrow_up_rounded
                                      : Icons.add_circle_outline_rounded,
                                  size: 18,
                                ),
                                label: Text(
                                  _showCustomBuilder
                                      ? 'Tutup Form Menu Custom'
                                      : 'Menu Custom',
                                  style: GoogleFonts.outfit(
                                    fontSize: 14,
                                    fontWeight: FontWeight.w700,
                                  ),
                                ),
                                style: FilledButton.styleFrom(
                                  backgroundColor: _showCustomBuilder
                                      ? const Color(0xFF6B7280)
                                      : const Color(0xFFB45309),
                                  foregroundColor: Colors.white,
                                  shape: RoundedRectangleBorder(
                                    borderRadius: BorderRadius.circular(10),
                                  ),
                                ),
                              ),
                            ),
                            // Inline Menu Custom Builder (bebas dari dialog/dispose crash)
                            if (_showCustomBuilder) ...[
                              const SizedBox(height: 12),
                              _CustomMenuInlineBuilder(
                                bahans: _bahans,
                                isAdmin: isAdmin,
                                rp: _rp,
                                onCancel: () =>
                                    setState(() => _showCustomBuilder = false),
                                onAdd: _onCustomItemAdded,
                              ),
                            ],
                            // Draft List
                            if (_draftItems.isNotEmpty) ...[
                              const SizedBox(height: 14),
                              Container(
                                padding: const EdgeInsets.all(12),
                                decoration: BoxDecoration(
                                  color: const Color(0xFFF8FAF8),
                                  borderRadius: BorderRadius.circular(10),
                                  border:
                                      Border.all(color: AppTheme.borderColor),
                                ),
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    Row(
                                      mainAxisAlignment:
                                          MainAxisAlignment.spaceBetween,
                                      children: [
                                        Text(
                                          'Daftar Item (${_draftItems.length})',
                                          style: const TextStyle(
                                              fontWeight: FontWeight.w700,
                                              fontSize: 12.5),
                                        ),
                                        if (isAdmin)
                                          Text(
                                            'Est. Biaya: ${_rp.format(totalDraftCost)}',
                                            style: const TextStyle(
                                              fontWeight: FontWeight.w700,
                                              fontSize: 12.5,
                                              color: AppTheme.primaryColor,
                                            ),
                                          ),
                                      ],
                                    ),
                                    const Divider(height: 14),
                                    ...List.generate(_draftItems.length, (i) {
                                      final it = _draftItems[i];
                                      return Padding(
                                        padding:
                                            const EdgeInsets.only(bottom: 6),
                                        child: Row(
                                          crossAxisAlignment:
                                              CrossAxisAlignment.start,
                                          children: [
                                            Expanded(
                                              child: Column(
                                                crossAxisAlignment:
                                                    CrossAxisAlignment.start,
                                                children: [
                                                  Text(
                                                    '${it.qty}x ${it.namaItem} ${it.tipeItem == "menu_custom" ? "(Custom)" : ""}',
                                                    style: const TextStyle(
                                                        fontWeight:
                                                            FontWeight.w700,
                                                        fontSize: 13),
                                                  ),
                                                  if (it.customBahan.isNotEmpty)
                                                    Text(
                                                      it.customBahan
                                                          .map((b) =>
                                                              '${b['nama']} ${b['jumlah_terpakai']} ${b['satuan']}')
                                                          .join(' · '),
                                                      style: TextStyle(
                                                          fontSize: 11,
                                                          color: Colors
                                                              .grey.shade700),
                                                    ),
                                                ],
                                              ),
                                            ),
                                            if (isAdmin)
                                              Padding(
                                                padding: const EdgeInsets.only(
                                                    right: 6),
                                                child: Text(
                                                  _rp.format(it.estimasiBiaya),
                                                  style: const TextStyle(
                                                      fontSize: 12,
                                                      fontWeight:
                                                          FontWeight.w600),
                                                ),
                                              ),
                                            InkWell(
                                              onTap: () => setState(() =>
                                                  _draftItems.removeAt(i)),
                                              child: const Icon(
                                                  Icons.close_rounded,
                                                  size: 18,
                                                  color: Colors.red),
                                            ),
                                          ],
                                        ),
                                      );
                                    }),
                                  ],
                                ),
                              ),
                            ],
                            const SizedBox(height: 14),
                            SizedBox(
                              width: double.infinity,
                              height: 46,
                              child: FilledButton.icon(
                                onPressed: _isSubmitting || _draftItems.isEmpty
                                    ? null
                                    : _submit,
                                icon: const Icon(Icons.save_rounded, size: 18),
                                label: Text(_isSubmitting
                                    ? 'Menyimpan...'
                                    : 'Simpan Pengeluaran Internal'),
                                style: FilledButton.styleFrom(
                                  backgroundColor: AppTheme.primaryColor,
                                  shape: RoundedRectangleBorder(
                                    borderRadius: BorderRadius.circular(10),
                                  ),
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(height: 18),
                      // History Header
                      Row(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [
                          Expanded(
                            child: Text(
                              'Riwayat Pengeluaran Internal (${_records.length})',
                              overflow: TextOverflow.ellipsis,
                              style: GoogleFonts.outfit(
                                  fontSize: 15.5, fontWeight: FontWeight.w700),
                            ),
                          ),
                          if (isAdmin) ...[
                            const SizedBox(width: 8),
                            Text(
                              'Total: ${_rp.format(totalHistoryCost)}',
                              style: GoogleFonts.outfit(
                                fontSize: 14,
                                fontWeight: FontWeight.w800,
                                color: Colors.red.shade700,
                              ),
                            ),
                          ],
                        ],
                      ),
                      const SizedBox(height: 10),
                      if (_errorMsg != null)
                        Text(_errorMsg!,
                            style: const TextStyle(color: Colors.red))
                      else if (_records.isEmpty)
                        Container(
                          padding: const EdgeInsets.all(24),
                          decoration: BoxDecoration(
                            color: Colors.white,
                            borderRadius: BorderRadius.circular(14),
                            border: Border.all(color: AppTheme.borderColor),
                          ),
                          child: const Center(
                            child: Text('Belum ada catatan pengeluaran internal.'),
                          ),
                        )
                      else
                        ..._records.map((rec) {
                          final items = (rec['items'] as List?) ?? const [];
                          final totalBiaya = double.tryParse(
                                  (rec['total_biaya'] ?? 0).toString()) ??
                              0;
                          final waktu = DateTime.tryParse(
                              (rec['waktu'] ?? '').toString());
                          final tglStr = waktu != null
                              ? DateFormat('dd MMM yyyy, HH:mm', 'id_ID')
                                  .format(waktu)
                              : (rec['tanggal'] ?? '').toString();
                          final pihak =
                              (rec['pihak'] ?? '-').toString().toUpperCase();
                          final penerima =
                              (rec['nama_penerima'] ?? '').toString();

                          return Container(
                            margin: const EdgeInsets.only(bottom: 10),
                            padding: const EdgeInsets.all(14),
                            decoration: BoxDecoration(
                              color: Colors.white,
                              borderRadius: BorderRadius.circular(12),
                              border: Border.all(color: AppTheme.borderColor),
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Row(
                                  children: [
                                    Container(
                                      padding: const EdgeInsets.symmetric(
                                          horizontal: 8, vertical: 3),
                                      decoration: BoxDecoration(
                                        color: const Color(0xFFFEF3C7),
                                        borderRadius: BorderRadius.circular(6),
                                      ),
                                      child: Text(
                                        pihak,
                                        style: const TextStyle(
                                          fontSize: 10.5,
                                          fontWeight: FontWeight.w800,
                                          color: Color(0xFF92400E),
                                        ),
                                      ),
                                    ),
                                    const SizedBox(width: 8),
                                    Expanded(
                                      child: Text(
                                        penerima.isNotEmpty
                                            ? penerima
                                            : 'Dicatat oleh ${rec['nama_pencatat'] ?? '-'}',
                                        style: const TextStyle(
                                            fontWeight: FontWeight.w700,
                                            fontSize: 13.5),
                                        overflow: TextOverflow.ellipsis,
                                      ),
                                    ),
                                    if (isAdmin)
                                      Text(
                                        _rp.format(totalBiaya),
                                        style: GoogleFonts.outfit(
                                          fontWeight: FontWeight.w800,
                                          fontSize: 14,
                                          color: Colors.red.shade700,
                                        ),
                                      ),
                                    if (isAdmin)
                                      IconButton(
                                        icon: const Icon(Icons.delete_outline,
                                            size: 18, color: Colors.red),
                                        onPressed: () =>
                                            _deleteRecord(rec['id'].toString()),
                                        padding: EdgeInsets.zero,
                                        constraints: const BoxConstraints(
                                            minWidth: 28, minHeight: 28),
                                      ),
                                  ],
                                ),
                                Text(
                                  '$tglStr · Pencatat: ${rec['nama_pencatat'] ?? '-'}',
                                  style: TextStyle(
                                      fontSize: 11,
                                      color: Colors.grey.shade600),
                                ),
                                if (rec['catatan'] != null &&
                                    rec['catatan'].toString().isNotEmpty)
                                  Padding(
                                    padding: const EdgeInsets.only(top: 4),
                                    child: Text(
                                      'Catatan: ${rec['catatan']}',
                                      style: TextStyle(
                                          fontSize: 11.5,
                                          color: Colors.grey.shade700,
                                          fontStyle: FontStyle.italic),
                                    ),
                                  ),
                                const Divider(height: 14),
                                ...items.map((it) {
                                  final bDetails =
                                      (it['bahan_details'] as List?) ??
                                          const [];
                                  final isCustom =
                                      it['tipe_item'] == 'menu_custom';
                                  return Padding(
                                    padding: const EdgeInsets.only(bottom: 5),
                                    child: Column(
                                      crossAxisAlignment:
                                          CrossAxisAlignment.start,
                                      children: [
                                        Row(
                                          children: [
                                            Expanded(
                                              child: Text(
                                                '${it['qty']}x ${it['nama_item']} ${isCustom ? "[Custom]" : ""}',
                                                style: const TextStyle(
                                                    fontWeight: FontWeight.w600,
                                                    fontSize: 12.5),
                                              ),
                                            ),
                                            if (isAdmin)
                                              Text(
                                                _rp.format(double.tryParse(
                                                        (it['subtotal_biaya'] ??
                                                                0)
                                                            .toString()) ??
                                                    0),
                                                style: const TextStyle(
                                                    fontSize: 12,
                                                    fontWeight:
                                                        FontWeight.w600),
                                              ),
                                          ],
                                        ),
                                        if (bDetails.isNotEmpty)
                                          Text(
                                            bDetails
                                                .map((bd) =>
                                                    '${bd['nama_bahan']} ${bd['jumlah_terpakai']} ${bd['satuan']}')
                                                .join(' · '),
                                            style: TextStyle(
                                                fontSize: 11,
                                                color: Colors.grey.shade600),
                                          ),
                                      ],
                                    ),
                                  );
                                }),
                              ],
                            ),
                          );
                        }),
                    ],
                  ),
                ),
        ),
      ),
    );
  }
}

/// Builder inline untuk Menu Custom (BOM Sementara).
/// Dikelola sebagai StatefulWidget tersendiri agar lifecycle TextEditingController
/// & DropdownButtonFormField aman 100% tanpa error '_dependents.isEmpty'.
class _CustomMenuInlineBuilder extends StatefulWidget {
  final List<Map<String, dynamic>> bahans;
  final bool isAdmin;
  final NumberFormat rp;
  final VoidCallback onCancel;
  final ValueChanged<_DraftInternalItem> onAdd;

  const _CustomMenuInlineBuilder({
    required this.bahans,
    required this.isAdmin,
    required this.rp,
    required this.onCancel,
    required this.onAdd,
  });

  @override
  State<_CustomMenuInlineBuilder> createState() =>
      _CustomMenuInlineBuilderState();
}

class _CustomMenuInlineBuilderState extends State<_CustomMenuInlineBuilder> {
  final _namaCtrl = TextEditingController();
  final _qtyCtrl = TextEditingController(text: '1');
  String _area = 'bar';
  final List<_DraftCustomBahan> _rows = [_DraftCustomBahan()];

  @override
  void dispose() {
    _namaCtrl.dispose();
    _qtyCtrl.dispose();
    for (final r in _rows) {
      r.dispose();
    }
    super.dispose();
  }

  double get _estimasiPerPorsi {
    double sum = 0;
    for (final r in _rows) {
      if (r.bahanId != null && r.qty > 0) {
        final b = widget.bahans.cast<Map<String, dynamic>?>().firstWhere(
              (x) => x?['id']?.toString() == r.bahanId,
              orElse: () => null,
            );
        final avg =
            double.tryParse((b?['harga_rata_rata'] ?? 0).toString()) ?? 0;
        sum += avg * r.qty;
      }
    }
    return sum;
  }

  void _removeRow(int index) {
    final removed = _rows[index];
    setState(() => _rows.removeAt(index));
    // Tunda dispose setelah frame selesai agar widget lama terlepas bersih
    WidgetsBinding.instance.addPostFrameCallback((_) => removed.dispose());
  }

  void _submitCustom() {
    final nama = _namaCtrl.text.trim();
    final validBahan =
        _rows.where((r) => r.bahanId != null && r.qty > 0).map((r) {
      final b = widget.bahans
          .firstWhere((x) => x['id'].toString() == r.bahanId);
      return {
        'bahan_id': r.bahanId!,
        'nama': b['nama'],
        'satuan': b['satuan'],
        'jumlah_terpakai': r.qty,
      };
    }).toList();

    if (nama.isEmpty || validBahan.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(
              'Isi nama menu custom dan minimal 1 bahan beserta takarannya'),
        ),
      );
      return;
    }

    final qty = (int.tryParse(_qtyCtrl.text.trim()) ?? 1).clamp(1, 999);
    widget.onAdd(
      _DraftInternalItem(
        tipeItem: 'menu_custom',
        namaItem: nama,
        areaProduksi: _area,
        qty: qty,
        estimasiBiaya: _estimasiPerPorsi * qty,
        customBahan: validBahan,
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final qty = (int.tryParse(_qtyCtrl.text.trim()) ?? 1).clamp(1, 999);
    final estUnit = _estimasiPerPorsi;

    return Container(
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: const Color(0xFFFFFBEB),
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: const Color(0xFFF59E0B), width: 1.2),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(Icons.tune_rounded,
                  size: 18, color: Color(0xFFB45309)),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  'Menu Custom (BOM Sementara)',
                  style: GoogleFonts.outfit(
                    fontWeight: FontWeight.w700,
                    fontSize: 14.5,
                    color: const Color(0xFF92400E),
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 4),
          const Text(
            'Tidak disimpan sebagai menu resmi POS — hanya untuk pencatatan biaya bahan & laba rugi.',
            style: TextStyle(fontSize: 11.5, color: Color(0xFF92400E)),
          ),
          const SizedBox(height: 12),
          TextField(
            controller: _namaCtrl,
            decoration: InputDecoration(
              labelText: 'Nama Menu Custom',
              hintText: 'Contoh: Kopi Susu Racikan Owner',
              filled: true,
              fillColor: Colors.white,
              contentPadding:
                  const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
              border:
                  OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
              isDense: true,
            ),
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              Expanded(
                child: DropdownButtonFormField<String>(
                  initialValue: _area,
                  isExpanded: true,
                  decoration: InputDecoration(
                    labelText: 'Area',
                    filled: true,
                    fillColor: Colors.white,
                    contentPadding: const EdgeInsets.symmetric(
                        horizontal: 10, vertical: 10),
                    border: OutlineInputBorder(
                        borderRadius: BorderRadius.circular(10)),
                    isDense: true,
                  ),
                  items: const [
                    DropdownMenuItem(
                        value: 'bar',
                        child: Text('Bar (Minuman)',
                            overflow: TextOverflow.ellipsis)),
                    DropdownMenuItem(
                        value: 'kitchen',
                        child: Text('Kitchen (Makanan)',
                            overflow: TextOverflow.ellipsis)),
                  ],
                  onChanged: (v) {
                    if (v != null) setState(() => _area = v);
                  },
                ),
              ),
              const SizedBox(width: 8),
              SizedBox(
                width: 84,
                child: TextField(
                  controller: _qtyCtrl,
                  keyboardType: TextInputType.number,
                  decoration: InputDecoration(
                    labelText: 'Qty',
                    filled: true,
                    fillColor: Colors.white,
                    contentPadding: const EdgeInsets.symmetric(
                        horizontal: 10, vertical: 10),
                    border: OutlineInputBorder(
                        borderRadius: BorderRadius.circular(10)),
                    isDense: true,
                  ),
                  onChanged: (_) => setState(() {}),
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          Text(
            'Komposisi Bahan & Takaran (per 1 porsi)',
            style: GoogleFonts.outfit(
              fontWeight: FontWeight.w700,
              fontSize: 12.5,
              color: const Color(0xFF78350F),
            ),
          ),
          const SizedBox(height: 8),
          for (int i = 0; i < _rows.length; i++)
            KeyedSubtree(
              key: ObjectKey(_rows[i]),
              child: _buildBahanRow(i),
            ),
          TextButton.icon(
            onPressed: () => setState(() => _rows.add(_DraftCustomBahan())),
            icon: const Icon(Icons.add_rounded, size: 17),
            label: const Text('Tambah Bahan Lain'),
            style: TextButton.styleFrom(
              foregroundColor: const Color(0xFFB45309),
              padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 4),
            ),
          ),
          if (widget.isAdmin && estUnit > 0) ...[
            const SizedBox(height: 4),
            Container(
              width: double.infinity,
              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
              decoration: BoxDecoration(
                color: const Color(0xFFECFDF5),
                borderRadius: BorderRadius.circular(8),
                border: Border.all(color: const Color(0xFFA7F3D0)),
              ),
              child: Text(
                'Estimasi Biaya Bahan: ${widget.rp.format(estUnit * qty)} (${widget.rp.format(estUnit)} / porsi)',
                style: const TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.w700,
                  color: Color(0xFF065F46),
                ),
              ),
            ),
          ],
          const SizedBox(height: 10),
          Row(
            children: [
              Expanded(
                child: OutlinedButton(
                  onPressed: widget.onCancel,
                  style: OutlinedButton.styleFrom(
                    foregroundColor: const Color(0xFF6B7280),
                    side: BorderSide(color: Colors.grey.shade400),
                    backgroundColor: Colors.white,
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(10),
                    ),
                    padding: const EdgeInsets.symmetric(vertical: 11),
                  ),
                  child: const Text('Batal'),
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                flex: 2,
                child: FilledButton.icon(
                  onPressed: _submitCustom,
                  icon: const Icon(Icons.check_rounded, size: 17),
                  label: const Text('Tambahkan ke Daftar'),
                  style: FilledButton.styleFrom(
                    backgroundColor: const Color(0xFFB45309),
                    foregroundColor: Colors.white,
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(10),
                    ),
                    padding: const EdgeInsets.symmetric(vertical: 11),
                  ),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _buildBahanRow(int i) {
    final row = _rows[i];
    final selectedBahan = row.bahanId == null
        ? null
        : widget.bahans.cast<Map<String, dynamic>?>().firstWhere(
              (b) => b?['id']?.toString() == row.bahanId,
              orElse: () => null,
            );
    final satuan = (selectedBahan?['satuan'] ?? '').toString();

    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: Row(
        children: [
          Expanded(
            flex: 3,
            child: DropdownButtonFormField<String>(
              initialValue: row.bahanId,
              isExpanded: true,
              decoration: InputDecoration(
                labelText: 'Bahan',
                filled: true,
                fillColor: Colors.white,
                contentPadding:
                    const EdgeInsets.symmetric(horizontal: 10, vertical: 10),
                border:
                    OutlineInputBorder(borderRadius: BorderRadius.circular(8)),
                isDense: true,
              ),
              items: widget.bahans
                  .map((b) => DropdownMenuItem(
                        value: b['id'].toString(),
                        child: Text(
                          '${b['nama']} (${b['satuan']})',
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(fontSize: 12.5),
                        ),
                      ))
                  .toList(),
              onChanged: (v) => setState(() => row.bahanId = v),
            ),
          ),
          const SizedBox(width: 6),
          Expanded(
            flex: 2,
            child: TextField(
              controller: row.qtyCtrl,
              keyboardType:
                  const TextInputType.numberWithOptions(decimal: true),
              decoration: InputDecoration(
                labelText: 'Takaran',
                suffixText: satuan,
                filled: true,
                fillColor: Colors.white,
                contentPadding:
                    const EdgeInsets.symmetric(horizontal: 10, vertical: 10),
                border:
                    OutlineInputBorder(borderRadius: BorderRadius.circular(8)),
                isDense: true,
              ),
              onChanged: (_) => setState(() {}),
            ),
          ),
          if (_rows.length > 1)
            IconButton(
              icon: const Icon(Icons.delete_outline,
                  size: 18, color: Colors.red),
              onPressed: () => _removeRow(i),
              padding: EdgeInsets.zero,
              constraints: const BoxConstraints(minWidth: 32, minHeight: 32),
            ),
        ],
      ),
    );
  }
}
