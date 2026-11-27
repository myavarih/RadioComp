import 'dart:convert';

import 'package:sqflite/sqflite.dart';

/// Audio output route categories for per-output DSP profiles.
enum AudioOutputType {
  wired('wired'),
  bluetooth('bluetooth'),
  car('car'),
  speaker('speaker');

  final String dbValue;
  const AudioOutputType(this.dbValue);

  static AudioOutputType fromDbValue(String? raw) => switch (raw) {
    'wired' => AudioOutputType.wired,
    'bluetooth' => AudioOutputType.bluetooth,
    'car' => AudioOutputType.car,
    _ => AudioOutputType.speaker,
  };
}

/// Saved per-output DSP settings (EQ, AutoEQ, 3D spatializer, tempo, pitch, reverb).
class AudioProfile {
  final AudioOutputType outputType;
  final List<double> eqBandsDb;
  final String? autoEqId;
  final double spatial3dLevel;
  final double tempo;
  final double pitchSemitones;
  final bool reverbEnabled;
  final DateTime? updatedAt;

  const AudioProfile({
    required this.outputType,
    this.eqBandsDb = const [0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
    this.autoEqId,
    this.spatial3dLevel = 0.0,
    this.tempo = 1.0,
    this.pitchSemitones = 0.0,
    this.reverbEnabled = false,
    this.updatedAt,
  });

  /// Convenience preset for Slowed + Reverb listening.
  AudioProfile asSlowedAndReverb() => copyWith(
    tempo: 0.85,
    pitchSemitones: -2.0,
    reverbEnabled: true,
  );

  AudioProfile copyWith({
    AudioOutputType? outputType,
    List<double>? eqBandsDb,
    String? autoEqId,
    double? spatial3dLevel,
    double? tempo,
    double? pitchSemitones,
    bool? reverbEnabled,
    DateTime? updatedAt,
  }) => AudioProfile(
    outputType: outputType ?? this.outputType,
    eqBandsDb: eqBandsDb ?? this.eqBandsDb,
    autoEqId: autoEqId ?? this.autoEqId,
    spatial3dLevel: spatial3dLevel ?? this.spatial3dLevel,
    tempo: tempo ?? this.tempo,
    pitchSemitones: pitchSemitones ?? this.pitchSemitones,
    reverbEnabled: reverbEnabled ?? this.reverbEnabled,
    updatedAt: updatedAt ?? this.updatedAt,
  );
}

/// Persists and auto-switches [AudioProfile]s in SQLite `audio_profiles`.
class AudioProfileService {
  final Database db;
  AudioOutputType _activeOutput = AudioOutputType.speaker;

  AudioProfileService(this.db);

  AudioOutputType get activeOutput => _activeOutput;

  Future<void> saveProfile(AudioProfile profile) async {
    final now = (profile.updatedAt ?? DateTime.now().toUtc())
        .toUtc()
        .toIso8601String();
    await db.insert(
      'audio_profiles',
      {
        'output_type': profile.outputType.dbValue,
        'eq_bands_json': jsonEncode(profile.eqBandsDb),
        'auto_eq_id': profile.autoEqId,
        'spatial_3d_level': profile.spatial3dLevel,
        'tempo': profile.tempo,
        'pitch': profile.pitchSemitones,
        'reverb_enabled': profile.reverbEnabled ? 1 : 0,
        'updated_at': now,
      },
      conflictAlgorithm: ConflictAlgorithm.replace,
    );
  }

  Future<AudioProfile> loadProfile(AudioOutputType outputType) async {
    final rows = await db.query(
      'audio_profiles',
      where: 'output_type = ?',
      whereArgs: [outputType.dbValue],
      limit: 1,
    );
    if (rows.isEmpty) {
      return AudioProfile(outputType: outputType);
    }
    final row = rows.first;
    var bands = const [0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0];
    try {
      final decoded = jsonDecode(row['eq_bands_json'] as String? ?? '[]');
      if (decoded is List && decoded.isNotEmpty) {
        bands = decoded.map((e) => (e as num).toDouble()).toList();
      }
    } catch (_) {}

    return AudioProfile(
      outputType: outputType,
      eqBandsDb: bands,
      autoEqId: row['auto_eq_id'] as String?,
      spatial3dLevel: (row['spatial_3d_level'] as num?)?.toDouble() ?? 0.0,
      tempo: (row['tempo'] as num?)?.toDouble() ?? 1.0,
      pitchSemitones: (row['pitch'] as num?)?.toDouble() ?? 0.0,
      reverbEnabled: (row['reverb_enabled'] as num?)?.toInt() == 1,
      updatedAt: row['updated_at'] != null
          ? DateTime.tryParse(row['updated_at'] as String)
          : null,
    );
  }

  /// Switches the active output route and returns its saved [AudioProfile].
  Future<AudioProfile> onOutputRouteChanged(AudioOutputType nextOutput) {
    _activeOutput = nextOutput;
    return loadProfile(nextOutput);
  }
}
