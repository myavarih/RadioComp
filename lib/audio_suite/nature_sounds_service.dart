import 'package:flutter/foundation.dart';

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

/// Secondary independent ambient audio layer with its own volume and
/// Smart Sleep Timer persistence (`keepPlayingOnSleepTimer`).
class NatureSoundsService extends ChangeNotifier {
  NatureSoundPreset? _activePreset;
  bool _isPlaying = false;
  double _volume = 0.3;
  bool _keepPlayingOnSleepTimer = true;

  NatureSoundPreset? get activePreset => _activePreset;
  bool get isPlaying => _isPlaying;
  double get volume => _volume;
  bool get keepPlayingOnSleepTimer => _keepPlayingOnSleepTimer;

  void selectPreset(NatureSoundPreset preset, {bool autoPlay = true}) {
    _activePreset = preset;
    if (autoPlay) _isPlaying = true;
    notifyListeners();
  }

  void setPlaying(bool playing) {
    if (_activePreset == null && playing) {
      _activePreset = NatureSoundPreset.rain;
    }
    _isPlaying = playing;
    notifyListeners();
  }

  void setVolume(double value) {
    _volume = value.clamp(0.0, 1.0);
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
      notifyListeners();
    }
  }

  void stop() {
    _isPlaying = false;
    notifyListeners();
  }
}
