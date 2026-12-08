import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import 'package:provider/provider.dart';
import '../../providers/stok_gudang_provider.dart';
import '../../providers/stok_models.dart';

/// Form Barang Keluar: transfer gudang -> bar / kitchen / eksternal (cabang lain).
/// - Untuk Bar/Kitchen: mengurangi stok gudang + jadi bukti audit opname.
/// - Untuk Eksternal: mengurangi stok gudang & nilai barang otomatis dikeluarkan dari
///   pengeluaran belanja bahan cafe ini agar tidak merusak BOM dan laba bersih.
class BarangKeluarScreen extends StatefulWidget {
  final TitikStok titikAwal;
  final bool kunciTitik;
  const BarangKeluarScreen({
    super.key,
    this.titikAwal = TitikStok.bar,
    this.kunciTitik = false,
  });

  @override
  State<BarangKeluarScreen> createState() => _BarangKeluarScreenState();
}

class _RowState {
  Bahan? bahan;
  final kemasanC = TextEditingController();
  final eceranC = TextEditingController();

  int get kemasan => int.tryParse(kemasanC.text.trim()) ?? 0;
  double get eceran => double.tryParse(eceranC.text.trim().replaceAll(',', '.')) ?? 0;

  double get totalSatuanKecil {
    final b = bahan;
    if (b == null) return 0;
    return (b.punyaKemasan ? kemasan * b.isiPerKemasan : 0) + eceran;
  }

  void dispose() {
    kemasanC.dispose();
    eceranC.dispose();
  }
}

class _BarangKeluarScreenState extends State<BarangKeluarScreen> {
  final _rows = <_RowState>[_RowState()];
  final _tujuanEksternalCtrl = TextEditingController();
  final _catatanCtrl = TextEditingController();
  late TitikStok _titik = widget.titikAwal;
  bool _tampilError = false;

  final _rp = NumberFormat.currency(locale: 'id_ID', symbol: 'Rp ', decimalDigits: 0);

  @override
  void dispose() {
    _tujuanEksternalCtrl.dispose();
    _catatanCtrl.dispose();
    for (final r in _rows) {
      r.dispose();
    }
    super.dispose();
  }

  String? _errorBaris(_RowState r, StokGudangProvider provider) {
    if (r.bahan == null) return 'Pilih bahan';
    if (r.kemasan < 0 || r.eceran < 0) return 'Jumlah tidak boleh negatif';
    final total = r.totalSatuanKecil;
    if (total <= 0) {
      return r.bahan!.punyaKemasan
          ? 'Isi jumlah kemasan atau eceran (> 0)'
          : 'Jumlah harus lebih dari 0';
    }
    final stok = provider.stokUntuk(r.bahan!.id);
    final tersedia = stok?.totalSatuanKecil ?? 0;
    if (total > tersedia) {
      return 'Melebihi stok gudang (${stok != null ? formatStokGudang(stok) : "${formatAngka(tersedia)} ${r.bahan!.satuan}"})';
    }
    return null;
  }

  Future<void> _simpan() async {
    final provider = context.read<StokGudangProvider>();
    setState(() => _tampilError = true);

    if (_titik == TitikStok.eksternal && _tujuanEksternalCtrl.text.trim().isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Isi nama cafe / tujuan eksternal terlebih dahulu')),
      );
      return;
    }

    if (_rows.any((r) => _errorBaris(r, provider) != null)) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Lengkapi semua baris yang masih merah')),
      );
      return;
    }

    final ok = await provider.submitBarangKeluar(
      titik: _titik,
      tujuanEksternal: _titik == TitikStok.eksternal ? _tujuanEksternalCtrl.text.trim() : null,
      catatan: _catatanCtrl.text.trim().isEmpty ? null : _catatanCtrl.text.trim(),
      items: _rows
          .map((r) => BarangKeluarItem(
                bahan: r.bahan!,
                kemasan: r.bahan!.punyaKemasan ? r.kemasan : 0,
                eceran: r.eceran,
              ))
          .toList(),
    );
    if (!mounted) return;
    if (ok) {
      Navigator.pop(context, true);
    } else {
      final msg = provider.errorMessage.isNotEmpty
          ? provider.errorMessage
          : 'Gagal menyimpan barang keluar. Coba lagi.';
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(msg),
          backgroundColor: Colors.redAccent,
        ),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final provider = context.watch<StokGudangProvider>();
    final primary = Theme.of(context).primaryColor;
    final dipakai = _rows.map((r) => r.bahan?.id).whereType<String>().toSet();
    final isEksternal = _titik == TitikStok.eksternal;

    final allowedTitiks = provider.bolehInputBarangMasuk
        ? const [TitikStok.bar, TitikStok.kitchen, TitikStok.eksternal]
        : const [TitikStok.bar, TitikStok.kitchen];

    final tersedia = provider.daftarBahan
        .where((b) =>
            b.cocokUntukTitik(_titik) &&
            (provider.stokUntuk(b.id)?.totalSatuanKecil ?? 0) > 0)
        .toList();

    double estimasiNilaiKeluar = 0;
    for (final r in _rows) {
      if (r.bahan != null && r.totalSatuanKecil > 0) {
        final sg = provider.stokUntuk(r.bahan!.id);
        final avg = sg?.effectiveHargaRataRata ?? r.bahan!.hargaRataRata ?? 0;
        estimasiNilaiKeluar += avg * r.totalSatuanKecil;
      }
    }

    return Scaffold(
      appBar: AppBar(title: const Text('Barang Keluar')),
      body: Align(
        alignment: Alignment.topCenter,
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 720),
          child: ListView(
            padding: const EdgeInsets.all(16),
            children: [
              Text('Tujuan Barang Keluar', style: Theme.of(context).textTheme.titleSmall),
              const SizedBox(height: 8),
              if (widget.kunciTitik)
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                  decoration: BoxDecoration(
                    color: primary.withValues(alpha: 0.08),
                    borderRadius: BorderRadius.circular(12),
                    border: Border.all(color: primary.withValues(alpha: 0.25)),
                  ),
                  child: Row(
                    children: [
                      Icon(
                        _titik == TitikStok.kitchen
                            ? Icons.soup_kitchen_rounded
                            : Icons.local_cafe_rounded,
                        size: 18,
                        color: primary,
                      ),
                      const SizedBox(width: 8),
                      Text(
                        'Tujuan Otomatis: ${_titik.label}',
                        style: TextStyle(
                          fontWeight: FontWeight.w700,
                          color: primary,
                        ),
                      ),
                    ],
                  ),
                )
              else
                SegmentedButton<TitikStok>(
                  showSelectedIcon: false,
                  segments: allowedTitiks
                      .map((t) => ButtonSegment(
                            value: t,
                            label: Text(
                              t == TitikStok.eksternal ? 'Eksternal' : t.label,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                            ),
                          ))
                      .toList(),
                  selected: {_titik},
                  onSelectionChanged: (v) {
                    final nextTitik = v.first;
                    setState(() {
                      _titik = nextTitik;
                      for (final r in _rows) {
                        if (r.bahan != null && !r.bahan!.cocokUntukTitik(nextTitik)) {
                          r.bahan = null;
                        }
                      }
                    });
                  },
                ),
              const SizedBox(height: 12),
              if (isEksternal) ...[
                TextField(
                  controller: _tujuanEksternalCtrl,
                  decoration: InputDecoration(
                    labelText: 'Nama Tujuan Eksternal (Wajib)',
                    hintText: 'Contoh: Cafe Cabang Timur / Outlet 2',
                    errorText: _tampilError && _tujuanEksternalCtrl.text.trim().isEmpty
                        ? 'Wajib diisi untuk barang keluar eksternal'
                        : null,
                    prefixIcon: const Icon(Icons.store_mall_directory_rounded),
                    border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
                  ),
                  onChanged: (_) => setState(() {}),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: _catatanCtrl,
                  decoration: InputDecoration(
                    labelText: 'Catatan Transfer (Opsional)',
                    hintText: 'Misal: Bantu stok weekend',
                    prefixIcon: const Icon(Icons.notes_rounded),
                    border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
                  ),
                ),
                const SizedBox(height: 12),
              ],
              Container(
                padding: const EdgeInsets.all(12),
                decoration: BoxDecoration(
                  color: isEksternal
                      ? const Color(0xFFFFFBEB)
                      : primary.withValues(alpha: 0.08),
                  borderRadius: BorderRadius.circular(12),
                  border: isEksternal ? Border.all(color: const Color(0xFFFDE68A)) : null,
                ),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Icon(
                      isEksternal ? Icons.account_balance_wallet_outlined : Icons.info_outline,
                      size: 20,
                      color: isEksternal ? const Color(0xFFB45309) : primary,
                    ),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Text(
                        isEksternal
                            ? 'Transfer Eksternal mengurangi stok gudang dan otomatis mengeluarkan nilai barang ini '
                              'dari beban belanja bahan / arus kas cafe ini, sehingga TIDAK merusak BOM & keuntungan bersih.'
                            : 'Ini hanya mencatat barang yang diambil dari gudang. '
                              'Stok bar/kitchen diperbarui lewat opname, bukan dari form ini.',
                        style: TextStyle(
                          fontSize: 12.5,
                          color: isEksternal ? const Color(0xFF92400E) : null,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              if (isEksternal && estimasiNilaiKeluar > 0) ...[
                const SizedBox(height: 10),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                  decoration: BoxDecoration(
                    color: const Color(0xFFECFDF5),
                    borderRadius: BorderRadius.circular(10),
                    border: Border.all(color: const Color(0xFFA7F3D0)),
                  ),
                  child: Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      const Text(
                        'Nilai Barang Keluar (AVG):',
                        style: TextStyle(fontWeight: FontWeight.w600, fontSize: 13, color: Color(0xFF065F46)),
                      ),
                      Text(
                        _rp.format(estimasiNilaiKeluar),
                        style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 15, color: Color(0xFF065F46)),
                      ),
                    ],
                  ),
                ),
              ],
              const SizedBox(height: 16),
              for (var i = 0; i < _rows.length; i++)
                _buildRowCard(i, provider, tersedia, dipakai),
              Align(
                alignment: Alignment.centerLeft,
                child: TextButton.icon(
                  onPressed: () => setState(() => _rows.add(_RowState())),
                  icon: const Icon(Icons.add),
                  label: const Text('Tambah bahan'),
                ),
              ),
              const SizedBox(height: 80),
            ],
          ),
        ),
      ),
      bottomNavigationBar: SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 12),
          child: FilledButton(
            onPressed: provider.isSubmitting ? null : _simpan,
            child: provider.isSubmitting
                ? const SizedBox(
                    height: 20, width: 20, child: CircularProgressIndicator(strokeWidth: 2))
                : Text(
                    isEksternal
                        ? 'Catat Barang Keluar Eksternal'
                        : 'Catat pengambilan ke ${_titik.label}',
                  ),
          ),
        ),
      ),
    );
  }

  Widget _buildRowCard(
      int index, StokGudangProvider provider, List<Bahan> semua, Set<String> dipakai) {
    final row = _rows[index];
    final cs = Theme.of(context).colorScheme;
    final text = Theme.of(context).textTheme;
    final pilihan =
        semua.where((b) => b.id == row.bahan?.id || !dipakai.contains(b.id)).toList();
    final stok = row.bahan == null ? null : provider.stokUntuk(row.bahan!.id);
    final error = _tampilError ? _errorBaris(row, provider) : null;
    final errorBahan = error == 'Pilih bahan' ? error : null;
    final errorJumlah = error == 'Pilih bahan' ? null : error;

    return Card(
      key: ObjectKey(row),
      margin: const EdgeInsets.only(bottom: 12),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(12),
        side: BorderSide(color: cs.outlineVariant),
      ),
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Expanded(
                  child: DropdownButtonFormField<String>(
                    initialValue: row.bahan?.id,
                    isExpanded: true,
                    decoration: InputDecoration(
                      labelText: 'Bahan',
                      errorText: errorBahan,
                      border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
                    ),
                    items: pilihan
                        .map((b) => DropdownMenuItem(value: b.id, child: Text(b.nama)))
                        .toList(),
                    onChanged: (id) => setState(() {
                      row.bahan = semua.firstWhere((b) => b.id == id);
                      if (!row.bahan!.punyaKemasan) {
                        row.kemasanC.clear();
                      }
                    }),
                  ),
                ),
                if (_rows.length > 1)
                  IconButton(
                    tooltip: 'Hapus baris',
                    icon: const Icon(Icons.delete_outline),
                    onPressed: () {
                      final removed = _rows[index];
                      setState(() => _rows.removeAt(index));
                      WidgetsBinding.instance
                          .addPostFrameCallback((_) => removed.dispose());
                    },
                  ),
              ],
            ),
            if (stok != null) ...[
              const SizedBox(height: 6),
              Text(
                'Tersedia: ${formatStokGudang(stok)}'
                '${stok.bahan.punyaKemasan ? " (1 kemasan = ${formatAngka(stok.bahan.isiPerKemasan)} ${stok.bahan.satuan})" : ""}',
                style: text.bodySmall?.copyWith(color: cs.onSurfaceVariant),
              ),
            ],
            const SizedBox(height: 12),
            if (row.bahan == null || row.bahan!.punyaKemasan) ...[
              Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Expanded(
                    child: TextField(
                      controller: row.kemasanC,
                      keyboardType: TextInputType.number,
                      onChanged: (_) => setState(() {}),
                      decoration: InputDecoration(
                        labelText: 'Jumlah Kemasan',
                        hintText: 'Contoh: 10',
                        suffixText: 'kemasan',
                        border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
                      ),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: TextField(
                      controller: row.eceranC,
                      keyboardType: const TextInputType.numberWithOptions(decimal: true),
                      onChanged: (_) => setState(() {}),
                      decoration: InputDecoration(
                        labelText: '+ Eceran (Opsional)',
                        hintText: '0',
                        suffixText: row.bahan?.satuan,
                        border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
                      ),
                    ),
                  ),
                ],
              ),
              if (errorJumlah != null) ...[
                const SizedBox(height: 6),
                Text(
                  errorJumlah,
                  style: TextStyle(fontSize: 12, color: cs.error, fontWeight: FontWeight.w500),
                ),
              ],
              if (row.bahan != null && row.totalSatuanKecil > 0) ...[
                const SizedBox(height: 8),
                Container(
                  width: double.infinity,
                  padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 7),
                  decoration: BoxDecoration(
                    color: Theme.of(context).primaryColor.withValues(alpha: 0.06),
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: Text(
                    'Total keluar: ${formatQtyKemasan(kemasan: row.kemasan, eceran: row.eceran, satuan: row.bahan!.satuan)}'
                    ' (= ${formatAngka(row.totalSatuanKecil)} ${row.bahan!.satuan})',
                    style: TextStyle(
                      fontSize: 12,
                      fontWeight: FontWeight.w600,
                      color: Theme.of(context).primaryColor,
                    ),
                  ),
                ),
              ],
            ] else
              TextField(
                controller: row.eceranC,
                keyboardType: const TextInputType.numberWithOptions(decimal: true),
                onChanged: (_) => setState(() {}),
                decoration: InputDecoration(
                  labelText: 'Jumlah dikeluarkan (${row.bahan!.satuan})',
                  suffixText: row.bahan?.satuan,
                  errorText: errorJumlah,
                  errorMaxLines: 2,
                  border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
                ),
              ),
          ],
        ),
      ),
    );
  }
}
