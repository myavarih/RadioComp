import 'dart:convert';
import 'dart:math' as math;

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/cloud/models/canonical_track.dart';
import 'package:mornye/models/unified_library_item.dart';
import 'package:mornye/providers/library_collections_provider.dart';
import 'package:mornye/providers/library_song_reads.dart';
import 'package:mornye/providers/playback_provider.dart';
import 'package:mornye/providers/settings_provider.dart';
import 'package:mornye/services/library_database.dart';

class MoodPoint {
  /// 0.0 (calm) .. 1.0 (high energy)
  final double energy;

  /// 0.0 (melancholic) .. 1.0 (euphoric/happy)
  final double valence;

  const MoodPoint(this.energy, this.valence);
}

enum SmartMixPreset {
  favorites('4–5★ Favorites', 'Your highest-rated tracks'),
  forgottenGems('Forgotten Gems', 'High-rated or rare tracks with low plays'),
  heavyRotation('Heavy Rotation', 'Your most played tracks'),
  recentlyAdded('Fresh Additions', 'Recently added to your library'),
  unplayed('Unplayed Discoveries', 'Tracks waiting for their first play'),
  highVoltage('High Voltage', 'Upbeat & energetic tracks'),
  lateNight('Late Night Chill', 'Calm & atmospheric vibes'),
  goldenHour('Golden Hour', 'Warm & uplifting favorites');

  final String title;
  final String subtitle;
  const SmartMixPreset(this.title, this.subtitle);
}

class TasteCluster {
  final String id;
  final String label;
  final List<UnifiedLibraryItem> tracks;
  final Color color;

  const TasteCluster({
    required this.id,
    required this.label,
    required this.tracks,
    required this.color,
  });
}

class TrackMixStats {
  final double rating;
  final int playCount;
  final List<String> tags;

  const TrackMixStats({
    this.rating = 0,
    this.playCount = 0,
    this.tags = const [],
  });
}

/// Local AI-free smart playlist, Mood Pad, and Taste Galaxy engine.
abstract final class SmartPlaylistGenerator {
  static String canonicalIdFor(UnifiedLibraryItem item) =>
      item.canonicalId ??
      CanonicalTrack.deriveCanonicalId(
        isrc: item.historyItem?.isrc ?? item.localItem?.isrc,
        artist: item.artistName,
        title: item.trackName,
        durationMs:
            ((item.historyItem?.duration ?? item.localItem?.duration ?? 0) *
                1000),
      );

  static Future<
    ({List<UnifiedLibraryItem> songs, Map<String, TrackMixStats> stats})
  >
  loadLibraryAndStats(WidgetRef ref) async {
    final includeLocal = ref.read(settingsProvider).localLibraryEnabled;
    final songs = await readLibrarySongs(includeLocal: includeLocal);
    final stats = <String, TrackMixStats>{};
    try {
      final db = await LibraryDatabase.instance.database;
      final rows = await db.query(
        'user_track_state',
        columns: ['canonical_id', 'rating', 'play_count', 'personal_tags'],
      );
      for (final row in rows) {
        final cid = row['canonical_id'] as String?;
        if (cid == null || cid.isEmpty) continue;
        var tags = const <String>[];
        try {
          final decoded = jsonDecode(row['personal_tags'] as String? ?? '[]');
          if (decoded is List) {
            tags = decoded.map((e) => e.toString().toLowerCase()).toList();
          }
        } catch (_) {}
        stats[cid] = TrackMixStats(
          rating: (row['rating'] as num?)?.toDouble() ?? 0,
          playCount: (row['play_count'] as num?)?.toInt() ?? 0,
          tags: tags,
        );
      }
    } catch (_) {}
    return (songs: songs, stats: stats);
  }

  static List<UnifiedLibraryItem> generateMoodMix(
    List<UnifiedLibraryItem> library,
    Map<String, TrackMixStats> stats,
    MoodPoint mood, {
    int limit = 25,
  }) {
    if (library.isEmpty) return const [];
    final scored = <(UnifiedLibraryItem, double)>[];
    for (final item in library) {
      final cid = canonicalIdFor(item);
      final st = stats[cid] ?? const TrackMixStats();
      final genre = (item.localItem?.genre ?? '').toLowerCase();
      final tags = st.tags.join(' ');
      final haystack = '$genre $tags ${item.trackName.toLowerCase()}';

      var estEnergy = 0.5;
      var estValence = 0.5;
      if (RegExp(r'rock|metal|edm|dance|gym|hip|rap|trap|phonk|electronic').hasMatch(haystack)) {
        estEnergy += 0.35;
      }
      if (RegExp(r'ambient|chill|acoustic|piano|sleep|lofi|ballad|jazz|latenight|study').hasMatch(haystack)) {
        estEnergy -= 0.35;
      }
      if (RegExp(r'pop|happy|dance|disco|funk|summer|upbeat').hasMatch(haystack)) {
        estValence += 0.3;
      }
      if (RegExp(r'sad|melanchol|dark|blues|emo|doom|rain').hasMatch(haystack)) {
        estValence -= 0.3;
      }

      final dist = math.sqrt(
        math.pow(mood.energy - estEnergy, 2) +
            math.pow(mood.valence - estValence, 2),
      );
      final score = (2.0 - dist) + (st.rating * 0.25);
      scored.add((item, score));
    }
    scored.sort((a, b) => b.$2.compareTo(a.$2));
    return scored.take(limit).map((e) => e.$1).toList();
  }

  static List<UnifiedLibraryItem> generatePresetMix(
    List<UnifiedLibraryItem> library,
    Map<String, TrackMixStats> stats,
    SmartMixPreset preset, {
    int limit = 25,
  }) {
    if (library.isEmpty) return const [];
    final list = List<UnifiedLibraryItem>.from(library);
    TrackMixStats stOf(UnifiedLibraryItem i) =>
        stats[canonicalIdFor(i)] ?? const TrackMixStats();

    switch (preset) {
      case SmartMixPreset.favorites:
        final favs = list.where((i) => stOf(i).rating >= 4.0).toList();
        final pool = favs.isNotEmpty ? favs : list;
        pool.sort((a, b) => stOf(b).rating.compareTo(stOf(a).rating));
        return pool.take(limit).toList();
      case SmartMixPreset.forgottenGems:
        list.sort((a, b) {
          final sa = stOf(a);
          final sb = stOf(b);
          final scoreA = (sa.rating + 1.0) / (1.0 + sa.playCount);
          final scoreB = (sb.rating + 1.0) / (1.0 + sb.playCount);
          return scoreB.compareTo(scoreA);
        });
        return list.take(limit).toList();
      case SmartMixPreset.heavyRotation:
        list.sort((a, b) => stOf(b).playCount.compareTo(stOf(a).playCount));
        return list.take(limit).toList();
      case SmartMixPreset.recentlyAdded:
        list.sort((a, b) => b.addedAt.compareTo(a.addedAt));
        return list.take(limit).toList();
      case SmartMixPreset.unplayed:
        final unplayed = list.where((i) => stOf(i).playCount == 0).toList();
        return (unplayed.isNotEmpty ? unplayed : list).take(limit).toList();
      case SmartMixPreset.highVoltage:
        return generateMoodMix(library, stats, const MoodPoint(0.9, 0.75), limit: limit);
      case SmartMixPreset.lateNight:
        return generateMoodMix(library, stats, const MoodPoint(0.2, 0.35), limit: limit);
      case SmartMixPreset.goldenHour:
        return generateMoodMix(library, stats, const MoodPoint(0.6, 0.85), limit: limit);
    }
  }

  static List<UnifiedLibraryItem> generatePromptMix(
    List<UnifiedLibraryItem> library,
    Map<String, TrackMixStats> stats,
    String prompt, {
    int limit = 25,
  }) {
    final tokens = prompt
        .toLowerCase()
        .replaceAll('#', ' ')
        .split(RegExp(r'\s+'))
        .where((t) => t.length >= 2)
        .toSet();
    if (tokens.isEmpty) {
      return generatePresetMix(library, stats, SmartMixPreset.favorites, limit: limit);
    }
    final scored = <(UnifiedLibraryItem, double)>[];
    for (final item in library) {
      final st = stats[canonicalIdFor(item)] ?? const TrackMixStats();
      final hay = [
        item.trackName,
        item.artistName,
        item.albumName,
        item.localItem?.genre ?? '',
        ...st.tags,
      ].join(' ').toLowerCase();
      var matches = 0.0;
      for (final tok in tokens) {
        if (hay.contains(tok)) matches += 2.0;
      }
      if (matches > 0) {
        scored.add((item, matches + st.rating * 0.2));
      }
    }
    if (scored.isEmpty) {
      return generateMoodMix(library, stats, const MoodPoint(0.55, 0.55), limit: limit);
    }
    scored.sort((a, b) => b.$2.compareTo(a.$2));
    return scored.take(limit).map((e) => e.$1).toList();
  }

  static List<TasteCluster> buildTasteClusters(
    List<UnifiedLibraryItem> library, {
    int maxClusters = 7,
  }) {
    const palette = [
      Color(0xFF00BFA5),
      Color(0xFF7C4DFF),
      Color(0xFFFF7043),
      Color(0xFF29B6F6),
      Color(0xFFFFCA28),
      Color(0xFFEC407A),
      Color(0xFF66BB6A),
    ];
    final groups = <String, List<UnifiedLibraryItem>>{};
    for (final item in library) {
      final genre = (item.localItem?.genre ?? '').trim();
      final key = genre.isNotEmpty
          ? genre.split(RegExp(r'[,;/]')).first.trim()
          : item.artistName.split(RegExp(r'[,;/]')).first.trim();
      if (key.isEmpty) continue;
      groups.putIfAbsent(key, () => []).add(item);
    }
    final sorted = groups.entries.toList()
      ..sort((a, b) => b.value.length.compareTo(a.value.length));
    return [
      for (var i = 0; i < sorted.length && i < maxClusters; i++)
        TasteCluster(
          id: 'cluster_$i',
          label: sorted[i].key,
          tracks: sorted[i].value,
          color: palette[i % palette.length],
        ),
    ];
  }

  static Future<void> playItems(
    WidgetRef ref,
    List<UnifiedLibraryItem> items, {
    bool shuffle = false,
  }) async {
    if (items.isEmpty) return;
    final list = List<UnifiedLibraryItem>.from(items);
    if (shuffle) list.shuffle();
    final tracks = [for (final item in list) item.toTrack()];
    await ref.read(playbackProvider.notifier).playTrackList(
      tracks,
      startIndex: 0,
      startPath: list.first.filePath.isEmpty ? null : list.first.filePath,
    );
  }

  static Future<String?> saveAsPlaylist(
    WidgetRef ref,
    String name,
    List<UnifiedLibraryItem> items,
  ) async {
    if (items.isEmpty) return null;
    final notifier = ref.read(libraryCollectionsProvider.notifier);
    final plId = await notifier.createPlaylist(name);
    await notifier.addTracksToPlaylist(
      plId,
      items.map((e) => e.toTrack()),
    );
    return plId;
  }
}
