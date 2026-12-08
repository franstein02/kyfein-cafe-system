import 'dart:async';
import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import '../../../core/constants/api_endpoints.dart';
import '../../auth/providers/auth_provider.dart';

class KategoriMenu {
  final String id;
  final String nama;
  final String areaProduksi;

  KategoriMenu({
    required this.id,
    required this.nama,
    this.areaProduksi = 'bar',
  });

  factory KategoriMenu.fromJson(Map<String, dynamic> json) => KategoriMenu(
        id: json['id'].toString(),
        nama: json['nama'] ?? '',
        areaProduksi: (json['area_produksi'] ?? 'bar').toString(),
      );
}

class MenuResepItem {
  final String bahanId;
  final String namaBahan;
  final String satuan;
  final double jumlahTerpakai;

  MenuResepItem({
    required this.bahanId,
    required this.namaBahan,
    required this.satuan,
    required this.jumlahTerpakai,
  });

  factory MenuResepItem.fromJson(Map<String, dynamic> json) => MenuResepItem(
        bahanId: (json['bahan_id'] ?? '').toString(),
        namaBahan: json['nama_bahan'] ?? '',
        satuan: json['satuan'] ?? '',
        jumlahTerpakai: double.tryParse(json['jumlah_terpakai']?.toString() ?? '0') ?? 0.0,
      );
}

class MenuItem {
  final String id;
  final String nama;
  final double harga;
  final String? foto;
  final String? fotoUrl;
  final String kategoriId;
  final List<MenuResepItem> resep;

  MenuItem({
    required this.id,
    required this.nama,
    required this.harga,
    this.foto,
    this.fotoUrl,
    required this.kategoriId,
    this.resep = const [],
  });

  String? get resolvedFotoUrl {
    if (fotoUrl != null && fotoUrl!.isNotEmpty) return fotoUrl;
    if (foto == null || foto!.isEmpty) return null;
    return foto!.startsWith('http') ? foto! : '${ApiConfig.baseUrl}/foto/$foto';
  }

  factory MenuItem.fromJson(Map<String, dynamic> json) => MenuItem(
        id: json['id'].toString(),
        nama: json['nama'] ?? '',
        harga: double.tryParse(json['harga']?.toString() ?? '0') ?? 0.0,
        foto: json['foto_id'],
        fotoUrl: json['foto_url'],
        kategoriId: json['kategori_id']?.toString() ?? '',
        resep: (json['resep'] as List?)
                ?.map((e) => MenuResepItem.fromJson(e))
                .toList() ??
            [],
      );
}

class PesananMejaItemModel {
  final String id;
  final String menuId;
  final String namaMenu;
  final String areaProduksi;
  final int qty;
  final double hargaSatuan;
  final String? catatan;
  final double subtotal;

  PesananMejaItemModel({
    required this.id,
    required this.menuId,
    required this.namaMenu,
    required this.areaProduksi,
    required this.qty,
    required this.hargaSatuan,
    this.catatan,
    required this.subtotal,
  });

  factory PesananMejaItemModel.fromJson(Map<String, dynamic> j) => PesananMejaItemModel(
        id: (j['id'] ?? '').toString(),
        menuId: (j['menu_id'] ?? '').toString(),
        namaMenu: (j['nama_menu'] ?? 'Menu').toString(),
        areaProduksi: (j['area_produksi'] ?? '').toString(),
        qty: int.tryParse((j['qty'] ?? 1).toString()) ?? 1,
        hargaSatuan: double.tryParse((j['harga_satuan'] ?? 0).toString()) ?? 0,
        catatan: j['catatan']?.toString(),
        subtotal: double.tryParse((j['subtotal'] ?? 0).toString()) ?? 0,
      );
}

class PesananMejaModel {
  final String id;
  final String nomorPesanan;
  final String nomorMeja;
  final String? namaCustomer;
  final String? catatan;
  final double totalHarga;
  final String status;
  final DateTime waktuPesan;
  final List<PesananMejaItemModel> details;

  PesananMejaModel({
    required this.id,
    required this.nomorPesanan,
    required this.nomorMeja,
    this.namaCustomer,
    this.catatan,
    required this.totalHarga,
    required this.status,
    required this.waktuPesan,
    required this.details,
  });

  int get totalQty => details.fold(0, (s, d) => s + d.qty);

  factory PesananMejaModel.fromJson(Map<String, dynamic> j) => PesananMejaModel(
        id: (j['id'] ?? '').toString(),
        nomorPesanan: (j['nomor_pesanan'] ?? '-').toString(),
        nomorMeja: (j['nomor_meja'] ?? '-').toString(),
        namaCustomer: j['nama_customer']?.toString(),
        catatan: j['catatan']?.toString(),
        totalHarga: double.tryParse((j['total_harga'] ?? 0).toString()) ?? 0,
        status: (j['status'] ?? 'menunggu_bayar').toString(),
        waktuPesan: DateTime.tryParse((j['waktu_pesan'] ?? '').toString()) ?? DateTime.now(),
        details: ((j['details'] as List?) ?? const [])
            .map((e) => PesananMejaItemModel.fromJson(e as Map<String, dynamic>))
            .toList(),
      );
}

class CartItem {
  final MenuItem menuItem;
  int qty;
  String catatan;

  String? suhu; // 'Hot', 'Ice'
  String? sugarLevel; // 'No Sugar', 'Less Sugar', 'Normal Sugar'
  String? beansType; // 'Robusta', 'Arabica'

  bool extraShot; // true/false (+4000)
  bool extraSyrup; // true/false (+4000)
  bool oatMilk; // true/false

  String? levelPedas; // 'Pedas', 'Sedang', 'Tidak Pedas'
  bool tambahNasi; // true/false (+5000)
  bool extraTelur; // true/false (+4000)
  bool extraSambal; // true/false (+2000)

  CartItem({
    required this.menuItem,
    this.qty = 1,
    this.catatan = '',
    this.suhu,
    this.sugarLevel,
    this.beansType,
    this.extraShot = false,
    this.extraSyrup = false,
    this.oatMilk = false,
    this.levelPedas,
    this.tambahNasi = false,
    this.extraTelur = false,
    this.extraSambal = false,
  });

  double get subtotal {
    double itemPrice = menuItem.harga;
    if (extraShot) itemPrice += 4000;
    if (extraSyrup) itemPrice += 4000;
    if (tambahNasi) itemPrice += 5000;
    if (extraTelur) itemPrice += 4000;
    if (extraSambal) itemPrice += 2000;
    return itemPrice * qty;
  }

  String get getCombinedCatatan {
    List<String> parts = [];
    if (suhu != null) parts.add(suhu!);
    if (sugarLevel != null) parts.add(sugarLevel!);
    if (beansType != null) parts.add(beansType!);
    if (extraShot) parts.add('Extra Shot (+4000)');
    if (extraSyrup) parts.add('Extra Syrup (+4000)');
    if (oatMilk) parts.add('Oat Milk');
    if (levelPedas != null) parts.add(levelPedas!);
    if (tambahNasi) parts.add('Tambah Nasi (+5000)');
    if (extraTelur) parts.add('Extra Telur (+4000)');
    if (extraSambal) parts.add('Extra Sambal (+2000)');

    if (catatan.isNotEmpty) {
      parts.add(catatan);
    }

    return parts.join(', ');
  }

  /// Parse catatan dari QR Self-Order agar opsi & harga add-on langsung tersinkron di POS Kasir.
  factory CartItem.fromIncomingCatatan({
    required MenuItem menuItem,
    required int qty,
    String? rawCatatan,
  }) {
    String? suhu;
    String? sugarLevel;
    String? beansType;
    String? levelPedas;
    bool extraShot = false;
    bool extraSyrup = false;
    bool oatMilk = false;
    bool tambahNasi = false;
    bool extraTelur = false;
    bool extraSambal = false;
    final remaining = <String>[];

    for (final rawToken in (rawCatatan ?? '').split(',')) {
      final token = rawToken.trim();
      if (token.isEmpty) continue;
      final low = token.toLowerCase();
      if (low == 'hot') {
        suhu = 'Hot';
      } else if (low == 'ice') {
        suhu = 'Ice';
      } else if (low == 'no sugar') {
        sugarLevel = 'No Sugar';
      } else if (low == 'less sugar') {
        sugarLevel = 'Less Sugar';
      } else if (low == 'normal sugar') {
        sugarLevel = 'Normal Sugar';
      } else if (low == 'robusta') {
        beansType = 'Robusta';
      } else if (low == 'arabica') {
        beansType = 'Arabica';
      } else if (low == 'tidak pedas') {
        levelPedas = 'Tidak Pedas';
      } else if (low == 'sedang') {
        levelPedas = 'Sedang';
      } else if (low == 'pedas') {
        levelPedas = 'Pedas';
      } else if (low.contains('extra shot')) {
        extraShot = true;
      } else if (low.contains('extra syrup')) {
        extraSyrup = true;
      } else if (low.contains('oat milk')) {
        oatMilk = true;
      } else if (low.contains('tambah nasi')) {
        tambahNasi = true;
      } else if (low.contains('extra telur')) {
        extraTelur = true;
      } else if (low.contains('extra sambal')) {
        extraSambal = true;
      } else {
        remaining.add(token);
      }
    }

    return CartItem(
      menuItem: menuItem,
      qty: qty,
      catatan: remaining.join(', '),
      suhu: suhu,
      sugarLevel: sugarLevel,
      beansType: beansType,
      extraShot: extraShot,
      extraSyrup: extraSyrup,
      oatMilk: oatMilk,
      levelPedas: levelPedas,
      tambahNasi: tambahNasi,
      extraTelur: extraTelur,
      extraSambal: extraSambal,
    );
  }
}

class TransaksiRecord {
  final String id;
  final String nomorTransaksi;
  final String? nomorMeja;
  final double total;
  final double diskon;
  final String metodeBayar;
  final String status;
  final String waktu;

  TransaksiRecord({
    required this.id,
    required this.nomorTransaksi,
    this.nomorMeja,
    required this.total,
    this.diskon = 0,
    required this.metodeBayar,
    required this.status,
    required this.waktu,
  });

  factory TransaksiRecord.fromJson(Map<String, dynamic> json) =>
      TransaksiRecord(
        id: json['id'].toString(),
        nomorTransaksi: json['nomor_transaksi'] ?? '',
        nomorMeja: json['nomor_meja']?.toString(),
        total: double.tryParse(json['total_harga']?.toString() ?? '0') ?? 0.0,
        diskon: double.tryParse(json['diskon']?.toString() ?? '0') ?? 0.0,
        metodeBayar: json['metode_bayar'] ?? '',
        status: json['status'] ?? '',
        waktu: json['waktu_transaksi'] ?? '',
      );
}

class PosProvider with ChangeNotifier {
  AuthProvider? _auth;

  // Catalog
  List<KategoriMenu> _kategori = [];
  List<MenuItem> _menu = [];
  String? _selectedKategoriId;
  String _searchQuery = '';
  bool _isLoadingMenu = false;

  // Cart & Order Metadata
  final List<CartItem> _cart = [];
  String _nomorMeja = '';
  String _catatanPesanan = '';
  double _diskon = 0.0;
  String? _activePesananMejaId;
  String? _activeNomorPesananMeja;

  // Incoming Table Orders from Customer Static QR
  List<PesananMejaModel> _pesananMejaList = [];
  bool _isLoadingPesananMeja = false;

  // Riwayat
  List<TransaksiRecord> _riwayat = [];
  bool _shiftDitutup = false;
  bool _isLoadingRiwayat = false;

  // Submit
  bool _isSubmitting = false;
  String? _lastError;

  // Getters
  bool get isLoadingMenu => _isLoadingMenu;
  bool get isLoadingRiwayat => _isLoadingRiwayat;
  bool get isLoadingPesananMeja => _isLoadingPesananMeja;
  bool get isSubmitting => _isSubmitting;
  String? get lastError => _lastError;
  bool get shiftDitutup => _shiftDitutup;

  List<KategoriMenu> get kategori => _kategori;
  String? get selectedKategoriId => _selectedKategoriId;
  List<MenuItem> get allMenu => _menu;
  List<MenuItem> get menu {
    var filtered = _menu;
    if (_selectedKategoriId != null) {
      filtered = filtered.where((m) => m.kategoriId == _selectedKategoriId).toList();
    }
    if (_searchQuery.isNotEmpty) {
      final query = _searchQuery.toLowerCase();
      filtered = filtered.where((m) => m.nama.toLowerCase().contains(query)).toList();
    }
    return filtered;
  }

  List<CartItem> get cart => _cart;
  List<TransaksiRecord> get riwayat => _riwayat;
  List<PesananMejaModel> get pesananMejaList => _pesananMejaList;

  String get nomorMeja => _nomorMeja;
  String get catatanPesanan => _catatanPesanan;
  double get diskon => _diskon;
  String? get activePesananMejaId => _activePesananMejaId;
  String? get activeNomorPesananMeja => _activeNomorPesananMeja;

  double get cartSubtotal => _cart.fold(0, (sum, item) => sum + item.subtotal);
  double get effectiveDiskon => _diskon.clamp(0.0, cartSubtotal);
  double get cartTotal => (cartSubtotal - effectiveDiskon).clamp(0.0, double.infinity);
  int get cartItemCount => _cart.fold(0, (sum, item) => sum + item.qty);

  int qtyInCart(String menuId) {
    final idx = _cart.indexWhere((c) => c.menuItem.id == menuId);
    return idx == -1 ? 0 : _cart[idx].qty;
  }

  void setNomorMeja(String value) {
    _nomorMeja = value;
    notifyListeners();
  }

  void setCatatanPesanan(String value) {
    _catatanPesanan = value;
    notifyListeners();
  }

  void setDiskon(double value) {
    _diskon = value < 0 ? 0.0 : value;
    notifyListeners();
  }

  void selectPesananMeja(PesananMejaModel order) {
    _cart.clear();
    for (final d in order.details) {
      final matched = _menu.cast<MenuItem?>().firstWhere(
            (m) => m?.id == d.menuId,
            orElse: () => null,
          );
      final menuObj = matched ??
          MenuItem(
            id: d.menuId,
            nama: d.namaMenu,
            harga: d.hargaSatuan,
            kategoriId: '',
          );
      _cart.add(
        CartItem.fromIncomingCatatan(
          menuItem: menuObj,
          qty: d.qty,
          rawCatatan: d.catatan,
        ),
      );
    }
    _nomorMeja = order.nomorMeja;
    _catatanPesanan = order.catatan ?? '';
    _activePesananMejaId = order.id;
    _activeNomorPesananMeja = order.nomorPesanan;
    _diskon = 0.0;
    notifyListeners();
  }

  void clearActivePesananMeja() {
    _activePesananMejaId = null;
    _activeNomorPesananMeja = null;
    notifyListeners();
  }

  void updateAuth(AuthProvider auth) {
    final wasAuthenticated = _auth?.isAuthenticated ?? false;
    _auth = auth;
    if (auth.isAuthenticated && !wasAuthenticated) {
      loadAll();
    } else if (!auth.isAuthenticated) {
      _clearAll();
    }
  }

  void _clearAll() {
    _kategori = [];
    _menu = [];
    _cart.clear();
    _riwayat = [];
    _pesananMejaList = [];
    _nomorMeja = '';
    _catatanPesanan = '';
    _diskon = 0.0;
    _activePesananMejaId = null;
    _activeNomorPesananMeja = null;
    notifyListeners();
  }

  Future<void> loadAll() async {
    await Future.wait([
      _loadKategori(),
      _loadMenu(),
      _loadRiwayat(),
      loadPesananMeja(),
    ]);
  }

  Future<void> loadPesananMeja({bool silent = false}) async {
    if (_auth == null) return;
    if (!silent) {
      _isLoadingPesananMeja = true;
      notifyListeners();
    }
    try {
      final resp = await http
          .get(
            Uri.parse('${ApiEndpoints.pesananMeja}?status=menunggu_bayar'),
            headers: _auth!.authHeaders,
          )
          .timeout(const Duration(seconds: 8));
      if (resp.statusCode == 200) {
        final list = jsonDecode(resp.body) as List;
        _pesananMejaList = list
            .map((e) => PesananMejaModel.fromJson(e as Map<String, dynamic>))
            .toList();
      }
    } catch (_) {
    } finally {
      if (!silent) _isLoadingPesananMeja = false;
      notifyListeners();
    }
  }

  Future<bool> cancelPesananMeja(String pesananId) async {
    if (_auth == null) return false;
    try {
      final resp = await http
          .put(
            Uri.parse(ApiEndpoints.cancelPesananMeja(pesananId)),
            headers: _auth!.authHeaders,
          )
          .timeout(const Duration(seconds: 8));
      if (resp.statusCode == 200) {
        if (_activePesananMejaId == pesananId) {
          clearCart();
        }
        await loadPesananMeja(silent: true);
        return true;
      }
    } catch (_) {}
    return false;
  }

  Future<void> _loadKategori() async {
    if (_auth == null) return;
    try {
      final resp = await http.get(
        Uri.parse(ApiEndpoints.kategoriMenu),
        headers: _auth!.authHeaders,
      ).timeout(const Duration(seconds: 8));
      if (resp.statusCode == 200) {
        final list = jsonDecode(resp.body) as List;
        _kategori = list
            .where((e) => e['status_aktif'] == true || e['status_aktif'] == 1)
            .map((e) => KategoriMenu.fromJson(e))
            .toList();
        notifyListeners();
      }
    } catch (_) {}
  }

  Future<void> _loadMenu() async {
    if (_auth == null) return;
    _isLoadingMenu = true;
    notifyListeners();
    try {
      final resp = await http.get(
        Uri.parse(ApiEndpoints.menu),
        headers: _auth!.authHeaders,
      ).timeout(const Duration(seconds: 8));
      if (resp.statusCode == 200) {
        final list = jsonDecode(resp.body) as List;
        _menu = list
            .where((e) => e['status_aktif'] == true || e['status_aktif'] == 1)
            .map((e) => MenuItem.fromJson(e))
            .toList();
      }
    } catch (_) {} finally {
      _isLoadingMenu = false;
      notifyListeners();
    }
  }

  Future<void> _loadRiwayat() async {
    if (_auth == null) return;
    _isLoadingRiwayat = true;
    notifyListeners();
    try {
      final resp = await http.get(
        Uri.parse(ApiEndpoints.transaksi),
        headers: _auth!.authHeaders,
      ).timeout(const Duration(seconds: 8));
      if (resp.statusCode == 200) {
        final data = jsonDecode(resp.body);
        final list = data is List ? data : (data['items'] ?? []) as List;
        _riwayat = list.map((e) => TransaksiRecord.fromJson(e)).toList();
        _shiftDitutup = data is Map && data['shift_ditutup'] == true;
      }
    } catch (_) {} finally {
      _isLoadingRiwayat = false;
      notifyListeners();
    }
  }

  void selectKategori(String? id) {
    _selectedKategoriId = id;
    notifyListeners();
  }

  void setSearchQuery(String query) {
    _searchQuery = query;
    notifyListeners();
  }

  void addToCart(MenuItem item) {
    final idx = _cart.indexWhere((c) => c.menuItem.id == item.id);
    if (idx == -1) {
      _cart.add(CartItem(menuItem: item));
    } else {
      _cart[idx].qty++;
    }
    notifyListeners();
  }

  void decreaseQty(String menuId) {
    final idx = _cart.indexWhere((c) => c.menuItem.id == menuId);
    if (idx == -1) return;
    if (_cart[idx].qty <= 1) {
      _cart.removeAt(idx);
    } else {
      _cart[idx].qty--;
    }
    notifyListeners();
  }

  void removeFromCart(String menuId) {
    _cart.removeWhere((c) => c.menuItem.id == menuId);
    notifyListeners();
  }

  void updateCatatan(String menuId, String catatan) {
    final idx = _cart.indexWhere((c) => c.menuItem.id == menuId);
    if (idx != -1) {
      _cart[idx].catatan = catatan;
      notifyListeners();
    }
  }

  void updateVarianMinuman(
    String menuId, {
    String? suhu,
    String? sugarLevel,
    String? beansType,
    bool? extraShot,
    bool? extraSyrup,
    bool? oatMilk,
  }) {
    final idx = _cart.indexWhere((c) => c.menuItem.id == menuId);
    if (idx != -1) {
      if (suhu != null) _cart[idx].suhu = suhu;
      if (sugarLevel != null) _cart[idx].sugarLevel = sugarLevel;
      if (beansType != null) _cart[idx].beansType = beansType;
      if (extraShot != null) _cart[idx].extraShot = extraShot;
      if (extraSyrup != null) _cart[idx].extraSyrup = extraSyrup;
      if (oatMilk != null) _cart[idx].oatMilk = oatMilk;
      notifyListeners();
    }
  }

  void updateVarianMakanan(
    String menuId, {
    String? levelPedas,
    bool? tambahNasi,
    bool? extraTelur,
    bool? extraSambal,
  }) {
    final idx = _cart.indexWhere((c) => c.menuItem.id == menuId);
    if (idx != -1) {
      if (levelPedas != null) _cart[idx].levelPedas = levelPedas;
      if (tambahNasi != null) _cart[idx].tambahNasi = tambahNasi;
      if (extraTelur != null) _cart[idx].extraTelur = extraTelur;
      if (extraSambal != null) _cart[idx].extraSambal = extraSambal;
      notifyListeners();
    }
  }

  void clearCart() {
    _cart.clear();
    _nomorMeja = '';
    _catatanPesanan = '';
    _diskon = 0.0;
    _activePesananMejaId = null;
    _activeNomorPesananMeja = null;
    notifyListeners();
  }

  Future<Map<String, dynamic>?> submitTransaksi({
    required String metodeBayar, // 'cash' | 'qris' | 'debit'
    required double uangDiterima,
    double? diskonOverride,
    String? nomorMejaOverride,
    String? catatanPesananOverride,
    String? fotoBuktiQris,
  }) async {
    if (_auth == null || _cart.isEmpty) return null;
    _isSubmitting = true;
    _lastError = null;
    notifyListeners();

    try {
      final appliedDiskon = (diskonOverride ?? effectiveDiskon).clamp(0.0, cartSubtotal);
      final appliedTotal = (cartSubtotal - appliedDiskon).clamp(0.0, double.infinity);
      final appliedMeja = (nomorMejaOverride ?? _nomorMeja).trim();
      final appliedNote = (catatanPesananOverride ?? _catatanPesanan).trim();

      final details = _cart
          .map((c) => {
                'menu_id': c.menuItem.id,
                'qty': c.qty,
                'catatan': c.getCombinedCatatan.isNotEmpty ? c.getCombinedCatatan : null,
              })
          .toList();

      final body = <String, dynamic>{
        'metode_bayar': metodeBayar,
        'diskon': appliedDiskon,
        'uang_diterima': uangDiterima,
        if (appliedMeja.isNotEmpty) 'nomor_meja': appliedMeja,
        if (appliedNote.isNotEmpty) 'catatan_pesanan': appliedNote,
        if (_activePesananMejaId != null) 'pesanan_meja_id': _activePesananMejaId,
        if (fotoBuktiQris != null) 'foto_bukti_qris_id': fotoBuktiQris,
        'details': details,
      };

      final resp = await http.post(
        Uri.parse(ApiEndpoints.transaksi),
        headers: _auth!.authHeaders,
        body: jsonEncode(body),
      ).timeout(const Duration(seconds: 12));

      if (resp.statusCode == 200 || resp.statusCode == 201) {
        final data = jsonDecode(resp.body) as Map<String, dynamic>;
        // Pastikan nilai subtotal/total tetap tersedia pada respons UI
        data['total_harga'] ??= appliedTotal;
        clearCart();
        await Future.wait([_loadRiwayat(), loadPesananMeja(silent: true)]);
        return data;
      } else {
        String msg = 'Gagal menyimpan transaksi (${resp.statusCode})';
        try {
          final errData = jsonDecode(resp.body);
          if (errData['detail'] != null) {
            msg = errData['detail'].toString();
          }
        } catch (_) {}
        _lastError = msg;
        notifyListeners();
        return null;
      }
    } catch (e) {
      _lastError = 'Tidak bisa terhubung ke server';
      notifyListeners();
      return null;
    } finally {
      _isSubmitting = false;
      notifyListeners();
    }
  }

  Future<bool> batalkanTransaksi(String id) async {
    if (_auth == null || _shiftDitutup) return false;
    try {
      final resp = await http.post(
        Uri.parse(ApiEndpoints.voidTransaksi(id)),
        headers: _auth!.authHeaders,
      ).timeout(const Duration(seconds: 8));
      if (resp.statusCode == 200) {
        await _loadRiwayat();
        return true;
      }
    } catch (_) {}
    return false;
  }
}
