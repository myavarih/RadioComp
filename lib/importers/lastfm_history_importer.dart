import 'dart:convert';
import 'package:http/http.dart' as http;

class LastfmTrackStat {
  final String artist;
  final String title;
  final int playCount;
  final bool loved;

  const LastfmTrackStat({
    required this.artist,
    required this.title,
    this.playCount = 0,
    this.loved = false,
  });
}

/// Imports play counts (`user.getTopTracks`) and loved tracks
/// (`user.getLovedTracks`) from a Last.fm user profile.
class LastfmHistoryImporter {
  final http.Client _client;

  LastfmHistoryImporter({http.Client? client})
    : _client = client ?? http.Client();

  Future<List<LastfmTrackStat>> fetchTopTracks({
    required String username,
    required String apiKey,
    int limit = 200,
  }) async {
    final uri = Uri.https('ws.audioscrobbler.com', '/2.0/', {
      'method': 'user.gettoptracks',
      'user': username,
      'api_key': apiKey,
      'format': 'json',
      'limit': limit.toString(),
    });
    final response = await _client.get(uri).timeout(const Duration(seconds: 15));
    if (response.statusCode != 200) {
      throw HttpException(
        'Last.fm returned ${response.statusCode}',
        uri: uri,
      );
    }
    final decoded = jsonDecode(response.body) as Map<String, dynamic>;
    final topTracks = decoded['toptracks'] as Map<String, dynamic>?;
    final tracks = (topTracks?['track'] as List<dynamic>? ?? const []);
    return [
      for (final raw in tracks.whereType<Map<String, dynamic>>())
        LastfmTrackStat(
          title: raw['name'] as String? ?? '',
          artist:
              ((raw['artist'] as Map<String, dynamic>?)?['name'] as String?) ??
              '',
          playCount: int.tryParse('${raw['playcount'] ?? 0}') ?? 0,
        ),
    ];
  }

  Future<Set<String>> fetchLovedTrackKeys({
    required String username,
    required String apiKey,
    int limit = 200,
  }) async {
    final uri = Uri.https('ws.audioscrobbler.com', '/2.0/', {
      'method': 'user.getlovedtracks',
      'user': username,
      'api_key': apiKey,
      'format': 'json',
      'limit': limit.toString(),
    });
    final response = await _client.get(uri).timeout(const Duration(seconds: 15));
    if (response.statusCode != 200) return const {};
    final decoded = jsonDecode(response.body) as Map<String, dynamic>;
    final lovedTracks = decoded['lovedtracks'] as Map<String, dynamic>?;
    final tracks = (lovedTracks?['track'] as List<dynamic>? ?? const []);
    return {
      for (final raw in tracks.whereType<Map<String, dynamic>>())
        '${(((raw['artist'] as Map<String, dynamic>?)?['name'] as String?) ?? '').trim().toLowerCase()}|${(raw['name'] as String? ?? '').trim().toLowerCase()}',
    };
  }
}

class HttpException implements Exception {
  final String message;
  final Uri uri;
  const HttpException(this.message, {required this.uri});
  @override
  String toString() => 'HttpException: $message ($uri)';
}
