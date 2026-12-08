import 'package:flutter/material.dart';
import 'package:google_fonts/google_fonts.dart';
import 'package:intl/intl.dart';
import 'package:provider/provider.dart';
import '../../../../core/theme/app_theme.dart';
import '../../../../core/widgets/on_duty_guard.dart';
import '../../../../core/widgets/page_refresh_scope.dart';
import '../../../auth/providers/auth_provider.dart';
import '../../../dashboard/providers/dashboard_provider.dart';
import '../../../pos/presentation/widgets/bill_checker_preview_dialog.dart';
import '../../providers/kds_provider.dart';

/// Checker Kitchen (pengganti KDS):
/// Menampilkan lembar checker per pesanan berisi no meja, tanggal, jam, nomor pesanan,
/// daftar menu + jumlah + note request, serta tombol Cetak Checker untuk bill printer kitchen.
class KdsScreen extends StatefulWidget {
  final String areaProduksi; // 'kitchen', 'bar', or 'all'
  const KdsScreen({super.key, this.areaProduksi = 'kitchen'});

  @override
  State<KdsScreen> createState() => _KdsScreenState();
}

class _KdsScreenState extends State<KdsScreen>
    with SingleTickerProviderStateMixin {
  late TabController _tabController;
  late String _activeArea;
  KdsProvider? _kdsProvider;

  bool _canAccessKds() {
    try {
      final auth = context.read<AuthProvider>();
      if (auth.role != 'karyawan') return true;
      return context.read<DashboardProvider>().isOnDuty;
    } catch (_) {
      return true;
    }
  }

  @override
  void initState() {
    super.initState();
    _activeArea = widget.areaProduksi;
    _tabController = TabController(length: 4, vsync: this);
    _tabController.addListener(() {
      if (mounted) setState(() {});
    });
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      if (_canAccessKds()) {
        context.read<KdsProvider>().initArea(_activeArea);
      }
    });
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _kdsProvider = context.read<KdsProvider>();
  }

  @override
  void didUpdateWidget(covariant KdsScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.areaProduksi != widget.areaProduksi) {
      _switchArea(widget.areaProduksi);
    }
  }

  @override
  void dispose() {
    _kdsProvider?.stopRealtime();
    _tabController.dispose();
    super.dispose();
  }

  Future<void> _switchArea(String area) async {
    if (_activeArea == area) return;
    setState(() => _activeArea = area);
    await context.read<KdsProvider>().initArea(area);
  }

  @override
  Widget build(BuildContext context) {
    final prov = context.watch<KdsProvider>();

    return OnDutyGuard(
      featureName: 'Checker Kitchen',
      child: PageRefreshRegistrar(
        onRefresh: () => prov.loadOrders(area: _activeArea),
        child: Scaffold(
          backgroundColor: AppTheme.backgroundColor,
          appBar: buildStandaloneAppBar(
            context,
            title: 'Checker Kitchen',
            onRefresh: () => prov.loadOrders(area: _activeArea),
          ),
          body: Column(
            children: [
              // Status realtime + dropdown filter status
              Container(
                width: double.infinity,
                padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
                decoration: const BoxDecoration(
                  color: Colors.white,
                  border: Border(bottom: BorderSide(color: AppTheme.borderColor)),
                ),
                child: Row(
                  children: [
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                      decoration: BoxDecoration(
                        color: prov.isConnected
                            ? Colors.green.shade50
                            : Colors.orange.shade50,
                        borderRadius: BorderRadius.circular(20),
                        border: Border.all(
                          color: prov.isConnected
                              ? Colors.green.shade300
                              : Colors.orange.shade300,
                        ),
                      ),
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Icon(
                            Icons.circle,
                            size: 8,
                            color: prov.isConnected
                                ? Colors.green.shade700
                                : Colors.orange.shade700,
                          ),
                          const SizedBox(width: 6),
                          Text(
                            prov.isConnected ? 'REALTIME LIVE' : 'POLLING',
                            style: TextStyle(
                              color: prov.isConnected
                                  ? Colors.green.shade800
                                  : Colors.orange.shade800,
                              fontSize: 10.5,
                              fontWeight: FontWeight.bold,
                            ),
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Align(
                        alignment: Alignment.centerRight,
                        child: ConstrainedBox(
                          constraints: const BoxConstraints(maxWidth: 215),
                          child: Container(
                            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 3),
                            decoration: BoxDecoration(
                              color: AppTheme.backgroundColor,
                              borderRadius: BorderRadius.circular(10),
                              border: Border.all(color: AppTheme.borderColor),
                            ),
                            child: DropdownButtonHideUnderline(
                              child: DropdownButton<int>(
                                value: _tabController.index,
                                isDense: true,
                                isExpanded: true,
                                icon: const Icon(Icons.keyboard_arrow_down_rounded, color: AppTheme.primaryColor),
                                style: const TextStyle(
                                  fontSize: 12.5,
                                  fontWeight: FontWeight.w600,
                                  color: AppTheme.textColor,
                                ),
                                onChanged: (val) {
                                  if (val != null) {
                                    _tabController.animateTo(val);
                                    setState(() {});
                                  }
                                },
                                items: [
                                  DropdownMenuItem(
                                    value: 0,
                                    child: Text(
                                      'Menunggu (${prov.menungguOrders.length})',
                                      overflow: TextOverflow.ellipsis,
                                    ),
                                  ),
                                  DropdownMenuItem(
                                    value: 1,
                                    child: Text(
                                      'Diproses (${prov.diprosesOrders.length})',
                                      overflow: TextOverflow.ellipsis,
                                    ),
                                  ),
                                  DropdownMenuItem(
                                    value: 2,
                                    child: Text(
                                      'Selesai (${prov.selesaiOrders.length})',
                                      overflow: TextOverflow.ellipsis,
                                    ),
                                  ),
                                  DropdownMenuItem(
                                    value: 3,
                                    child: Text(
                                      'Semua Status (${prov.orders.length})',
                                      overflow: TextOverflow.ellipsis,
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              if (context.watch<AuthProvider>().role != 'karyawan')
                _buildAreaHeader(prov),
              Expanded(
                child: prov.isLoading
                    ? const Center(child: CircularProgressIndicator())
                    : TabBarView(
                        controller: _tabController,
                        children: [
                          _buildCheckerList(prov, prov.menungguOrders, 'Belum ada checker pesanan baru berstatus Menunggu.'),
                          _buildCheckerList(prov, prov.diprosesOrders, 'Belum ada pesanan yang sedang Diproses di kitchen.'),
                          _buildCheckerList(prov, prov.selesaiOrders, 'Belum ada checker pesanan yang Selesai dibuat.'),
                          _buildCheckerList(prov, prov.orders, 'Belum ada checker pesanan pada area ini.'),
                        ],
                      ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildAreaHeader(KdsProvider prov) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
      decoration: const BoxDecoration(
        color: Colors.white,
        border: Border(bottom: BorderSide(color: AppTheme.borderColor)),
      ),
      child: Wrap(
        spacing: 8,
        runSpacing: 8,
        crossAxisAlignment: WrapCrossAlignment.center,
        children: [
          const Text(
            'Cakupan Checker:',
            style: TextStyle(fontWeight: FontWeight.bold, fontSize: 12.5),
          ),
          _buildAreaChip('kitchen', 'Kitchen (Makanan)', Icons.soup_kitchen_rounded),
          _buildAreaChip('bar', 'Bar (Minuman)', Icons.local_cafe_rounded),
          _buildAreaChip('all', 'Semua Area', Icons.grid_view_rounded),
        ],
      ),
    );
  }

  Widget _buildAreaChip(String area, String label, IconData icon) {
    final selected = _activeArea == area;
    return ChoiceChip(
      avatar: Icon(
        icon,
        size: 15,
        color: selected ? Colors.white : AppTheme.primaryColor,
      ),
      label: Text(label),
      selected: selected,
      selectedColor: AppTheme.primaryColor,
      labelStyle: TextStyle(
        color: selected ? Colors.white : Colors.black87,
        fontWeight: selected ? FontWeight.bold : FontWeight.w500,
        fontSize: 12,
      ),
      onSelected: (val) {
        if (val) _switchArea(area);
      },
    );
  }

  Widget _buildCheckerList(
    KdsProvider prov,
    List<KdsOrderItem> items,
    String emptyMessage,
  ) {
    if (items.isEmpty) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Icon(Icons.receipt_long_rounded, size: 54, color: Colors.grey.shade400),
              const SizedBox(height: 12),
              Text(
                emptyMessage,
                textAlign: TextAlign.center,
                style: TextStyle(color: Colors.grey.shade600, fontSize: 14),
              ),
            ],
          ),
        ),
      );
    }

    final tickets = prov.groupTickets(items);
    return RefreshIndicator(
      onRefresh: () => prov.loadOrders(area: _activeArea),
      child: ListView.separated(
        padding: const EdgeInsets.all(16),
        itemCount: tickets.length,
        separatorBuilder: (_, __) => const SizedBox(height: 14),
        itemBuilder: (context, idx) => _buildCheckerCard(prov, tickets[idx]),
      ),
    );
  }

  Widget _buildCheckerCard(KdsProvider prov, CheckerTicketGroup ticket) {
    final status = ticket.statusChecker;
    final isMenunggu = status == 'menunggu';
    final isDiproses = status == 'diproses';

    final statusColor = isMenunggu
        ? Colors.orange.shade800
        : isDiproses
            ? Colors.blue.shade700
            : Colors.green.shade700;

    final statusLabel = isMenunggu
        ? 'MENUNGGU'
        : isDiproses
            ? 'DIPROSES'
            : 'SELESAI';

    final tglStr = DateFormat('dd/MM/yyyy').format(ticket.waktuTransaksi);
    final jamStr = DateFormat('HH:mm').format(ticket.waktuTransaksi);
    final mejaLabel = (ticket.nomorMeja != null && ticket.nomorMeja!.trim().isNotEmpty)
        ? 'MEJA ${ticket.nomorMeja!.trim().toUpperCase()}'
        : 'TAKEAWAY / KASIR';

    final isBusy = ticket.items.any((i) => prov.isUpdatingDetail(i.id));

    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: statusColor.withValues(alpha: 0.45), width: 1.5),
        boxShadow: [
          BoxShadow(
            color: Colors.black.withValues(alpha: 0.03),
            blurRadius: 8,
            offset: const Offset(0, 2),
          ),
        ],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          // Header Checker: No Meja + No Pesanan + Status + Print
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                decoration: BoxDecoration(
                  color: AppTheme.primaryColor,
                  borderRadius: BorderRadius.circular(8),
                ),
                child: Text(
                  mejaLabel,
                  style: GoogleFonts.outfit(
                    color: Colors.white,
                    fontWeight: FontWeight.w800,
                    fontSize: 13,
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      ticket.nomorTransaksi,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: GoogleFonts.outfit(
                        fontWeight: FontWeight.w800,
                        fontSize: 14,
                        color: AppTheme.textColor,
                      ),
                    ),
                    Text(
                      '$tglStr · $jamStr · ${ticket.items.length} menu (${ticket.totalQty} porsi)',
                      style: TextStyle(fontSize: 11.5, color: Colors.grey.shade600),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 6),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                decoration: BoxDecoration(
                  color: statusColor.withValues(alpha: 0.12),
                  borderRadius: BorderRadius.circular(6),
                ),
                child: Text(
                  statusLabel,
                  style: TextStyle(
                    fontSize: 10.5,
                    fontWeight: FontWeight.w800,
                    color: statusColor,
                  ),
                ),
              ),
            ],
          ),
          const Divider(height: 18),
          // Daftar Menu + Qty + Note Request
          ...ticket.items.map((item) {
            return Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                    decoration: BoxDecoration(
                      color: const Color(0xFFF3F6F4),
                      borderRadius: BorderRadius.circular(6),
                      border: Border.all(color: AppTheme.borderColor),
                    ),
                    child: Text(
                      '${item.qty}x',
                      style: GoogleFonts.outfit(
                        fontSize: 13,
                        fontWeight: FontWeight.w800,
                        color: AppTheme.primaryColor,
                      ),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Row(
                          children: [
                            Expanded(
                              child: Text(
                                item.namaMenu,
                                style: GoogleFonts.outfit(
                                  fontSize: 14,
                                  fontWeight: FontWeight.w700,
                                  color: AppTheme.textColor,
                                ),
                              ),
                            ),
                            if (_activeArea == 'all')
                              Container(
                                padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                                decoration: BoxDecoration(
                                  color: item.areaProduksi == 'kitchen'
                                      ? Colors.orange.shade50
                                      : Colors.teal.shade50,
                                  borderRadius: BorderRadius.circular(4),
                                ),
                                child: Text(
                                  item.areaProduksi.toUpperCase(),
                                  style: TextStyle(
                                    fontSize: 9.5,
                                    fontWeight: FontWeight.w700,
                                    color: item.areaProduksi == 'kitchen'
                                        ? Colors.orange.shade900
                                        : Colors.teal.shade900,
                                  ),
                                ),
                              ),
                          ],
                        ),
                        if (item.catatan != null && item.catatan!.trim().isNotEmpty)
                          Container(
                            margin: const EdgeInsets.only(top: 4),
                            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
                            decoration: BoxDecoration(
                              color: const Color(0xFFFFFBEB),
                              borderRadius: BorderRadius.circular(6),
                              border: Border.all(color: const Color(0xFFFDE68A)),
                            ),
                            child: Text(
                              'Note: ${item.catatan!.trim()}',
                              style: const TextStyle(
                                fontSize: 12,
                                fontWeight: FontWeight.w600,
                                color: Color(0xFF92400E),
                              ),
                            ),
                          ),
                      ],
                    ),
                  ),
                ],
              ),
            );
          }),
          if (ticket.catatanPesanan != null && ticket.catatanPesanan!.trim().isNotEmpty) ...[
            Container(
              width: double.infinity,
              margin: const EdgeInsets.only(top: 2, bottom: 8),
              padding: const EdgeInsets.all(9),
              decoration: BoxDecoration(
                color: Colors.amber.shade50,
                borderRadius: BorderRadius.circular(8),
                border: Border.all(color: Colors.amber.shade300),
              ),
              child: Text(
                'Note Pesanan: ${ticket.catatanPesanan!.trim()}',
                style: TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.w700,
                  color: Colors.amber.shade900,
                ),
              ),
            ),
          ],
          const SizedBox(height: 6),
          // Action Row: Cetak Checker + Mulai Proses / Tandai Selesai
          Row(
            children: [
              OutlinedButton.icon(
                onPressed: () => BillCheckerPreviewDialog.show(
                  context,
                  data: ticket.toPrintableData(),
                  initialTab: 1,
                  defaultKitchenOnly: _activeArea == 'kitchen',
                ),
                icon: const Icon(Icons.print_rounded, size: 16),
                label: const Text('Cetak Checker', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
                style: OutlinedButton.styleFrom(
                  foregroundColor: const Color(0xFFB45309),
                  side: const BorderSide(color: Color(0xFFB45309)),
                  padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
                ),
              ),
              const SizedBox(width: 8),
              if (isMenunggu)
                Expanded(
                  child: FilledButton.icon(
                    onPressed: isBusy
                        ? null
                        : () => prov.updateCheckerGroupStatus(ticket, 'diproses'),
                    icon: const Icon(Icons.local_fire_department_rounded, size: 16),
                    label: const Text('Mulai Proses', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
                    style: FilledButton.styleFrom(
                      backgroundColor: Colors.blue.shade700,
                      padding: const EdgeInsets.symmetric(vertical: 10),
                    ),
                  ),
                )
              else if (isDiproses)
                Expanded(
                  child: FilledButton.icon(
                    onPressed: isBusy
                        ? null
                        : () => prov.updateCheckerGroupStatus(ticket, 'selesai'),
                    icon: const Icon(Icons.check_circle_rounded, size: 16),
                    label: const Text('Tandai Selesai', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
                    style: FilledButton.styleFrom(
                      backgroundColor: Colors.green.shade700,
                      padding: const EdgeInsets.symmetric(vertical: 10),
                    ),
                  ),
                )
              else
                const Expanded(
                  child: Align(
                    alignment: Alignment.centerRight,
                    child: Text(
                      'Pesanan Selesai ✓',
                      style: TextStyle(
                        color: Color(0xFF15803D),
                        fontWeight: FontWeight.w700,
                        fontSize: 12.5,
                      ),
                    ),
                  ),
                ),
            ],
          ),
        ],
      ),
    );
  }
}
