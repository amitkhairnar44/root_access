[![pub package](https://img.shields.io/pub/v/root_access.svg)](https://pub.dartlang.org/packages/root_access)
[![Tests](https://github.com/amitkhairnar44/root_access/actions/workflows/main.yml/badge.svg?branch=master)](https://github.com/amitkhairnar44/root_access/actions/workflows/main.yml)

# Root access Plugin
A Flutter plugin for requesting root access in Android apps.

Earlier versions were based on [RootTools](https://github.com/Stericson/RootTools) by [Stericson](https://github.com/Stericson). The plugin now ships its own small `su` runner and has no native dependencies.

#### This plugin is only for Android platform. 

## Requirements

* Flutter 3.10+ (Dart 3)
* Android `minSdk` 21 or higher

## Usage

### Import  the root_access plugin
Follow the [plugin installation instructions](https://pub.dartlang.org/packages/root_access#-installing-tab-).

### Use the plugin
```dart
import 'package:root_access/root_access.dart';
```

Define a bool variable and assign a value
```dart
bool _rootStatus = false;
```

The ```RootAccess``` class provides a getter to get root access and status
```dart
bool rootStatus = await RootAccess.requestRootAccess;
```

Declare an async method to retrieve root access
```dart
Future<void> initRootRequest() async {
    bool rootStatus = await RootAccess.requestRootAccess;
    setState(() {
      _rootStatus = rootStatus;
    });
  }
```

Later you can use ```_rootStatus``` in your code to let app know the status of root access.
If it's ```false``` then root access is not granted in access prompt dialog and if it's true then root access has been granted to the app.  
### Run commands as root
`RootAccess.runAsRoot` runs a shell command through `su` on a background thread and returns its exit code, stdout and stderr.
```dart
final RootCommandResult result = await RootAccess.runAsRoot(
  'ls /data/data',
  timeout: const Duration(seconds: 10), // optional
);
if (result.success) {
  print(result.stdout);
} else {
  print('Failed (${result.exitCode}): ${result.stderr}');
}
```

The command is passed to the root shell as-is, so pipes, `&&` and redirects work. Never build it from untrusted input.

* If root access is denied, `su` exits with a non-zero exit code and the command does not run.
* If `su` is missing (the device is not rooted), a `PlatformException` with code `ROOT_UNAVAILABLE` is thrown.
* If the command takes longer than `timeout`, the root shell is killed and a `PlatformException` with code `TIMEOUT` is thrown.

### Check for root without a prompt

`RootAccess.isRooted()` looks for signs of root without running `su`, so the user never sees a superuser prompt.
It reads files, system properties and the app's own `/proc` entries, and returns a `RootReport`.

```dart
final RootReport report = await RootAccess.isRooted();

if (report.isRooted) {
  print('su binaries: ${report.suBinaries}');
  print('root apps: ${report.rootManagerApps}');
  print('root mounts: ${report.rootMounts}');
}
if (report.isHooked) {
  print('hooking frameworks: ${report.hookFrameworks}');
}
```

| Group | Fields | Counted by |
| --- | --- | --- |
| Strong signals | `suBinaries`, `rootManagerApps` (Magisk, KernelSU, APatch, SuperSU and others), `rootMounts` (Magisk/KernelSU/APatch mounts), `systemWritable` | `isRooted` |
| Injected code | `hookFrameworks` (Frida, Xposed, LSPosed, Zygisk, Riru, Substrate) | `isHooked` |
| Weak signals | `testKeys`, `debuggable`, `insecure`, `bootloaderUnlocked`, `selinuxPermissive` | `hasAnySignal` |
| Context | `emulator` | none |

Weak signals are also common on unrooted custom ROMs, development builds and emulators, so they don't make `isRooted` true.
Frida can be injected into a repackaged app without root, so hooking is reported separately.

Root can be hidden from all of these checks (for example with Magisk's DenyList, Shamiko or a randomized Magisk package
name), so a clean report means "no root found", not proof that the device is unrooted. If you need a strong guarantee,
use the [Play Integrity API](https://developer.android.com/google/play/integrity) and verify its verdict on your server.

## Example

See the [example application](https://github.com/amitkhairnar44/root_access/tree/master/example) source
for a complete sample app using the Root Access plugin.

## Issues and feedback

Please file [issues](https://github.com/amitkhairnar44/root_access/issues/new)
to send feedback or report a bug. Thank you!
