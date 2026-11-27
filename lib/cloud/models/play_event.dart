/// Immutable append-only listen record for conflict-free additive play count
/// synchronization across devices.
class PlayEvent {
  final String eventId;
  final String userId;
  final String canonicalId;
  final String deviceId;
  final DateTime playedAt;
  final double listenRatio;

  const PlayEvent({
    required this.eventId,
    this.userId = '',
    required this.canonicalId,
    required this.deviceId,
    required this.playedAt,
    required this.listenRatio,
  });

  factory PlayEvent.fromJson(Map<String, dynamic> json) => PlayEvent(
    eventId: json['eventId'] as String? ?? '',
    userId: json['userId'] as String? ?? '',
    canonicalId: json['canonicalId'] as String? ?? '',
    deviceId: json['deviceId'] as String? ?? '',
    playedAt:
        DateTime.tryParse(json['playedAt']?.toString() ?? '') ??
        DateTime.fromMillisecondsSinceEpoch(0, isUtc: true),
    listenRatio: (json['listenRatio'] as num?)?.toDouble() ?? 0,
  );

  Map<String, dynamic> toJson() => {
    'eventId': eventId,
    'userId': userId,
    'canonicalId': canonicalId,
    'deviceId': deviceId,
    'playedAt': playedAt.toUtc().toIso8601String(),
    'listenRatio': listenRatio,
  };
}
