import 'dart:async';

import 'package:flutter/services.dart';

import 'src/root_report.dart';

export 'src/root_report.dart';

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

  /// Checks the device for signs of root without showing a superuser prompt.
  ///
  /// Unlike [requestRootAccess], this never runs `su`. It looks for `su`
  /// binaries, root manager apps (Magisk, KernelSU, APatch, SuperSU and
  /// others), a test-keys build, `ro.debuggable`, `ro.secure` and a writable
  /// system partition, and returns what it found as a [RootReport].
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
