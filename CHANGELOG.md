## 2.0.0

* **Breaking:** requires Dart 3 and Flutter 3.10 or newer.
* **Breaking:** Android `minSdk` raised to 21.
* Android: migrate to AGP 8 with a `namespace`, compileSdk 35 and Java 17; replace `jcenter()` with `mavenCentral()`.
* Android: run the `su` root check on a background thread so it no longer blocks the UI thread.
* New: `RootAccess.requestRoot({timeout})` returns a `RootAccessStatus` (`granted`, `denied`, `notRooted`, `timedOut`, `unsupported`).
* Deprecated: `RootAccess.requestRootAccess`. Use `requestRoot()`, which says why access was not granted.
* New: `RootAccess.isRooted()` checks for root without a superuser prompt and returns a `RootReport`: `su` binaries, root manager apps, Magisk/KernelSU/APatch mounts, a writable system partition, hooking frameworks (Frida, Xposed, LSPosed, Zygisk, Riru), an unlocked bootloader, permissive SELinux, test keys, `ro.debuggable`, `ro.secure` and emulators.
* New: `RootAccess.runAsRoot(command, {timeout, maxOutputBytes})` returns the exit code, stdout and stderr of a command run through `su`, on a background thread. Output is capped at 1 MiB per stream by default; `RootCommandResult.truncated` says when it was cut.
* New: `RootAccess.openSession()` returns a `RootSession`, one root shell for many commands that keeps state such as the working directory.
* New: `RootAccess.startAsRoot(command)` returns a `RootProcess` that streams stdout and stderr lines while the command runs.
* On platforms other than Android the plugin now answers without calling native code instead of throwing `MissingPluginException`.
* Android: replace the bundled, unmaintained RootTools jar with a small built-in `su` runner. The plugin no longer has native dependencies.
* Treat a `null` platform reply as `false`.
* Remove the unused iOS stub; the plugin is Android only.
* Regenerate the example app's Android project for current Flutter.
* Tests: use the `TestDefaultBinaryMessengerBinding` mock API; CI now analyzes and builds the example APK.
* Tests: JVM unit tests for the Android code, and integration tests that CI runs on an Android emulator.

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
