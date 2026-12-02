// Runs the plugin on a real device or emulator:
//
//   cd example && flutter test integration_test
//
// The tests pass on rooted and unrooted devices alike; they check that every
// call completes with a well-formed answer. CI runs them on an AOSP emulator,
// passing --dart-define=EXPECT_AOSP_EMULATOR=true to also check what that
// image is known to have: emulator props, and an su that apps can't use
// (it is only for the shell and root users).
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:integration_test/integration_test.dart';
import 'package:root_access/root_access.dart';

const bool expectAospEmulator = bool.fromEnvironment('EXPECT_AOSP_EMULATOR');

void main() {
  IntegrationTestWidgetsFlutterBinding.ensureInitialized();

  testWidgets('isRooted returns a report without prompting', (_) async {
    final RootReport report = await RootAccess.isRooted();
    // ignore: avoid_print
    print(report);
    if (expectAospEmulator) {
      expect(report.emulator, isTrue);
      expect(report.debuggable, isTrue);
      expect(report.isHooked, isFalse);
    }
  });

  testWidgets('requestRoot answers with a status', (_) async {
    final RootAccessStatus status =
        await RootAccess.requestRoot(timeout: const Duration(seconds: 30));
    // ignore: avoid_print
    print('requestRoot: $status');
    expect(status, isNot(RootAccessStatus.unsupported));
    if (expectAospEmulator) {
      expect(
          status, anyOf(RootAccessStatus.denied, RootAccessStatus.notRooted));
    }
  });

  testWidgets('runAsRoot completes with a result or ROOT_UNAVAILABLE',
      (_) async {
    try {
      final RootCommandResult result = await RootAccess.runAsRoot(
        'id',
        timeout: const Duration(seconds: 30),
      );
      // ignore: avoid_print
      print(result);
      if (result.success) {
        expect(result.stdout, contains('uid=0'));
      }
      if (expectAospEmulator) {
        expect(result.success, isFalse);
      }
    } on PlatformException catch (e) {
      expect(e.code, 'ROOT_UNAVAILABLE');
    }
  });

  testWidgets('openSession is granted or refused cleanly', (_) async {
    try {
      final RootSession session =
          await RootAccess.openSession(timeout: const Duration(seconds: 30));
      final RootCommandResult result = await session.run('id -u');
      expect(result.stdout.trim(), '0');
      await session.close();
      expect(expectAospEmulator, isFalse);
    } on PlatformException catch (e) {
      expect(e.code, anyOf('ROOT_DENIED', 'ROOT_UNAVAILABLE', 'TIMEOUT'));
    }
  });

  testWidgets('startAsRoot reports an exit code', (_) async {
    try {
      final RootProcess process = await RootAccess.startAsRoot('echo hello');
      final List<String> out = await process.stdout.toList();
      final int exitCode =
          await process.exitCode.timeout(const Duration(seconds: 30));
      if (exitCode == 0) {
        expect(out, <String>['hello']);
      }
      if (expectAospEmulator) {
        expect(exitCode, isNot(0));
      }
    } on PlatformException catch (e) {
      expect(e.code, 'ROOT_UNAVAILABLE');
    }
  });
}
