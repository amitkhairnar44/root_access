import 'dart:async';

import 'package:flutter/services.dart';

import 'channel.dart';

final Map<int, RootProcess> _running = <int, RootProcess>{};
int _nextId = 1;

/// A command running as root whose output arrives while it runs, started
/// with [RootAccess.startAsRoot]. Use it for long-running commands such as
/// `logcat` or a large `find`.
class RootProcess {
  RootProcess._(this._id);

  /// Starts [command]. Used by [RootAccess.startAsRoot].
  static Future<RootProcess> start(String command) async {
    throwIfUnsupported();
    ensureNativeCallHandler();
    final RootProcess process = RootProcess._(_nextId++);
    // Register before starting, so no output can arrive before we listen.
    _running[process._id] = process;
    try {
      await rootAccessChannel.invokeMethod<void>('startProcess',
          <String, Object>{'processId': process._id, 'command': command});
    } catch (_) {
      _running.remove(process._id);
      rethrow;
    }
    return process;
  }

  final int _id;
  final StreamController<String> _stdout = StreamController<String>();
  final StreamController<String> _stderr = StreamController<String>();
  final Completer<int> _exitCode = Completer<int>();

  /// Lines the command writes to standard output, without the trailing
  /// newline. Closes when the command exits.
  Stream<String> get stdout => _stdout.stream;

  /// Lines the command writes to standard error, without the trailing
  /// newline. Closes when the command exits.
  Stream<String> get stderr => _stderr.stream;

  /// Completes with the command's exit code once it has exited and all of its
  /// output was delivered. A non-zero code can also mean root was denied.
  Future<int> get exitCode => _exitCode.future;

  /// Stops the command. Best effort: a child process that detached from the
  /// shell can keep running.
  Future<void> kill() async {
    if (_exitCode.isCompleted) return;
    await rootAccessChannel
        .invokeMethod<void>('killProcess', <String, Object>{'processId': _id});
  }

  void _onOutput(String stream, List<Object?> lines) {
    final StreamController<String> target =
        stream == 'stderr' ? _stderr : _stdout;
    for (final Object? line in lines) {
      target.add(line?.toString() ?? '');
    }
  }

  void _onExit(int exitCode) {
    _running.remove(_id);
    _stdout.close();
    _stderr.close();
    if (!_exitCode.isCompleted) _exitCode.complete(exitCode);
  }
}

/// Routes a `processOutput` or `processExit` call from Android to its process.
void handleProcessEvent(MethodCall call) {
  final Map<Object?, Object?> args = call.arguments as Map<Object?, Object?>;
  final RootProcess? process = _running[(args['processId'] as num?)?.toInt()];
  if (process == null) return;
  if (call.method == 'processOutput') {
    process._onOutput(
      args['stream'] as String? ?? 'stdout',
      args['lines'] as List<Object?>? ?? const <Object?>[],
    );
  } else {
    process._onExit((args['exitCode'] as num?)?.toInt() ?? -1);
  }
}
