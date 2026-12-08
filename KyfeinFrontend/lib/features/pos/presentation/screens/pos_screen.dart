import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:google_fonts/google_fonts.dart';
import 'package:intl/intl.dart';
import 'package:provider/provider.dart';
import '../../../../core/services/thermal_print_service.dart';
import '../../../../core/widgets/on_duty_guard.dart';
import '../../../../core/widgets/page_refresh_scope.dart';
import '../../providers/pos_provider.dart';
import '../widgets/bill_checker_preview_dialog.dart';
import 'qr_meja_screen.dart';
import '../../../dashboard/providers/dashboard_provider.dart' show DashboardProvider;
import '../../../stok/presentation/widgets/opname_launcher.dart';

// ─── Constants ────────────────────────────────────────────────────────────────
const _brown = Color(0xFF1B4332);
const _cream = Color(0xFFF6F8F6);
const _gold = Color(0xFFD4A373);
const _surface = Colors.white;
const _textDim = Color(0xFF7A7A7A);

final _idr =
    NumberFormat.currency(locale: 'id_ID', symbol: 'Rp ', decimalDigits: 0);

// ─── POS Screen ───────────────────────────────────────────────────────────────
class PosScreen extends StatefulWidget {
  const PosScreen({super.key});

  @override
  State<PosScreen> createState() => _PosScreenState();
}

class _PosScreenState extends State<PosScreen> {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      context.read<PosProvider>().loadAll();
    });
  }

  @override
  Widget build(BuildContext context) {
    final shift = context.watch<DashboardProvider>().shiftAktif;
    return OnDutyGuard(
      featureName: 'Kasir POS',
      allowedAreas: const ['kasir'],
      child: PageRefreshRegistrar(
        onRefresh: () => context.read<PosProvider>().loadAll(),
        child: (shift != null &&
                shift.areaKerja != 'kasir' &&
                !shift.opnameAwalSubmit)
            ? OpnameWajibView(
                areaKerja: shift.areaKerja,
                onSelesai: () => context.read<DashboardProvider>().refresh(),
              )
            : LayoutBuilder(
                builder: (context, constraints) {
                  if (constraints.maxWidth > 800) {
                    return const _WebPosLayout();
                  }
                  return const _MobilePosLayout();
                },
              ),
      ),
    );
  }
}

// ─── Web/Tablet POS Layout ────────────────────────────────────────────────────
class _WebPosLayout extends StatelessWidget {
  const _WebPosLayout();

  @override
  Widget build(BuildContext context) {
    return const Scaffold(
      backgroundColor: _cream,
      body: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          // Left: Menu grid (65%)
          Expanded(flex: 65, child: _MenuPanel()),
          // Right: Cart (35%)
          SizedBox(width: 360, child: _CartPanel()),
        ],
      ),
    );
  }
}

// ─── Mobile POS Layout ────────────────────────────────────────────────────────
class _MobilePosLayout extends StatelessWidget {
  const _MobilePosLayout();

  @override
  Widget build(BuildContext context) {
    return const Scaffold(
      backgroundColor: _cream,
      body: SafeArea(child: _MobileKasirView()),
    );
  }
}

// ─── Mobile Kasir View ────────────────────────────────────────────────────────
class _MobileKasirView extends StatelessWidget {
  const _MobileKasirView();

  @override
  Widget build(BuildContext context) {
    final pos = context.watch<PosProvider>();
    return Stack(
      children: [
        const _MenuPanel(),
        // Floating cart bar
        Positioned(
          bottom: 16,
          left: 16,
          right: 16,
          child: AnimatedSlide(
            duration: const Duration(milliseconds: 250),
            curve: Curves.easeOutCubic,
            offset: pos.cartItemCount > 0 ? Offset.zero : const Offset(0, 2),
            child: AnimatedOpacity(
              duration: const Duration(milliseconds: 200),
              opacity: pos.cartItemCount > 0 ? 1.0 : 0.0,
              child: IgnorePointer(
                ignoring: pos.cartItemCount == 0,
                child: Container(
                  decoration: BoxDecoration(
                    borderRadius: BorderRadius.circular(16),
                    boxShadow: [
                      BoxShadow(
                        color: _brown.withValues(alpha: 0.35),
                        blurRadius: 14,
                        offset: const Offset(0, 4),
                      ),
                    ],
                  ),
                  child: Material(
                    elevation: 0,
                    borderRadius: BorderRadius.circular(16),
                    color: _brown,
                    child: InkWell(
                      borderRadius: BorderRadius.circular(16),
                      onTap: () => _showCartBottomSheet(context),
                      child: Padding(
                        padding: const EdgeInsets.symmetric(
                            horizontal: 14, vertical: 12),
                        child: Row(
                          children: [
                            Container(
                              padding: const EdgeInsets.all(6),
                              decoration: BoxDecoration(
                                color: Colors.white.withValues(alpha: 0.2),
                                shape: BoxShape.circle,
                              ),
                              child: const Icon(Icons.shopping_cart_rounded,
                                  color: Colors.white, size: 18),
                            ),
                            const SizedBox(width: 10),
                            Expanded(
                              child: Text(
                                '${pos.cartItemCount} item',
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                    color: Colors.white,
                                    fontSize: 14,
                                    fontWeight: FontWeight.w600),
                              ),
                            ),
                            const SizedBox(width: 8),
                            Flexible(
                              child: Text(
                                _idr.format(pos.cartTotal),
                                overflow: TextOverflow.ellipsis,
                                style: GoogleFonts.outfit(
                                  color: Colors.white,
                                  fontSize: 15,
                                  fontWeight: FontWeight.w700,
                                ),
                              ),
                            ),
                            const SizedBox(width: 4),
                            const Icon(Icons.keyboard_arrow_up_rounded,
                                color: Colors.white),
                          ],
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
      ],
    );
  }

  void _showCartBottomSheet(BuildContext context) {
    showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (_) => DraggableScrollableSheet(
        initialChildSize: 0.6,
        maxChildSize: 0.95,
        minChildSize: 0.3,
        builder: (ctx, scrollController) => Container(
          decoration: const BoxDecoration(
            color: _surface,
            borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
          ),
          child: const _CartPanel(),
        ),
      ),
    );
  }
}

// ─── Menu Panel ───────────────────────────────────────────────────────────────
class _MenuPanel extends StatelessWidget {
  const _MenuPanel();

  @override
  Widget build(BuildContext context) {
    final pos = context.watch<PosProvider>();

    return Column(
      children: [
        // Search bar
        Padding(
          padding: const EdgeInsets.only(left: 16, right: 16, top: 16, bottom: 8),
          child: Autocomplete<MenuItem>(
            optionsBuilder: (TextEditingValue textEditingValue) {
              if (textEditingValue.text.isEmpty) {
                return const Iterable<MenuItem>.empty();
              }
              final query = textEditingValue.text.toLowerCase();
              return pos.allMenu.where((m) => m.nama.toLowerCase().contains(query));
            },
            displayStringForOption: (MenuItem option) => option.nama,
            onSelected: (MenuItem selection) {
              pos.addToCart(selection);
            },
            fieldViewBuilder: (context, textEditingController, focusNode, onFieldSubmitted) {
              return TextField(
                controller: textEditingController,
                focusNode: focusNode,
                onChanged: (value) => pos.setSearchQuery(value),
                decoration: InputDecoration(
                  hintText: 'Cari nama produk...',
                  prefixIcon: const Icon(Icons.search, color: Colors.grey),
                  suffixIcon: IconButton(
                    icon: const Icon(Icons.clear, color: Colors.grey, size: 20),
                    onPressed: () {
                      textEditingController.clear();
                      pos.setSearchQuery('');
                      focusNode.unfocus();
                    },
                  ),
                  filled: true,
                  fillColor: Colors.grey.shade200,
                  contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(12),
                    borderSide: BorderSide.none,
                  ),
                ),
                onSubmitted: (String value) {
                  onFieldSubmitted();
                },
              );
            },
            optionsViewBuilder: (context, onSelected, options) {
              return Align(
                alignment: Alignment.topLeft,
                child: Material(
                  elevation: 4.0,
                  borderRadius: BorderRadius.circular(12),
                  child: ConstrainedBox(
                    constraints: const BoxConstraints(maxHeight: 250, maxWidth: 300),
                    child: ListView.builder(
                      padding: EdgeInsets.zero,
                      shrinkWrap: true,
                      itemCount: options.length,
                      itemBuilder: (BuildContext context, int index) {
                        final MenuItem option = options.elementAt(index);
                        return ListTile(
                          title: Text(option.nama),
                          subtitle: Text(_idr.format(option.harga)),
                          onTap: () {
                            onSelected(option);
                          },
                        );
                      },
                    ),
                  ),
                ),
              );
            },
          ),
        ),
        
        // Incoming QR Table Orders Strip (Pesanan Meja dari Barcode Statis)
        Container(
          width: double.infinity,
          margin: const EdgeInsets.fromLTRB(16, 0, 16, 8),
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
          decoration: BoxDecoration(
            color: pos.pesananMejaList.isNotEmpty
                ? const Color(0xFFFFFBEB)
                : Colors.white,
            borderRadius: BorderRadius.circular(12),
            border: Border.all(
              color: pos.pesananMejaList.isNotEmpty
                  ? const Color(0xFFF59E0B)
                  : Colors.grey.shade200,
            ),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Icon(
                    Icons.table_restaurant_rounded,
                    size: 16,
                    color: pos.pesananMejaList.isNotEmpty
                        ? const Color(0xFFB45309)
                        : _brown,
                  ),
                  const SizedBox(width: 6),
                  Expanded(
                    child: Text(
                      pos.pesananMejaList.isNotEmpty
                          ? 'Pesanan Meja Masuk (${pos.pesananMejaList.length}) — Ketuk meja untuk bayar'
                          : 'Pesanan Meja QR (Belum ada pesanan menunggu)',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w700,
                        color: pos.pesananMejaList.isNotEmpty
                            ? const Color(0xFF92400E)
                            : Colors.grey.shade700,
                      ),
                    ),
                  ),
                  InkWell(
                    borderRadius: BorderRadius.circular(8),
                    onTap: () => pos.loadPesananMeja(),
                    child: const Padding(
                      padding: EdgeInsets.all(4),
                      child: Icon(Icons.refresh_rounded, size: 17, color: _brown),
                    ),
                  ),
                  const SizedBox(width: 4),
                  InkWell(
                    borderRadius: BorderRadius.circular(8),
                    onTap: () => Navigator.push(
                      context,
                      MaterialPageRoute(builder: (_) => const QrMejaScreen()),
                    ),
                    child: Container(
                      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
                      decoration: BoxDecoration(
                        color: _brown.withValues(alpha: 0.1),
                        borderRadius: BorderRadius.circular(8),
                      ),
                      child: const Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Icon(Icons.qr_code_2_rounded, size: 14, color: _brown),
                          SizedBox(width: 4),
                          Text(
                            'QR Meja',
                            style: TextStyle(
                              fontSize: 11,
                              fontWeight: FontWeight.w700,
                              color: _brown,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ],
              ),
              if (pos.pesananMejaList.isNotEmpty) ...[
                const SizedBox(height: 8),
                SingleChildScrollView(
                  scrollDirection: Axis.horizontal,
                  child: Row(
                    children: pos.pesananMejaList.map((ord) {
                      final isSelected = pos.activePesananMejaId == ord.id;
                      return Padding(
                        padding: const EdgeInsets.only(right: 8),
                        child: InputChip(
                          selected: isSelected,
                          selectedColor: _brown,
                          backgroundColor: Colors.white,
                          side: BorderSide(
                            color: isSelected ? _brown : const Color(0xFFD97706),
                          ),
                          avatar: Icon(
                            Icons.table_bar_rounded,
                            size: 16,
                            color: isSelected ? Colors.white : const Color(0xFFB45309),
                          ),
                          label: Text(
                            'Meja ${ord.nomorMeja} · ${ord.totalQty} item (${_idr.format(ord.totalHarga)})',
                            style: TextStyle(
                              fontSize: 12,
                              fontWeight: FontWeight.w700,
                              color: isSelected ? Colors.white : const Color(0xFF78350F),
                            ),
                          ),
                          onPressed: () {
                            pos.selectPesananMeja(ord);
                            ScaffoldMessenger.of(context).showSnackBar(
                              SnackBar(
                                content: Text(
                                  'Pesanan Meja ${ord.nomorMeja} (${ord.nomorPesanan}) dimuat ke keranjang.',
                                ),
                                duration: const Duration(seconds: 2),
                              ),
                            );
                          },
                          onDeleted: () async {
                            await pos.cancelPesananMeja(ord.id);
                          },
                          deleteIconColor: isSelected ? Colors.white70 : Colors.red.shade400,
                          deleteButtonTooltipMessage: 'Batalkan pesanan meja',
                        ),
                      );
                    }).toList(),
                  ),
                ),
              ],
            ],
          ),
        ),

        // Category chips
        if (pos.kategori.isNotEmpty)
          Container(
            width: double.infinity,
            color: _surface,
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
            child: SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              child: Row(
                children: [
                  _KategoriChip(
                    label: 'Semua',
                    selected: pos.selectedKategoriId == null,
                    onTap: () => pos.selectKategori(null),
                  ),
                  ...pos.kategori.map((k) => _KategoriChip(
                        label: k.nama,
                        selected: pos.selectedKategoriId == k.id,
                        onTap: () => pos.selectKategori(k.id),
                      )),
                ],
              ),
            ),
          ),
        // Menu grid
        Expanded(
          child: pos.isLoadingMenu
              ? const Center(
                  child: CircularProgressIndicator(color: _brown))
              : Column(
                  children: [

                    Expanded(
                      child: pos.menu.isEmpty
                          ? Center(
                              child: Column(
                                mainAxisAlignment: MainAxisAlignment.center,
                                children: [
                                  Icon(Icons.coffee_rounded,
                                      size: 48, color: Colors.grey.shade300),
                                  const SizedBox(height: 12),
                                  Text('Tidak ada menu tersedia',
                                      style: TextStyle(color: Colors.grey.shade500)),
                                ],
                              ),
                            )
                          : LayoutBuilder(
                              builder: (context, constraints) {
                                final isMobile = constraints.maxWidth <= 600;
                                final bottomPadding = (isMobile && pos.cartItemCount > 0) ? 100.0 : 20.0;
                                final cols = constraints.maxWidth > 600 ? 4 : 2;
                                return GridView.builder(
                                  physics: const AlwaysScrollableScrollPhysics(),
                                  padding: EdgeInsets.fromLTRB(16, 16, 16, bottomPadding),
                                  gridDelegate:
                                      SliverGridDelegateWithFixedCrossAxisCount(
                                    crossAxisCount: cols,
                                    childAspectRatio: 0.85,
                                    crossAxisSpacing: 12,
                                    mainAxisSpacing: 12,
                                  ),
                                  itemCount: pos.menu.length,
                                  itemBuilder: (_, i) =>
                                      _MenuCard(item: pos.menu[i]),
                                );
                              },
                            ),
                    ),

                  ],
                ),
        ),
      ],
    );
  }
}

class _KategoriChip extends StatelessWidget {
  final String label;
  final bool selected;
  final VoidCallback onTap;

  const _KategoriChip({
    required this.label,
    required this.selected,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(right: 8),
      child: FilterChip(
        label: Text(label),
        selected: selected,
        onSelected: (_) => onTap(),
        showCheckmark: false,
        selectedColor: _brown.withValues(alpha: 0.15),
        checkmarkColor: _brown,
        labelStyle: TextStyle(
          color: selected ? _brown : _textDim,
          fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
          fontSize: 13,
        ),
        side: BorderSide(color: selected ? _brown : Colors.grey.shade300),
        backgroundColor: Colors.white,
      ),
    );
  }
}

class _MenuCard extends StatelessWidget {
  final MenuItem item;
  const _MenuCard({required this.item});

  @override
  Widget build(BuildContext context) {
    final pos = context.watch<PosProvider>();
    final qty = pos.qtyInCart(item.id);

    return Stack(
      children: [
        Material(
          color: _surface,
          borderRadius: BorderRadius.circular(14),
          child: InkWell(
            borderRadius: BorderRadius.circular(14),
            onTap: () => pos.addToCart(item),
            onLongPress: () => _showPosResepInfo(context, item),
            child: Container(
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(14),
                border: Border.all(
                  color: qty > 0
                      ? _brown.withValues(alpha: 0.4)
                      : Colors.transparent,
                  width: 1.5,
                ),
                boxShadow: [
                  BoxShadow(
                      color: Colors.black.withValues(alpha: 0.05),
                      blurRadius: 6,
                      offset: const Offset(0, 2))
                ],
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  // Image placeholder
                  Expanded(
                    child: Container(
                      width: double.infinity,
                      decoration: const BoxDecoration(
                        color: _cream,
                        borderRadius:
                            BorderRadius.vertical(top: Radius.circular(14)),
                      ),
                      child: item.resolvedFotoUrl != null
                          ? ClipRRect(
                              borderRadius: const BorderRadius.vertical(
                                  top: Radius.circular(14)),
                              child: Image.network(
                                item.resolvedFotoUrl!,
                                fit: BoxFit.cover,
                                errorBuilder: (_, __, ___) => const Center(
                                    child: Icon(Icons.coffee_rounded,
                                        size: 32, color: _gold)),
                              ),
                            )
                          : const Center(
                              child: Icon(Icons.coffee_rounded,
                                  size: 32, color: _gold)),
                    ),
                  ),
                  // Info
                  Padding(
                    padding: const EdgeInsets.all(10),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          item.nama,
                          style: const TextStyle(
                              fontSize: 13, fontWeight: FontWeight.w600),
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                        const SizedBox(height: 2),
                        Row(
                          children: [
                            Expanded(
                              child: Text(
                                _idr.format(item.harga),
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                    color: _brown,
                                    fontSize: 12,
                                    fontWeight: FontWeight.w700),
                              ),
                            ),
                            if (item.resep.isNotEmpty) ...[
                              const SizedBox(width: 4),
                              GestureDetector(
                                onTap: () => _showPosResepInfo(context, item),
                                child: Container(
                                  padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 2),
                                  decoration: BoxDecoration(
                                    color: const Color(0xFFE9F5E6),
                                    borderRadius: BorderRadius.circular(4),
                                    border: Border.all(color: _brown.withValues(alpha: 0.25)),
                                  ),
                                  child: Row(
                                    mainAxisSize: MainAxisSize.min,
                                    children: [
                                      const Icon(Icons.receipt_long_rounded, size: 10, color: _brown),
                                      const SizedBox(width: 2),
                                      Text(
                                        '${item.resep.length} BOM',
                                        style: const TextStyle(fontSize: 9, fontWeight: FontWeight.bold, color: _brown),
                                        ),
                                      ],
                                    ),
                                  ),
                                ),
                            ],
                          ],
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
        // Qty badge
        if (qty > 0)
          Positioned(
            top: 8,
            right: 8,
            child: Container(
              width: 24,
              height: 24,
              decoration:
                  const BoxDecoration(color: _brown, shape: BoxShape.circle),
              child: Center(
                child: Text(
                  '$qty',
                  style: const TextStyle(
                      color: Colors.white,
                      fontSize: 11,
                      fontWeight: FontWeight.w800),
                ),
              ),
            ),
          ),
      ],
    );
  }

  void _showPosResepInfo(BuildContext context, MenuItem item) {
    showModalBottomSheet(
      context: context,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
      ),
      builder: (bc) {
        return SafeArea(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(20, 16, 20, 20),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Center(
                  child: Container(
                    width: 40,
                    height: 4,
                    decoration: BoxDecoration(
                      color: Colors.grey.shade300,
                      borderRadius: BorderRadius.circular(2),
                    ),
                  ),
                ),
                const SizedBox(height: 16),
                Row(
                  children: [
                    Container(
                      padding: const EdgeInsets.all(8),
                      decoration: BoxDecoration(
                        color: const Color(0xFFE9F5E6),
                        borderRadius: BorderRadius.circular(10),
                      ),
                      child: const Icon(Icons.receipt_long_rounded, color: _brown),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text('Resep / BOM: ${item.nama}', style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 16)),
                          Text('Bahan baku otomatis terpotong & diaudit saat transaksi POS', style: TextStyle(color: Colors.grey.shade600, fontSize: 12)),
                        ],
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 16),
                if (item.resep.isEmpty)
                  Container(
                    width: double.infinity,
                    padding: const EdgeInsets.all(16),
                    decoration: BoxDecoration(
                      color: Colors.amber.shade50,
                      borderRadius: BorderRadius.circular(12),
                      border: Border.all(color: Colors.amber.shade300),
                    ),
                    child: Row(
                      children: [
                        Icon(Icons.warning_amber_rounded, color: Colors.amber.shade800),
                        const SizedBox(width: 10),
                        const Expanded(
                          child: Text(
                            'Menu ini belum memiliki resep (BOM) terdaftar di Master Data.',
                            style: TextStyle(fontSize: 13, fontWeight: FontWeight.w500),
                          ),
                        ),
                      ],
                    ),
                  )
                else
                  Flexible(
                    child: ListView.separated(
                      shrinkWrap: true,
                      itemCount: item.resep.length,
                      separatorBuilder: (_, __) => const Divider(height: 1),
                      itemBuilder: (ctx, idx) {
                        final r = item.resep[idx];
                        final qtyStr = r.jumlahTerpakai % 1 == 0
                            ? r.jumlahTerpakai.toInt().toString()
                            : r.jumlahTerpakai.toString();
                        return ListTile(
                          contentPadding: EdgeInsets.zero,
                          leading: CircleAvatar(
                            radius: 14,
                            backgroundColor: const Color(0xFFE9F5E6),
                            child: Text('${idx + 1}', style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 11, color: _brown)),
                          ),
                          title: Text(r.namaBahan.isNotEmpty ? r.namaBahan : r.bahanId, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 13)),
                          trailing: Container(
                            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                            decoration: BoxDecoration(
                              color: const Color(0xFFE9F5E6),
                              borderRadius: BorderRadius.circular(8),
                            ),
                            child: Text('$qtyStr ${r.satuan}', style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 12, color: _brown)),
                          ),
                        );
                      },
                    ),
                  ),
                const SizedBox(height: 16),
                SizedBox(
                  width: double.infinity,
                  child: ElevatedButton(
                    style: ElevatedButton.styleFrom(
                      backgroundColor: _brown,
                      foregroundColor: Colors.white,
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                      padding: const EdgeInsets.symmetric(vertical: 12),
                    ),
                    onPressed: () => Navigator.pop(bc),
                    child: const Text('Tutup'),
                  ),
                ),
              ],
            ),
          ),
        );
      },
    );
  }
}

// ─── Cart Panel ───────────────────────────────────────────────────────────────
class _CartPanel extends StatelessWidget {
  const _CartPanel();

  @override
  Widget build(BuildContext context) {
    final pos = context.watch<PosProvider>();

    return Container(
      color: _surface,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          // Header
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 16, 12, 12),
            child: Row(
              children: [
                const Icon(Icons.shopping_cart_rounded, color: _brown),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    'Keranjang',
                    overflow: TextOverflow.ellipsis,
                    style: GoogleFonts.outfit(
                        fontSize: 16, fontWeight: FontWeight.w700),
                  ),
                ),
                if (pos.cart.isNotEmpty)
                  TextButton(
                    onPressed: pos.clearCart,
                    style: TextButton.styleFrom(
                      padding: const EdgeInsets.symmetric(horizontal: 8),
                      minimumSize: Size.zero,
                      tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                    ),
                    child: const Text('Hapus Semua',
                        style: TextStyle(color: Colors.red, fontSize: 12)),
                  ),
              ],
            ),
          ),
          // Nomor Meja & Note Pesanan (untuk Bill Customer & Checker Kitchen)
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 10, 16, 8),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                if (pos.activePesananMejaId != null)
                  Container(
                    width: double.infinity,
                    margin: const EdgeInsets.only(bottom: 8),
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                    decoration: BoxDecoration(
                      color: const Color(0xFFECFDF5),
                      borderRadius: BorderRadius.circular(8),
                      border: Border.all(color: const Color(0xFF10B981)),
                    ),
                    child: Row(
                      children: [
                        const Icon(Icons.qr_code_scanner_rounded, size: 15, color: Color(0xFF047857)),
                        const SizedBox(width: 6),
                        Expanded(
                          child: Text(
                            'Dari QR Meja ${pos.nomorMeja} (${pos.activeNomorPesananMeja ?? ""})',
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                              fontSize: 11.5,
                              fontWeight: FontWeight.w700,
                              color: Color(0xFF065F46),
                            ),
                          ),
                        ),
                        InkWell(
                          onTap: pos.clearActivePesananMeja,
                          child: const Icon(Icons.close_rounded, size: 15, color: Color(0xFF065F46)),
                        ),
                      ],
                    ),
                  ),
                Row(
                  children: [
                    SizedBox(
                      width: 105,
                      child: TextFormField(
                        key: ValueKey('meja_${pos.activePesananMejaId ?? "manual"}_${pos.nomorMeja.isEmpty ? "e" : "f"}'),
                        initialValue: pos.nomorMeja,
                        onChanged: pos.setNomorMeja,
                        decoration: InputDecoration(
                          labelText: 'No. Meja',
                          hintText: '01',
                          isDense: true,
                          contentPadding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
                          border: OutlineInputBorder(borderRadius: BorderRadius.circular(8)),
                        ),
                        style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700),
                      ),
                    ),
                    const SizedBox(width: 8),
                    Expanded(
                      child: TextFormField(
                        key: ValueKey('note_${pos.activePesananMejaId ?? "manual"}'),
                        initialValue: pos.catatanPesanan,
                        onChanged: pos.setCatatanPesanan,
                        decoration: InputDecoration(
                          labelText: 'Note Pesanan (Checker)',
                          hintText: 'Request umum...',
                          isDense: true,
                          contentPadding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
                          border: OutlineInputBorder(borderRadius: BorderRadius.circular(8)),
                        ),
                        style: const TextStyle(fontSize: 12),
                      ),
                    ),
                  ],
                ),
              ],
            ),
          ),
          const Divider(height: 1),
          // Cart items
          Expanded(
            child: pos.cart.isEmpty
                ? Center(
                    child: Column(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        Icon(Icons.shopping_cart_outlined,
                            size: 48, color: Colors.grey.shade300),
                        const SizedBox(height: 12),
                        Text('Keranjang kosong',
                            style: TextStyle(color: Colors.grey.shade400)),
                      ],
                    ),
                  )
                : ListView.separated(
                    padding: const EdgeInsets.symmetric(vertical: 8),
                    itemCount: pos.cart.length,
                    separatorBuilder: (_, __) =>
                        const Divider(height: 1, indent: 16),
                    itemBuilder: (_, i) => _CartItemTile(item: pos.cart[i]),
                  ),
          ),
          // Total + Pay button
          const Divider(height: 1),
          Padding(
            padding: const EdgeInsets.all(20),
            child: Column(
              children: [
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text('Total',
                        style: GoogleFonts.outfit(
                            fontSize: 15, fontWeight: FontWeight.w600)),
                    Text(
                      _idr.format(pos.cartTotal),
                      style: GoogleFonts.outfit(
                        fontSize: 20,
                        fontWeight: FontWeight.w800,
                        color: _brown,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 14),
                SizedBox(
                  width: double.infinity,
                  height: 52,
                  child: ElevatedButton(
                    onPressed: pos.cart.isEmpty
                        ? null
                        : () => _showPaymentDialog(context, pos),
                    style: ElevatedButton.styleFrom(
                      backgroundColor: _brown,
                      foregroundColor: Colors.white,
                      disabledBackgroundColor: Colors.grey.shade300,
                      shape: RoundedRectangleBorder(
                          borderRadius: BorderRadius.circular(14)),
                    ),
                    child: pos.isSubmitting
                        ? const CircularProgressIndicator(
                            color: Colors.white, strokeWidth: 2)
                        : Text('Bayar',
                            style: GoogleFonts.outfit(
                                fontSize: 16, fontWeight: FontWeight.w700)),
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  void _showPaymentDialog(BuildContext context, PosProvider pos) {
    showDialog(
      context: context,
      barrierDismissible: false,
      builder: (_) => ChangeNotifierProvider.value(
        value: pos,
        child: _PaymentDialog(total: pos.cartTotal),
      ),
    );
  }
}

class _CartItemTile extends StatelessWidget {
  final CartItem item;
  const _CartItemTile({required this.item});

  @override
  Widget build(BuildContext context) {
    final pos = context.read<PosProvider>();

    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  item.menuItem.nama,
                  style: const TextStyle(
                      fontSize: 14, fontWeight: FontWeight.w500),
                ),
              ),
              // Qty controls
              Row(
                children: [
                  _QtyButton(
                    icon: Icons.remove,
                    onTap: () => pos.decreaseQty(item.menuItem.id),
                  ),
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 10),
                    child: Text(
                      '${item.qty}',
                      style: GoogleFonts.outfit(
                          fontSize: 15, fontWeight: FontWeight.w700),
                    ),
                  ),
                  _QtyButton(
                    icon: Icons.add,
                    onTap: () => pos.addToCart(item.menuItem),
                  ),
                ],
              ),
              const SizedBox(width: 8),
              IconButton(
                icon: const Icon(Icons.close, size: 16, color: Colors.grey),
                onPressed: () => pos.removeFromCart(item.menuItem.id),
                padding: EdgeInsets.zero,
                constraints: const BoxConstraints(minWidth: 28, minHeight: 28),
              ),
            ],
          ),
          // Subtotal
          Text(
            _idr.format(item.subtotal),
            style: const TextStyle(
                color: _brown, fontSize: 12, fontWeight: FontWeight.w600),
          ),
          // Varian
          if (pos.kategori.isNotEmpty) ...[
            Builder(builder: (context) {
              final kategoriName = pos.kategori.firstWhere(
                  (k) => k.id == item.menuItem.kategoriId, 
                  orElse: () => KategoriMenu(id: '', nama: '')).nama.toLowerCase();
              
              if (kategoriName == 'minuman' ||
                  kategoriName.contains('minum') ||
                  kategoriName.contains('coffee') ||
                  kategoriName.contains('kopi') ||
                  kategoriName.contains('drink')) {
                return Padding(
                  padding: const EdgeInsets.only(top: 8, bottom: 4),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      _VarianSelector(
                        title: 'Suhu',
                        options: const ['Hot', 'Ice'],
                        selectedValue: item.suhu,
                        onChanged: (v) => pos.updateVarianMinuman(item.menuItem.id, suhu: v),
                      ),
                      _VarianSelector(
                        title: 'Sugar',
                        options: const ['No Sugar', 'Less Sugar', 'Normal Sugar'],
                        selectedValue: item.sugarLevel,
                        onChanged: (v) => pos.updateVarianMinuman(item.menuItem.id, sugarLevel: v),
                      ),
                      _VarianSelector(
                        title: 'Beans',
                        options: const ['Robusta', 'Arabica'],
                        selectedValue: item.beansType,
                        onChanged: (v) => pos.updateVarianMinuman(item.menuItem.id, beansType: v),
                      ),
                      const SizedBox(height: 4),
                      const Text('Adds on', style: TextStyle(fontSize: 11, fontWeight: FontWeight.w600, color: _textDim)),
                      _AddonCheckbox(
                        label: 'Oat Milk',
                        value: item.oatMilk,
                        onChanged: (v) => pos.updateVarianMinuman(item.menuItem.id, oatMilk: v),
                      ),
                      _AddonCheckbox(
                        label: 'Extra Syrup (+4000)',
                        value: item.extraSyrup,
                        onChanged: (v) => pos.updateVarianMinuman(item.menuItem.id, extraSyrup: v),
                      ),
                      _AddonCheckbox(
                        label: 'Extra Shot (+4000)',
                        value: item.extraShot,
                        onChanged: (v) => pos.updateVarianMinuman(item.menuItem.id, extraShot: v),
                      ),
                    ],
                  ),
                );
              } else if (kategoriName == 'makanan' ||
                  kategoriName.contains('makan') ||
                  kategoriName.contains('food') ||
                  kategoriName.contains('main')) {
                return Padding(
                  padding: const EdgeInsets.only(top: 8, bottom: 4),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      _VarianSelector(
                        title: 'Level Pedas',
                        options: const ['Tidak Pedas', 'Sedang', 'Pedas'],
                        selectedValue: item.levelPedas,
                        onChanged: (v) => pos.updateVarianMakanan(item.menuItem.id, levelPedas: v),
                      ),
                      const SizedBox(height: 4),
                      const Text('Adds on Makanan', style: TextStyle(fontSize: 11, fontWeight: FontWeight.w600, color: _textDim)),
                      _AddonCheckbox(
                        label: 'Tambah Nasi (+5000)',
                        value: item.tambahNasi,
                        onChanged: (v) => pos.updateVarianMakanan(item.menuItem.id, tambahNasi: v),
                      ),
                      _AddonCheckbox(
                        label: 'Extra Telur (+4000)',
                        value: item.extraTelur,
                        onChanged: (v) => pos.updateVarianMakanan(item.menuItem.id, extraTelur: v),
                      ),
                      _AddonCheckbox(
                        label: 'Extra Sambal (+2000)',
                        value: item.extraSambal,
                        onChanged: (v) => pos.updateVarianMakanan(item.menuItem.id, extraSambal: v),
                      ),
                    ],
                  ),
                );
              }
              return const SizedBox.shrink();
            }),
          ],
          // Catatan field
          const SizedBox(height: 6),
          TextFormField(
            initialValue: item.catatan,
            decoration: InputDecoration(
              hintText: 'Catatan tambahan...',
              hintStyle: const TextStyle(fontSize: 11, color: Colors.grey),
              contentPadding:
                  const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
              border: OutlineInputBorder(
                borderRadius: BorderRadius.circular(8),
                borderSide: BorderSide(color: Colors.grey.shade200),
              ),
              enabledBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(8),
                borderSide: BorderSide(color: Colors.grey.shade200),
              ),
              isDense: true,
            ),
            style: const TextStyle(fontSize: 12),
            onChanged: (v) => pos.updateCatatan(item.menuItem.id, v),
          ),
        ],
      ),
    );
  }
}

class _QtyButton extends StatelessWidget {
  final IconData icon;
  final VoidCallback onTap;
  const _QtyButton({required this.icon, required this.onTap});

  @override
  Widget build(BuildContext context) {
    return Material(
      color: _cream,
      borderRadius: BorderRadius.circular(6),
      child: InkWell(
        borderRadius: BorderRadius.circular(6),
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.all(4),
          child: Icon(icon, size: 16, color: _brown),
        ),
      ),
    );
  }
}

class _VarianSelector extends StatelessWidget {
  final String title;
  final List<String> options;
  final String? selectedValue;
  final ValueChanged<String?> onChanged;

  const _VarianSelector({
    required this.title,
    required this.options,
    required this.selectedValue,
    required this.onChanged,
  });

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 6),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(title, style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w600, color: _textDim)),
          RadioGroup<String>(
            groupValue: selectedValue,
            onChanged: (val) {
              if (val != null) onChanged(val);
            },
            child: Wrap(
              spacing: 0,
              runSpacing: 0,
              children: options.map((opt) {
                return Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Radio<String>(
                      value: opt,
                      activeColor: _brown,
                      materialTapTargetSize: MaterialTapTargetSize.shrinkWrap,
                      visualDensity: const VisualDensity(horizontal: -4, vertical: -4),
                    ),
                    GestureDetector(
                      onTap: () => onChanged(opt),
                      child: Padding(
                        padding: const EdgeInsets.only(right: 12),
                        child: Text(opt, style: const TextStyle(fontSize: 11)),
                      ),
                    ),
                  ],
                );
              }).toList(),
            ),
          ),
        ],
      ),
    );
  }
}

class _AddonCheckbox extends StatelessWidget {
  final String label;
  final bool value;
  final ValueChanged<bool?> onChanged;

  const _AddonCheckbox({
    required this.label,
    required this.value,
    required this.onChanged,
  });

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Checkbox(
          value: value,
          onChanged: onChanged,
          activeColor: _brown,
          materialTapTargetSize: MaterialTapTargetSize.shrinkWrap,
          visualDensity: const VisualDensity(horizontal: -4, vertical: -4),
        ),
        GestureDetector(
          onTap: () => onChanged(!value),
          child: Padding(
            padding: const EdgeInsets.only(right: 12),
            child: Text(label, style: const TextStyle(fontSize: 11)),
          ),
        ),
      ],
    );
  }
}

// ─── Payment Dialog ───────────────────────────────────────────────────────────
class _PaymentDialog extends StatefulWidget {
  final double total;
  const _PaymentDialog({required this.total});

  @override
  State<_PaymentDialog> createState() => _PaymentDialogState();
}

class _PaymentDialogState extends State<_PaymentDialog> {
  String _metode = 'cash'; // 'cash' | 'qris' | 'debit'
  final _uangController = TextEditingController();
  final _diskonController = TextEditingController();
  bool _diskonIsPercent = false;
  double _uangDiterima = 0;
  double _diskonRaw = 0;
  bool _nonCashConfirmed = false;

  static const _presets = [20000.0, 50000.0, 100000.0, 150000.0];

  @override
  void dispose() {
    _uangController.dispose();
    _diskonController.dispose();
    super.dispose();
  }

  double get _diskonNominal {
    if (_diskonRaw <= 0) return 0;
    final val = _diskonIsPercent
        ? (widget.total * (_diskonRaw.clamp(0, 100) / 100.0)).roundToDouble()
        : _diskonRaw;
    return val.clamp(0.0, widget.total);
  }

  double get _totalAkhir =>
      (widget.total - _diskonNominal).clamp(0.0, double.infinity);

  double get _kembalian =>
      (_uangDiterima - _totalAkhir).clamp(0, double.infinity);

  bool get _canSubmit {
    if (_metode == 'cash') return _uangDiterima >= _totalAkhir;
    return _nonCashConfirmed;
  }

  @override
  Widget build(BuildContext context) {
    final pos = context.watch<PosProvider>();

    return Dialog(
      insetPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 20),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 480),
        child: SingleChildScrollView(
          child: Padding(
            padding: const EdgeInsets.all(20),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Text('Pembayaran',
                        style: GoogleFonts.outfit(
                            fontSize: 20, fontWeight: FontWeight.w700)),
                    if (pos.nomorMeja.trim().isNotEmpty) ...[
                      const SizedBox(width: 8),
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                        decoration: BoxDecoration(
                          color: _brown.withValues(alpha: 0.1),
                          borderRadius: BorderRadius.circular(8),
                        ),
                        child: Text(
                          'Meja ${pos.nomorMeja.trim()}',
                          style: const TextStyle(
                            fontSize: 12,
                            fontWeight: FontWeight.w700,
                            color: _brown,
                          ),
                        ),
                      ),
                    ],
                    const Spacer(),
                    IconButton(
                      icon: const Icon(Icons.close),
                      onPressed: () => Navigator.pop(context),
                    ),
                  ],
                ),
                // Diskon Input (Rp / %)
                Row(
                  children: [
                    Expanded(
                      child: TextField(
                        controller: _diskonController,
                        keyboardType: TextInputType.number,
                        inputFormatters: [FilteringTextInputFormatter.digitsOnly],
                        decoration: InputDecoration(
                          labelText: _diskonIsPercent ? 'Diskon (%)' : 'Diskon (Rp)',
                          prefixText: _diskonIsPercent ? null : 'Rp ',
                          suffixText: _diskonIsPercent ? '%' : null,
                          isDense: true,
                          contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
                          border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
                        ),
                        onChanged: (v) =>
                            setState(() => _diskonRaw = double.tryParse(v) ?? 0),
                      ),
                    ),
                    const SizedBox(width: 8),
                    SegmentedButton<bool>(
                      segments: const [
                        ButtonSegment(value: false, label: Text('Rp', style: TextStyle(fontSize: 12))),
                        ButtonSegment(value: true, label: Text('%', style: TextStyle(fontSize: 12))),
                      ],
                      selected: {_diskonIsPercent},
                      showSelectedIcon: false,
                      style: ButtonStyle(
                        visualDensity: VisualDensity.compact,
                        padding: WidgetStateProperty.all(const EdgeInsets.symmetric(horizontal: 10)),
                      ),
                      onSelectionChanged: (v) => setState(() => _diskonIsPercent = v.first),
                    ),
                  ],
                ),
                // Total display
                Container(
                  width: double.infinity,
                  padding: const EdgeInsets.symmetric(vertical: 10, horizontal: 16),
                  margin: const EdgeInsets.symmetric(vertical: 10),
                  decoration: BoxDecoration(
                    color: _cream,
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Column(
                    children: [
                      if (_diskonNominal > 0)
                        Text(
                          'Subtotal ${_idr.format(widget.total)}  ·  Diskon -${_idr.format(_diskonNominal)}',
                          style: const TextStyle(fontSize: 11.5, color: Color(0xFFB45309), fontWeight: FontWeight.w600),
                        ),
                      const Text('Total Bayar',
                          style: TextStyle(fontSize: 12.5, color: _textDim)),
                      const SizedBox(height: 2),
                      Text(
                        _idr.format(_totalAkhir),
                        style: GoogleFonts.outfit(
                            fontSize: 24,
                            fontWeight: FontWeight.w800,
                            color: _brown),
                      ),
                    ],
                  ),
                ),
                // Method toggle: Cash | QRIS | Debit
                Row(
                  children: [
                    Expanded(
                      child: _MethodButton(
                        label: 'Cash',
                        icon: Icons.payments_rounded,
                        selected: _metode == 'cash',
                        onTap: () => setState(() {
                          _metode = 'cash';
                          _nonCashConfirmed = false;
                        }),
                      ),
                    ),
                    const SizedBox(width: 8),
                    Expanded(
                      child: _MethodButton(
                        label: 'QRIS',
                        icon: Icons.qr_code_scanner_rounded,
                        selected: _metode == 'qris',
                        onTap: () => setState(() {
                          _metode = 'qris';
                          _nonCashConfirmed = false;
                        }),
                      ),
                    ),
                    const SizedBox(width: 8),
                    Expanded(
                      child: _MethodButton(
                        label: 'Debit',
                        icon: Icons.credit_card_rounded,
                        selected: _metode == 'debit',
                        onTap: () => setState(() {
                          _metode = 'debit';
                          _nonCashConfirmed = false;
                        }),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 16),
                // Cash fields
                if (_metode == 'cash') ...[
                  Text('Uang Diterima',
                      style: GoogleFonts.outfit(
                          fontWeight: FontWeight.w600, fontSize: 14)),
                  const SizedBox(height: 8),
                  TextField(
                    controller: _uangController,
                    keyboardType: TextInputType.number,
                    inputFormatters: [FilteringTextInputFormatter.digitsOnly],
                    decoration: InputDecoration(
                      prefixText: 'Rp ',
                      border: OutlineInputBorder(
                          borderRadius: BorderRadius.circular(10)),
                      focusedBorder: OutlineInputBorder(
                        borderRadius: BorderRadius.circular(10),
                        borderSide: const BorderSide(color: _brown, width: 2),
                      ),
                    ),
                    onChanged: (v) =>
                        setState(() => _uangDiterima = double.tryParse(v) ?? 0),
                  ),
                  const SizedBox(height: 10),
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [
                      OutlinedButton(
                        onPressed: () {
                          _uangController.text = _totalAkhir.toInt().toString();
                          setState(() => _uangDiterima = _totalAkhir);
                        },
                        style: OutlinedButton.styleFrom(
                          side: const BorderSide(color: _brown),
                          foregroundColor: _brown,
                          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                        ),
                        child: const Text('Uang Pas', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
                      ),
                      ..._presets.map((p) => OutlinedButton(
                            onPressed: () {
                              _uangController.text = p.toInt().toString();
                              setState(() => _uangDiterima = p);
                            },
                            style: OutlinedButton.styleFrom(
                              side: const BorderSide(color: _brown),
                              foregroundColor: _brown,
                              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                            ),
                            child: Text(_idr.format(p), style: const TextStyle(fontSize: 12)),
                          )),
                    ],
                  ),
                  const SizedBox(height: 12),
                  if (_uangDiterima >= _totalAkhir)
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
                      decoration: BoxDecoration(
                        color: const Color(0xFF10B981).withValues(alpha: 0.1),
                        borderRadius: BorderRadius.circular(10),
                      ),
                      child: Row(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [
                          const Text('Kembalian',
                              style: TextStyle(fontWeight: FontWeight.w600)),
                          Text(
                            _idr.format(_kembalian),
                            style: const TextStyle(
                                color: Color(0xFF10B981),
                                fontWeight: FontWeight.w800,
                                fontSize: 16),
                          ),
                        ],
                      ),
                    ),
                ],
                // QRIS Statis & Kartu Debit (konfirmasi masuk di aplikasi)
                if (_metode == 'qris' || _metode == 'debit') ...[
                  Container(
                    width: double.infinity,
                    padding: const EdgeInsets.all(14),
                    decoration: BoxDecoration(
                      color: Colors.grey.shade50,
                      border: Border.all(color: Colors.grey.shade200),
                      borderRadius: BorderRadius.circular(12),
                    ),
                    child: Column(
                      children: [
                        Container(
                          width: 68,
                          height: 68,
                          decoration: BoxDecoration(
                            color: Colors.white,
                            borderRadius: BorderRadius.circular(10),
                            border: Border.all(color: Colors.grey.shade200),
                          ),
                          child: Center(
                            child: Icon(
                              _metode == 'debit'
                                  ? Icons.credit_card_rounded
                                  : Icons.qr_code_2_rounded,
                              size: 42,
                              color: _brown,
                            ),
                          ),
                        ),
                        const SizedBox(height: 8),
                        Text(
                          _metode == 'debit'
                              ? 'Pembayaran Kartu Debit · ${_idr.format(_totalAkhir)}'
                              : 'QRIS Statis Cafe · ${_idr.format(_totalAkhir)}',
                          style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 14),
                          textAlign: TextAlign.center,
                        ),
                        const SizedBox(height: 4),
                        Text(
                          _metode == 'debit'
                              ? 'Proses pembayaran kartu debit pada mesin EDC, pastikan transaksi approved, lalu centang konfirmasi di bawah.'
                              : 'Minta pelanggan scan QRIS statis di meja kasir, cek mutasi rekening/merchant, lalu centang konfirmasi di bawah.',
                          style: const TextStyle(fontSize: 12, color: _textDim),
                          textAlign: TextAlign.center,
                        ),
                        const SizedBox(height: 12),
                        Material(
                          color: _nonCashConfirmed
                              ? const Color(0xFFECFDF5)
                              : Colors.white,
                          shape: RoundedRectangleBorder(
                            borderRadius: BorderRadius.circular(10),
                            side: BorderSide(
                              color: _nonCashConfirmed
                                  ? const Color(0xFF10B981)
                                  : Colors.grey.shade300,
                            ),
                          ),
                          clipBehavior: Clip.antiAlias,
                          child: CheckboxListTile(
                            value: _nonCashConfirmed,
                            onChanged: (val) =>
                                setState(() => _nonCashConfirmed = val ?? false),
                            activeColor: const Color(0xFF10B981),
                            controlAffinity: ListTileControlAffinity.leading,
                            dense: true,
                            contentPadding: const EdgeInsets.symmetric(
                                horizontal: 8, vertical: 2),
                            title: Text(
                              _metode == 'debit'
                                  ? 'Pembayaran Kartu Debit sudah berhasil & terverifikasi'
                                  : 'Dana QRIS sudah masuk & terverifikasi',
                              style: const TextStyle(
                                fontSize: 13,
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
                const SizedBox(height: 18),
                SizedBox(
                  width: double.infinity,
                  height: 52,
                  child: ElevatedButton(
                    onPressed: (_canSubmit && !pos.isSubmitting)
                        ? () => _submit(context, pos)
                        : null,
                    style: ElevatedButton.styleFrom(
                      backgroundColor: _brown,
                      foregroundColor: Colors.white,
                      disabledBackgroundColor: Colors.grey.shade300,
                      shape: RoundedRectangleBorder(
                          borderRadius: BorderRadius.circular(14)),
                    ),
                    child: pos.isSubmitting
                        ? const CircularProgressIndicator(
                            color: Colors.white, strokeWidth: 2)
                        : Text('Konfirmasi Pembayaran',
                            style: GoogleFonts.outfit(
                                fontSize: 16, fontWeight: FontWeight.w700)),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  Future<void> _submit(BuildContext context, PosProvider pos) async {
    final result = await pos.submitTransaksi(
      metodeBayar: _metode,
      uangDiterima: _metode == 'cash' ? _uangDiterima : _totalAkhir,
      diskonOverride: _diskonNominal,
    );

    if (!context.mounted) return;

    if (result != null) {
      Navigator.pop(context); // close payment dialog
      _showStrukDialog(context, result);
    } else {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(pos.lastError ?? 'Gagal menyimpan transaksi'),
          backgroundColor: Colors.red,
          action: SnackBarAction(
            label: 'Coba Lagi',
            textColor: Colors.white,
            onPressed: () => _submit(context, pos),
          ),
        ),
      );
    }
  }
}

void _showStrukDialog(BuildContext context, Map<String, dynamic> data) {
  final printable = PrintableOrderData.fromTransaksiJson(data);
  final kembalian = printable.kembalian ?? 0.0;
  final totalHarga = printable.totalHarga;
  final diskon = printable.diskon;
  final uangDiterima = printable.uangDiterima ?? 0.0;
  final metodeBayar = printable.metodeBayar;

  showDialog(
    context: context,
    barrierDismissible: true,
    builder: (dialogCtx) => Dialog(
      insetPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 24),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 420),
        child: Padding(
          padding: const EdgeInsets.all(22),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              const Icon(Icons.check_circle_rounded,
                  color: Color(0xFF10B981), size: 48),
              const SizedBox(height: 10),
              Text('Transaksi Berhasil',
                  style: GoogleFonts.outfit(
                      fontSize: 20, fontWeight: FontWeight.w700)),
              const SizedBox(height: 4),
              Text(
                'No. ${printable.nomorTransaksi}${printable.nomorMeja != null && printable.nomorMeja!.isNotEmpty ? " · Meja ${printable.nomorMeja}" : ""}',
                style: const TextStyle(color: _textDim, fontSize: 13),
                textAlign: TextAlign.center,
              ),
              const SizedBox(height: 14),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
                decoration: BoxDecoration(
                  color: Colors.grey.shade50,
                  borderRadius: BorderRadius.circular(12),
                  border: Border.all(color: Colors.grey.shade200),
                ),
                child: Column(
                  children: [
                    Row(
                      children: [
                        const Expanded(
                          child: Text('Metode',
                              style: TextStyle(color: _textDim, fontSize: 13)),
                        ),
                        const SizedBox(width: 8),
                        Text(
                          printable.metodeBayarLabel,
                          style: const TextStyle(
                              fontWeight: FontWeight.w600, fontSize: 13),
                        ),
                      ],
                    ),
                    if (diskon > 0) ...[
                      const SizedBox(height: 6),
                      Row(
                        children: [
                          const Expanded(
                            child: Text('Diskon',
                                style: TextStyle(color: _textDim, fontSize: 13)),
                          ),
                          const SizedBox(width: 8),
                          Text(
                            '- ${_idr.format(diskon)}',
                            style: const TextStyle(
                                color: Color(0xFFB45309),
                                fontWeight: FontWeight.w600,
                                fontSize: 13),
                          ),
                        ],
                      ),
                    ],
                    const SizedBox(height: 6),
                    Row(
                      children: [
                        const Expanded(
                          child: Text('Total Pembayaran',
                              style: TextStyle(color: _textDim, fontSize: 13)),
                        ),
                        const SizedBox(width: 8),
                        Text(
                          _idr.format(totalHarga),
                          style: const TextStyle(
                              fontWeight: FontWeight.w700, fontSize: 14),
                        ),
                      ],
                    ),
                    if (metodeBayar.toLowerCase() == 'cash' && uangDiterima > 0) ...[
                      const SizedBox(height: 6),
                      Row(
                        children: [
                          const Expanded(
                            child: Text('Tunai Diterima',
                                style: TextStyle(color: _textDim, fontSize: 13)),
                          ),
                          const SizedBox(width: 8),
                          Text(_idr.format(uangDiterima),
                              style: const TextStyle(fontSize: 13)),
                        ],
                      ),
                    ],
                  ],
                ),
              ),
              if (kembalian > 0) ...[
                const SizedBox(height: 10),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
                  decoration: BoxDecoration(
                    color: _cream,
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Row(
                    children: [
                      const Expanded(
                        child: Text('Kembalian',
                            style: TextStyle(fontWeight: FontWeight.w600)),
                      ),
                      const SizedBox(width: 8),
                      Text(
                        _idr.format(kembalian),
                        style: const TextStyle(
                            color: _brown,
                            fontWeight: FontWeight.w800,
                            fontSize: 18),
                      ),
                    ],
                  ),
                ),
              ],
              const SizedBox(height: 14),
              // Print Bill Customer & Print Checker Kitchen
              Row(
                children: [
                  Expanded(
                    child: OutlinedButton.icon(
                      onPressed: () => BillCheckerPreviewDialog.show(
                        dialogCtx,
                        data: printable,
                        initialTab: 0,
                      ),
                      icon: const Icon(Icons.receipt_long_rounded, size: 16),
                      label: const Text('Bill Customer', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
                      style: OutlinedButton.styleFrom(
                        foregroundColor: _brown,
                        side: const BorderSide(color: _brown),
                        padding: const EdgeInsets.symmetric(vertical: 10),
                      ),
                    ),
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: OutlinedButton.icon(
                      onPressed: () => BillCheckerPreviewDialog.show(
                        dialogCtx,
                        data: printable,
                        initialTab: 1,
                      ),
                      icon: const Icon(Icons.soup_kitchen_rounded, size: 16),
                      label: const Text('Checker Kitchen', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
                      style: OutlinedButton.styleFrom(
                        foregroundColor: const Color(0xFFB45309),
                        side: const BorderSide(color: Color(0xFFB45309)),
                        padding: const EdgeInsets.symmetric(vertical: 10),
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 10),
              SizedBox(
                width: double.infinity,
                child: ElevatedButton(
                  onPressed: () {
                    Navigator.of(dialogCtx, rootNavigator: true).pop();
                  },
                  style: ElevatedButton.styleFrom(
                    backgroundColor: _brown,
                    foregroundColor: Colors.white,
                    shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(12)),
                  ),
                  child: const Text('Transaksi Baru'),
                ),
              ),
            ],
          ),
        ),
      ),
    ),
  );
}

class _MethodButton extends StatelessWidget {
  final String label;
  final IconData icon;
  final bool selected;
  final VoidCallback onTap;

  const _MethodButton({
    required this.label,
    required this.icon,
    required this.selected,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return InkWell(
      borderRadius: BorderRadius.circular(10),
      onTap: onTap,
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 150),
        padding: const EdgeInsets.symmetric(vertical: 12, horizontal: 8),
        decoration: BoxDecoration(
          color: selected ? _brown : Colors.transparent,
          border: Border.all(color: selected ? _brown : Colors.grey.shade300),
          borderRadius: BorderRadius.circular(10),
        ),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Icon(icon, color: selected ? Colors.white : _textDim, size: 17),
            const SizedBox(width: 5),
            Flexible(
              child: Text(
                label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                    color: selected ? Colors.white : _textDim,
                    fontWeight: FontWeight.w600,
                    fontSize: 13),
              ),
            ),
          ],
        ),
      ),
    );
  }
}


