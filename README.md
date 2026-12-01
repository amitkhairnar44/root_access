[![pub package](https://img.shields.io/pub/v/root_access.svg)](https://pub.dartlang.org/packages/root_access)
[![Tests](https://github.com/amitkhairnar44/root_access/actions/workflows/main.yml/badge.svg?branch=master)](https://github.com/amitkhairnar44/root_access/actions/workflows/main.yml)

# Root access Plugin
A Flutter plugin for requesting root access in Android apps.

#### This plugin is based on [RootTools](https://github.com/Stericson/RootTools) by [Stericson](https://github.com/Stericson).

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
### Check for root without a prompt

`RootAccess.isRooted()` looks for signs of root without running `su`, so the user never sees a superuser prompt.
It checks for `su` binaries, root manager apps (Magisk, KernelSU, APatch, SuperSU and others), a test-keys build,
`ro.debuggable`, `ro.secure` and a writable system partition.

```dart
final RootReport report = await RootAccess.isRooted();

if (report.isRooted) {
  print('su binaries: ${report.suBinaries}');
  print('root apps: ${report.rootManagerApps}');
}
```

`report.isRooted` is `true` only for strong signals: an `su` binary, a root manager app, or a writable system partition.
Weak signals (`testKeys`, `debuggable`, `insecure`) are also common on unrooted custom ROMs and emulators, so they are
reported separately; `report.hasAnySignal` includes them. Root can be hidden from all of these checks (for example with
Magisk's hide options), so a clean report means "no root found", not proof that the device is unrooted.

## Example

See the [example application](https://github.com/amitkhairnar44/root_access/tree/master/example) source
for a complete sample app using the Root Access plugin.

## Issues and feedback

Please file [issues](https://github.com/amitkhairnar44/root_access/issues/new)
to send feedback or report a bug. Thank you!
