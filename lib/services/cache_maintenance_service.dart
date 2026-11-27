import 'dart:io';
import 'dart:isolate';

import 'package:flutter/services.dart';
import 'package:mornye/cloud/models/user_track_state.dart';
import 'package:mornye/cloud/unified_library_cache_store.dart';
import 'package:mornye/services/platform_bridge.dart';
import 'package:sqflite/sqflite.dart';

class DirectoryStats {
  final int fileCount;
  final int totalSizeBytes;

  const DirectoryStats({required this.fileCount, required this.totalSizeBytes});
}

/// Directory sizing and clearing for the cache management page.
abstract final class CacheMaintenanceService {
  static Future<DirectoryStats> scanDirectory(
    Directory directory, {
    bool followLinks = false,
  }) async {
    final path = directory.absolute.path;
    final Map<String, dynamic> result;
    try {
      result = await PlatformBridge.runNativeDataJob({
        'operation': 'directory_stats',
        'path': path,
        'follow_links': followLinks,
      });
    } on MissingPluginException {
      return Isolate.run(() => _scanDirectoryFallback(path, followLinks));
    }
    final fileCount = result['file_count'];
    final totalSize = result['total_size_bytes'];
    if (fileCount is! int ||
        fileCount < 0 ||
        totalSize is! int ||
        totalSize < 0) {
      throw StateError('Invalid native directory statistics');
    }
    return DirectoryStats(fileCount: fileCount, totalSizeBytes: totalSize);
  }

  static Future<DirectoryStats> _scanDirectoryFallback(
    String path,
    bool followLinks,
  ) async {
    final directory = Directory(path);
    if (!await directory.exists()) {
      return const DirectoryStats(fileCount: 0, totalSizeBytes: 0);
    }

    var fileCount = 0;
    var totalSize = 0;

    try {
      await for (final entity in directory.list(
        recursive: true,
        followLinks: followLinks,
      )) {
        if (entity is File) {
          fileCount++;
          totalSize += await entity.length();
        }
      }
    } catch (_) {}

    return DirectoryStats(fileCount: fileCount, totalSizeBytes: totalSize);
  }

  static Future<void> clearDirectoryContents(String path) async {
    final directory = Directory(path);
    if (!await directory.exists()) return;

    try {
      final entities = <FileSystemEntity>[];
      await for (final entity in directory.list(followLinks: false)) {
        entities.add(entity);
      }

      const deleteChunkSize = 24;
      for (var i = 0; i < entities.length; i += deleteChunkSize) {
        final end = (i + deleteChunkSize < entities.length)
            ? i + deleteChunkSize
            : entities.length;
        final chunk = entities.sublist(i, end);
        await Future.wait(
          chunk.map((entity) async {
            try {
              await entity.delete(recursive: true);
            } catch (_) {}
          }),
        );
      }
    } catch (_) {}

    try {
      await directory.create(recursive: true);
    } catch (_) {}
  }

  /// Evicts oldest unpinned cached tracks back to `cloud_only` until total
  /// cached bytes are within [cacheCapMb] (0 = unlimited). Preserves all
  /// metadata, ratings, play counts, and tags in `user_track_state`.
  static Future<int> enforceCacheCap({
    required Database db,
    required int cacheCapMb,
    Future<void> Function(String filePath)? deleteFile,
  }) async {
    if (cacheCapMb <= 0) return 0;
    final capBytes = cacheCapMb * 1024 * 1024;

    final rows = await db.query(
      'user_track_state',
      columns: ['canonical_id', 'local_file_path', 'cached_bytes', 'pinned'],
      where: 'local_state = ?',
      whereArgs: [LocalTrackState.downloaded.dbValue],
      orderBy: 'updated_at ASC',
    );

    var totalBytes = 0;
    for (final row in rows) {
      totalBytes += (row['cached_bytes'] as num?)?.toInt() ?? 0;
    }
    if (totalBytes <= capBytes) return 0;

    var evictedCount = 0;
    for (final row in rows) {
      if (totalBytes <= capBytes) break;
      final isPinned = (row['pinned'] as num?)?.toInt() == 1;
      if (isPinned) continue;

      final canonicalId = row['canonical_id'] as String?;
      final filePath = row['local_file_path'] as String?;
      final bytes = (row['cached_bytes'] as num?)?.toInt() ?? 0;
      if (canonicalId == null || canonicalId.isEmpty) continue;

      if (filePath != null && filePath.isNotEmpty) {
        if (deleteFile != null) {
          await deleteFile(filePath);
        } else {
          final file = File(filePath);
          if (await file.exists()) {
            try {
              await file.delete();
            } catch (_) {}
          }
        }
      }

      await UnifiedLibraryCacheStore.evictToCloudOnly(db, canonicalId);
      totalBytes -= bytes;
      evictedCount++;
    }
    return evictedCount;
  }
}
