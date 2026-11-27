import 'dart:convert';

import 'package:mornye/cloud/models/canonical_track.dart';
import 'package:mornye/cloud/models/user_track_state.dart';
import 'package:sqflite/sqflite.dart';

/// Manages `user_track_state` persistence for unified `cloud_only`,
/// `partial`, and `downloaded` library entries.
abstract final class UnifiedLibraryCacheStore {
  static Future<void> upsertTrackState(
    DatabaseExecutor db,
    UserTrackState state, {
    CanonicalTrack? track,
  }) async {
    final now = (state.updatedAt ?? DateTime.now().toUtc())
        .toUtc()
        .toIso8601String();
    await db.insert(
      'user_track_state',
      {
        'canonical_id': state.canonicalId,
        'title': track?.title ?? '',
        'artist_name': track?.artists.join(', ') ?? '',
        'album_name': track?.album ?? '',
        'duration_ms': track?.durationMs ?? 0,
        'cover_url': track?.coverUrl,
        'rating': state.rating,
        'rating_updated_at': state.ratingUpdatedAt?.toUtc().toIso8601String(),
        'play_count': state.playCount,
        'liked': state.liked ? 1 : 0,
        'pinned': state.pinned ? 1 : 0,
        'personal_tags': jsonEncode(state.personalTags),
        'note': state.note,
        'local_state': state.localState.dbValue,
        'local_file_path': state.localFilePath,
        'cached_bytes': state.cachedBytes,
        'updated_at': now,
      },
      conflictAlgorithm: ConflictAlgorithm.replace,
    );
  }

  /// Registers or updates a track as `partial` while downloading/caching.
  /// Preserves existing rating, play_count, pinned, and notes if already present.
  static Future<void> markPartial(
    DatabaseExecutor db, {
    required String canonicalId,
    required String title,
    required String artistName,
    required String albumName,
    String? coverUrl,
    String? localFilePath,
    int cachedBytes = 0,
  }) async {
    final now = DateTime.now().toUtc().toIso8601String();
    final updated = await db.update(
      'user_track_state',
      {
        'local_state': LocalTrackState.partial.dbValue,
        'local_file_path': ?localFilePath,
        'cached_bytes': cachedBytes,
        'updated_at': now,
      },
      where: 'canonical_id = ?',
      whereArgs: [canonicalId],
    );
    if (updated == 0) {
      await db.insert(
        'user_track_state',
        {
          'canonical_id': canonicalId,
          'title': title,
          'artist_name': artistName,
          'album_name': albumName,
          'cover_url': coverUrl,
          'local_state': LocalTrackState.partial.dbValue,
          'local_file_path': localFilePath,
          'cached_bytes': cachedBytes,
          'updated_at': now,
        },
        conflictAlgorithm: ConflictAlgorithm.ignore,
      );
    }
  }

  /// Promotes a `partial` or `cloud_only` track to `downloaded`.
  static Future<void> promoteToDownloaded(
    DatabaseExecutor db, {
    required String canonicalId,
    required String localFilePath,
    required int cachedBytes,
  }) async {
    final now = DateTime.now().toUtc().toIso8601String();
    await db.update(
      'user_track_state',
      {
        'local_state': LocalTrackState.downloaded.dbValue,
        'local_file_path': localFilePath,
        'cached_bytes': cachedBytes,
        'updated_at': now,
      },
      where: 'canonical_id = ?',
      whereArgs: [canonicalId],
    );
  }

  /// Evicts a cached file back to `cloud_only` while retaining all user
  /// metadata (rating, play count, tags, notes, playlist membership).
  static Future<void> evictToCloudOnly(
    DatabaseExecutor db,
    String canonicalId,
  ) async {
    final now = DateTime.now().toUtc().toIso8601String();
    await db.update(
      'user_track_state',
      {
        'local_state': LocalTrackState.cloudOnly.dbValue,
        'local_file_path': null,
        'cached_bytes': 0,
        'updated_at': now,
      },
      where: 'canonical_id = ?',
      whereArgs: [canonicalId],
    );
  }

  static Future<UserTrackState?> getByCanonicalId(
    DatabaseExecutor db,
    String canonicalId,
  ) async {
    final rows = await db.query(
      'user_track_state',
      where: 'canonical_id = ?',
      whereArgs: [canonicalId],
      limit: 1,
    );
    if (rows.isEmpty) return null;
    return _rowToState(rows.first);
  }

  static Future<List<UserTrackState>> listByLocalState(
    DatabaseExecutor db, {
    LocalTrackState? filter,
  }) async {
    final rows = await db.query(
      'user_track_state',
      where: filter == null ? null : 'local_state = ?',
      whereArgs: filter == null ? null : [filter.dbValue],
      orderBy: 'updated_at DESC',
    );
    return rows.map(_rowToState).toList();
  }

  static UserTrackState _rowToState(Map<String, Object?> row) {
    final tagsRaw = row['personal_tags'] as String? ?? '[]';
    List<String> tags = const [];
    try {
      tags = (jsonDecode(tagsRaw) as List<dynamic>)
          .map((e) => e.toString())
          .toList();
    } catch (_) {}

    return UserTrackState(
      canonicalId: row['canonical_id'] as String? ?? '',
      rating: (row['rating'] as num?)?.toDouble() ?? 0,
      ratingUpdatedAt: row['rating_updated_at'] != null
          ? DateTime.tryParse(row['rating_updated_at'] as String)
          : null,
      playCount: (row['play_count'] as num?)?.toInt() ?? 0,
      liked: (row['liked'] as num?)?.toInt() == 1,
      pinned: (row['pinned'] as num?)?.toInt() == 1,
      personalTags: tags,
      note: row['note'] as String?,
      localState: LocalTrackState.fromDbValue(row['local_state'] as String?),
      localFilePath: row['local_file_path'] as String?,
      cachedBytes: (row['cached_bytes'] as num?)?.toInt() ?? 0,
      updatedAt: row['updated_at'] != null
          ? DateTime.tryParse(row['updated_at'] as String)
          : null,
    );
  }
}
