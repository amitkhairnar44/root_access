import 'package:flutter/foundation.dart';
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


/// Whether the plugin can do anything on this platform. Root only exists on
/// Android; everywhere else the plugin answers without calling native code.
bool get rootAccessSupported =>
    !kIsWeb && defaultTargetPlatform == TargetPlatform.android;

/// Throws the `ROOT_UNAVAILABLE` error used when root can't be used, if this
/// isn't Android.
void throwIfUnsupported() {
  if (!rootAccessSupported) {
    throw PlatformException(
      code: 'ROOT_UNAVAILABLE',
      message: 'root_access only works on Android',
    );
  }
}
