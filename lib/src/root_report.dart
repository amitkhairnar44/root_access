/// The result of [RootAccess.isRooted]: which root signals were found on the
/// device. Collected without running `su`, so no superuser prompt is shown.
class RootReport {
  /// Creates a report. Mostly useful in tests; the plugin builds it for you.
  const RootReport({
    this.suBinaries = const <String>[],
    this.rootManagerApps = const <String>[],
    this.testKeys = false,
    this.debuggable = false,
    this.insecure = false,
    this.systemWritable = false,
  });

  /// Builds a report from the map sent by the Android side.
  factory RootReport.fromMap(Map<dynamic, dynamic> map) {
    return RootReport(
      suBinaries: _stringList(map['suBinaries']),
      rootManagerApps: _stringList(map['rootManagerApps']),
      testKeys: map['testKeys'] == true,
      debuggable: map['debuggable'] == true,
      insecure: map['insecure'] == true,
      systemWritable: map['systemWritable'] == true,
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

  /// The build is signed with test keys (`Build.TAGS` contains `test-keys`).
  /// Common on custom ROMs and emulators, not only on rooted devices.
  final bool testKeys;

  /// `ro.debuggable` is `1`. True on userdebug/eng builds and most emulators.
  final bool debuggable;

  /// `ro.secure` is `0`, so adbd may run as root.
  final bool insecure;

  /// `/system` (or the system-as-root `/`) is mounted read-write.
  final bool systemWritable;

  /// True when there is strong evidence of root: an `su` binary, a root
  /// manager app, or a writable system partition.
  ///
  /// Weak signals ([testKeys], [debuggable], [insecure]) are not counted, since
  /// they are also found on unrooted custom ROMs and emulators. Use
  /// [hasAnySignal] to include them.
  bool get isRooted =>
      suBinaries.isNotEmpty || rootManagerApps.isNotEmpty || systemWritable;

  /// True when any signal at all was found, strong or weak.
  bool get hasAnySignal => isRooted || testKeys || debuggable || insecure;

  /// The report as a map, in the same shape the Android side sends.
  Map<String, Object> toMap() => <String, Object>{
        'suBinaries': suBinaries,
        'rootManagerApps': rootManagerApps,
        'testKeys': testKeys,
        'debuggable': debuggable,
        'insecure': insecure,
        'systemWritable': systemWritable,
      };

  @override
  String toString() => 'RootReport(isRooted: $isRooted, ${toMap()})';

  static List<String> _stringList(Object? value) {
    if (value is List) {
      return List<String>.unmodifiable(value.map((e) => e.toString()));
    }
    return const <String>[];
  }
}
