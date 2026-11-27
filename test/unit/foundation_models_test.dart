import 'package:flutter_test/flutter_test.dart';
import 'package:mornye/cloud/cloud_backend_repository.dart';
import 'package:mornye/cloud/models/models.dart';
import 'package:mornye/models/settings.dart';
import 'package:mornye/services/library_schema.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

void main() {
  sqfliteFfiInit();

  test('CanonicalTrack derives deterministic ID from ISRC or metadata', () {
    expect(
      CanonicalTrack.deriveCanonicalId(
        isrc: ' usrc17607839 ',
        artist: 'A',
        title: 'B',
      ),
      'USRC17607839',
    );
    final localA = CanonicalTrack.deriveCanonicalId(
      artist: 'Shajarian',
      title: 'Morgh-e Sahar',
      durationMs: 245000,
    );
    final localB = CanonicalTrack.deriveCanonicalId(
      artist: 'shajarian ',
      title: ' morgh-e sahar',
      durationMs: 245400,
    );
    expect(localA, startsWith('local:'));
    expect(localA, localB);
  });

  test('Sync models round-trip JSON cleanly', () {
    final now = DateTime.utc(2026, 11, 27, 12, 0);
    final delta = SyncDelta(
      cursor: 'c1',
      serverTime: now,
      tracks: [
        const CanonicalTrack(
          canonicalId: 'USRC17607839',
          title: 'Test Track',
          artists: ['Artist A', 'Artist B'],
          album: 'Album',
          durationMs: 180000,
        ),
      ],
      userStates: [
        UserTrackState(
          userId: 'u1',
          canonicalId: 'USRC17607839',
          rating: 4.5,
          ratingUpdatedAt: now,
          playCount: 7,
          localState: LocalTrackState.partial,
          cachedBytes: 1024,
        ),
      ],
      playEvents: [
        PlayEvent(
          eventId: 'evt-1',
          userId: 'u1',
          canonicalId: 'USRC17607839',
          deviceId: 'pixel',
          playedAt: now,
          listenRatio: 0.85,
        ),
      ],
    );
    final decoded = SyncDelta.fromJson(delta.toJson());
    expect(decoded.cursor, 'c1');
    expect(decoded.tracks.single.canonicalId, 'USRC17607839');
    expect(decoded.userStates.single.localState, LocalTrackState.partial);
    expect(decoded.userStates.single.rating, 4.5);
    expect(decoded.playEvents.single.listenRatio, 0.85);
  });

  test('NoOpCloudBackendRepository operates cleanly without server', () async {
    const repo = NoOpCloudBackendRepository();
    expect(repo.isConfigured, isFalse);
    expect(repo.currentUserId, isNull);
    final pull = await repo.pullDelta(sinceCursor: 'abc');
    expect(pull.isEmpty, isTrue);
    expect(pull.cursor, 'abc');
    final push = await repo.pushDelta(
      SyncDelta(serverTime: DateTime.now().toUtc()),
    );
    expect(push.acceptedPlayEvents, 0);
    expect(await repo.fetchArtistPopularTracks('Eminem'), isEmpty);
  });

  test('LibrarySchema creates RadioComp columns and sync tables', () async {
    final db = await databaseFactoryFfi.openDatabase(inMemoryDatabasePath);
    try {
      await LibrarySchema.create(db, LibrarySchema.version);
      final columns = await db.rawQuery('PRAGMA table_info(library)');
      final colNames = columns.map((r) => r['name'] as String).toSet();
      expect(
        colNames,
        containsAll([
          'local_state',
          'canonical_id',
          'cached_bytes',
          'rating',
          'rating_updated_at',
          'play_count',
          'pinned',
        ]),
      );
      final tables = await db.rawQuery(
        "SELECT name FROM sqlite_master WHERE type = 'table'",
      );
      final tableNames = tables.map((r) => r['name'] as String).toSet();
      expect(
        tableNames,
        containsAll([
          'user_track_state',
          'play_events_outbox',
          'audio_profiles',
        ]),
      );
    } finally {
      await db.close();
    }
  });

  test('AppSettings preserves new RadioComp fields in JSON round-trip', () {
    const settings = AppSettings(
      syncServerUrl: 'https://sync.example.ir',
      playCountThresholdPercent: 75,
      allowHalfStarRating: true,
      cacheCapMb: 2048,
      artistSeparators: ['/', ';'],
      artistSeparatorExceptions: ['AC/DC'],
    );
    final restored = AppSettings.fromJson(settings.toJson());
    expect(restored.syncServerUrl, 'https://sync.example.ir');
    expect(restored.playCountThresholdPercent, 75);
    expect(restored.allowHalfStarRating, isTrue);
    expect(restored.cacheCapMb, 2048);
    expect(restored.artistSeparators, ['/', ';']);
    expect(restored.artistSeparatorExceptions, ['AC/DC']);
  });
}
