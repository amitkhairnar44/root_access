import 'dart:async';

import 'package:flutter/services.dart';

import 'src/channel.dart';
import 'src/root_access_status.dart';
import 'src/root_command_result.dart';
import 'src/root_process.dart';
import 'src/root_report.dart';
import 'src/root_session.dart';

export 'src/root_access_status.dart';
export 'src/root_command_result.dart';
export 'src/root_process.dart' show RootProcess;
export 'src/root_report.dart';
export 'src/root_session.dart';

/// Entry point of the plugin: request root, check for root without a prompt,
/// and run commands as root.
///
/// Everything here is Android only. On other platforms [requestRoot] returns
/// [RootAccessStatus.unsupported], [isRooted] returns a report with
/// [RootReport.platformSupported] set to false, and the command APIs throw a
/// [PlatformException] with code `ROOT_UNAVAILABLE`, so no call ever fails
/// with a `MissingPluginException`.
class RootAccess {
  /// Channel used to communicate with native code.
  static const MethodChannel _channel = rootAccessChannel;

  /// The default `maxOutputBytes` for [runAsRoot] and [RootSession.run]:
  /// 1 MiB of stdout and 1 MiB of stderr.
  static const int defaultMaxOutputBytes = 1024 * 1024;

  /// Asks for root access and says how it went.
  ///
  /// On a rooted device this shows the superuser app's prompt (Magisk,
  /// KernelSU, APatch and so on) unless the app was already allowed or
  /// denied. [timeout], 30 seconds by default, limits how long to wait for
  /// the user's answer.
  ///
  /// Returns [RootAccessStatus.unsupported] without doing anything on
  /// platforms other than Android. Never throws.
  ///
  /// To check for root without a prompt, use [isRooted].
  static Future<RootAccessStatus> requestRoot({Duration? timeout}) async {
    if (!rootAccessSupported) return RootAccessStatus.unsupported;
    final String? status = await _channel.invokeMethod<String>(
      'requestRoot',
      <String, Object>{'timeoutMs': timeout?.inMilliseconds ?? 0},
    );
    return RootAccessStatus.fromName(status);
  }

  /// Asks for root access and returns whether it was granted.
  ///
  /// Use [requestRoot] instead, which also says why access was not granted.
  @Deprecated('Use requestRoot(), which says why access was not granted. '
      'This getter will be removed in 3.0.0.')
  static Future<bool> get requestRootAccess async =>
      await requestRoot() == RootAccessStatus.granted;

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
  /// cannot be started, which usually means the device is not rooted, and on
  /// platforms other than Android.
  /// When root access is denied, the result has a non-zero [RootCommandResult.exitCode].
  static Future<RootCommandResult> runAsRoot(
    String command, {
    Duration? timeout,
    int maxOutputBytes = defaultMaxOutputBytes,
  }) async {
    throwIfUnsupported();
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
  /// * `ROOT_UNAVAILABLE` when `su` can't be started (the device isn't rooted)
  ///   or this isn't Android,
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
  /// cannot be started or this isn't Android. When root access is denied, the process exits with a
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
  ///
  /// On platforms other than Android no checks run, and the report has
  /// [RootReport.platformSupported] set to false.
  static Future<RootReport> isRooted() async {
    if (!rootAccessSupported) return const RootReport.unsupported();
    final Map<dynamic, dynamic>? result =
        await _channel.invokeMethod<Map<dynamic, dynamic>>('isRooted');
    return RootReport.fromMap(result ?? const <String, Object>{});
  }
}
