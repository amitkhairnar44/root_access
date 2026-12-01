import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:root_access/root_access.dart';

void main() => runApp(const MyApp());

class MyApp extends StatefulWidget {
  const MyApp({super.key});

  @override
  State<MyApp> createState() => _MyAppState();
}

class _MyAppState extends State<MyApp> {
  bool _rootAccess = false;
  final TextEditingController _command = TextEditingController(text: 'id');
  String _output = '';
  bool _running = false;

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      home: Scaffold(
        appBar: AppBar(
          title: const Text('Plugin example app'),
        ),
        body: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: <Widget>[
              Text('Root access granted: $_rootAccess'),
              const SizedBox(height: 16),
              TextField(
                controller: _command,
                decoration: const InputDecoration(labelText: 'Command'),
              ),
              const SizedBox(height: 8),
              ElevatedButton(
                onPressed: _running ? null : _runCommand,
                child: const Text('Run as root'),
              ),
              const SizedBox(height: 16),
              Expanded(
                child: SingleChildScrollView(
                  child: SelectableText(
                    _output,
                    style: const TextStyle(fontFamily: 'monospace'),
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Future<void> initRootRequest() async {
    bool rootAccess = await RootAccess.requestRootAccess;

    // If the widget was removed from the tree while the asynchronous platform
    // message was in flight, we want to discard the reply rather than calling
    // setState to update our non-existent appearance.
    if (!mounted) return;

    setState(() {
      _rootAccess = rootAccess;
    });
  }

  Future<void> _runCommand() async {
    setState(() => _running = true);
    String output;
    try {
      final RootCommandResult result = await RootAccess.runAsRoot(
        _command.text,
        timeout: const Duration(seconds: 30),
      );
      output = 'exit code: ${result.exitCode}\n\n'
          'stdout:\n${result.stdout}\n'
          'stderr:\n${result.stderr}';
    } on PlatformException catch (e) {
      output = 'Error ${e.code}: ${e.message}';
    }
    if (!mounted) return;
    setState(() {
      _output = output;
      _running = false;
    });
  }

  @override
  void initState() {
    super.initState();
    initRootRequest();
  }

  @override
  void dispose() {
    _command.dispose();
    super.dispose();
  }
}
