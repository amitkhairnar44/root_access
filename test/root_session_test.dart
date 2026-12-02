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

  test('openSession, run and close pass the session id', () async {
    mockHandler((MethodCall call) async {
      switch (call.method) {
        case 'openSession':
          return 7;
        case 'sessionRun':
          return <String, Object>{
            'exitCode': 0,
            'stdout': '/data\n',
            'stderr': '',
            'truncated': false,
            'sessionClosed': false,
          };
      }
      return null;
    });

    final RootSession session = await RootAccess.openSession();
    final RootCommandResult result = await session.run(
      'cd /data && pwd',
      timeout: const Duration(seconds: 2),
      maxOutputBytes: 100,
    );
    expect(result.stdout, '/data\n');
    expect(session.isClosed, isFalse);
    await session.close();
    expect(session.isClosed, isTrue);

    expect(calls.map((MethodCall c) => c.method),
        <String>['openSession', 'sessionRun', 'closeSession']);
    expect(calls[1].arguments, <String, Object>{
      'sessionId': 7,
      'command': 'cd /data && pwd',
      'timeoutMs': 2000,
      'maxOutputBytes': 100,
    });
    expect(calls[2].arguments, <String, Object>{'sessionId': 7});
  });

  test('openSession surfaces ROOT_DENIED', () async {
    mockHandler((_) async =>
        throw PlatformException(code: 'ROOT_DENIED', message: 'denied'));
    expect(
      RootAccess.openSession(),
      throwsA(isA<PlatformException>()
          .having((PlatformException e) => e.code, 'code', 'ROOT_DENIED')),
    );
  });

  test('a command that ends the shell closes the session', () async {
    mockHandler((MethodCall call) async {
      if (call.method == 'openSession') return 1;
      return <String, Object>{
        'exitCode': 3,
        'stdout': '',
        'stderr': '',
        'sessionClosed': true,
      };
    });
    final RootSession session = await RootAccess.openSession();
    final RootCommandResult result = await session.run('exit 3');
    expect(result.exitCode, 3);
    expect(session.isClosed, isTrue);
    expect(
      session.run('id'),
      throwsA(isA<PlatformException>()
          .having((PlatformException e) => e.code, 'code', 'SESSION_CLOSED')),
    );
  });

  test('a timeout closes the session', () async {
    mockHandler((MethodCall call) async {
      if (call.method == 'openSession') return 1;
      throw PlatformException(code: 'TIMEOUT');
    });
    final RootSession session = await RootAccess.openSession();
    await expectLater(
      session.run('sleep 100', timeout: const Duration(seconds: 1)),
      throwsA(isA<PlatformException>()),
    );
    expect(session.isClosed, isTrue);
  });

  test('runAsRoot reports truncated output', () async {
    mockHandler((_) async => <String, Object>{
          'exitCode': 0,
          'stdout': '12345',
          'stderr': '',
          'truncated': true,
        });
    final RootCommandResult result =
        await RootAccess.runAsRoot('seq 1 100000', maxOutputBytes: 5);
    expect(result.truncated, isTrue);
    expect(
        (calls.single.arguments as Map<Object?, Object?>)['maxOutputBytes'], 5);
  });
}
