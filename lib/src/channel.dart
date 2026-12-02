import 'package:flutter/services.dart';

import 'root_process.dart';

/// The method channel shared by every part of the plugin.
const MethodChannel rootAccessChannel = MethodChannel('root_access');

bool _handlerInstalled = false;

/// Installs the handler for calls the Android side makes to Dart (streamed
/// process output). Safe to call more than once.
void ensureNativeCallHandler() {
  if (_handlerInstalled) return;
  _handlerInstalled = true;
  rootAccessChannel.setMethodCallHandler((MethodCall call) async {
    switch (call.method) {
      case 'processOutput':
      case 'processExit':
        handleProcessEvent(call);
    }
    return null;
  });
}

/// Forgets the installed handler. Only for tests that reset the messenger.
void resetNativeCallHandlerForTesting() {
  _handlerInstalled = false;
}

