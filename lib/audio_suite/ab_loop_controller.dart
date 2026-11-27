/// Manages Point A / Point B section looping state for the active track.
class AbLoopController {
  int? _pointAMs;
  int? _pointBMs;

  int? get pointAMs => _pointAMs;
  int? get pointBMs => _pointBMs;
  bool get isActive =>
      _pointAMs != null && _pointBMs != null && _pointBMs! > _pointAMs!;

  void setPointA(int positionMs) {
    _pointAMs = positionMs.clamp(0, 1 << 30);
    if (_pointBMs != null && _pointBMs! <= _pointAMs!) {
      _pointBMs = null;
    }
  }

  /// Sets Point B. Returns `false` if Point A is unset or [positionMs] <= Point A.
  bool setPointB(int positionMs) {
    if (_pointAMs == null || positionMs <= _pointAMs!) {
      return false;
    }
    _pointBMs = positionMs;
    return true;
  }

  void clear() {
    _pointAMs = null;
    _pointBMs = null;
  }

  /// Returns Point A (ms) if playback has reached/passed Point B and should
  /// seek back to A, otherwise `null`.
  int? targetSeekOnPosition(int positionMs) {
    if (!isActive) return null;
    if (positionMs >= _pointBMs!) {
      return _pointAMs;
    }
    return null;
  }
}
