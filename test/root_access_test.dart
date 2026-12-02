import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:root_access/root_access.dart';

void main() {
  const MethodChannel channel = MethodChannel('root_access');

  TestWidgetsFlutterBinding.ensureInitialized();

  final List<MethodCall> calls = <MethodCall>[];

  void mockHandler(Future<Object?>? Function(MethodCall call) handler) {
    calls.clear();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall call) {
      calls.add(call);
      return handler(call);
    });
  }

  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  for (final RootAccessStatus status in RootAccessStatus.values
      .where((RootAccessStatus s) => s != RootAccessStatus.unsupported)) {
    test('requestRoot maps "${status.name}"', () async {
      mockHandler((_) async => status.name);
      expect(await RootAccess.requestRoot(), status);
      expect(calls.single.method, 'requestRoot');
      expect(calls.single.arguments, <String, Object>{'timeoutMs': 0});
    });
  }

  test('requestRoot passes the timeout and maps unknown answers to denied',
      () async {
    mockHandler((_) async => 'somethingNew');
    expect(await RootAccess.requestRoot(timeout: const Duration(seconds: 5)),
        RootAccessStatus.denied);
    expect(calls.single.arguments, <String, Object>{'timeoutMs': 5000});
  });

  test('deprecated requestRootAccess is true only when granted', () async {
    mockHandler((_) async => 'granted');
    // ignore: deprecated_member_use_from_same_package
    expect(await RootAccess.requestRootAccess, isTrue);
    mockHandler((_) async => 'timedOut');
    // ignore: deprecated_member_use_from_same_package
    expect(await RootAccess.requestRootAccess, isFalse);
  });

  group('on platforms other than Android', () {
    setUp(() {
      debugDefaultTargetPlatformOverride = TargetPlatform.iOS;
      mockHandler((MethodCall call) async =>
          fail('native code must not be called, got ${call.method}'));
    });
    tearDown(() => debugDefaultTargetPlatformOverride = null);

    test('requestRoot is unsupported', () async {
      expect(await RootAccess.requestRoot(), RootAccessStatus.unsupported);
      // ignore: deprecated_member_use_from_same_package
      expect(await RootAccess.requestRootAccess, isFalse);
    });

    test('isRooted returns an unsupported, empty report', () async {
      final RootReport report = await RootAccess.isRooted();
      expect(report.platformSupported, isFalse);
      expect(report.hasAnySignal, isFalse);
    });

    test('command APIs throw ROOT_UNAVAILABLE', () async {
      final Matcher unavailable = throwsA(isA<PlatformException>().having(
          (PlatformException e) => e.code, 'code', 'ROOT_UNAVAILABLE'));
      await expectLater(RootAccess.runAsRoot('id'), unavailable);
      await expectLater(RootAccess.openSession(), unavailable);
      await expectLater(RootAccess.startAsRoot('id'), unavailable);
      expect(calls, isEmpty);
    });
  });

  test('runAsRoot returns stdout, stderr and exit code', () async {
    mockHandler((_) async => <String, Object>{
          'exitCode': 0,
          'stdout': 'uid=0(root)\n',
          'stderr': '',
        });

    final RootCommandResult result = await RootAccess.runAsRoot('id');

    expect(result.exitCode, 0);
    expect(result.success, isTrue);
    expect(result.stdout, 'uid=0(root)\n');
    expect(result.stderr, '');
    expect(calls.single.method, 'runAsRoot');
    expect(calls.single.arguments, <String, Object>{
      'command': 'id',
      'timeoutMs': 0,
      'maxOutputBytes': RootAccess.defaultMaxOutputBytes,
    });
    expect(result.truncated, isFalse);
  });

  test('runAsRoot passes the timeout in milliseconds', () async {
    mockHandler((_) async => <String, Object>{
          'exitCode': 1,
          'stdout': '',
          'stderr': 'Permission denied',
        });

    final RootCommandResult result = await RootAccess.runAsRoot(
      'ls /data',
      timeout: const Duration(seconds: 5),
    );

    expect(result.success, isFalse);
    expect(result.stderr, 'Permission denied');
    expect((calls.single.arguments as Map)['timeoutMs'], 5000);
  });

  test('runAsRoot surfaces platform errors', () async {
    mockHandler((_) async =>
        throw PlatformException(code: 'ROOT_UNAVAILABLE', message: 'no su'));

    expect(
      RootAccess.runAsRoot('id'),
      throwsA(isA<PlatformException>()
          .having((e) => e.code, 'code', 'ROOT_UNAVAILABLE')),
    );
  });
}
