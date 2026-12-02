import 'dart:async';

import 'package:flutter/services.dart';

import 'channel.dart';
import 'root_command_result.dart';

/// A long-lived root shell that runs many commands, opened with
/// [RootAccess.openSession].
///
/// The superuser prompt is shown once, when the session opens, and each
/// command skips the cost of starting `su`. Commands run one at a time in the
/// order you call [run], and share the shell's state: a `cd` or `export` in
/// one command is seen by the next. Each command's stdin is `/dev/null`.
///
/// Close the session with [close] when you are done, so the shell exits.
class RootSession {
  RootSession._(this._id);

  /// Opens a session. Used by [RootAccess.openSession].
  static Future<RootSession> open({Duration? timeout}) async {
    throwIfUnsupported();
    final int? id = await rootAccessChannel.invokeMethod<int>(
      'openSession',
      <String, Object>{'timeoutMs': timeout?.inMilliseconds ?? 0},
    );
    if (id == null) {
      throw PlatformException(
        code: 'NO_RESULT',
        message: 'openSession returned no session',
      );
    }
    return RootSession._(id);
  }

  final int _id;
  bool _closed = false;

  /// Whether the session is closed. A session closes when you call [close],
  /// when a command times out, or when a command ends the shell (for example
  /// with `exit`).
  bool get isClosed => _closed;

  /// Runs [command] in the session's shell and returns its output.
  ///
  /// If [timeout] is given and the command takes longer, the shell is killed,
  /// the session is closed, and a [PlatformException] with code `TIMEOUT` is
  /// thrown.
  ///
  /// Only the first [maxOutputBytes] bytes of stdout and of stderr are kept
  /// (`0` keeps everything); see [RootCommandResult.truncated].
  ///
  /// Throws a [PlatformException] with code `SESSION_CLOSED` if the session
  /// is closed.
  Future<RootCommandResult> run(
    String command, {
    Duration? timeout,
    int maxOutputBytes = 1024 * 1024,
  }) async {
    if (_closed) {
      throw PlatformException(
        code: 'SESSION_CLOSED',
        message: 'Root session is closed',
      );
    }
    final Map<Object?, Object?>? result;
    try {
      result = await rootAccessChannel
          .invokeMapMethod<Object?, Object?>('sessionRun', <String, Object>{
        'sessionId': _id,
        'command': command,
        'timeoutMs': timeout?.inMilliseconds ?? 0,
        'maxOutputBytes': maxOutputBytes,
      });
    } on PlatformException catch (e) {
      if (e.code == 'SESSION_CLOSED' || e.code == 'TIMEOUT') _closed = true;
      rethrow;
    }
    if (result == null) {
      throw PlatformException(
        code: 'NO_RESULT',
        message: 'sessionRun returned no result',
      );
    }
    if (result['sessionClosed'] == true) _closed = true;
    return RootCommandResult.fromMap(result);
  }

  /// Ends the shell. Safe to call more than once.
  Future<void> close() async {
    if (_closed) return;
    _closed = true;
    await rootAccessChannel
        .invokeMethod<void>('closeSession', <String, Object>{'sessionId': _id});
  }
}
