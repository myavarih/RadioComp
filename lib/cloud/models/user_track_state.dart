/// Local storage availability state for a unified library track.
enum LocalTrackState {
  cloudOnly('cloud_only'),
  partial('partial'),
  downloaded('downloaded');

  final String dbValue;
  const LocalTrackState(this.dbValue);

  static LocalTrackState fromDbValue(String? raw) => switch (raw) {
    'cloud_only' => LocalTrackState.cloudOnly,
    'partial' => LocalTrackState.partial,
    _ => LocalTrackState.downloaded,
  };
}

/// Per-user synced state for a [CanonicalTrack] combined with device-local
/// cache state (`localState`, `localFilePath`, `cachedBytes`).
class UserTrackState {
  final String userId;
  final String canonicalId;
  final double rating;
  final DateTime? ratingUpdatedAt;
  final int playCount;
  final bool liked;
  final bool pinned;
  final List<String> personalTags;
  final String? note;
  final LocalTrackState localState;
  final String? localFilePath;
  final int cachedBytes;
  final DateTime? updatedAt;

  const UserTrackState({
    this.userId = '',
    required this.canonicalId,
    this.rating = 0,
    this.ratingUpdatedAt,
    this.playCount = 0,
    this.liked = false,
    this.pinned = false,
    this.personalTags = const [],
    this.note,
    this.localState = LocalTrackState.downloaded,
    this.localFilePath,
    this.cachedBytes = 0,
    this.updatedAt,
  });

  factory UserTrackState.fromJson(Map<String, dynamic> json) => UserTrackState(
    userId: json['userId'] as String? ?? '',
    canonicalId: json['canonicalId'] as String? ?? '',
    rating: (json['rating'] as num?)?.toDouble() ?? 0,
    ratingUpdatedAt: json['ratingUpdatedAt'] != null
        ? DateTime.tryParse(json['ratingUpdatedAt'].toString())
        : null,
    playCount: (json['playCount'] as num?)?.toInt() ?? 0,
    liked: json['liked'] == true,
    pinned: json['pinned'] == true,
    personalTags: (json['personalTags'] as List<dynamic>? ?? const [])
        .map((e) => e.toString())
        .toList(),
    note: json['note'] as String?,
    localState: LocalTrackState.fromDbValue(json['localState'] as String?),
    localFilePath: json['localFilePath'] as String?,
    cachedBytes: (json['cachedBytes'] as num?)?.toInt() ?? 0,
    updatedAt: json['updatedAt'] != null
        ? DateTime.tryParse(json['updatedAt'].toString())
        : null,
  );

  Map<String, dynamic> toJson() => {
    'userId': userId,
    'canonicalId': canonicalId,
    'rating': rating,
    if (ratingUpdatedAt != null)
      'ratingUpdatedAt': ratingUpdatedAt!.toUtc().toIso8601String(),
    'playCount': playCount,
    'liked': liked,
    'pinned': pinned,
    'personalTags': personalTags,
    if (note != null) 'note': note,
    'localState': localState.dbValue,
    if (localFilePath != null) 'localFilePath': localFilePath,
    'cachedBytes': cachedBytes,
    if (updatedAt != null) 'updatedAt': updatedAt!.toUtc().toIso8601String(),
  };

  UserTrackState copyWith({
    String? userId,
    String? canonicalId,
    double? rating,
    DateTime? ratingUpdatedAt,
    int? playCount,
    bool? liked,
    bool? pinned,
    List<String>? personalTags,
    String? note,
    LocalTrackState? localState,
    String? localFilePath,
    int? cachedBytes,
    DateTime? updatedAt,
  }) => UserTrackState(
    userId: userId ?? this.userId,
    canonicalId: canonicalId ?? this.canonicalId,
    rating: rating ?? this.rating,
    ratingUpdatedAt: ratingUpdatedAt ?? this.ratingUpdatedAt,
    playCount: playCount ?? this.playCount,
    liked: liked ?? this.liked,
    pinned: pinned ?? this.pinned,
    personalTags: personalTags ?? this.personalTags,
    note: note ?? this.note,
    localState: localState ?? this.localState,
    localFilePath: localFilePath ?? this.localFilePath,
    cachedBytes: cachedBytes ?? this.cachedBytes,
    updatedAt: updatedAt ?? this.updatedAt,
  );
}
