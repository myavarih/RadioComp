import 'dart:async';

import 'package:audioplayers/audioplayers.dart';
import 'package:flutter/foundation.dart';
import 'package:mornye/audio_suite/ambient_wav_synthesizer.dart';

/// Built-in ambient soundscape presets for the secondary audio mixer.
enum NatureSoundPreset {
  rain('Rain'),
  ocean('Ocean Waves'),
  fireplace('Fireplace'),
  forest('Forest'),
  cafe('Café'),
  vinyl('Vinyl Crackle');

  final String label;
  const NatureSoundPreset(this.label);
}

/// Pluggable playback backend for [NatureSoundsService] so unit tests can run
/// without native audio platform channels.
abstract class AmbientAudioBackend {
  Future<void> playLoop(NatureSoundPreset preset, double volume);
  Future<void> setVolume(double volume);
  Future<void> stop();
  Future<void> dispose();
}

class AudioplayersAmbientBackend implements AmbientAudioBackend {
  AudioPlayer? _player;
  bool _configured = false;

  Future<AudioPlayer?> _ensurePlayer() async {
    try {
      final player = _player ??= AudioPlayer(playerId: 'radiocomp_ambient');
      if (!_configured) {
        _configured = true;
        await player.setAudioContext(
          AudioContext(
            android: const AudioContextAndroid(
              audioFocus: AndroidAudioFocus.none,
              usageType: AndroidUsageType.media,
              contentType: AndroidContentType.music,
            ),
            iOS: AudioContextIOS(
              category: AVAudioSessionCategory.playback,
              options: const {AVAudioSessionOptions.mixWithOthers},
            ),
          ),
        );
        await player.setReleaseMode(ReleaseMode.loop);
      }
      return player;
    } catch (_) {
      return null;
    }
  }

  @override
  Future<void> playLoop(NatureSoundPreset preset, double volume) async {
    try {
      final player = await _ensurePlayer();
      if (player == null) return;
      await player.setVolume(volume.clamp(0.0, 1.0));
      final wavBytes = AmbientWavSynthesizer.wavFor(preset);
      await player.play(BytesSource(wavBytes, mimeType: 'audio/wav'));
    } catch (_) {}
  }

  @override
  Future<void> setVolume(double volume) async {
    try {
      await _player?.setVolume(volume.clamp(0.0, 1.0));
    } catch (_) {}
  }

  @override
  Future<void> stop() async {
    try {
      await _player?.stop();
    } catch (_) {}
  }

  @override
  Future<void> dispose() async {
    try {
      await _player?.dispose();
    } catch (_) {}
    _player = null;
  }
}

/// Secondary independent ambient audio layer with its own volume and
/// Smart Sleep Timer persistence (`keepPlayingOnSleepTimer`).
class NatureSoundsService extends ChangeNotifier {
  final AmbientAudioBackend _backend;
  NatureSoundPreset? _activePreset;
  bool _isPlaying = false;
  double _volume = 0.35;
  bool _keepPlayingOnSleepTimer = true;

  NatureSoundsService({AmbientAudioBackend? backend})
    : _backend = backend ?? AudioplayersAmbientBackend();

  NatureSoundPreset? get activePreset => _activePreset;
  bool get isPlaying => _isPlaying;
  double get volume => _volume;
  bool get keepPlayingOnSleepTimer => _keepPlayingOnSleepTimer;

  void selectPreset(NatureSoundPreset preset, {bool autoPlay = true}) {
    _activePreset = preset;
    if (autoPlay) {
      _isPlaying = true;
      unawaited(_backend.playLoop(preset, _volume));
    }
    notifyListeners();
  }

  void setPlaying(bool playing) {
    if (_activePreset == null && playing) {
      _activePreset = NatureSoundPreset.rain;
    }
    _isPlaying = playing;
    if (playing && _activePreset != null) {
      unawaited(_backend.playLoop(_activePreset!, _volume));
    } else if (!playing) {
      unawaited(_backend.stop());
    }
    notifyListeners();
  }

  void setVolume(double value) {
    _volume = value.clamp(0.0, 1.0);
    unawaited(_backend.setVolume(_volume));
    notifyListeners();
  }

  void setKeepPlayingOnSleepTimer(bool keep) {
    _keepPlayingOnSleepTimer = keep;
    notifyListeners();
  }

  /// Called when the Smart Sleep Timer finishes fading out the main music
  /// player. Stops ambient playback only if [keepPlayingOnSleepTimer] is false.
  void onSleepTimerTriggered() {
    if (!_keepPlayingOnSleepTimer && _isPlaying) {
      _isPlaying = false;
      unawaited(_backend.stop());
      notifyListeners();
    }
  }

  void stop() {
    _isPlaying = false;
    unawaited(_backend.stop());
    notifyListeners();
  }

  @override
  void dispose() {
    unawaited(_backend.dispose());
    super.dispose();
  }
}
