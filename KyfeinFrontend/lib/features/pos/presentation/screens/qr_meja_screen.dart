import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:google_fonts/google_fonts.dart';
import 'package:qr/qr.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../../../../core/constants/api_endpoints.dart';
import '../../../../core/services/thermal_print_service.dart';
import '../../../../core/theme/app_theme.dart';
import '../../../../core/widgets/page_refresh_scope.dart';

/// Generator & Cetak QR Code Statis per Nomor Meja untuk Self-Order Customer.
class QrMejaScreen extends StatefulWidget {
  const QrMejaScreen({super.key});

  @override
  State<QrMejaScreen> createState() => _QrMejaScreenState();
}

class _QrMejaScreenState extends State<QrMejaScreen> {
  static const _originPrefKey = 'qr_meja_server_origin';
  static const _tablesPrefKey = 'qr_meja_list';

  late TextEditingController _originCtrl;
  final TextEditingController _addTableCtrl = TextEditingController();
  List<String> _tables = [
    '01', '02', '03', '04', '05', '06', '07', '08', '09', '10',
  ];
  bool _isPrinting = false;

  @override
  void initState() {
    super.initState();
    _originCtrl = TextEditingController(text: ApiConfig.serverOrigin);
    _loadPrefs();
  }

  Future<void> _loadPrefs() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      final savedOrigin = prefs.getString(_originPrefKey);
      final savedTables = prefs.getStringList(_tablesPrefKey);
      if (!mounted) return;
      setState(() {
        if (savedOrigin != null && savedOrigin.trim().isNotEmpty) {
          _originCtrl.text = savedOrigin.trim();
        }
        if (savedTables != null && savedTables.isNotEmpty) {
          _tables = savedTables;
        }
      });
    } catch (_) {}
  }

  Future<void> _savePrefs() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString(_originPrefKey, _originCtrl.text.trim());
      await prefs.setStringList(_tablesPrefKey, _tables);
    } catch (_) {}
  }

  @override
  void dispose() {
    _originCtrl.dispose();
    _addTableCtrl.dispose();
    super.dispose();
  }

  String _urlFor(String meja) => ApiEndpoints.tableOrderUrl(
        meja,
        customOrigin: _originCtrl.text.trim(),
      );

  void _addTable() {
    final val = _addTableCtrl.text.trim();
    if (val.isEmpty) return;
    if (_tables.contains(val)) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Meja $val sudah ada di daftar.')),
      );
      return;
    }
    setState(() {
      _tables = [..._tables, val];
      _addTableCtrl.clear();
    });
    _savePrefs();
  }

  void _removeTable(String meja) {
    setState(() {
      _tables = _tables.where((t) => t != meja).toList();
    });
    _savePrefs();
  }

  Future<void> _printTables(List<String> mejaList) async {
    if (mejaList.isEmpty) return;
    setState(() => _isPrinting = true);
    try {
      await _savePrefs();
      final entries = mejaList.map((m) => MapEntry(m, _urlFor(m))).toList();
      await ThermalPrintService.printTableQrCodes(entries);
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text('Gagal mencetak QR Meja: $e'), backgroundColor: Colors.red),
        );
      }
    } finally {
      if (mounted) setState(() => _isPrinting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return PageRefreshRegistrar(
      onRefresh: _loadPrefs,
      child: Scaffold(
        backgroundColor: AppTheme.backgroundColor,
        appBar: buildStandaloneAppBar(
          context,
          title: 'QR Statis Menu Meja',
          onRefresh: _loadPrefs,
        ),
        body: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            // Info Banner & Server Origin Config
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
                      const Icon(Icons.qr_code_2_rounded, color: AppTheme.primaryColor),
                      const SizedBox(width: 8),
                      Expanded(
                        child: Text(
                          'QR Statis Pemesanan Customer per Meja',
                          style: GoogleFonts.outfit(fontSize: 16, fontWeight: FontWeight.w700),
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 6),
                  Text(
                    'Customer scan QR statis di meja → otomatis terikat nomor meja → pilih menu & kirim ke Kasir POS. '
                    'Pembayaran tetap dilakukan di kasir dengan menyebutkan nomor meja.',
                    style: TextStyle(fontSize: 12.5, color: Colors.grey.shade700, height: 1.4),
                  ),
                  const SizedBox(height: 14),
                  TextField(
                    controller: _originCtrl,
                    decoration: InputDecoration(
                      labelText: 'Alamat Server Menu (Wi-Fi Lokal / Domain Cafe)',
                      hintText: 'http://192.168.1.10:8000 atau https://kasir.cafe-kyfein.com',
                      prefixIcon: const Icon(Icons.link_rounded, size: 18),
                      border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
                      isDense: true,
                    ),
                    onChanged: (_) => setState(() {}),
                    onEditingComplete: _savePrefs,
                  ),
                  const SizedBox(height: 12),
                  Row(
                    children: [
                      Expanded(
                        child: TextField(
                          controller: _addTableCtrl,
                          decoration: InputDecoration(
                            labelText: 'Tambah Nomor Meja',
                            hintText: 'Misal: 11 atau VIP-1',
                            border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
                            isDense: true,
                          ),
                          onSubmitted: (_) => _addTable(),
                        ),
                      ),
                      const SizedBox(width: 8),
                      FilledButton.icon(
                        onPressed: _addTable,
                        icon: const Icon(Icons.add_rounded, size: 18),
                        label: const Text('Tambah'),
                        style: FilledButton.styleFrom(
                          backgroundColor: AppTheme.primaryColor,
                          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 12),
                  SizedBox(
                    width: double.infinity,
                    child: OutlinedButton.icon(
                      onPressed: _isPrinting || _tables.isEmpty ? null : () => _printTables(_tables),
                      icon: const Icon(Icons.print_rounded, size: 18),
                      label: Text('Cetak Semua QR Meja (${_tables.length} Meja)'),
                      style: OutlinedButton.styleFrom(
                        foregroundColor: AppTheme.primaryColor,
                        side: const BorderSide(color: AppTheme.primaryColor),
                        padding: const EdgeInsets.symmetric(vertical: 12),
                      ),
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 16),
            // QR Grid
            LayoutBuilder(
              builder: (context, constraints) {
                final cols = constraints.maxWidth > 900
                    ? 4
                    : (constraints.maxWidth > 600 ? 3 : 2);
                return GridView.builder(
                  shrinkWrap: true,
                  physics: const NeverScrollableScrollPhysics(),
                  itemCount: _tables.length,
                  gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(
                    crossAxisCount: cols,
                    crossAxisSpacing: 12,
                    mainAxisSpacing: 12,
                    childAspectRatio: 0.72,
                  ),
                  itemBuilder: (context, idx) {
                    final meja = _tables[idx];
                    final url = _urlFor(meja);
                    return Container(
                      padding: const EdgeInsets.all(12),
                      decoration: BoxDecoration(
                        color: Colors.white,
                        borderRadius: BorderRadius.circular(14),
                        border: Border.all(color: AppTheme.borderColor),
                      ),
                      child: Column(
                        children: [
                          Row(
                            mainAxisAlignment: MainAxisAlignment.spaceBetween,
                            children: [
                              Flexible(
                                child: Container(
                                  padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                                  decoration: BoxDecoration(
                                    color: AppTheme.primaryColor.withValues(alpha: 0.1),
                                    borderRadius: BorderRadius.circular(8),
                                  ),
                                  child: Text(
                                    'Meja $meja',
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: GoogleFonts.outfit(
                                      fontWeight: FontWeight.w800,
                                      fontSize: 14,
                                      color: AppTheme.primaryColor,
                                    ),
                                  ),
                                ),
                              ),
                              const SizedBox(width: 4),
                              InkWell(
                                onTap: () => _removeTable(meja),
                                child: Icon(Icons.close_rounded, size: 18, color: Colors.grey.shade400),
                              ),
                            ],
                          ),
                          const SizedBox(height: 8),
                          Expanded(
                            child: Center(
                              child: AspectRatio(
                                aspectRatio: 1,
                                child: _QrMatrixBox(data: url),
                              ),
                            ),
                          ),
                          const SizedBox(height: 6),
                          Text(
                            url,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: TextStyle(fontSize: 10, color: Colors.grey.shade600),
                          ),
                          const SizedBox(height: 8),
                          Row(
                            children: [
                              Expanded(
                                child: OutlinedButton(
                                  onPressed: () {
                                    Clipboard.setData(ClipboardData(text: url));
                                    ScaffoldMessenger.of(context).showSnackBar(
                                      SnackBar(content: Text('Link Meja $meja disalin')),
                                    );
                                  },
                                  style: OutlinedButton.styleFrom(
                                    padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 6),
                                    minimumSize: Size.zero,
                                    visualDensity: VisualDensity.compact,
                                  ),
                                  child: const Text('Salin', style: TextStyle(fontSize: 11.5)),
                                ),
                              ),
                              const SizedBox(width: 6),
                              Expanded(
                                child: FilledButton(
                                  onPressed: _isPrinting ? null : () => _printTables([meja]),
                                  style: FilledButton.styleFrom(
                                    backgroundColor: AppTheme.primaryColor,
                                    padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 6),
                                    minimumSize: Size.zero,
                                    visualDensity: VisualDensity.compact,
                                  ),
                                  child: const Text('Cetak', style: TextStyle(fontSize: 11.5)),
                                ),
                              ),
                            ],
                          ),
                        ],
                      ),
                    );
                  },
                );
              },
            ),
          ],
        ),
      ),
    );
  }
}

class _QrMatrixBox extends StatelessWidget {
  final String data;
  const _QrMatrixBox({required this.data});

  @override
  Widget build(BuildContext context) {
    final qrCode = QrCode.fromData(
      data: data,
      errorCorrectLevel: QrErrorCorrectLevel.M,
    );
    final qrImage = QrImage(qrCode);
    return Container(
      color: Colors.white,
      padding: const EdgeInsets.all(6),
      child: CustomPaint(
        painter: _QrMatrixPainter(qrImage),
        size: const Size.square(160),
      ),
    );
  }
}

class _QrMatrixPainter extends CustomPainter {
  final QrImage qrImage;
  _QrMatrixPainter(this.qrImage);

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()..color = const Color(0xFF111827);
    final count = qrImage.moduleCount;
    final cell = size.shortestSide / count;
    final dx = (size.width - cell * count) / 2;
    final dy = (size.height - cell * count) / 2;
    for (int y = 0; y < count; y++) {
      for (int x = 0; x < count; x++) {
        if (qrImage.isDark(y, x)) {
          canvas.drawRect(
            Rect.fromLTWH(dx + x * cell, dy + y * cell, cell + 0.25, cell + 0.25),
            paint,
          );
        }
      }
    }
  }

  @override
  bool shouldRepaint(covariant _QrMatrixPainter oldDelegate) =>
      oldDelegate.qrImage != qrImage;
}
