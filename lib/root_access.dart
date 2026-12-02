import 'dart:async';

import 'package:flutter/services.dart';

import 'src/root_report.dart';

export 'src/root_report.dart';

/// Output of a command run with [RootAccess.runAsRoot].
class RootCommandResult {
  /// Creates a result. Mainly useful in tests.
  const RootCommandResult({
    required this.exitCode,
    required this.stdout,
    required this.stderr,
  });

  /// Exit code of the root shell. `0` means the command succeeded.
  ///
  /// When the user denies root access, `su` exits with a non-zero code
  /// (usually `1`) and the command does not run.
  final int exitCode;

  /// Everything the command wrote to standard output.
  final String stdout;

  /// Everything the command wrote to standard error.
  final String stderr;

  /// Whether [exitCode] is `0`.
  bool get success => exitCode == 0;

  @override
  String toString() =>
      'RootCommandResult(exitCode: $exitCode, stdout: $stdout, stderr: $stderr)';
}

/// Provides a way to request root access.
class RootAccess {
  /// Channel used to communicate with native code.
  static const MethodChannel _channel = MethodChannel('root_access');

  /// Triggers app to request root access
  ///
  /// If device is not rooted then this will return `false`.
  /// Else it will open installed superuser or similar app's pop up asking for Permission.
  static Future<bool> get requestRootAccess async {
    final bool? access = await _channel.invokeMethod<bool>('isAccessGiven');
    return access ?? false;
  }

  /// Runs [command] in a root shell (`su`) and returns its output.
  ///
  /// The command runs on a background thread, so this never blocks the UI.
  /// It is passed to the shell as-is, so pipes, `&&` and redirects work.
  /// The first call may show the superuser app's permission prompt.
  ///
  /// If [timeout] is given and the command takes longer, the root shell is
  /// killed and a [PlatformException] with code `TIMEOUT` is thrown.
  ///
  /// Throws a [PlatformException] with code `ROOT_UNAVAILABLE` when `su`
  /// cannot be started, which usually means the device is not rooted.
  /// When root access is denied, the result has a non-zero [RootCommandResult.exitCode].
  static Future<RootCommandResult> runAsRoot(
    String command, {
    Duration? timeout,
  }) async {
    final Map<Object?, Object?>? result =
        await _channel.invokeMapMethod<Object?, Object?>('runAsRoot', {
      'command': command,
      'timeoutMs': timeout?.inMilliseconds ?? 0,
    });
    if (result == null) {
      throw PlatformException(
        code: 'NO_RESULT',
        message: 'runAsRoot returned no result',
      );
    }
    return RootCommandResult(
      exitCode: result['exitCode'] as int,
      stdout: result['stdout'] as String? ?? '',
      stderr: result['stderr'] as String? ?? '',
    );
  }

  /// Checks the device for signs of root without showing a superuser prompt.
  ///
  /// Unlike [requestRootAccess], this never runs `su`. It looks for `su`
  /// binaries, root manager apps (Magisk, KernelSU, APatch, SuperSU and
  /// others), mounts made by root solutions, a writable system partition,
  /// hooking frameworks (Frida, Xposed/LSPosed, Zygisk, Riru) loaded into the
  /// app, an unlocked bootloader, permissive SELinux, a test-keys build,
  /// `ro.debuggable` and `ro.secure`, and returns what it found as a
  /// [RootReport].
  ///
  /// Use [RootReport.isRooted] for a yes/no answer. A determined user can hide
  /// root from every one of these checks, so treat a clean report as "no
  /// root found", not as proof.
  static Future<RootReport> isRooted() async {
    final Map<dynamic, dynamic>? result =
        await _channel.invokeMethod<Map<dynamic, dynamic>>('isRooted');
    return RootReport.fromMap(result ?? const <String, Object>{});
  }
}
