import 'dart:convert';
import 'package:http/http.dart' as http;

class SongDeepInfo {
  final String? summary;
  final String? source;
  final String? releaseDate;
  final String? country;
  final List<String> credits;

  const SongDeepInfo({
    this.summary,
    this.source,
    this.releaseDate,
    this.country,
    this.credits = const [],
  });

  bool get isEmpty =>
      (summary == null || summary!.isEmpty) &&
      (releaseDate == null || releaseDate!.isEmpty) &&
      credits.isEmpty;
}

/// On-demand (fetched only when tapped) Song Facts & MusicBrainz credits
/// lookup — 100% VPN-free and session-cached.
abstract final class SongDeepInfoService {
  static final Map<String, SongDeepInfo> _cache = {};

  static Future<SongDeepInfo> fetch({
    required String title,
    required String artist,
  }) async {
    final key = '${artist.trim().toLowerCase()}|${title.trim().toLowerCase()}';
    if (key == '|') return const SongDeepInfo();
    final cached = _cache[key];
    if (cached != null) return cached;

    String? summary;
    String? source;
    String? releaseDate;
    String? country;
    final credits = <String>[];

    // 1. Wikipedia Song Summary (optional, clean)
    try {
      final cleanTitle = title.replaceAll(RegExp(r'\s*\([^)]*\)'), '').trim();
      final wikiUri = Uri.parse(
        'https://en.wikipedia.org/api/rest_v1/page/summary/${Uri.encodeComponent(cleanTitle)}',
      );
      final resp = await http
          .get(wikiUri, headers: {'Accept': 'application/json'})
          .timeout(const Duration(seconds: 5));
      if (resp.statusCode == 200) {
        final json = jsonDecode(resp.body) as Map<String, dynamic>?;
        final extract = (json?['extract'] as String? ?? '').trim();
        final desc = (json?['description'] as String? ?? '').toLowerCase();
        if (extract.isNotEmpty &&
            (desc.contains('song') ||
                desc.contains('single') ||
                desc.contains('track') ||
                extract.toLowerCase().contains(artist.trim().toLowerCase()))) {
          summary = extract;
          source = 'Wikipedia';
        }
      }
    } catch (_) {}

    // 2. MusicBrainz Recording Metadata
    try {
      final query = Uri.encodeQueryComponent(
        'recording:"${title.trim()}" AND artist:"${artist.trim()}"',
      );
      final mbUri = Uri.parse(
        'https://musicbrainz.org/ws/2/recording/?query=$query&limit=1&fmt=json',
      );
      final resp = await http
          .get(
            mbUri,
            headers: {
              'Accept': 'application/json',
              'User-Agent': 'RadioComp/1.0 (https://github.com/myavarih/RadioComp)',
            },
          )
          .timeout(const Duration(seconds: 6));
      if (resp.statusCode == 200) {
        final json = jsonDecode(resp.body) as Map<String, dynamic>?;
        final recordings = (json?['recordings'] as List<dynamic>? ?? const []);
        if (recordings.isNotEmpty && recordings.first is Map<String, dynamic>) {
          final rec = recordings.first as Map<String, dynamic>;
          releaseDate = rec['first-release-date'] as String?;
          final releases = (rec['releases'] as List<dynamic>? ?? const []);
          if (releases.isNotEmpty && releases.first is Map<String, dynamic>) {
            final rel = releases.first as Map<String, dynamic>;
            country = rel['country'] as String?;
            final relTitle = rel['title'] as String?;
            if (relTitle != null && relTitle.isNotEmpty) {
              credits.add('Release: $relTitle');
            }
          }
          final artistCredits =
              (rec['artist-credit'] as List<dynamic>? ?? const []);
          for (final ac in artistCredits) {
            if (ac is Map<String, dynamic>) {
              final name = ac['name'] as String?;
              if (name != null && name.isNotEmpty) {
                credits.add('Artist: $name');
              }
            }
          }
        }
      }
    } catch (_) {}

    final info = SongDeepInfo(
      summary: summary,
      source: source,
      releaseDate: releaseDate,
      country: country,
      credits: credits,
    );
    _cache[key] = info;
    return info;
  }
}
