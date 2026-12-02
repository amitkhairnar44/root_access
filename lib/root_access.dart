import 'dart:async';

import 'package:flutter/services.dart';

import 'src/channel.dart';
import 'src/root_command_result.dart';
import 'src/root_process.dart';
import 'src/root_report.dart';
import 'src/root_session.dart';

export 'src/root_command_result.dart';
export 'src/root_process.dart' show RootProcess;
export 'src/root_report.dart';
export 'src/root_session.dart';

/// Provides a way to request root access.
class RootAccess {
  /// Channel used to communicate with native code.
  static const MethodChannel _channel = rootAccessChannel;

  /// The default `maxOutputBytes` for [runAsRoot] and [RootSession.run]:
  /// 1 MiB of stdout and 1 MiB of stderr.
  static const int defaultMaxOutputBytes = 1024 * 1024;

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
  /// Only the first [maxOutputBytes] bytes of stdout and of stderr are kept,
  /// so a command that prints a lot can't run the app out of memory. Pass `0`
  /// to keep everything. [RootCommandResult.truncated] says whether output
  /// was cut. For output you want to process as it arrives, use
  /// [startAsRoot].
  ///
  /// Each call starts a new `su`. To run many commands, [openSession] is
  /// faster and keeps state such as the working directory between commands.
  ///
  /// Throws a [PlatformException] with code `ROOT_UNAVAILABLE` when `su`
  /// cannot be started, which usually means the device is not rooted.
  /// When root access is denied, the result has a non-zero [RootCommandResult.exitCode].
  static Future<RootCommandResult> runAsRoot(
    String command, {
    Duration? timeout,
    int maxOutputBytes = defaultMaxOutputBytes,
  }) async {
    final Map<Object?, Object?>? result =
        await _channel.invokeMapMethod<Object?, Object?>('runAsRoot', {
      'command': command,
      'timeoutMs': timeout?.inMilliseconds ?? 0,
      'maxOutputBytes': maxOutputBytes,
    });
    if (result == null) {
      throw PlatformException(
        code: 'NO_RESULT',
        message: 'runAsRoot returned no result',
      );
    }
    return RootCommandResult.fromMap(result);
  }

  /// Opens a [RootSession]: one root shell that runs many commands.
  ///
  /// This is where the superuser prompt appears. The session checks that it
  /// really runs as root before it is returned; [timeout] (30 seconds by
  /// default) limits how long that check, including the prompt, may take.
  ///
  /// Throws a [PlatformException] with code:
  /// * `ROOT_UNAVAILABLE` when `su` can't be started (the device isn't rooted),
  /// * `ROOT_DENIED` when the user or the root manager refused access,
  /// * `TIMEOUT` when there was no answer in time.
  static Future<RootSession> openSession({Duration? timeout}) {
    return RootSession.open(timeout: timeout);
  }

  /// Starts [command] as root and streams its output line by line while it
  /// runs. Useful for long-running commands such as `logcat`.
  ///
  /// The returned [RootProcess] gives [RootProcess.stdout],
  /// [RootProcess.stderr] and [RootProcess.exitCode], and can be stopped with
  /// [RootProcess.kill]. Output is not limited in size, so consume the streams
  /// as it arrives.
  ///
  /// Throws a [PlatformException] with code `ROOT_UNAVAILABLE` when `su`
  /// cannot be started. When root access is denied, the process exits with a
  /// non-zero code.
  static Future<RootProcess> startAsRoot(String command) {
    return RootProcess.start(command);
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
