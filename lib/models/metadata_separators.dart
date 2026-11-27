/// Download-only formatting preferences. Empty values preserve provider tags.
class MetadataSeparators {
  static const fields = ['artist', 'album_artist', 'composer', 'genre'];
  final String artist;
  final String albumArtist;
  final String composer;
  final String genre;

  const MetadataSeparators({
    this.artist = '',
    this.albumArtist = '',
    this.composer = '',
    this.genre = '',
  });

  factory MetadataSeparators.fromJson(Map<String, dynamic> json) =>
      MetadataSeparators(
        artist: validSeparator(json['artist']),
        albumArtist: validSeparator(json['album_artist']),
        composer: validSeparator(json['composer']),
        genre: validSeparator(json['genre']),
      );

  static String validSeparator(Object? value) {
    if (value is! String ||
        value.length > 16 ||
        value.contains(RegExp(r'[\x00-\x1f\x7f]'))) {
      return '';
    }
    return value;
  }

  Map<String, String> toJson() => {
    'artist': artist,
    'album_artist': albumArtist,
    'composer': composer,
    'genre': genre,
  };

  bool get isDefault => toJson().values.every((value) => value.isEmpty);

  MetadataSeparators withField(String field, String separator) =>
      MetadataSeparators.fromJson({...toJson(), field: separator});

  Map<String, String> get writerFields => {
    for (final entry in toJson().entries)
      if (entry.value.isNotEmpty) '${entry.key}_separator': entry.value,
  };
}

// Commas and semicolons delimit provider lists. Never split band-name words,
// ampersands, or slashes (AC/DC, R&B, Florence and the Machine).
final _metadataListSeparator = RegExp(r'\s*[,;]\s*');

String formatMetadataTagValue(String value, String separator) {
  if (MetadataSeparators.validSeparator(separator).isEmpty) return value;
  return value
      .split(_metadataListSeparator)
      .map((part) => part.trim())
      .where((part) => part.isNotEmpty)
      .join(separator);
}

/// Splits multi-artist strings using configurable separators while protecting
/// band/artist names in the exception whitelist (e.g. `AC/DC`, `Tyler, The Creator`).
abstract final class ArtistSplitter {
  static const List<String> defaultSeparators = [
    '/',
    'feat.',
    'ft.',
    '&',
    ';',
    ',',
  ];

  static const List<String> defaultExceptions = [
    'AC/DC',
    'Tyler, The Creator',
    'Simon & Garfunkel',
    'Florence + The Machine',
    'Earth, Wind & Fire',
    'Crosby, Stills, Nash & Young',
    'Hall & Oates',
  ];

  static List<String> split(
    String rawArtists, {
    List<String>? separators,
    List<String>? exceptions,
  }) {
    final raw = rawArtists.trim();
    if (raw.isEmpty) return const [];

    final activeExceptions = exceptions ?? defaultExceptions;
    final activeSeparators = (separators ?? defaultSeparators)
        .where((s) => s.trim().isNotEmpty)
        .toList();
    if (activeSeparators.isEmpty) return [raw];

    // Replace known exceptions with temporary tokens before splitting.
    var working = raw;
    final restored = <String, String>{};
    for (var i = 0; i < activeExceptions.length; i++) {
      final ex = activeExceptions[i].trim();
      if (ex.isEmpty) continue;
      final pattern = RegExp(RegExp.escape(ex), caseSensitive: false);
      if (pattern.hasMatch(working)) {
        final token = '__EXC_${i}__';
        working = working.replaceAllMapped(pattern, (m) {
          restored[token] = m.group(0)!;
          return token;
        });
      }
    }

    // Build regex matching word separators (`feat.`, `ft.`, `with`) with
    // boundary awareness, and symbol separators (`/`, `&`, `;`, `,`) directly.
    final escaped = activeSeparators.map((sep) {
      final s = sep.trim();
      if (RegExp(r'^[A-Za-z0-9.]+$').hasMatch(s)) {
        final base = RegExp.escape(s.endsWith('.') ? s.substring(0, s.length - 1) : s);
        return s.endsWith('.')
            ? r'\s+\b' + base + r'\.?(?=\s|$)\s*'
            : r'\s+\b' + base + r'\b\s*';
      }
      return r'\s*' + RegExp.escape(s) + r'\s*';
    }).join('|');

    final parts = working
        .split(RegExp(escaped, caseSensitive: false))
        .map((part) {
          var p = part.trim();
          for (final entry in restored.entries) {
            p = p.replaceAll(entry.key, entry.value);
          }
          return p.trim();
        })
        .where((part) => part.isNotEmpty)
        .toList(growable: false);

    return parts.isEmpty ? [raw] : parts;
  }
}

Map<String, String> formatDownloadTagFields(
  Map<String, String> fields,
  MetadataSeparators separators,
) {
  final selected = separators.toJson();
  return {
    for (final entry in fields.entries)
      entry.key: formatMetadataTagValue(entry.value, selected[entry.key] ?? ''),
  };
}
