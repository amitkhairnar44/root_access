import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:root_access/root_access.dart';

void main() {
  const MethodChannel channel = MethodChannel('root_access');

  TestWidgetsFlutterBinding.ensureInitialized();

  void mockResult(Object? value) {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
      expect(methodCall.method, 'isAccessGiven');
      return value;
    });
  }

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

  test('requestRootAccess returns false when access is denied', () async {
    mockResult(false);
    expect(await RootAccess.requestRootAccess, false);
  });

  test('requestRootAccess returns true when access is granted', () async {
    mockResult(true);
    expect(await RootAccess.requestRootAccess, true);
  });

  test('requestRootAccess treats a null reply as false', () async {
    mockResult(null);
    expect(await RootAccess.requestRootAccess, false);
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
