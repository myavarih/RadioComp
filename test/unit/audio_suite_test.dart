import 'dart:math';

import 'package:flutter_test/flutter_test.dart';
import 'package:mornye/audio_suite/ab_loop_controller.dart';
import 'package:mornye/audio_suite/audio_profile_service.dart';
import 'package:mornye/audio_suite/nature_sounds_service.dart';
import 'package:mornye/audio_suite/smart_shuffle_engine.dart';
import 'package:mornye/services/library_schema.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

class _FakeAmbientBackend implements AmbientAudioBackend {
  @override
  Future<void> dispose() async {}

  @override
  Future<void> playLoop(NatureSoundPreset preset, double volume) async {}

  @override
  Future<void> setVolume(double volume) async {}

  @override
  Future<void> stop() async {}
}

void main() {
  sqfliteFfiInit();

  test('SmartShuffleEngine spaces artists and weights favorites', () {
    final items = [
      const ShuffleCandidate(id: '1', artist: 'Artist A', rating: 5.0),
      const ShuffleCandidate(id: '2', artist: 'Artist A', rating: 4.5),
      const ShuffleCandidate(id: '3', artist: 'Artist B', rating: 1.0),
      const ShuffleCandidate(id: '4', artist: 'Artist C', rating: 5.0),
      const ShuffleCandidate(id: '5', artist: 'Artist D', rating: 2.0),
    ];

    final shuffled = SmartShuffleEngine.shuffle(
      items,
      mode: SmartShuffleMode.favoritesWeighted,
      describe: (c) => c,
      random: Random(42),
    );
    expect(shuffled.length, 5);
    // Artist A should not appear back-to-back since other artists exist.
    for (var i = 1; i < shuffled.length; i++) {
      expect(shuffled[i].artist == 'Artist A' && shuffled[i - 1].artist == 'Artist A', isFalse);
    }
  });

  test('SmartShuffleEngine albumShuffle keeps tracks grouped and ordered by album', () {
    final items = [
      const ShuffleCandidate(id: 'a2', artist: 'X', album: 'Album 1', trackNumber: 2),
      const ShuffleCandidate(id: 'b1', artist: 'Y', album: 'Album 2', trackNumber: 1),
      const ShuffleCandidate(id: 'a1', artist: 'X', album: 'Album 1', trackNumber: 1),
      const ShuffleCandidate(id: 'b2', artist: 'Y', album: 'Album 2', trackNumber: 2),
    ];

    final result = SmartShuffleEngine.shuffle(
      items,
      mode: SmartShuffleMode.albumShuffle,
      describe: (c) => c,
      random: Random(7),
    );
    expect(result.length, 4);
    expect(result[0].album, result[1].album);
    expect(result[0].trackNumber, lessThan(result[1].trackNumber));
    expect(result[2].album, result[3].album);
    expect(result[2].trackNumber, lessThan(result[3].trackNumber));
  });

  test('AbLoopController sets A/B, detects loop target, and clears cleanly', () {
    final loop = AbLoopController();
    expect(loop.isActive, isFalse);

    loop.setPointA(15000);
    expect(loop.setPointB(10000), isFalse); // B must be > A
    expect(loop.setPointB(30000), isTrue);
    expect(loop.isActive, isTrue);

    expect(loop.targetSeekOnPosition(25000), isNull);
    expect(loop.targetSeekOnPosition(30000), 15000);

    loop.clear();
    expect(loop.isActive, isFalse);
    expect(loop.targetSeekOnPosition(35000), isNull);
  });

  test('AudioProfileService persists and switches per-output DSP profiles', () async {
    final db = await databaseFactoryFfi.openDatabase(inMemoryDatabasePath);
    try {
      await LibrarySchema.create(db, LibrarySchema.version);
      final service = AudioProfileService(db);

      final btProfile = const AudioProfile(
        outputType: AudioOutputType.bluetooth,
        eqBandsDb: [2, 1, 0, -1, 0, 1, 2, 3, 2, 1],
        autoEqId: 'sony-wh1000xm5',
        spatial3dLevel: 0.6,
      ).asSlowedAndReverb();

      await service.saveProfile(btProfile);

      final loadedBt = await service.onOutputRouteChanged(AudioOutputType.bluetooth);
      expect(loadedBt.autoEqId, 'sony-wh1000xm5');
      expect(loadedBt.spatial3dLevel, 0.6);
      expect(loadedBt.tempo, 0.85);
      expect(loadedBt.pitchSemitones, -2.0);
      expect(loadedBt.reverbEnabled, isTrue);

      final loadedSpeaker = await service.onOutputRouteChanged(AudioOutputType.speaker);
      expect(loadedSpeaker.outputType, AudioOutputType.speaker);
      expect(loadedSpeaker.reverbEnabled, isFalse);
    } finally {
      await db.close();
    }
  });

  test('NatureSoundsService respects keepPlayingOnSleepTimer', () {
    final nature = NatureSoundsService(backend: _FakeAmbientBackend());
    nature.selectPreset(NatureSoundPreset.rain);
    nature.setVolume(0.3);
    expect(nature.isPlaying, isTrue);
    expect(nature.volume, 0.3);

    nature.setKeepPlayingOnSleepTimer(true);
    nature.onSleepTimerTriggered();
    expect(nature.isPlaying, isTrue);

    nature.setKeepPlayingOnSleepTimer(false);
    nature.onSleepTimerTriggered();
    expect(nature.isPlaying, isFalse);
  });
}
