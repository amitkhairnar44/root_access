import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:root_access/root_access.dart';

void main() {
  const MethodChannel channel = MethodChannel('root_access');

  TestWidgetsFlutterBinding.ensureInitialized();

  void mockReport(Map<String, Object>? report) {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall call) async {
      expect(call.method, 'isRooted');
      return report;
    });
  }

  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  test('clean device is not rooted', () async {
    mockReport(const RootReport().toMap());
    final RootReport report = await RootAccess.isRooted();
    expect(report.isRooted, isFalse);
    expect(report.hasAnySignal, isFalse);
    expect(report.suBinaries, isEmpty);
    expect(report.rootManagerApps, isEmpty);
  });

  test('su binary marks the device as rooted', () async {
    mockReport(<String, Object>{
      'suBinaries': <String>['/system/xbin/su'],
      'rootManagerApps': <String>[],
      'testKeys': false,
      'debuggable': false,
      'insecure': false,
      'systemWritable': false,
    });
    final RootReport report = await RootAccess.isRooted();
    expect(report.isRooted, isTrue);
    expect(report.suBinaries, <String>['/system/xbin/su']);
  });

  test('root manager app marks the device as rooted', () async {
    mockReport(<String, Object>{
      'rootManagerApps': <String>['me.weishu.kernelsu'],
    });
    final RootReport report = await RootAccess.isRooted();
    expect(report.isRooted, isTrue);
    expect(report.rootManagerApps, <String>['me.weishu.kernelsu']);
  });

  test('writable system marks the device as rooted', () async {
    mockReport(<String, Object>{'systemWritable': true});
    expect((await RootAccess.isRooted()).isRooted, isTrue);
  });

  test('weak signals alone are reported but not counted as root', () async {
    mockReport(<String, Object>{
      'testKeys': true,
      'debuggable': true,
      'insecure': true,
    });
    final RootReport report = await RootAccess.isRooted();
    expect(report.isRooted, isFalse);
    expect(report.hasAnySignal, isTrue);
    expect(report.testKeys, isTrue);
    expect(report.debuggable, isTrue);
    expect(report.insecure, isTrue);
  });

  test('null reply gives an empty report', () async {
    mockReport(null);
    final RootReport report = await RootAccess.isRooted();
    expect(report.isRooted, isFalse);
  });

  test('toMap round-trips through fromMap', () {
    const RootReport original = RootReport(
      suBinaries: <String>['/sbin/su'],
      rootManagerApps: <String>['com.topjohnwu.magisk'],
      testKeys: true,
      systemWritable: true,
    );
    final RootReport copy = RootReport.fromMap(original.toMap());
    expect(copy.toMap(), original.toMap());
  });
}
