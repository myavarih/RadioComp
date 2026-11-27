import 'dart:convert';
import 'package:crypto/crypto.dart';

/// Deduplicated canonical track identity keyed by ISRC or a deterministic
/// `local:<hash>` fallback when no ISRC exists.
class CanonicalTrack {
  final String canonicalId;
  final String title;
  final List<String> artists;
  final String album;
  final int durationMs;
  final String? coverUrl;
  final Map<String, String> sourceIds;
  final List<String> genres;
  final List<String> moodTags;
  final int? popularity;

  const CanonicalTrack({
    required this.canonicalId,
    required this.title,
    required this.artists,
    this.album = '',
    this.durationMs = 0,
    this.coverUrl,
    this.sourceIds = const {},
    this.genres = const [],
    this.moodTags = const [],
    this.popularity,
  });

  /// Generates a deterministic canonical ID: prefers normalized ISRC, falling
  /// back to `local:<sha256_prefix>` from artist + title + duration.
  static String deriveCanonicalId({
    String? isrc,
    required String artist,
    required String title,
    int durationMs = 0,
  }) {
    final cleanIsrc = isrc?.trim().toUpperCase() ?? '';
    if (cleanIsrc.isNotEmpty) return cleanIsrc;
    final norm =
        '${artist.trim().toLowerCase()}|${title.trim().toLowerCase()}|${durationMs ~/ 1000}';
    final digest = sha256.convert(utf8.encode(norm)).toString();
    return 'local:${digest.substring(0, 16)}';
  }

  factory CanonicalTrack.fromJson(Map<String, dynamic> json) => CanonicalTrack(
    canonicalId: json['canonicalId'] as String? ?? '',
    title: json['title'] as String? ?? '',
    artists: (json['artists'] as List<dynamic>? ?? const [])
        .map((e) => e.toString())
        .toList(),
    album: json['album'] as String? ?? '',
    durationMs: (json['durationMs'] as num?)?.toInt() ?? 0,
    coverUrl: json['coverUrl'] as String?,
    sourceIds: (json['sourceIds'] as Map<String, dynamic>? ?? const {}).map(
      (k, v) => MapEntry(k, v.toString()),
    ),
    genres: (json['genres'] as List<dynamic>? ?? const [])
        .map((e) => e.toString())
        .toList(),
    moodTags: (json['moodTags'] as List<dynamic>? ?? const [])
        .map((e) => e.toString())
        .toList(),
    popularity: (json['popularity'] as num?)?.toInt(),
  );

  Map<String, dynamic> toJson() => {
    'canonicalId': canonicalId,
    'title': title,
    'artists': artists,
    'album': album,
    'durationMs': durationMs,
    if (coverUrl != null) 'coverUrl': coverUrl,
    'sourceIds': sourceIds,
    'genres': genres,
    'moodTags': moodTags,
    if (popularity != null) 'popularity': popularity,
  };

  CanonicalTrack copyWith({
    String? canonicalId,
    String? title,
    List<String>? artists,
    String? album,
    int? durationMs,
    String? coverUrl,
    Map<String, String>? sourceIds,
    List<String>? genres,
    List<String>? moodTags,
    int? popularity,
  }) => CanonicalTrack(
    canonicalId: canonicalId ?? this.canonicalId,
    title: title ?? this.title,
    artists: artists ?? this.artists,
    album: album ?? this.album,
    durationMs: durationMs ?? this.durationMs,
    coverUrl: coverUrl ?? this.coverUrl,
    sourceIds: sourceIds ?? this.sourceIds,
    genres: genres ?? this.genres,
    moodTags: moodTags ?? this.moodTags,
    popularity: popularity ?? this.popularity,
  );
}
