/// Normalizes embedded ID3 `POPM` and Vorbis/FLAC `RATING` / `PLAY_COUNT`
/// metadata tags into RadioComp's 0–5 star scale and integer play counts.
class TagStats {
  final double rating;
  final int playCount;

  const TagStats({this.rating = 0, this.playCount = 0});
}

abstract final class TagStatsReader {
  /// Converts an ID3v2 POPM byte (0–255) to a 0–5 star rating using standard
  /// Poweramp / Windows Media Player / Winamp thresholds.
  static double popmToStars(int popm) {
    if (popm <= 0) return 0;
    if (popm >= 224) return 5;
    if (popm >= 160) return 4;
    if (popm >= 96) return 3;
    if (popm >= 32) return 2;
    return 1;
  }

  /// Parses raw tag map (case-insensitive keys) for `POPM`, `RATING`, and
  /// `PLAY_COUNT` / `PLAYCOUNT`.
  static TagStats parseTags(Map<String, String> tags) {
    final normalized = {
      for (final entry in tags.entries)
        entry.key.trim().toUpperCase(): entry.value.trim(),
    };

    var rating = 0.0;
    if (normalized.containsKey('RATING')) {
      final raw = double.tryParse(normalized['RATING']!) ?? 0;
      if (raw > 5 && raw <= 100) {
        // 0-100 percentage scale (e.g. Vorbis/MP4) -> 0-5 stars
        rating = (raw / 20.0).clamp(0.0, 5.0);
      } else {
        rating = raw.clamp(0.0, 5.0);
      }
    } else if (normalized.containsKey('POPM')) {
      final popm = int.tryParse(normalized['POPM']!) ?? 0;
      rating = popmToStars(popm);
    }

    final playRaw =
        normalized['PLAY_COUNT'] ??
        normalized['PLAYCOUNT'] ??
        normalized['FMPS_PLAYCOUNT'];
    final playCount = playRaw != null ? (int.tryParse(playRaw) ?? 0) : 0;

    return TagStats(
      rating: rating,
      playCount: playCount < 0 ? 0 : playCount,
    );
  }
}
