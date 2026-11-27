import 'package:sqflite/sqflite.dart';

/// Flags low-bitrate local tracks and upgrades them to high-res files while
/// preserving ratings, play counts, pinned status, tags, and playlists.
abstract final class QualityUpgraderService {
  /// Returns library rows whose bitrate is below [minBitrateKbps] (default 256)
  /// and not already lossless (`flac`, `alac`, `wav`, `aiff`).
  static Future<List<Map<String, Object?>>> findUpgradeCandidates(
    DatabaseExecutor db, {
    int minBitrateKbps = 256,
  }) {
    return db.rawQuery(
      '''
      SELECT id, canonical_id, track_name, artist_name, album_name, file_path, bitrate, format, rating, play_count
      FROM library
      WHERE LOWER(COALESCE(format, '')) NOT IN ('flac', 'alac', 'wav', 'aiff', 'dsd')
        AND (bitrate IS NULL OR bitrate < ?)
      ORDER BY rating DESC, play_count DESC
      ''',
      [minBitrateKbps],
    );
  }

  /// Rebinds [canonicalId] (and its `library` row) to [newFilePath] with
  /// updated audio quality metadata while preserving `rating`, `play_count`,
  /// `pinned`, `personal_tags`, and `note`.
  static Future<void> applyUpgradedFile(
    Database db, {
    required String canonicalId,
    required String oldFilePath,
    required String newFilePath,
    required int newBytes,
    int? bitrate,
    int? bitDepth,
    int? sampleRate,
    String? format,
  }) async {
    final now = DateTime.now().toUtc().toIso8601String();
    await db.transaction((txn) async {
      await txn.update(
        'user_track_state',
        {
          'local_state': 'downloaded',
          'local_file_path': newFilePath,
          'cached_bytes': newBytes,
          'updated_at': now,
        },
        where: 'canonical_id = ?',
        whereArgs: [canonicalId],
      );
      await txn.update(
        'library',
        {
          'file_path': newFilePath,
          'cached_bytes': newBytes,
          'bitrate': ?bitrate,
          'bit_depth': ?bitDepth,
          'sample_rate': ?sampleRate,
          'format': ?format,
        },
        where: 'canonical_id = ? OR file_path = ?',
        whereArgs: [canonicalId, oldFilePath],
      );
    });
  }
}
