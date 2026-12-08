import 'package:flutter/material.dart';
import 'package:google_fonts/google_fonts.dart';
import 'package:intl/intl.dart';
import '../../../../core/theme/app_theme.dart';
import '../../providers/stok_models.dart';

/// Bagian reusable Riwayat Barang Keluar Gudang untuk audit (Bar, Kitchen, Eksternal).
/// Dipakai di RiwayatBarangKeluarScreen maupun Laporan Stok & Opname (ReportingScreen).
class RekapBarangKeluarSection extends StatefulWidget {
  final BarangKeluarRekapResponse? rekap;
  final bool isLoading;
  final bool showPricing;
  final String emptyMessage;

  const RekapBarangKeluarSection({
    super.key,
    required this.rekap,
    this.isLoading = false,
    this.showPricing = true,
    this.emptyMessage = 'Belum ada riwayat barang keluar pada periode ini.',
  });

  @override
  State<RekapBarangKeluarSection> createState() =>
      _RekapBarangKeluarSectionState();
}

class _RekapBarangKeluarSectionState extends State<RekapBarangKeluarSection> {
  String _tujuanFilter = 'semua'; // semua | bar | kitchen | eksternal

  final _rp = NumberFormat.currency(
    locale: 'id_ID',
    symbol: 'Rp ',
    decimalDigits: 0,
  );
  final _dateFmt = DateFormat('dd MMM yyyy, HH:mm', 'id_ID');

  @override
  Widget build(BuildContext context) {
    final data = widget.rekap;
    final allItems = data?.items ?? const <BarangKeluarRekapItem>[];
    final filtered = _tujuanFilter == 'semua'
        ? allItems
        : allItems.where((e) => e.titikTujuan == _tujuanFilter).toList();

    final totalNota = filtered.length;
    final totalBaris = filtered.fold<int>(0, (s, e) => s + e.details.length);
    final totalNilai = filtered.fold<double>(0.0, (s, e) => s + e.nilaiKeluar);
    final totalEksternal = filtered
        .where((e) => e.titikTujuan == 'eksternal')
        .fold<double>(0.0, (s, e) => s + e.nilaiKeluar);

    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppTheme.borderColor),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                padding: const EdgeInsets.all(8),
                decoration: BoxDecoration(
                  color: const Color(0xFFFFFBEB),
                  borderRadius: BorderRadius.circular(10),
                  border: Border.all(color: const Color(0xFFFDE68A)),
                ),
                child: const Icon(
                  Icons.outbox_rounded,
                  size: 18,
                  color: Color(0xFFB45309),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Riwayat Barang Keluar Gudang (Audit)',
                      style: GoogleFonts.outfit(
                        fontWeight: FontWeight.w700,
                        fontSize: 15,
                        color: const Color(0xFF1A1D1B),
                      ),
                    ),
                    Text(
                      'Jejak pengambilan stok ke Bar, Kitchen, & transfer Eksternal',
                      style: TextStyle(fontSize: 11.5, color: Colors.grey.shade600),
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          // Filter tujuan chips
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Row(
              children: [
                for (final opt in const [
                  ('semua', 'Semua'),
                  ('bar', 'Bar'),
                  ('kitchen', 'Kitchen'),
                  ('eksternal', 'Eksternal'),
                ])
                  Padding(
                    padding: const EdgeInsets.only(right: 6),
                    child: ChoiceChip(
                      label: Text(opt.$2, style: const TextStyle(fontSize: 12)),
                      selected: _tujuanFilter == opt.$1,
                      showCheckmark: false,
                      selectedColor: AppTheme.primaryColor.withValues(alpha: 0.14),
                      side: BorderSide(
                        color: _tujuanFilter == opt.$1
                            ? AppTheme.primaryColor
                            : Colors.grey.shade300,
                      ),
                      onSelected: (_) => setState(() => _tujuanFilter = opt.$1),
                      visualDensity: VisualDensity.compact,
                    ),
                  ),
              ],
            ),
          ),
          const SizedBox(height: 12),
          // Summary Strip
          Container(
            width: double.infinity,
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
            decoration: BoxDecoration(
              color: const Color(0xFFF8FAF8),
              borderRadius: BorderRadius.circular(12),
              border: Border.all(color: AppTheme.borderColor),
            ),
            child: Wrap(
              spacing: 16,
              runSpacing: 8,
              children: [
                _summaryCol('Nota Keluar', '$totalNota Nota'),
                _summaryCol('Total Baris Bahan', '$totalBaris Item'),
                if (widget.showPricing) ...[
                  _summaryCol('Total Nilai (AVG)', _rp.format(totalNilai)),
                  if (totalEksternal > 0)
                    _summaryCol(
                      'Transfer Eksternal',
                      _rp.format(totalEksternal),
                      color: const Color(0xFFB45309),
                    ),
                ],
              ],
            ),
          ),
          const SizedBox(height: 12),
          if (widget.isLoading)
            const Padding(
              padding: EdgeInsets.symmetric(vertical: 28),
              child: Center(child: CircularProgressIndicator()),
            )
          else if (filtered.isEmpty)
            Container(
              width: double.infinity,
              padding: const EdgeInsets.symmetric(vertical: 24, horizontal: 16),
              decoration: BoxDecoration(
                color: const Color(0xFFFAFBF9),
                borderRadius: BorderRadius.circular(12),
                border: Border.all(color: AppTheme.borderColor),
              ),
              child: Text(
                widget.emptyMessage,
                textAlign: TextAlign.center,
                style: TextStyle(fontSize: 13, color: Colors.grey.shade600),
              ),
            )
          else
            ...filtered.map(_buildBatchCard),
        ],
      ),
    );
  }

  Widget _summaryCol(String label, String value, {Color? color}) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        Text(label, style: TextStyle(fontSize: 11, color: Colors.grey.shade600)),
        const SizedBox(height: 2),
        Text(
          value,
          style: GoogleFonts.outfit(
            fontSize: 14,
            fontWeight: FontWeight.w700,
            color: color ?? const Color(0xFF1A1D1B),
          ),
        ),
      ],
    );
  }

  Widget _buildBatchCard(BarangKeluarRekapItem batch) {
    final isEksternal = batch.titikTujuan == 'eksternal';
    final isKitchen = batch.titikTujuan == 'kitchen';
    final badgeBg = isEksternal
        ? const Color(0xFFFEF3C7)
        : (isKitchen ? const Color(0xFFFFEDD5) : const Color(0xFFECFDF5));
    final badgeFg = isEksternal
        ? const Color(0xFF92400E)
        : (isKitchen ? const Color(0xFF9A3412) : const Color(0xFF065F46));

    final waktuStr =
        batch.waktu != null ? _dateFmt.format(batch.waktu!) : '-';

    return Container(
      margin: const EdgeInsets.only(bottom: 10),
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: const Color(0xFFFAFBF9),
        borderRadius: BorderRadius.circular(12),
        border: Border.all(
          color: isEksternal
              ? const Color(0xFFFDE68A)
              : AppTheme.borderColor,
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Flexible(
                child: Container(
                  padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                  decoration: BoxDecoration(
                    color: badgeBg,
                    borderRadius: BorderRadius.circular(6),
                  ),
                  child: Text(
                    batch.tujuanLabel.toUpperCase(),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      fontSize: 10.5,
                      fontWeight: FontWeight.w800,
                      color: badgeFg,
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  waktuStr,
                  textAlign: TextAlign.right,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(fontSize: 11.5, color: Colors.grey.shade600),
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Row(
            children: [
              Expanded(
                child: Text(
                  'Pencatat: ${batch.namaKaryawan} · ${batch.details.length} bahan',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(fontSize: 12, color: Colors.grey.shade700),
                ),
              ),
              if (widget.showPricing && batch.nilaiKeluar > 0)
                Text(
                  _rp.format(batch.nilaiKeluar),
                  style: GoogleFonts.outfit(
                    fontSize: 13.5,
                    fontWeight: FontWeight.w800,
                    color: isEksternal
                        ? const Color(0xFFB45309)
                        : AppTheme.primaryColor,
                  ),
                ),
            ],
          ),
          if (batch.catatan != null && batch.catatan!.trim().isNotEmpty) ...[
            const SizedBox(height: 4),
            Text(
              'Catatan: ${batch.catatan!.trim()}',
              style: TextStyle(
                fontSize: 11.5,
                fontStyle: FontStyle.italic,
                color: Colors.grey.shade700,
              ),
            ),
          ],
          const Divider(height: 14),
          ...batch.details.map((d) {
            return Padding(
              padding: const EdgeInsets.only(bottom: 5),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          d.namaBahan,
                          style: const TextStyle(
                            fontSize: 13,
                            fontWeight: FontWeight.w600,
                            color: Color(0xFF1F2937),
                          ),
                        ),
                        Text(
                          d.isiPerKemasan > 0
                              ? '${d.labelKemasan} (= ${formatAngka(d.jumlah)} ${d.satuan})'
                              : '${formatAngka(d.jumlah)} ${d.satuan}',
                          style: TextStyle(
                            fontSize: 11.5,
                            color: Colors.grey.shade600,
                          ),
                        ),
                      ],
                    ),
                  ),
                  if (widget.showPricing && d.subtotalNilai > 0)
                    Text(
                      _rp.format(d.subtotalNilai),
                      style: const TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w700,
                        color: Color(0xFF374151),
                      ),
                    ),
                ],
              ),
            );
          }),
        ],
      ),
    );
  }
}
