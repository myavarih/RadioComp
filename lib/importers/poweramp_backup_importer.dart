import 'dart:io';

import 'package:archive/archive.dart';
import 'package:sqflite/sqflite.dart';

class PowerampImportedTrack {
  final String path;
  final String title;
  final String artist;
  final String album;
  final double rating;
  final int playCount;

  const PowerampImportedTrack({
    required this.path,
    this.title = '',
    this.artist = '',
    this.album = '',
    this.rating = 0,
    this.playCount = 0,
  });
}

class PowerampImportedPlaylist {
  final String name;
  final List<String> trackPaths;

  const PowerampImportedPlaylist({
    required this.name,
    required this.trackPaths,
  });
}

class PowerampImportResult {
  final List<PowerampImportedTrack> tracks;
  final List<PowerampImportedPlaylist> playlists;

  const PowerampImportResult({
    this.tracks = const [],
    this.playlists = const [],
  });
}

/// Extracts playlists, 1–5 star ratings, and play counts from a
/// `.poweramp-backup` ZIP archive containing Poweramp's SQLite database.
abstract final class PowerampBackupImporter {
  static Future<PowerampImportResult> importFromFile(
    String backupZipPath, {
    required Future<Database> Function(String dbPath) openDatabase,
    Directory? tempDirectory,
  }) async {
    final bytes = await File(backupZipPath).readAsBytes();
    final archive = ZipDecoder().decodeBytes(bytes);

    ArchiveFile? dbEntry;
    for (final file in archive) {
      if (!file.isFile) continue;
      final lower = file.name.toLowerCase();
      if (lower.endsWith('.db') || lower.contains('folders.db')) {
        dbEntry = file;
        break;
      }
    }
    if (dbEntry == null) {
      return const PowerampImportResult();
    }

    final workDir =
        tempDirectory ?? await Directory.systemTemp.createTemp('poweramp_imp_');
    final dbFile = File('${workDir.path}/poweramp_backup.db');
    await dbFile.writeAsBytes(dbEntry.content as List<int>);

    final db = await openDatabase(dbFile.path);
    try {
      return await extractFromDatabase(db);
    } finally {
      await db.close();
      if (tempDirectory == null && await workDir.exists()) {
        await workDir.delete(recursive: true);
      }
    }
  }

  static Future<PowerampImportResult> extractFromDatabase(Database db) async {
    final tables = (await db.rawQuery(
      "SELECT name FROM sqlite_master WHERE type = 'table'",
    )).map((r) => r['name'] as String).toSet();

    final tracks = <PowerampImportedTrack>[];
    if (tables.contains('folder_files')) {
      final rows = await db.query('folder_files');
      for (final row in rows) {
        final rating = ((row['rating'] as num?)?.toDouble() ?? 0).clamp(0.0, 5.0);
        final played = (row['played_times'] as num?)?.toInt() ?? 0;
        final name = (row['name'] as String? ?? '').trim();
        final title = (row['title_tag'] as String? ?? name).trim();
        final artist = (row['artist_tag'] as String? ?? '').trim();
        final album = (row['album_tag'] as String? ?? '').trim();
        if (name.isEmpty && title.isEmpty) continue;
        tracks.add(
          PowerampImportedTrack(
            path: name,
            title: title,
            artist: artist,
            album: album,
            rating: rating,
            playCount: played,
          ),
        );
      }
    }

    final playlists = <PowerampImportedPlaylist>[];
    if (tables.contains('playlists') && tables.contains('playlist_entries')) {
      final plRows = await db.query('playlists');
      for (final pl in plRows) {
        final plId = pl['_id'];
        final plName = (pl['playlist'] as String? ?? 'Imported').trim();
        final entries = await db.rawQuery(
          '''
          SELECT ff.name AS file_name
          FROM playlist_entries pe
          JOIN folder_files ff ON ff._id = pe.file_id
          WHERE pe.playlist_id = ?
          ORDER BY pe.sort ASC
          ''',
          [plId],
        );
        playlists.add(
          PowerampImportedPlaylist(
            name: plName,
            trackPaths: entries
                .map((e) => e['file_name'] as String? ?? '')
                .where((p) => p.isNotEmpty)
                .toList(),
          ),
        );
      }
    }

    return PowerampImportResult(tracks: tracks, playlists: playlists);
  }
}
