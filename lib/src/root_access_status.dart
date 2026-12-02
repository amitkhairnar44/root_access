/// The outcome of [RootAccess.requestRoot].
enum RootAccessStatus {
  /// Root access was granted: `su` ran and reported uid 0.
  granted,

  /// `su` exists but did not give root: the user tapped Deny, the root
  /// manager denies this app, or `su` only allows other users (as on the
  /// Android emulator).
  denied,

  /// `su` could not be started. The device is most likely not rooted.
  notRooted,

  /// The user did not answer the superuser prompt within the timeout.
  timedOut,

  /// This platform has no root access to ask for (anything but Android).
  unsupported;

  /// Whether access was [granted].
  bool get isGranted => this == granted;

  /// Parses the name sent by the Android side. Unknown names map to [denied].
  static RootAccessStatus fromName(String? name) {
    for (final RootAccessStatus status in values) {
      if (status.name == name) return status;
    }
    return denied;
  }
}
