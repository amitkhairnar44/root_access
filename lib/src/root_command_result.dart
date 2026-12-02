/// Output of a command run with [RootAccess.runAsRoot] or [RootSession.run].
class RootCommandResult {
  /// Creates a result. Mainly useful in tests.
  const RootCommandResult({
    required this.exitCode,
    required this.stdout,
    required this.stderr,
    this.truncated = false,
  });

  /// Builds a result from the map sent by the Android side.
  factory RootCommandResult.fromMap(Map<Object?, Object?> map) {
    return RootCommandResult(
      exitCode: (map['exitCode'] as num?)?.toInt() ?? -1,
      stdout: map['stdout'] as String? ?? '',
      stderr: map['stderr'] as String? ?? '',
      truncated: map['truncated'] == true,
    );
  }

  /// Exit code of the command. `0` means it succeeded.
  ///
  /// When the user denies root access, `su` exits with a non-zero code
  /// (usually `1`) and the command does not run.
  final int exitCode;

  /// What the command wrote to standard output.
  final String stdout;

  /// What the command wrote to standard error.
  final String stderr;

  /// True when [stdout] or [stderr] was longer than the `maxOutputBytes`
  /// limit and was cut to it. The command itself still ran to the end.
  final bool truncated;

  /// Whether [exitCode] is `0`.
  bool get success => exitCode == 0;

  @override
  String toString() => 'RootCommandResult(exitCode: $exitCode, '
      'stdout: $stdout, stderr: $stderr, truncated: $truncated)';
}
