import 'canonical_track.dart';
import 'play_event.dart';
import 'user_track_state.dart';

/// Incremental metadata & event delta exchanged during cloud sync.
class SyncDelta {
  final String? cursor;
  final List<CanonicalTrack> tracks;
  final List<UserTrackState> userStates;
  final List<PlayEvent> playEvents;
  final DateTime serverTime;

  const SyncDelta({
    this.cursor,
    this.tracks = const [],
    this.userStates = const [],
    this.playEvents = const [],
    required this.serverTime,
  });

  bool get isEmpty =>
      tracks.isEmpty && userStates.isEmpty && playEvents.isEmpty;

  factory SyncDelta.fromJson(Map<String, dynamic> json) => SyncDelta(
    cursor: json['cursor'] as String?,
    tracks: (json['tracks'] as List<dynamic>? ?? const [])
        .whereType<Map<String, dynamic>>()
        .map(CanonicalTrack.fromJson)
        .toList(),
    userStates: (json['userStates'] as List<dynamic>? ?? const [])
        .whereType<Map<String, dynamic>>()
        .map(UserTrackState.fromJson)
        .toList(),
    playEvents: (json['playEvents'] as List<dynamic>? ?? const [])
        .whereType<Map<String, dynamic>>()
        .map(PlayEvent.fromJson)
        .toList(),
    serverTime:
        DateTime.tryParse(json['serverTime']?.toString() ?? '') ??
        DateTime.now().toUtc(),
  );

  Map<String, dynamic> toJson() => {
    if (cursor != null) 'cursor': cursor,
    'tracks': tracks.map((t) => t.toJson()).toList(),
    'userStates': userStates.map((s) => s.toJson()).toList(),
    'playEvents': playEvents.map((e) => e.toJson()).toList(),
    'serverTime': serverTime.toUtc().toIso8601String(),
  };
}
