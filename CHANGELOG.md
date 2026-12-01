## 2.0.0

* **Breaking:** requires Dart 3 and Flutter 3.10 or newer.
* **Breaking:** Android `minSdk` raised to 21.
* Android: migrate to AGP 8 with a `namespace`, compileSdk 35 and Java 17; replace `jcenter()` with `mavenCentral()`.
* Android: run the `su` root check on a background thread so it no longer blocks the UI thread.
* New: `RootAccess.runAsRoot(command, {timeout})` returns the exit code, stdout and stderr of a command run through `su`, on a background thread.
* Android: replace the bundled, unmaintained RootTools jar with a small built-in `su` runner. The plugin no longer has native dependencies.
* Treat a `null` platform reply as `false`.
* Remove the unused iOS stub; the plugin is Android only.
* Regenerate the example app's Android project for current Flutter.
* Tests: use the `TestDefaultBinaryMessengerBinding` mock API; CI now analyzes and builds the example APK.

## 1.0.5

* Remove deprecated code

## 1.0.4

* Migrate to Null Safety
* Remove usage of deprecated code(Android)
* Fix tests

## 1.0.3

* Use new Android plugin API

## 1.0.2

* Fix documentation
* Apply Flutter suggestions
