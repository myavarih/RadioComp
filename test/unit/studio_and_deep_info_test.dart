import 'package:flutter_test/flutter_test.dart';
import 'package:mornye/ai_discovery/smart_playlist_generator.dart';
import 'package:mornye/audio_suite/ambient_wav_synthesizer.dart';
import 'package:mornye/audio_suite/autoeq_presets.dart';
import 'package:mornye/audio_suite/nature_sounds_service.dart';
import 'package:mornye/audio_suite/play_count_tracker.dart';
import 'package:mornye/models/unified_library_item.dart';

void main() {
  test('AmbientWavSynthesizer produces valid WAV headers and non-silent audio', () {
    for (final preset in NatureSoundPreset.values) {
      final wav = AmbientWavSynthesizer.wavFor(preset);
      expect(wav.length, 44 + AmbientWavSynthesizer.sampleCount * 2);
      expect(String.fromCharCodes(wav.sublist(0, 4)), 'RIFF');
      expect(String.fromCharCodes(wav.sublist(8, 12)), 'WAVE');
      expect(String.fromCharCodes(wav.sublist(12, 16)), 'fmt ');
      expect(String.fromCharCodes(wav.sublist(36, 40)), 'data');
      final nonZero = wav.sublist(44).any((b) => b != 0);
      expect(nonZero, isTrue);
    }
  });

  test('AutoEqPresets have 10 finite band gains', () {
    expect(AutoEqPresets.all.length, greaterThanOrEqualTo(8));
    for (final preset in AutoEqPresets.all) {
      expect(preset.gains10Band.length, 10);
      expect(preset.gains10Band.every((g) => g.isFinite), isTrue);
    }
    expect(AutoEqPresets.byId('sony_xm5')?.name, 'Sony WH-1000XM5');
  });

  test('SmartPlaylistGenerator scores Mood Pad, Favorites, and Forgotten Gems', () {
    final songs = [
      UnifiedLibraryItem(
        id: '1',
        canonicalId: 'c1',
        trackName: 'High Energy Rock',
        artistName: 'Band A',
        albumName: 'Rock Album',
        filePath: '/a.flac',
        addedAt: DateTime(2026, 1, 1),
        source: LibraryItemSource.local,
      ),
      UnifiedLibraryItem(
        id: '2',
        canonicalId: 'c2',
        trackName: 'Ambient Rain Piano',
        artistName: 'Artist B',
        albumName: 'Chill Album',
        filePath: '/b.flac',
        addedAt: DateTime(2026, 2, 1),
        source: LibraryItemSource.local,
      ),
    ];
    final stats = {
      'c1': const TrackMixStats(rating: 5.0, playCount: 20, tags: ['gym']),
      'c2': const TrackMixStats(rating: 4.5, playCount: 0, tags: ['chill']),
    };

    final favs = SmartPlaylistGenerator.generatePresetMix(
      songs,
      stats,
      SmartMixPreset.favorites,
    );
    expect(favs.first.id, '1');

    final forgotten = SmartPlaylistGenerator.generatePresetMix(
      songs,
      stats,
      SmartMixPreset.forgottenGems,
    );
    expect(forgotten.first.id, '2');

    final calmMood = SmartPlaylistGenerator.generateMoodMix(
      songs,
      stats,
      const MoodPoint(0.1, 0.4),
    );
    expect(calmMood.first.id, '2');
  });

  test('PlayCountTracker.updateDuration preserves elapsed listening time', () {
    final tracker = PlayCountTracker(thresholdPercent: 50);
    tracker.startTrack(canonicalId: 'track-x', durationMs: 0);
    // Duration unknown initially -> doesn't count yet, but let's test once known
    tracker.updateDuration(10000);
    for (var s = 1; s <= 4; s++) {
      expect(tracker.onPositionUpdate(s * 1000), isNull);
    }
    expect(tracker.onPositionUpdate(5000), isNotNull);
  });
}
