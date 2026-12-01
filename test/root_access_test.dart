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
}
