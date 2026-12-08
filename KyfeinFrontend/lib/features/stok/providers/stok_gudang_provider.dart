import 'package:kyfein_frontend/core/network/firebase_http_adapter.dart';
import 'dart:convert';
import 'package:flutter/material.dart';
import '../../../core/constants/api_endpoints.dart';
import '../../auth/providers/auth_provider.dart';
import 'stok_models.dart';

/// Shared helper untuk mengambil Rekap Barang Masuk & Harga dari GET /stok/barang-masuk.
Future<BarangMasukRekapResponse?> fetchBarangMasukRekap({
  required Map<String, String> headers,
  String? tanggalMulai,
  String? tanggalSelesai,
  String? area,
  String? bahanId,
}) async {
  final qp = <String, String>{};
  if (tanggalMulai != null && tanggalMulai.isNotEmpty) {
    qp['tanggal_mulai'] = tanggalMulai;
  }
  if (tanggalSelesai != null && tanggalSelesai.isNotEmpty) {
    qp['tanggal_selesai'] = tanggalSelesai;
  }
  if (area != null && area.isNotEmpty && area != 'semua') {
    qp['area'] = area;
  }
  if (bahanId != null && bahanId.isNotEmpty) {
    qp['bahan_id'] = bahanId;
  }
  final uri = Uri.parse(ApiEndpoints.barangMasuk).replace(
    queryParameters: qp.isEmpty ? null : qp,
  );
  final res =
      await http.get(uri, headers: headers).timeout(const Duration(seconds: 10));
  if (res.statusCode == 200) {
    final decoded = json.decode(res.body);
    if (decoded is Map<String, dynamic>) {
      return BarangMasukRekapResponse.fromJson(decoded);
    }
  }
  return null;
}

/// Shared helper untuk mengambil Riwayat Barang Keluar dari GET /stok/barang-keluar.
Future<BarangKeluarRekapResponse?> fetchBarangKeluarRekap({
  required Map<String, String> headers,
  String? tanggalMulai,
  String? tanggalSelesai,
  String? titikTujuan,
}) async {
  final qp = <String, String>{};
  if (tanggalMulai != null && tanggalMulai.isNotEmpty) {
    qp['tanggal_mulai'] = tanggalMulai;
  }
  if (tanggalSelesai != null && tanggalSelesai.isNotEmpty) {
    qp['tanggal_selesai'] = tanggalSelesai;
  }
  if (titikTujuan != null && titikTujuan.isNotEmpty && titikTujuan != 'semua') {
    qp['titik_tujuan'] = titikTujuan;
  }
  final uri = Uri.parse(ApiEndpoints.barangKeluar).replace(
    queryParameters: qp.isEmpty ? null : qp,
  );
  final res =
      await http.get(uri, headers: headers).timeout(const Duration(seconds: 10));
  if (res.statusCode == 200) {
    final decoded = json.decode(res.body);
    if (decoded is Map<String, dynamic>) {
      return BarangKeluarRekapResponse.fromJson(decoded);
    }
  }
  return null;
}

/// Provider Stok Gudang (terhubung langsung ke API backend).
class StokGudangProvider with ChangeNotifier {
  static const bool useMock = false;

  final AuthProvider? _auth;
  StokGudangProvider({AuthProvider? auth}) : _auth = auth;

  List<StokGudang> _semua = [];
  BarangMasukRekapResponse? _rekapMasuk;
  BarangKeluarRekapResponse? _rekapKeluar;
  bool _isLoading = false;
  bool _isLoadingRekap = false;
  bool _isLoadingRekapKeluar = false;
  bool _isSubmitting = false;
  String _errorMessage = '';
  String _query = '';
  String _areaFilter = 'semua'; // 'semua' | 'bar' | 'kitchen'
  bool _hanyaMenipis = false;

  bool get isLoading => _isLoading;
  bool get isLoadingRekap => _isLoadingRekap;
  bool get isLoadingRekapKeluar => _isLoadingRekapKeluar;
  bool get isSubmitting => _isSubmitting;
  String get errorMessage => _errorMessage;
  String get areaFilter => _areaFilter;
  bool get hanyaMenipis => _hanyaMenipis;
  BarangMasukRekapResponse? get rekapMasuk => _rekapMasuk;
  BarangKeluarRekapResponse? get rekapKeluar => _rekapKeluar;
  int get jumlahMenipis => _semua.where((s) => s.menipis).length;
  bool get hasPricingData => _semua.any((s) => s.hasPricing);
  double get totalNilaiGudang => items.fold(
      0.0, (sum, s) => sum + (s.hasPricing ? s.effectiveNilaiPersediaan : 0.0));
  int get jumlahBahanDenganBom =>
      items.where((s) => s.bomPemakaian.isNotEmpty).length;

  /// Daftar bahan untuk dropdown form (diambil dari baris stok_gudang, 1 baris per bahan).
  List<Bahan> get daftarBahan => _semua.map((s) => s.bahan).toList();

  /// Hanya Admin & Owner yang boleh input Barang Masuk (lihat bagian 4 rencana).
  bool get bolehInputBarangMasuk {
    final role = _auth?.role?.toLowerCase();
    return role == 'admin' || role == 'owner';
  }

  // ignore: unused_element
  Map<String, String> get _headers => {
    'Content-Type': 'application/json',
    if (_auth?.token != null) 'Authorization': 'Bearer ${_auth!.token}',
  };

  List<StokGudang> get items {
    return _semua.where((s) {
      final cocokNama = s.bahan.nama.toLowerCase().contains(_query.toLowerCase());
      final cocokArea = _areaFilter == 'semua' ||
          s.bahan.area == _areaFilter ||
          s.bahan.area == 'semua';
      final cocokFilter = !_hanyaMenipis || s.menipis;
      return cocokNama && cocokArea && cocokFilter;
    }).toList();
  }

  Future<void> loadData() async {
    _isLoading = true;
    _errorMessage = '';
    notifyListeners();
    try {
      _semua = await _fetchStokGudang();
    } catch (e) {
      _errorMessage = 'Gagal memuat stok gudang. Tarik layar ke bawah untuk coba lagi.';
    } finally {
      _isLoading = false;
      notifyListeners();
    }
  }

  Future<void> loadRekapMasuk({
    String? tanggalMulai,
    String? tanggalSelesai,
    String? area,
  }) async {
    _isLoadingRekap = true;
    notifyListeners();
    try {
      if (useMock) {
        await Future.delayed(const Duration(milliseconds: 250));
        _rekapMasuk = const BarangMasukRekapResponse(
          totalTransaksi: 0,
          totalItemMasuk: 0,
          totalNilaiPembelian: 0,
          items: [],
        );
      } else {
        _rekapMasuk = await fetchBarangMasukRekap(
          headers: _headers,
          tanggalMulai: tanggalMulai,
          tanggalSelesai: tanggalSelesai,
          area: area,
        );
      }
    } catch (_) {
      // Keep previous data or empty state cleanly
    } finally {
      _isLoadingRekap = false;
      notifyListeners();
    }
  }

  Future<void> loadRekapKeluar({
    String? tanggalMulai,
    String? tanggalSelesai,
    String? titikTujuan,
  }) async {
    _isLoadingRekapKeluar = true;
    notifyListeners();
    try {
      if (useMock) {
        await Future.delayed(const Duration(milliseconds: 250));
        _rekapKeluar = const BarangKeluarRekapResponse(
          totalTransaksi: 0,
          totalItemKeluar: 0,
          totalNilaiKeluar: 0,
          totalNilaiEksternal: 0,
          items: [],
        );
      } else {
        _rekapKeluar = await fetchBarangKeluarRekap(
          headers: _headers,
          tanggalMulai: tanggalMulai,
          tanggalSelesai: tanggalSelesai,
          titikTujuan: titikTujuan,
        );
      }
    } catch (_) {
      // Keep previous data or empty state cleanly
    } finally {
      _isLoadingRekapKeluar = false;
      notifyListeners();
    }
  }

  void setQuery(String value) {
    _query = value;
    notifyListeners();
  }

  void setAreaFilter(String area) {
    if (_areaFilter == area) return;
    _areaFilter = area;
    notifyListeners();
  }

  void toggleMenipis(bool value) {
    _hanyaMenipis = value;
    notifyListeners();
  }

  /// Submit Barang Masuk. Return true kalau berhasil.
  Future<bool> submitBarangMasuk({
    required List<BarangMasukItem> items,
    String? keterangan,
  }) async {
    _isSubmitting = true;
    notifyListeners();
    try {
      final ok = await _postBarangMasuk(items, keterangan);
      if (ok) await loadData();
      return ok;
    } catch (e) {
      return false;
    } finally {
      _isSubmitting = false;
      notifyListeners();
    }
  }

  /// Cari stok gudang 1 bahan (untuk validasi "tidak boleh melebihi stok" di form).
  StokGudang? stokUntuk(String bahanId) {
    for (final s in _semua) {
      if (s.bahan.id == bahanId) return s;
    }
    return null;
  }

  /// Submit Barang Keluar (gudang -> bar/kitchen/eksternal).
  Future<bool> submitBarangKeluar({
    required TitikStok titik,
    required List<BarangKeluarItem> items,
    String? tujuanEksternal,
    String? catatan,
  }) async {
    _isSubmitting = true;
    _errorMessage = '';
    notifyListeners();
    try {
      final ok = await _postBarangKeluar(
        titik,
        items,
        tujuanEksternal: tujuanEksternal,
        catatan: catatan,
      );
      if (ok) await loadData();
      return ok;
    } catch (e) {
      _errorMessage = 'Tidak dapat terhubung ke server: $e';
      return false;
    } finally {
      _isSubmitting = false;
      notifyListeners();
    }
  }

  /// Update / Edit stok gudang langsung (jumlah kemasan besar, eceran, isi per kemasan, stok minimum).
  Future<bool> updateStokGudang({
    required String bahanId,
    required int jumlahKemasanBesar,
    required double jumlahSatuanKecil,
    double? stokMinimum,
    double? isiPerKemasan,
  }) async {
    _isSubmitting = true;
    _errorMessage = '';
    notifyListeners();

    try {
      if (useMock) {
        await Future.delayed(const Duration(milliseconds: 300));
        final idx = _semua.indexWhere((s) => s.bahan.id == bahanId);
        if (idx >= 0) {
          final cur = _semua[idx];
          final updatedBahan = cur.bahan.copyWith(
            stokMinimum: stokMinimum ?? cur.bahan.stokMinimum,
            isiPerKemasan: isiPerKemasan ?? cur.bahan.isiPerKemasan,
          );
          _semua[idx] = StokGudang(
            bahan: updatedBahan,
            jumlahKemasanBesar: jumlahKemasanBesar,
            jumlahSatuanKecil: jumlahSatuanKecil,
          );
          notifyListeners();
        }
        return true;
      }

      final uri = Uri.parse(ApiEndpoints.updateStokGudang(bahanId));
      final res = await FirebaseHttpAdapter.put(
        uri,
        headers: _headers,
        body: json.encode({
          'jumlah_kemasan_besar': jumlahKemasanBesar,
          'jumlah_satuan_kecil': jumlahSatuanKecil,
          if (stokMinimum != null) 'stok_minimum': stokMinimum,
          if (isiPerKemasan != null) 'isi_per_kemasan': isiPerKemasan,
        }),
      );

      if (res.statusCode == 200 || res.statusCode == 201) {
        final Map<String, dynamic> data = json.decode(res.body);
        final updated = StokGudang.fromJson(data);
        final idx = _semua.indexWhere((s) => s.bahan.id == bahanId);
        if (idx >= 0) {
          _semua[idx] = updated;
        } else {
          _semua.insert(0, updated);
        }
        notifyListeners();
        return true;
      } else {
        _errorMessage = 'Gagal menyimpan perubahan: ${res.statusCode}';
        return false;
      }
    } catch (e) {
      _errorMessage = 'Terjadi kesalahan: $e';
      return false;
    } finally {
      _isSubmitting = false;
      notifyListeners();
    }
  }

  // ===========================================================================
  // TITIK SAMBUNG BACKEND (3 fungsi di bawah). Sisanya tidak perlu diubah.
  // Tambahkan dulu endpoint-nya di core/constants/api_endpoints.dart, mis.:
  //   static const stokGudang   = '$baseUrl/stok/gudang';
  //   static const barangMasuk  = '$baseUrl/stok/barang-masuk';
  //   static const barangKeluar = '$baseUrl/stok/barang-keluar';
  //
  // _fetchStokGudang (real):
  //   final res = await FirebaseHttpAdapter.get(Uri.parse(ApiEndpoints.stokGudang), headers: _headers);
  //   if (res.statusCode != 200) throw Exception('Gagal memuat stok gudang');
  //   return (json.decode(res.body) as List).map((e) => StokGudang.fromJson(e)).toList();
  //
  // _postBarangMasuk (real):
  //   final res = await FirebaseHttpAdapter.post(Uri.parse(ApiEndpoints.barangMasuk),
  //     headers: _headers,
  //     body: json.encode({
  //       'keterangan': keterangan,
  //       'detail': items.map((e) => e.toJson()).toList(),
  //     }));
  //   return res.statusCode == 200 || res.statusCode == 201;
  //
  // _postBarangKeluar (real): karyawan_id sebaiknya diambil backend dari token.
  //   final res = await FirebaseHttpAdapter.post(Uri.parse(ApiEndpoints.barangKeluar),
  //     headers: _headers,
  //     body: json.encode({
  //       'titik_tujuan': titik.apiValue,
  //       'detail': items.map((e) => e.toJson()).toList(),
  //     }));
  //   return res.statusCode == 200 || res.statusCode == 201;
  // ===========================================================================

  // --- Mock ---------------------------------------------------------------
  final List<StokGudang> _mockData = const [
    StokGudang(
        bahan: Bahan(id: '1', nama: 'UHT Full Cream 1L', satuan: 'pcs', isiPerKemasan: 12, stokMinimum: 12),
        jumlahKemasanBesar: 2,
        jumlahSatuanKecil: 5),
    StokGudang(
        bahan: Bahan(id: '2', nama: 'Kopi Bubuk Arabika', satuan: 'gram', isiPerKemasan: 1000, stokMinimum: 2000),
        jumlahKemasanBesar: 1,
        jumlahSatuanKecil: 350),
    StokGudang(
        bahan: Bahan(id: '3', nama: 'Gula Pasir', satuan: 'gram', isiPerKemasan: 1000, stokMinimum: 3000),
        jumlahKemasanBesar: 4,
        jumlahSatuanKecil: 0),
    StokGudang(
        bahan: Bahan(id: '4', nama: 'Sirup Vanilla', satuan: 'ml', isiPerKemasan: 750, stokMinimum: 750),
        jumlahKemasanBesar: 0,
        jumlahSatuanKecil: 400),
    StokGudang(
        bahan: Bahan(id: '5', nama: 'Cup Plastik 16oz', satuan: 'pcs', isiPerKemasan: 50, stokMinimum: 100),
        jumlahKemasanBesar: 3,
        jumlahSatuanKecil: 20),
  ];

  Future<List<StokGudang>> _fetchStokGudang() async {
    if (useMock) {
      await Future.delayed(const Duration(milliseconds: 500));
      return List.of(_mockData);
    }
    final res = await FirebaseHttpAdapter.get(Uri.parse(ApiEndpoints.stokGudang), headers: _headers);
    if (res.statusCode != 200) {
      throw Exception('Gagal memuat stok gudang: ${res.statusCode}');
    }
    final List data = json.decode(res.body);
    return data.map((e) => StokGudang.fromJson(e)).toList();
  }

  Future<bool> _postBarangMasuk(List<BarangMasukItem> items, String? keterangan) async {
    if (useMock) {
      await Future.delayed(const Duration(milliseconds: 700));
      return true;
    }
    final res = await FirebaseHttpAdapter.post(
      Uri.parse(ApiEndpoints.barangMasuk),
      headers: _headers,
      body: json.encode({
        'catatan': keterangan,
        'items': items.map((e) => e.toJson()).toList(),
      }),
    );
    return res.statusCode == 200 || res.statusCode == 201;
  }

  Future<bool> _postBarangKeluar(
    TitikStok titik,
    List<BarangKeluarItem> items, {
    String? tujuanEksternal,
    String? catatan,
  }) async {
    if (useMock) {
      await Future.delayed(const Duration(milliseconds: 700));
      return true;
    }
    final res = await FirebaseHttpAdapter.post(
      Uri.parse(ApiEndpoints.barangKeluar),
      headers: _headers,
      body: json.encode({
        'titik_tujuan': titik.apiValue,
        if (titik == TitikStok.eksternal &&
            tujuanEksternal != null &&
            tujuanEksternal.trim().isNotEmpty)
          'tujuan_eksternal': tujuanEksternal.trim(),
        if (catatan != null && catatan.trim().isNotEmpty)
          'catatan': catatan.trim(),
        'items': items.map((e) => e.toJson()).toList(),
      }),
    );
    if (res.statusCode == 200 || res.statusCode == 201) {
      _errorMessage = '';
      return true;
    }
    try {
      final err = json.decode(res.body);
      _errorMessage = err['detail']?.toString() ?? 'Gagal menyimpan barang keluar (${res.statusCode})';
    } catch (_) {
      _errorMessage = 'Gagal menyimpan barang keluar (${res.statusCode})';
    }
    return false;
  }
}