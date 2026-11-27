import 'dart:io';

import 'package:archive/archive.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mornye/cloud/models/user_track_state.dart';
import 'package:mornye/cloud/unified_library_cache_store.dart';
import 'package:mornye/importers/local_file_matcher.dart';
import 'package:mornye/importers/poweramp_backup_importer.dart';
import 'package:mornye/importers/quality_upgrader_service.dart';
import 'package:mornye/importers/tag_stats_reader.dart';
import 'package:mornye/services/library_schema.dart';
import 'package:mornye/services/m3u_playlist_service.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

void main() {
  sqfliteFfiInit();

  test('M3uPlaylistService parses Poweramp #EXT-X-RATING directives', () {
    const m3u = '''
#EXTM3U
#EXTINF:245,Shajarian - Morgh-e Sahar
#EXT-X-RATING:5
/music/morgh.flac
#EXTINF:180,Artist B - Track Two
#EXT-X-RATING:3
/music/two.mp3
''';
    final entries = M3uPlaylistService.parseM3uEntriesWithRatings(m3u);
    expect(entries.length, 2);
    expect(entries[0].track.name, 'Morgh-e Sahar');
    expect(entries[0].rating, 5);
    expect(entries[1].rating, 3);
  });

  test('TagStatsReader normalizes POPM and Vorbis RATING/PLAY_COUNT', () {
    final popmStats = TagStatsReader.parseTags({
      'POPM': '255',
      'PLAY_COUNT': '14',
    });
    expect(popmStats.rating, 5);
    expect(popmStats.playCount, 14);

    final vorbisStats = TagStatsReader.parseTags({
      'rating': '80',
      'playcount': '7',
    });
    expect(vorbisStats.rating, 4.0);
    expect(vorbisStats.playCount, 7);
  });

  test('PowerampBackupImporter extracts tracks, ratings, play counts, and playlists', () async {
    final tempDir = await Directory.systemTemp.createTemp('poweramp_test_');
    try {
      final dbPath = '${tempDir.path}/folders.db';
      final db = await databaseFactoryFfi.openDatabase(dbPath);
      await db.execute('''
        CREATE TABLE folder_files (
          _id INTEGER PRIMARY KEY,
          name TEXT,
          title_tag TEXT,
          artist_tag TEXT,
          album_tag TEXT,
          rating INTEGER,
          played_times INTEGER
        )
      ''');
      await db.execute(
        'CREATE TABLE playlists (_id INTEGER PRIMARY KEY, playlist TEXT)',
      );
      await db.execute(
        'CREATE TABLE playlist_entries (playlist_id INTEGER, file_id INTEGER, sort INTEGER)',
      );
      await db.insert('folder_files', {
        '_id': 1,
        'name': '/sdcard/Music/song1.flac',
        'title_tag': 'Song One',
        'artist_tag': 'Artist A',
        'album_tag': 'Album 1',
        'rating': 5,
        'played_times': 23,
      });
      await db.insert('playlists', {'_id': 10, 'playlist': 'Gym'});
      await db.insert('playlist_entries', {
        'playlist_id': 10,
        'file_id': 1,
        'sort': 1,
      });
      await db.close();

      // Zip the SQLite DB as a .poweramp-backup archive
      final archive = Archive()
        ..addFile(
          ArchiveFile(
            'folders.db',
            File(dbPath).lengthSync(),
            File(dbPath).readAsBytesSync(),
          ),
        );
      final zipPath = '${tempDir.path}/backup.poweramp-backup';
      File(zipPath).writeAsBytesSync(ZipEncoder().encode(archive));

      final imported = await PowerampBackupImporter.importFromFile(
        zipPath,
        openDatabase: (p) => databaseFactoryFfi.openDatabase(p),
      );
      expect(imported.tracks.length, 1);
      expect(imported.tracks.single.title, 'Song One');
      expect(imported.tracks.single.rating, 5);
      expect(imported.tracks.single.playCount, 23);
      expect(imported.playlists.single.name, 'Gym');
      expect(imported.playlists.single.trackPaths, ['/sdcard/Music/song1.flac']);
    } finally {
      if (await tempDir.exists()) {
        await tempDir.delete(recursive: true);
      }
    }
  });

  test('LocalFileMatcher resolves tags/filename and falls back to AcoustID', () async {
    final matcher = LocalFileMatcher(
      lookupByAcoustId: (path) async => null,
      lookupByRecognition: (path) async => null,
    );
    final res = await matcher.matchFile('/music/01. Eminem - Lose Yourself.mp3');
    expect(res, isNotNull);
    expect(res!.tier, MatchTier.tagsOrFilename);
    expect(res.track.artists, ['Eminem']);
    expect(res.track.title, 'Lose Yourself');
  });

  test('QualityUpgraderService swaps file path while preserving rating and playCount', () async {
    final db = await databaseFactoryFfi.openDatabase(inMemoryDatabasePath);
    try {
      await LibrarySchema.create(db, LibrarySchema.version);
      await UnifiedLibraryCacheStore.upsertTrackState(
        db,
        const UserTrackState(
          canonicalId: 'USRC17607839',
          rating: 5,
          playCount: 42,
          pinned: true,
          localState: LocalTrackState.downloaded,
          localFilePath: '/music/song_128.mp3',
          cachedBytes: 3000000,
        ),
      );

      await QualityUpgraderService.applyUpgradedFile(
        db,
        canonicalId: 'USRC17607839',
        oldFilePath: '/music/song_128.mp3',
        newFilePath: '/music/song_hires.flac',
        newBytes: 32000000,
        bitrate: 1411,
        bitDepth: 24,
        sampleRate: 96000,
        format: 'flac',
      );

      final updated = await UnifiedLibraryCacheStore.getByCanonicalId(
        db,
        'USRC17607839',
      );
      expect(updated!.localFilePath, '/music/song_hires.flac');
      expect(updated.cachedBytes, 32000000);
      expect(updated.rating, 5);
      expect(updated.playCount, 42);
      expect(updated.pinned, isTrue);
    } finally {
      await db.close();
    }
  });
}
