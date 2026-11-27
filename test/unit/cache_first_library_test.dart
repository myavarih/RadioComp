import 'dart:async';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:mornye/cloud/cache_first_playback_controller.dart';
import 'package:mornye/cloud/models/models.dart';
import 'package:mornye/cloud/unified_library_cache_store.dart';
import 'package:mornye/models/unified_library_item.dart';
import 'package:mornye/services/cache_maintenance_service.dart';
import 'package:mornye/services/library_schema.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

void main() {
  sqfliteFfiInit();

  test('UnifiedLibraryItem.fromCloudState preserves localState and stats', () {
    final item = UnifiedLibraryItem.fromCloudState(
      const UserTrackState(
        canonicalId: 'USRC17607839',
        rating: 4.5,
        playCount: 12,
        pinned: true,
        localState: LocalTrackState.cloudOnly,
      ),
      track: const CanonicalTrack(
        canonicalId: 'USRC17607839',
        title: 'Cloud Song',
        artists: ['Artist A'],
        album: 'Album X',
      ),
    );
    expect(item.localState, LocalTrackState.cloudOnly);
    expect(item.canonicalId, 'USRC17607839');
    expect(item.rating, 4.5);
    expect(item.playCount, 12);
    expect(item.pinned, isTrue);

    final partial = item.copyWith(
      localState: LocalTrackState.partial,
      cachedBytes: 4096,
    );
    expect(partial.localState, LocalTrackState.partial);
    expect(partial.cachedBytes, 4096);
  });

  test('CacheFirstPlaybackController streams to cache and promotes to downloaded', () async {
    final db = await databaseFactoryFfi.openDatabase(inMemoryDatabasePath);
    final tempDir = await Directory.systemTemp.createTemp('radiocomp_cache_');
    try {
      await LibrarySchema.create(db, LibrarySchema.version);
      final states = <LocalTrackState>[];
      final controller = CacheFirstPlaybackController(
        db: db,
        cacheDirectory: tempDir,
        onStateChanged: (_, state, _) => states.add(state),
      );

      final handle = await controller.startOrResume(
        canonicalId: 'USRC17607839',
        title: 'Stream Track',
        artistName: 'Artist',
        albumName: 'Album',
        openStream: () => Stream.fromIterable([
          [1, 2, 3, 4],
          [5, 6, 7, 8],
        ]),
      );

      expect(handle.initialState, LocalTrackState.partial);
      final finalState = await handle.completion;
      expect(finalState, LocalTrackState.downloaded);

      final stored = await UnifiedLibraryCacheStore.getByCanonicalId(
        db,
        'USRC17607839',
      );
      expect(stored, isNotNull);
      expect(stored!.localState, LocalTrackState.downloaded);
      expect(stored.cachedBytes, 8);
      expect(File(stored.localFilePath!).existsSync(), isTrue);
      expect(states, contains(LocalTrackState.partial));
      expect(states.last, LocalTrackState.downloaded);
    } finally {
      await db.close();
      if (await tempDir.exists()) {
        await tempDir.delete(recursive: true);
      }
    }
  });

  test('CacheMaintenanceService.enforceCacheCap evicts oldest unpinned tracks', () async {
    final db = await databaseFactoryFfi.openDatabase(inMemoryDatabasePath);
    final tempDir = await Directory.systemTemp.createTemp('radiocomp_evict_');
    try {
      await LibrarySchema.create(db, LibrarySchema.version);

      final fOld = File('${tempDir.path}/old.m4a')
        ..writeAsBytesSync(List.filled(400 * 1024, 1));
      final fPinned = File('${tempDir.path}/pinned.m4a')
        ..writeAsBytesSync(List.filled(400 * 1024, 2));
      final fNew = File('${tempDir.path}/new.m4a')
        ..writeAsBytesSync(List.filled(400 * 1024, 3));

      await UnifiedLibraryCacheStore.upsertTrackState(
        db,
        UserTrackState(
          canonicalId: 'track-old',
          rating: 5,
          playCount: 9,
          pinned: false,
          localState: LocalTrackState.downloaded,
          localFilePath: fOld.path,
          cachedBytes: 400 * 1024,
          updatedAt: DateTime.utc(2026, 1, 1),
        ),
      );
      await UnifiedLibraryCacheStore.upsertTrackState(
        db,
        UserTrackState(
          canonicalId: 'track-pinned',
          rating: 4,
          playCount: 3,
          pinned: true,
          localState: LocalTrackState.downloaded,
          localFilePath: fPinned.path,
          cachedBytes: 400 * 1024,
          updatedAt: DateTime.utc(2026, 1, 2),
        ),
      );
      await UnifiedLibraryCacheStore.upsertTrackState(
        db,
        UserTrackState(
          canonicalId: 'track-new',
          rating: 3,
          playCount: 1,
          pinned: false,
          localState: LocalTrackState.downloaded,
          localFilePath: fNew.path,
          cachedBytes: 400 * 1024,
          updatedAt: DateTime.utc(2026, 1, 3),
        ),
      );

      // Total is ~1.8 MB; cap at 1 MB => oldest unpinned ('track-old') evicted.
      final evicted = await CacheMaintenanceService.enforceCacheCap(
        db: db,
        cacheCapMb: 1,
      );
      expect(evicted, 1);
      expect(fOld.existsSync(), isFalse);
      expect(fPinned.existsSync(), isTrue);
      expect(fNew.existsSync(), isTrue);

      final oldAfter = await UnifiedLibraryCacheStore.getByCanonicalId(
        db,
        'track-old',
      );
      expect(oldAfter!.localState, LocalTrackState.cloudOnly);
      expect(oldAfter.rating, 5);
      expect(oldAfter.playCount, 9);
    } finally {
      await db.close();
      if (await tempDir.exists()) {
        await tempDir.delete(recursive: true);
      }
    }
  });
}
