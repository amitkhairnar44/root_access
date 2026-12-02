/// The result of [RootAccess.isRooted]: which root signals were found on the
/// device. Collected without running `su`, so no superuser prompt is shown.
///
/// Signals come in three groups:
///
/// * Strong signals of root ([suBinaries], [rootManagerApps], [rootMounts],
///   [systemWritable]), which make [isRooted] true.
/// * Code injected into the app ([hookFrameworks]), which makes [isHooked]
///   true. Frida can be injected without root, so it is kept apart.
/// * Weak signals ([testKeys], [debuggable], [insecure], [bootloaderUnlocked],
///   [selinuxPermissive]), which are also found on unrooted custom ROMs,
///   development builds and emulators.
///
/// [emulator] is context, not a root signal.
class RootReport {
  /// Creates a report. Mostly useful in tests; the plugin builds it for you.
  const RootReport({
    this.suBinaries = const <String>[],
    this.rootManagerApps = const <String>[],
    this.rootMounts = const <String>[],
    this.systemWritable = false,
    this.hookFrameworks = const <String>[],
    this.testKeys = false,
    this.debuggable = false,
    this.insecure = false,
    this.bootloaderUnlocked = false,
    this.selinuxPermissive = false,
    this.emulator = false,
    this.platformSupported = true,
  });

  /// The report returned on platforms other than Android, where no checks
  /// run. [platformSupported] is false.
  const RootReport.unsupported() : this(platformSupported: false);

  /// Builds a report from the map sent by the Android side.
  ///
  /// Missing keys are treated as "not found", so a report from an older
  /// version of the native code still parses.
  factory RootReport.fromMap(Map<dynamic, dynamic> map) {
    return RootReport(
      suBinaries: _stringList(map['suBinaries']),
      rootManagerApps: _stringList(map['rootManagerApps']),
      rootMounts: _stringList(map['rootMounts']),
      systemWritable: map['systemWritable'] == true,
      hookFrameworks: _stringList(map['hookFrameworks']),
      testKeys: map['testKeys'] == true,
      debuggable: map['debuggable'] == true,
      insecure: map['insecure'] == true,
      bootloaderUnlocked: map['bootloaderUnlocked'] == true,
      selinuxPermissive: map['selinuxPermissive'] == true,
      emulator: map['emulator'] == true,
      platformSupported: map['platformSupported'] != false,
    );
  }

  /// Paths of `su` binaries that exist on the device.
  final List<String> suBinaries;

  /// Package names of installed root managers, such as Magisk
  /// (`com.topjohnwu.magisk`), KernelSU (`me.weishu.kernelsu`) or APatch
  /// (`me.bmax.apatch`).
  ///
  /// Magisk can hide itself under a random package name, so an empty list does
  /// not prove Magisk is absent.
  final List<String> rootManagerApps;

  /// Mounts that Magisk, KernelSU or APatch create, as `source on mountpoint`
  /// (for example `magisk on /system/bin`). Read from `/proc/self/mounts`.
  ///
  /// Magisk's DenyList unmounts these for apps on the list, so this catches
  /// root that is installed but not hidden from your app.
  final List<String> rootMounts;

  /// `/`, `/system`, `/vendor` or `/product` is mounted read-write.
  final bool systemWritable;

  /// Hooking frameworks loaded into this app: any of `Frida`, `Xposed`,
  /// `EdXposed`, `LSPosed`, `Zygisk`, `Riru` and `Substrate`.
  ///
  /// Found from the libraries mapped into the app and from Frida's thread
  /// names. Frida can be injected into a repackaged app without root, so this
  /// is reported through [isHooked] rather than [isRooted].
  final List<String> hookFrameworks;

  /// The build is signed with test keys (`Build.TAGS` contains `test-keys`).
  /// Common on custom ROMs and emulators, not only on rooted devices.
  final bool testKeys;

  /// `ro.debuggable` is `1`. True on userdebug/eng builds and most emulators.
  final bool debuggable;

  /// `ro.secure` is `0`, so adbd may run as root.
  final bool insecure;

  /// The bootloader reports that it is unlocked
  /// (`ro.boot.verifiedbootstate` is `orange`, `ro.boot.flash.locked` is `0`
  /// or `ro.boot.vbmeta.device_state` is `unlocked`).
  ///
  /// Rooting a modern phone needs an unlocked bootloader, but many people
  /// unlock without rooting.
  final bool bootloaderUnlocked;

  /// SELinux is in permissive mode. Production phones always enforce; root
  /// tools and some custom kernels switch it off.
  final bool selinuxPermissive;

  /// The device looks like an emulator (Android Studio's emulator, Genymotion
  /// or another QEMU-based one). Not a root signal: emulators often show weak
  /// signals such as [debuggable] without being rooted.
  final bool emulator;

  /// False when the checks did not run because this isn't Android (for
  /// example on iOS, where jailbreak detection is not supported). Such a
  /// report has no signals, which does not mean the device is clean.
  final bool platformSupported;

  /// True when there is strong evidence of root: an `su` binary, a root
  /// manager app, a root solution's mounts, or a writable system partition.
  ///
  /// Weak signals are not counted, since they are also found on unrooted
  /// custom ROMs and emulators. Use [hasAnySignal] to include them.
  bool get isRooted =>
      suBinaries.isNotEmpty ||
      rootManagerApps.isNotEmpty ||
      rootMounts.isNotEmpty ||
      systemWritable;

  /// True when a hooking framework such as Frida or Xposed is loaded into the
  /// app. See [hookFrameworks].
  bool get isHooked => hookFrameworks.isNotEmpty;

  /// True when any signal at all was found: strong, hooking, or weak.
  /// [emulator] is not counted.
  bool get hasAnySignal =>
      isRooted ||
      isHooked ||
      testKeys ||
      debuggable ||
      insecure ||
      bootloaderUnlocked ||
      selinuxPermissive;

  /// The report as a map, in the same shape the Android side sends.
  Map<String, Object> toMap() => <String, Object>{
        'suBinaries': suBinaries,
        'rootManagerApps': rootManagerApps,
        'rootMounts': rootMounts,
        'systemWritable': systemWritable,
        'hookFrameworks': hookFrameworks,
        'testKeys': testKeys,
        'debuggable': debuggable,
        'insecure': insecure,
        'bootloaderUnlocked': bootloaderUnlocked,
        'selinuxPermissive': selinuxPermissive,
        'emulator': emulator,
        'platformSupported': platformSupported,
      };

  @override
  String toString() =>
      'RootReport(isRooted: $isRooted, isHooked: $isHooked, ${toMap()})';

  static List<String> _stringList(Object? value) {
    if (value is List) {
      return List<String>.unmodifiable(value.map((e) => e.toString()));
    }
    return const <String>[];
  }
}
