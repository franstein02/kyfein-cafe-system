import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:provider/provider.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:kyfein_frontend/core/services/thermal_print_service.dart';
import 'package:kyfein_frontend/core/theme/app_theme.dart';
import 'package:kyfein_frontend/features/auth/providers/auth_provider.dart';
import 'package:kyfein_frontend/features/dashboard/providers/dashboard_provider.dart';
import 'package:kyfein_frontend/features/pos/presentation/screens/qr_meja_screen.dart';
import 'package:kyfein_frontend/features/pos/presentation/screens/transaksi_screen.dart';
import 'package:kyfein_frontend/features/pos/presentation/widgets/bill_checker_preview_dialog.dart';
import 'package:kyfein_frontend/features/reporting/presentation/screens/pengeluaran_internal_screen.dart';
import 'package:kyfein_frontend/features/stok/presentation/screens/barang_keluar_screen.dart';
import 'package:kyfein_frontend/features/stok/presentation/screens/riwayat_barang_keluar_screen.dart';
import 'package:kyfein_frontend/features/stok/providers/stok_gudang_provider.dart';
import 'package:kyfein_frontend/features/stok/providers/stok_models.dart';

class _FakeAuthProvider extends AuthProvider {
  final String _role;
  _FakeAuthProvider({String role = 'admin'}) : _role = role;

  @override
  bool get isAuthenticated => true;
  @override
  String? get role => _role;
  @override
  String? get nama => _role == 'admin' ? 'Owner Kyfein' : 'Barista 1';
  @override
  String? get token => 'mock-jwt-token';
  @override
  Map<String, String> get authHeaders => const {
        'Content-Type': 'application/json',
        'Authorization': 'Bearer mock-jwt-token',
      };
}

class _FakeDashboardProvider extends DashboardProvider {
  @override
  bool get isOnDuty => true;
  @override
  ShiftAktif? get shiftAktif => ShiftAktif(
        id: 'jdw-1',
        shift: 'shift_1',
        areaKerja: 'bar',
        jamMulai: '08:00',
        jamSelesai: '16:00',
        opnameAwalSubmit: true,
        sudahAbsenMasuk: true,
      );
  @override
  Future<void> refresh() async {}
}

class _StubHttpOverrides extends HttpOverrides {
  @override
  HttpClient createHttpClient(SecurityContext? context) => _StubHttpClient();
}

class _StubHttpClient implements HttpClient {
  @override
  bool autoUncompress = true;
  @override
  Duration? connectionTimeout;
  @override
  Duration idleTimeout = const Duration(seconds: 15);
  @override
  int? maxConnectionsPerHost;
  @override
  String? userAgent;

  @override
  Future<HttpClientRequest> openUrl(String method, Uri url) async =>
      _StubHttpClientRequest(method, url);
  @override
  Future<HttpClientRequest> getUrl(Uri url) => openUrl('GET', url);
  @override
  Future<HttpClientRequest> postUrl(Uri url) => openUrl('POST', url);
  @override
  Future<HttpClientRequest> putUrl(Uri url) => openUrl('PUT', url);
  @override
  Future<HttpClientRequest> deleteUrl(Uri url) => openUrl('DELETE', url);
  @override
  void close({bool force = false}) {}
  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

class _StubHttpClientRequest implements HttpClientRequest {
  @override
  final String method;
  @override
  final Uri uri;
  final _headers = _StubHeaders();
  _StubHttpClientRequest(this.method, this.uri);

  @override
  HttpHeaders get headers => _headers;
  @override
  Encoding encoding = utf8;
  @override
  int contentLength = 0;
  @override
  void add(List<int> data) {}
  @override
  void write(Object? object) {}
  @override
  Future<HttpClientResponse> close() async {
    final p = uri.path;
    dynamic body = [];
    if (p.contains('/master/menu')) {
      body = [
        {
          'id': 'menu-1',
          'nama': 'Espresso Signature',
          'kode_menu': 'MNM01',
          'harga': 22000,
          'kategori_id': 'kat-bar',
          'status_aktif': true,
          'resep': [
            {'bahan_id': 'b-1', 'nama_bahan': 'Biji Kopi', 'satuan': 'gram', 'jumlah_terpakai': 18}
          ],
        },
      ];
    } else if (p.contains('/master/bahan')) {
      body = [
        {
          'id': 'b-1',
          'nama': 'Biji Kopi',
          'satuan': 'gram',
          'area': 'bar',
          'isi_per_kemasan': 1000,
          'harga_rata_rata': 150,
          'stok_minimum': 2,
        },
        {
          'id': 'b-2',
          'nama': 'Susu Fresh Milk',
          'satuan': 'ml',
          'area': 'bar',
          'isi_per_kemasan': 1000,
          'harga_rata_rata': 20,
          'stok_minimum': 2,
        },
      ];
    } else if (p.contains('/stok/stok-gudang')) {
      body = [
        {
          'id': 'sg-1',
          'bahan_id': 'b-1',
          'nama_bahan': 'Biji Kopi',
          'jumlah_kemasan_besar': 3,
          'jumlah_satuan_kecil': 500,
          'harga_rata_rata': 150,
          'updated_at': '2026-12-03T10:00:00',
          'bahan': {
            'id': 'b-1',
            'nama': 'Biji Kopi',
            'satuan': 'gram',
            'area': 'bar',
            'isi_per_kemasan': 1000,
            'harga_rata_rata': 150,
            'stok_minimum': 2,
          },
        },
      ];
    } else if (p.contains('/stok/barang-keluar')) {
      body = {
        'total_transaksi': 1,
        'total_item_keluar': 1,
        'total_nilai_keluar': 300000,
        'total_nilai_eksternal': 300000,
        'items': [
          {
            'id': 'bk-1',
            'titik_tujuan': 'eksternal',
            'tujuan_eksternal': 'Cafe Cabang Timur',
            'catatan': 'Kirim 2 kemasan kopi',
            'nilai_keluar': 300000,
            'karyawan_id': 'usr-1',
            'nama_karyawan': 'Owner Kyfein',
            'waktu': '2026-12-03T11:30:00',
            'details': [
              {
                'id': 'bkd-1',
                'bahan_id': 'b-1',
                'nama_bahan': 'Biji Kopi',
                'satuan': 'gram',
                'isi_per_kemasan': 1000,
                'jumlah_kemasan_besar': 2,
                'jumlah_satuan_kecil': 0,
                'jumlah': 2000,
                'harga_satuan': 150,
                'subtotal_nilai': 300000,
              }
            ],
          }
        ],
      };
    } else if (p.contains('/transaksi')) {
      body = [
        {
          'id': 'trx-1',
          'jadwal_shift_id': 'jdw-1',
          'kasir_id': 'usr-1',
          'nama_kasir': 'Owner Kyfein',
          'nomor_transaksi': 'TRX-20261203-001',
          'metode_bayar': 'debit',
          'total_harga': 57000,
          'status': 'selesai',
          'waktu_transaksi': '2026-12-03T12:00:00',
          'details': [
            {
              'id': 'd-1',
              'menu_id': 'menu-1',
              'nama_menu': 'Espresso Signature',
              'area_produksi': 'bar',
              'qty': 1,
              'harga_satuan': 22000,
              'subtotal': 22000,
              'status_item': 'selesai',
            },
            {
              'id': 'd-2',
              'menu_id': 'menu-2',
              'nama_menu': 'Nasi Goreng',
              'area_produksi': 'kitchen',
              'qty': 1,
              'harga_satuan': 35000,
              'subtotal': 35000,
              'status_item': 'selesai',
            },
          ],
        }
      ];
    } else if (p.contains('/pengeluaran-internal')) {
      if (method == 'POST') {
        body = {
          'id': 'pi-new',
          'pihak': 'owner',
          'tanggal': '2026-12-03',
          'waktu': '2026-12-03T14:00:00',
          'total_biaya': 5250,
          'nama_pencatat': 'Owner Kyfein',
          'items': [],
        };
      } else {
        body = [
          {
            'id': 'pi-1',
            'pihak': 'owner',
            'nama_penerima': 'Owner & Keluarga',
            'tanggal': '2026-12-03',
            'waktu': '2026-12-03T13:00:00',
            'total_biaya': 5250,
            'nama_pencatat': 'Owner Kyfein',
            'items': [
              {
                'id': 'pii-1',
                'tipe_item': 'menu_custom',
                'nama_item': 'Kopi Susu Racikan Owner',
                'area_produksi': 'bar',
                'qty': 1,
                'subtotal_biaya': 5250,
                'bahan_details': [
                  {'id': 'bd-1', 'bahan_id': 'b-1', 'nama_bahan': 'Biji Kopi', 'satuan': 'gram', 'jumlah_terpakai': 15},
                ],
              }
            ],
          }
        ];
      }
    }
    return _StubHttpClientResponse(utf8.encode(jsonEncode(body)), 200);
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

class _StubHeaders implements HttpHeaders {
  @override
  void set(String name, Object value, {bool preserveHeaderCase = false}) {}
  @override
  void add(String name, Object value, {bool preserveHeaderCase = false}) {}
  @override
  ContentType? contentType;
  @override
  dynamic noSuchMethod(Invocation invocation) => null;
}

class _StubHttpClientResponse extends Stream<List<int>> implements HttpClientResponse {
  final List<int> _bytes;
  @override
  final int statusCode;
  _StubHttpClientResponse(this._bytes, this.statusCode);
  @override
  int get contentLength => _bytes.length;
  @override
  HttpHeaders get headers => _StubHeaders();
  @override
  bool get isRedirect => false;
  @override
  bool get persistentConnection => false;
  @override
  String get reasonPhrase => 'OK';
  @override
  List<RedirectInfo> get redirects => const [];
  @override
  HttpClientResponseCompressionState get compressionState =>
      HttpClientResponseCompressionState.notCompressed;
  @override
  StreamSubscription<List<int>> listen(
    void Function(List<int> event)? onData, {
    Function? onError,
    void Function()? onDone,
    bool? cancelOnError,
  }) =>
      Stream<List<int>>.fromIterable([_bytes]).listen(
        onData,
        onError: onError,
        onDone: onDone,
        cancelOnError: cancelOnError,
      );
  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  setUpAll(() async {
    await initializeDateFormatting('id_ID', null);
    SharedPreferences.setMockInitialValues({'jwt_token': 'mock-jwt-token'});
    HttpOverrides.global = _StubHttpOverrides();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(
      const MethodChannel('plugins.it_nomads.com/flutter_secure_storage'),
      (call) async => call.method == 'read' ? 'mock-jwt-token' : null,
    );
  });

  tearDownAll(() {
    HttpOverrides.global = null;
  });

  test('ThermalPrintService builds valid 58mm/80mm Customer Bill, Kitchen Checker, and Table QR PDFs', () async {
    final sampleOrder = PrintableOrderData(
      nomorTransaksi: 'TRX-20261203-AB12CD',
      nomorMeja: '07',
      waktuTransaksi: DateTime(2026, 12, 3, 14, 30),
      namaKasir: 'Dila',
      metodeBayar: 'debit',
      subtotalHarga: 80000,
      diskon: 5000,
      totalHarga: 75000,
      uangDiterima: 75000,
      kembalian: 0,
      catatanPesanan: 'Sajikan bersamaan',
      items: const [
        PrintableOrderItem(
          namaMenu: 'Nasi Goreng Kyfein',
          qty: 2,
          hargaSatuan: 30000,
          subtotal: 60000,
          catatan: 'Pedas sedang, tanpa acar',
          areaProduksi: 'kitchen',
        ),
        PrintableOrderItem(
          namaMenu: 'Kopi Susu Aren',
          qty: 1,
          hargaSatuan: 20000,
          subtotal: 20000,
          catatan: 'Less sugar',
          areaProduksi: 'bar',
        ),
      ],
    );

    final bill58 = await ThermalPrintService.buildCustomerBillPdf(sampleOrder, paperWidthMm: 58);
    final bill80 = await ThermalPrintService.buildCustomerBillPdf(sampleOrder, paperWidthMm: 80);
    final checker58 = await ThermalPrintService.buildKitchenCheckerPdf(sampleOrder, paperWidthMm: 58, kitchenOnly: true);
    final qrPdf = await ThermalPrintService.buildTableQrPdf(
      tableUrls: const [
        MapEntry('01', 'http://10.57.128.177:8000/order?meja=01'),
        MapEntry('02', 'http://10.57.128.177:8000/order?meja=02'),
      ],
    );

    expect(utf8.decode(bill58.sublist(0, 5)), '%PDF-');
    expect(utf8.decode(bill80.sublist(0, 5)), '%PDF-');
    expect(utf8.decode(checker58.sublist(0, 5)), '%PDF-');
    expect(utf8.decode(qrPdf.sublist(0, 5)), '%PDF-');
  });

  testWidgets('BillCheckerPreviewDialog displays Customer Bill & Kitchen Checker on 360x800 without overflow', (tester) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });

    final order = PrintableOrderData(
      nomorTransaksi: 'TRX-20261203-XY99',
      nomorMeja: '05',
      waktuTransaksi: DateTime(2026, 12, 3, 15, 10),
      namaKasir: 'Dila',
      metodeBayar: 'debit',
      subtotalHarga: 60000,
      diskon: 5000,
      totalHarga: 55000,
      catatanPesanan: 'Cepat ya',
      items: const [
        PrintableOrderItem(
          namaMenu: 'Mie Goreng Spesial',
          qty: 2,
          hargaSatuan: 30000,
          subtotal: 60000,
          catatan: 'Pedas mantap',
          areaProduksi: 'kitchen',
        ),
      ],
    );

    await tester.pumpWidget(
      MaterialApp(
        theme: AppTheme.lightTheme,
        home: Scaffold(body: BillCheckerPreviewDialog(data: order, initialTab: 0)),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('BILL CUSTOMER'), findsOneWidget);
    expect(find.text('Kartu Debit (EDC)'), findsOneWidget);
    expect(find.text('Meja 05'), findsOneWidget);

    await tester.tap(find.text('Checker Kitchen'));
    await tester.pumpAndSettle();

    expect(find.text('MEJA 05'), findsOneWidget);
    expect(find.text('Mie Goreng Spesial'), findsOneWidget);
    expect(find.text('NOTE: Pedas mantap'), findsOneWidget);
    expect(find.text('NOTE PESANAN: Cepat ya'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('QrMejaScreen renders static QR cards per table cleanly on 360x800', (tester) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });

    await tester.pumpWidget(
      MaterialApp(
        theme: AppTheme.lightTheme,
        home: const QrMejaScreen(),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('QR Statis Pemesanan Customer per Meja'), findsOneWidget);
    expect(find.text('Meja 01'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('BarangKeluarScreen supports Eksternal destination with target cafe input on 360x800', (tester) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });

    final auth = _FakeAuthProvider(role: 'admin');
    final stokProv = StokGudangProvider(auth: auth);
    await stokProv.loadData();

    await tester.pumpWidget(
      MultiProvider(
        providers: [
          ChangeNotifierProvider<AuthProvider>.value(value: auth),
          ChangeNotifierProvider<StokGudangProvider>.value(value: stokProv),
        ],
        child: MaterialApp(
          theme: AppTheme.lightTheme,
          home: const BarangKeluarScreen(titikAwal: TitikStok.eksternal),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Nama Tujuan Eksternal (Wajib)'), findsOneWidget);
    expect(find.text('Jumlah Kemasan'), findsOneWidget);
    expect(find.text('+ Eceran (Opsional)'), findsOneWidget);
    expect(find.text('Catat Barang Keluar Eksternal'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('RiwayatBarangKeluarScreen renders outgoing audit log with packaging labels on 360x800', (tester) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });

    final auth = _FakeAuthProvider(role: 'admin');
    final stokProv = StokGudangProvider(auth: auth);

    await tester.pumpWidget(
      MultiProvider(
        providers: [
          ChangeNotifierProvider<AuthProvider>.value(value: auth),
          ChangeNotifierProvider<StokGudangProvider>.value(value: stokProv),
        ],
        child: MaterialApp(
          theme: AppTheme.lightTheme,
          home: const RiwayatBarangKeluarScreen(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Riwayat Barang Keluar Gudang (Audit)'), findsOneWidget);
    expect(find.textContaining('2 kemasan'), findsOneWidget);
    expect(find.textContaining('EKSTERNAL · CAFE CABANG TIMUR'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('TransaksiScreen shows separate cards for Minuman, Makanan, Cash, QRIS, and Debit on 360x800', (tester) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });

    final auth = _FakeAuthProvider(role: 'admin');
    await tester.pumpWidget(
      MultiProvider(
        providers: [
          ChangeNotifierProvider<AuthProvider>.value(value: auth),
          ChangeNotifierProvider<DashboardProvider>(create: (_) => _FakeDashboardProvider()),
        ],
        child: MaterialApp(
          theme: AppTheme.lightTheme,
          home: const TransaksiScreen(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Minuman Terjual'), findsOneWidget);
    expect(find.text('Makanan Terjual'), findsOneWidget);
    expect(find.text('Tunai (Cash)'), findsOneWidget);
    expect(find.text('QRIS Statis'), findsOneWidget);
    expect(find.text('Kartu Debit (EDC)'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('PengeluaranInternalScreen renders solid Menu Custom button and inline builder without crash on 360x800', (tester) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });

    final auth = _FakeAuthProvider(role: 'admin');

    await tester.pumpWidget(
      MultiProvider(
        providers: [
          ChangeNotifierProvider<AuthProvider>.value(value: auth),
          ChangeNotifierProvider<DashboardProvider>(create: (_) => _FakeDashboardProvider()),
        ],
        child: MaterialApp(
          theme: AppTheme.lightTheme,
          home: const PengeluaranInternalScreen(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Catat Konsumsi Internal (Tim / Owner / Keluarga)'), findsOneWidget);
    expect(find.textContaining('Kopi Susu Racikan Owner'), findsOneWidget);

    await tester.tap(find.text('Menu Custom'));
    await tester.pumpAndSettle();

    expect(find.text('Menu Custom (BOM Sementara)'), findsOneWidget);
    expect(find.text('Komposisi Bahan & Takaran (per 1 porsi)'), findsOneWidget);

    // Tutup kembali inline builder harus bebas dari crash _dependents.isEmpty
    await tester.tap(find.text('Batal'));
    await tester.pumpAndSettle();
    expect(find.text('Menu Custom (BOM Sementara)'), findsNothing);
    expect(tester.takeException(), isNull);
  });
}
