import 'dart:math';

/// Smart Shuffle modes supported by [SmartShuffleEngine].
enum SmartShuffleMode {
  trueRandom,
  favoritesWeighted,
  recencyWeighted,
  leastPlayed,
  albumShuffle,
}

/// Lightweight track descriptor for [SmartShuffleEngine].
class ShuffleCandidate {
  final String id;
  final String artist;
  final String album;
  final double rating;
  final int playCount;
  final DateTime? addedAt;
  final int trackNumber;

  const ShuffleCandidate({
    required this.id,
    required this.artist,
    this.album = '',
    this.rating = 0,
    this.playCount = 0,
    this.addedAt,
    this.trackNumber = 0,
  });
}

/// Generates smart-shuffled track orders with anti-repeat and artist spacing.
abstract final class SmartShuffleEngine {
  static List<T> shuffle<T>(
    List<T> items, {
    required SmartShuffleMode mode,
    required ShuffleCandidate Function(T item) describe,
    Random? random,
  }) {
    if (items.length <= 1) return List<T>.from(items);
    final rng = random ?? Random();

    if (mode == SmartShuffleMode.albumShuffle) {
      return _albumShuffle(items, describe: describe, rng: rng);
    }

    final descriptors = [for (final item in items) (item, describe(item))];
    final weights = [
      for (final (_, d) in descriptors) _weightFor(d, mode),
    ];

    final pool = List<int>.generate(descriptors.length, (i) => i);
    final result = <T>[];
    String? lastArtist;

    while (pool.isNotEmpty) {
      // Prefer candidates from a different artist than the previous track.
      final nonRepeating = [
        for (final idx in pool)
          if (lastArtist == null ||
              descriptors[idx].$2.artist.trim().toLowerCase() != lastArtist)
            idx,
      ];
      final candidates = nonRepeating.isNotEmpty ? nonRepeating : pool;
      final chosenPoolIdx = _weightedPick(candidates, weights, rng);
      pool.remove(chosenPoolIdx);
      result.add(descriptors[chosenPoolIdx].$1);
      final artist = descriptors[chosenPoolIdx].$2.artist.trim().toLowerCase();
      lastArtist = artist.isEmpty ? null : artist;
    }

    return result;
  }

  static double _weightFor(ShuffleCandidate c, SmartShuffleMode mode) =>
      switch (mode) {
        SmartShuffleMode.trueRandom => 1.0,
        SmartShuffleMode.favoritesWeighted =>
          c.rating >= 4.0 ? 4.0 : (c.rating >= 3.0 ? 2.0 : 1.0),
        SmartShuffleMode.recencyWeighted => () {
          if (c.addedAt == null) return 1.0;
          final ageDays = DateTime.now().difference(c.addedAt!).inDays.clamp(0, 365);
          return 1.0 + (365 - ageDays) / 90.0;
        }(),
        SmartShuffleMode.leastPlayed => 1.0 / (1.0 + c.playCount * 0.5),
        SmartShuffleMode.albumShuffle => 1.0,
      };

  static int _weightedPick(
    List<int> indices,
    List<double> weights,
    Random rng,
  ) {
    var total = 0.0;
    for (final idx in indices) {
      total += weights[idx];
    }
    if (total <= 0) return indices[rng.nextInt(indices.length)];
    var target = rng.nextDouble() * total;
    for (final idx in indices) {
      target -= weights[idx];
      if (target <= 0) return idx;
    }
    return indices.last;
  }

  static List<T> _albumShuffle<T>(
    List<T> items, {
    required ShuffleCandidate Function(T item) describe,
    required Random rng,
  }) {
    final groups = <String, List<(T, ShuffleCandidate)>>{};
    for (final item in items) {
      final d = describe(item);
      final key = d.album.trim().isEmpty ? d.id : d.album.trim().toLowerCase();
      groups.putIfAbsent(key, () => []).add((item, d));
    }
    final albumKeys = groups.keys.toList()..shuffle(rng);
    final result = <T>[];
    for (final key in albumKeys) {
      final tracks = groups[key]!
        ..sort((a, b) => a.$2.trackNumber.compareTo(b.$2.trackNumber));
      result.addAll(tracks.map((e) => e.$1));
    }
    return result;
  }
}
