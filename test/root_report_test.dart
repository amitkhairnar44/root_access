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

  test('root mounts mark the device as rooted', () async {
    mockReport(<String, Object>{
      'rootMounts': <String>['magisk on /system/bin'],
    });
    final RootReport report = await RootAccess.isRooted();
    expect(report.isRooted, isTrue);
    expect(report.rootMounts, <String>['magisk on /system/bin']);
  });

  test('hooking frameworks set isHooked but not isRooted', () async {
    mockReport(<String, Object>{
      'hookFrameworks': <String>['Frida'],
    });
    final RootReport report = await RootAccess.isRooted();
    expect(report.isRooted, isFalse);
    expect(report.isHooked, isTrue);
    expect(report.hasAnySignal, isTrue);
  });

  test('bootloader and SELinux are weak signals', () async {
    mockReport(<String, Object>{
      'bootloaderUnlocked': true,
      'selinuxPermissive': true,
    });
    final RootReport report = await RootAccess.isRooted();
    expect(report.isRooted, isFalse);
    expect(report.hasAnySignal, isTrue);
    expect(report.bootloaderUnlocked, isTrue);
    expect(report.selinuxPermissive, isTrue);
  });

  test('emulator alone is not a signal', () async {
    mockReport(<String, Object>{'emulator': true});
    final RootReport report = await RootAccess.isRooted();
    expect(report.emulator, isTrue);
    expect(report.hasAnySignal, isFalse);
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
      rootMounts: <String>['KSU on /system'],
      hookFrameworks: <String>['LSPosed'],
      testKeys: true,
      systemWritable: true,
      bootloaderUnlocked: true,
      selinuxPermissive: true,
      emulator: true,
    );
    final RootReport copy = RootReport.fromMap(original.toMap());
    expect(copy.toMap(), original.toMap());
  });
}
