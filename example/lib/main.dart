import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:root_access/root_access.dart';

void main() => runApp(const MyApp());

/// Shows each part of the plugin: the prompt-free root check, the root
/// request, single commands, a session and a streamed command.
class MyApp extends StatefulWidget {
  /// Creates the example app.
  const MyApp({super.key});

  @override
  State<MyApp> createState() => _MyAppState();
}

class _MyAppState extends State<MyApp> {
  RootReport? _report;
  RootAccessStatus? _status;
  RootSession? _session;
  RootProcess? _process;
  final TextEditingController _command = TextEditingController(text: 'id');
  String _output = '';
  bool _running = false;

  @override
  void initState() {
    super.initState();
    _checkRoot();
  }

  @override
  void dispose() {
    _command.dispose();
    _session?.close();
    _process?.kill();
    super.dispose();
  }

  Future<void> _checkRoot() async {
    final RootReport report = await RootAccess.isRooted();
    if (!mounted) return;
    setState(() => _report = report);
  }

  Future<void> _requestRoot() async {
    final RootAccessStatus status = await RootAccess.requestRoot();
    if (!mounted) return;
    setState(() => _status = status);
  }

  Future<void> _run(Future<String> Function() action) async {
    setState(() {
      _running = true;
      _output = '';
    });
    String output;
    try {
      output = await action();
    } on PlatformException catch (e) {
      output = 'Error ${e.code}: ${e.message}';
    }
    if (!mounted) return;
    setState(() {
      _output = output;
      _running = false;
    });
  }

  static String _format(RootCommandResult result) =>
      'exit code: ${result.exitCode}'
      '${result.truncated ? ' (output truncated)' : ''}\n\n'
      'stdout:\n${result.stdout}\n'
      'stderr:\n${result.stderr}';

  Future<String> _runOnce() async => _format(await RootAccess.runAsRoot(
        _command.text,
        timeout: const Duration(seconds: 30),
      ));

  Future<String> _runInSession() async {
    RootSession? session = _session;
    if (session == null || session.isClosed) {
      session = await RootAccess.openSession();
      setState(() => _session = session);
    }
    return _format(await session.run(
      _command.text,
      timeout: const Duration(seconds: 30),
    ));
  }

  Future<void> _stream() async {
    setState(() {
      _running = true;
      _output = '';
    });
    try {
      final RootProcess process = await RootAccess.startAsRoot(_command.text);
      setState(() => _process = process);
      process.stdout.listen((String line) {
        if (mounted) setState(() => _output += '$line\n');
      });
      process.stderr.listen((String line) {
        if (mounted) setState(() => _output += 'ERR $line\n');
      });
      final int exitCode = await process.exitCode;
      if (!mounted) return;
      setState(() => _output += '\nexit code: $exitCode');
    } on PlatformException catch (e) {
      if (!mounted) return;
      setState(() => _output = 'Error ${e.code}: ${e.message}');
    }
    if (!mounted) return;
    setState(() {
      _running = false;
      _process = null;
    });
  }

  @override
  Widget build(BuildContext context) {
    final RootReport? report = _report;
    return MaterialApp(
      home: Scaffold(
        appBar: AppBar(title: const Text('root_access example')),
        body: ListView(
          padding: const EdgeInsets.all(16),
          children: <Widget>[
            Text(
              report == null
                  ? 'Checking for root...'
                  : 'Rooted (no prompt): ${report.isRooted}'
                      '${report.isHooked ? ', hooked: ${report.hookFrameworks}' : ''}',
            ),
            if (report != null && report.hasAnySignal)
              Text(
                report
                    .toMap()
                    .entries
                    .where((MapEntry<String, Object> e) =>
                        e.value == true ||
                        (e.value is List && (e.value as List).isNotEmpty))
                    .map((MapEntry<String, Object> e) => '${e.key}: ${e.value}')
                    .join('\n'),
                style: Theme.of(context).textTheme.bodySmall,
              ),
            const SizedBox(height: 8),
            Row(
              children: <Widget>[
                ElevatedButton(
                  onPressed: _requestRoot,
                  child: const Text('Request root'),
                ),
                const SizedBox(width: 12),
                Text('Root access: ${_status?.name ?? 'not asked'}'),
              ],
            ),
            const SizedBox(height: 16),
            TextField(
              controller: _command,
              decoration: const InputDecoration(labelText: 'Command'),
            ),
            const SizedBox(height: 8),
            Wrap(
              spacing: 8,
              children: <Widget>[
                ElevatedButton(
                  onPressed: _running ? null : () => _run(_runOnce),
                  child: const Text('Run as root'),
                ),
                ElevatedButton(
                  onPressed: _running ? null : () => _run(_runInSession),
                  child: const Text('Run in session'),
                ),
                ElevatedButton(
                  onPressed: _running ? null : _stream,
                  child: const Text('Stream'),
                ),
                if (_process != null)
                  OutlinedButton(
                    onPressed: () => _process?.kill(),
                    child: const Text('Stop'),
                  ),
              ],
            ),
            const SizedBox(height: 16),
            SelectableText(
              _output,
              style: const TextStyle(fontFamily: 'monospace'),
            ),
          ],
        ),
      ),
    );
  }
}
