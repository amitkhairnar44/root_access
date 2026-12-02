import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:root_access/root_access.dart';

void main() {
  const MethodChannel channel = MethodChannel('root_access');
  const StandardMethodCodec codec = StandardMethodCodec();
  TestWidgetsFlutterBinding.ensureInitialized();

  final List<MethodCall> calls = <MethodCall>[];

  setUp(() {
    calls.clear();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall call) async {
      calls.add(call);
      return null;
    });
  });

  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  /// Sends a call from "Android" to the Dart side of the channel.
  Future<void> fromNative(String method, Object arguments) async {
    await TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .handlePlatformMessage(
      'root_access',
      codec.encodeMethodCall(MethodCall(method, arguments)),
      (_) {},
    );
  }

  test('streams stdout and stderr lines, then the exit code', () async {
    final RootProcess process = await RootAccess.startAsRoot('logcat -d');
    final int id =
        (calls.single.arguments as Map<Object?, Object?>)['processId']! as int;
    expect(calls.single.method, 'startProcess');
    expect((calls.single.arguments as Map<Object?, Object?>)['command'],
        'logcat -d');

    final Future<List<String>> out = process.stdout.toList();
    final Future<List<String>> err = process.stderr.toList();

    await fromNative('processOutput', <String, Object>{
      'processId': id,
      'stream': 'stdout',
      'lines': <String>['one', 'two'],
    });
    await fromNative('processOutput', <String, Object>{
      'processId': id,
      'stream': 'stderr',
      'lines': <String>['warning'],
    });
    await fromNative('processExit', <String, Object>{
      'processId': id,
      'exitCode': 0,
    });

    expect(await out, <String>['one', 'two']);
    expect(await err, <String>['warning']);
    expect(await process.exitCode, 0);
  });

  test('kill sends the process id', () async {
    final RootProcess process = await RootAccess.startAsRoot('sleep 100');
    final int id =
        (calls.single.arguments as Map<Object?, Object?>)['processId']! as int;
    await process.kill();
    expect(calls.last.method, 'killProcess');
    expect(calls.last.arguments, <String, Object>{'processId': id});
  });

  test('each process gets its own id', () async {
    await RootAccess.startAsRoot('a');
    await RootAccess.startAsRoot('b');
    final Set<Object?> ids = calls
        .map((MethodCall c) =>
            (c.arguments as Map<Object?, Object?>)['processId'])
        .toSet();
    expect(ids.length, 2);
  });

  test('start errors are passed on', () async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall call) async {
      throw PlatformException(code: 'ROOT_UNAVAILABLE');
    });
    expect(
      RootAccess.startAsRoot('id'),
      throwsA(isA<PlatformException>().having(
          (PlatformException e) => e.code, 'code', 'ROOT_UNAVAILABLE')),
    );
  });
}
