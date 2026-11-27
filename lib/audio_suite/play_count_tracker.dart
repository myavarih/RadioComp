import 'dart:math';

import 'package:mornye/cloud/models/play_event.dart';

/// Tracks real elapsed playback time for a track and emits a [PlayEvent]
/// exactly once per listen cycle when real listening reaches [thresholdPercent]
/// of the track's duration. Seeking/scrubbing forward does not add elapsed time.
class PlayCountTracker {
  String? _canonicalId;
  int _durationMs = 0;
  int _elapsedMs = 0;
  int _lastPositionMs = 0;
  bool _countedThisCycle = false;
  int _thresholdPercent;
  final String deviceId;
  final DateTime Function() _now;
  final Random _random = Random();

  PlayCountTracker({
    int thresholdPercent = 50,
    this.deviceId = 'local-device',
    DateTime Function()? now,
  }) : _thresholdPercent = thresholdPercent.clamp(10, 100),
       _now = now ?? (() => DateTime.now().toUtc());

  int get thresholdPercent => _thresholdPercent;
  int get elapsedMs => _elapsedMs;
  bool get countedThisCycle => _countedThisCycle;
  String? get currentCanonicalId => _canonicalId;

  set thresholdPercent(int value) {
    _thresholdPercent = value.clamp(10, 100);
  }

  /// Updates track duration once decoded without resetting elapsed listening time.
  void updateDuration(int durationMs) {
    if (durationMs > 0) {
      _durationMs = durationMs;
    }
  }

  /// Starts tracking a new track (or restarts for a new play cycle).
  void startTrack({
    required String canonicalId,
    required int durationMs,
    int initialPositionMs = 0,
  }) {
    _canonicalId = canonicalId;
    _durationMs = durationMs;
    _elapsedMs = 0;
    _lastPositionMs = initialPositionMs;
    _countedThisCycle = false;
  }

  /// Resets the current cycle (e.g., when a track loops back to 0) so the
  /// next qualifying listen counts again.
  void resetCycle({int positionMs = 0}) {
    _elapsedMs = 0;
    _lastPositionMs = positionMs;
    _countedThisCycle = false;
  }

  /// Advances playback position. Only normal forward progression (or an
  /// explicit [deltaMs] tick) counts toward real listening time; large forward
  /// jumps (> [maxContinuousStepMs]) are treated as scrubs and ignored.
  PlayEvent? onPositionUpdate(
    int positionMs, {
    int? deltaMs,
    int maxContinuousStepMs = 3000,
    bool isPlaying = true,
  }) {
    if (!isPlaying || _canonicalId == null || _durationMs <= 0) {
      _lastPositionMs = positionMs;
      return null;
    }

    // Detect loop-back to start after having already counted or progressed.
    if (positionMs < _lastPositionMs &&
        _lastPositionMs - positionMs > maxContinuousStepMs &&
        positionMs <= maxContinuousStepMs) {
      resetCycle(positionMs: positionMs);
      return null;
    }

    final step = deltaMs ?? (positionMs - _lastPositionMs);
    _lastPositionMs = positionMs;

    if (step <= 0 || step > maxContinuousStepMs) {
      return null;
    }

    _elapsedMs += step;
    if (_countedThisCycle) return null;

    final requiredMs = (_durationMs * (_thresholdPercent / 100.0)).round();
    if (_elapsedMs >= requiredMs && requiredMs > 0) {
      _countedThisCycle = true;
      final now = _now();
      final ratio = (_elapsedMs / _durationMs).clamp(0.0, 1.0);
      return PlayEvent(
        eventId:
            '${now.microsecondsSinceEpoch}-${_random.nextInt(1 << 30).toRadixString(16)}',
        canonicalId: _canonicalId!,
        deviceId: deviceId,
        playedAt: now,
        listenRatio: ratio,
      );
    }
    return null;
  }
}
