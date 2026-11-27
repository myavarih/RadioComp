import 'dart:convert';
import 'package:http/http.dart' as http;

/// On-demand artist biography & metadata lookup via MusicBrainz / Wikipedia
/// (no VPN required) with in-memory session caching.
class ArtistBioInfo {
  final String summary;
  final String? source;

  const ArtistBioInfo({required this.summary, this.source});
}

abstract final class ArtistBioService {
  static final Map<String, ArtistBioInfo?> _cache = {};

  static Future<ArtistBioInfo?> fetchBio(String artistName) async {
    final key = artistName.trim().toLowerCase();
    if (key.isEmpty) return null;
    if (_cache.containsKey(key)) return _cache[key];

    try {
      final encoded = Uri.encodeComponent(artistName.trim());
      final uri = Uri.parse(
        'https://en.wikipedia.org/api/rest_v1/page/summary/$encoded',
      );
      final response = await http
          .get(uri, headers: {'Accept': 'application/json'})
          .timeout(const Duration(seconds: 6));
      if (response.statusCode == 200) {
        final data = jsonDecode(response.body) as Map<String, dynamic>;
        final extract = (data['extract'] as String? ?? '').trim();
        if (extract.isNotEmpty) {
          final info = ArtistBioInfo(summary: extract, source: 'Wikipedia');
          _cache[key] = info;
          return info;
        }
      }
    } catch (_) {}

    _cache[key] = null;
    return null;
  }
}
