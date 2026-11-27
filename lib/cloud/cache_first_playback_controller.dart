import 'dart:async';
import 'dart:io';

import 'package:mornye/cloud/models/user_track_state.dart';
import 'package:mornye/cloud/unified_library_cache_store.dart';
import 'package:sqflite/sqflite.dart';

/// Result of preparing a track for cache-first playback.
class CacheFirstPlaybackHandle {
  final String canonicalId;
  final String filePath;
  final LocalTrackState initialState;
  final Future<LocalTrackState> completion;

  const CacheFirstPlaybackHandle({
    required this.canonicalId,
    required this.filePath,
    required this.initialState,
    required this.completion,
  });
}

/// Streams a `cloud_only` or `partial` track to local cache while allowing
/// immediate playback, promoting it to `downloaded` upon completion.
class CacheFirstPlaybackController {
  final Database db;
  final Directory cacheDirectory;
  final void Function(String canonicalId, LocalTrackState state, int bytes)?
  onStateChanged;

  CacheFirstPlaybackController({
    required this.db,
    required this.cacheDirectory,
    this.onStateChanged,
  });

  /// Begins caching [chunkStream] to disk if not already `downloaded`.
  /// If a valid local file already exists for `downloaded`, returns immediately.
  Future<CacheFirstPlaybackHandle> startOrResume({
    required String canonicalId,
    required String title,
    required String artistName,
    required String albumName,
    String? coverUrl,
    String extension = 'm4a',
    required Stream<List<int>> Function() openStream,
  }) async {
    final existing = await UnifiedLibraryCacheStore.getByCanonicalId(
      db,
      canonicalId,
    );
    if (existing != null &&
        existing.localState == LocalTrackState.downloaded &&
        existing.localFilePath != null &&
        await File(existing.localFilePath!).exists()) {
      return CacheFirstPlaybackHandle(
        canonicalId: canonicalId,
        filePath: existing.localFilePath!,
        initialState: LocalTrackState.downloaded,
        completion: Future.value(LocalTrackState.downloaded),
      );
    }

    if (!await cacheDirectory.exists()) {
      await cacheDirectory.create(recursive: true);
    }
    final safeName = canonicalId.replaceAll(RegExp(r'[^A-Za-z0-9._-]'), '_');
    final targetPath =
        '${cacheDirectory.path}${Platform.pathSeparator}$safeName.$extension';
    final partialPath = '$targetPath.part';

    await UnifiedLibraryCacheStore.markPartial(
      db,
      canonicalId: canonicalId,
      title: title,
      artistName: artistName,
      albumName: albumName,
      coverUrl: coverUrl,
      localFilePath: partialPath,
      cachedBytes: 0,
    );
    onStateChanged?.call(canonicalId, LocalTrackState.partial, 0);

    final completer = Completer<LocalTrackState>();
    unawaited(
      _writeStreamToCache(
        canonicalId: canonicalId,
        partialPath: partialPath,
        targetPath: targetPath,
        openStream: openStream,
        completer: completer,
      ),
    );

    return CacheFirstPlaybackHandle(
      canonicalId: canonicalId,
      filePath: partialPath,
      initialState: LocalTrackState.partial,
      completion: completer.future,
    );
  }

  Future<void> _writeStreamToCache({
    required String canonicalId,
    required String partialPath,
    required String targetPath,
    required Stream<List<int>> Function() openStream,
    required Completer<LocalTrackState> completer,
  }) async {
    final partialFile = File(partialPath);
    IOSink? sink;
    var totalBytes = 0;
    try {
      sink = partialFile.openWrite();
      await for (final chunk in openStream()) {
        sink.add(chunk);
        totalBytes += chunk.length;
        onStateChanged?.call(canonicalId, LocalTrackState.partial, totalBytes);
      }
      await sink.flush();
      await sink.close();
      sink = null;

      final targetFile = File(targetPath);
      if (await targetFile.exists()) {
        await targetFile.delete();
      }
      await partialFile.rename(targetPath);

      await UnifiedLibraryCacheStore.promoteToDownloaded(
        db,
        canonicalId: canonicalId,
        localFilePath: targetPath,
        cachedBytes: totalBytes,
      );
      onStateChanged?.call(
        canonicalId,
        LocalTrackState.downloaded,
        totalBytes,
      );
      if (!completer.isCompleted) {
        completer.complete(LocalTrackState.downloaded);
      }
    } catch (_) {
      await sink?.close();
      if (await partialFile.exists()) {
        try {
          await partialFile.delete();
        } catch (_) {}
      }
      await UnifiedLibraryCacheStore.evictToCloudOnly(db, canonicalId);
      onStateChanged?.call(canonicalId, LocalTrackState.cloudOnly, 0);
      if (!completer.isCompleted) {
        completer.complete(LocalTrackState.cloudOnly);
      }
    }
  }
}
