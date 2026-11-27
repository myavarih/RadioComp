import 'models/models.dart';

/// Authentication session returned by [CloudBackendRepository].
class AuthSession {
  final String userId;
  final String username;
  final String accessToken;
  final String refreshToken;
  final DateTime expiresAt;

  const AuthSession({
    required this.userId,
    required this.username,
    required this.accessToken,
    required this.refreshToken,
    required this.expiresAt,
  });
}

/// Summary of a delta push to the cloud backend.
class SyncPushResult {
  final int acceptedTracks;
  final int acceptedStates;
  final int acceptedPlayEvents;
  final String? newCursor;

  const SyncPushResult({
    this.acceptedTracks = 0,
    this.acceptedStates = 0,
    this.acceptedPlayEvents = 0,
    this.newCursor,
  });
}

/// Abstract backend interface so the client is never locked into a single
/// hosting provider (Cloudflare Worker + D1, PocketBase, or local-only stub).
abstract class CloudBackendRepository {
  /// Whether a remote server URL is configured and active.
  bool get isConfigured;

  /// Currently authenticated user ID, or `null` if signed out / offline-only.
  String? get currentUserId;

  Future<AuthSession> register({
    required String username,
    required String password,
  });

  Future<AuthSession> login({
    required String username,
    required String password,
  });

  Future<AuthSession> refreshSession(String refreshToken);

  Future<void> logout();

  Future<SyncPushResult> pushDelta(SyncDelta delta);

  Future<SyncDelta> pullDelta({String? sinceCursor});

  /// Fetches artist popular tracks via backend proxy when configured.
  Future<List<CanonicalTrack>> fetchArtistPopularTracks(String artistName);
}

/// Offline / local-only stub implementation used when no sync server URL is
/// configured, allowing the app to compile and run cleanly without a server.
class NoOpCloudBackendRepository implements CloudBackendRepository {
  const NoOpCloudBackendRepository();

  @override
  bool get isConfigured => false;

  @override
  String? get currentUserId => null;

  @override
  Future<AuthSession> register({
    required String username,
    required String password,
  }) => Future.error(
    StateError('No sync server URL configured (local-only mode).'),
  );

  @override
  Future<AuthSession> login({
    required String username,
    required String password,
  }) => Future.error(
    StateError('No sync server URL configured (local-only mode).'),
  );

  @override
  Future<AuthSession> refreshSession(String refreshToken) => Future.error(
    StateError('No sync server URL configured (local-only mode).'),
  );

  @override
  Future<void> logout() async {}

  @override
  Future<SyncPushResult> pushDelta(SyncDelta delta) async =>
      const SyncPushResult();

  @override
  Future<SyncDelta> pullDelta({String? sinceCursor}) async =>
      SyncDelta(cursor: sinceCursor, serverTime: DateTime.now().toUtc());

  @override
  Future<List<CanonicalTrack>> fetchArtistPopularTracks(
    String artistName,
  ) async => const [];
}
