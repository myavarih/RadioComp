import 'package:flutter_test/flutter_test.dart';
import 'package:mornye/audio_suite/play_count_tracker.dart';

void main() {
  test('PlayCountTracker records play once elapsed time reaches threshold %', () {
    final tracker = PlayCountTracker(thresholdPercent: 50, deviceId: 'phone-1');
    tracker.startTrack(canonicalId: 'track-1', durationMs: 60000);

    // 29 seconds of real playback -> not yet 50%
    for (var sec = 1; sec <= 29; sec++) {
      expect(tracker.onPositionUpdate(sec * 1000), isNull);
    }
    expect(tracker.countedThisCycle, isFalse);

    // 30th second -> reaches 50% (30,000 ms)
    final event = tracker.onPositionUpdate(30000);
    expect(event, isNotNull);
    expect(event!.canonicalId, 'track-1');
    expect(event.deviceId, 'phone-1');
    expect(event.listenRatio, closeTo(0.5, 0.01));
    expect(tracker.countedThisCycle, isTrue);

    // Further playback in same cycle does not double-count
    expect(tracker.onPositionUpdate(31000), isNull);
    expect(tracker.onPositionUpdate(45000), isNull);
  });

  test('PlayCountTracker ignores scrubbing past threshold', () {
    final tracker = PlayCountTracker(thresholdPercent: 50);
    tracker.startTrack(canonicalId: 'track-2', durationMs: 60000);

    // Scrub straight to 45s and listen for 5s -> only 5s elapsed (< 30s)
    expect(tracker.onPositionUpdate(45000), isNull);
    for (var sec = 46; sec <= 50; sec++) {
      expect(tracker.onPositionUpdate(sec * 1000), isNull);
    }
    expect(tracker.elapsedMs, 5000);
    expect(tracker.countedThisCycle, isFalse);
  });

  test('PlayCountTracker counts each qualifying listen when looping', () {
    final tracker = PlayCountTracker(thresholdPercent: 50);
    tracker.startTrack(canonicalId: 'track-3', durationMs: 10000);

    // First listen: 1..5s -> counted
    for (var sec = 1; sec <= 4; sec++) {
      expect(tracker.onPositionUpdate(sec * 1000), isNull);
    }
    expect(tracker.onPositionUpdate(5000), isNotNull);

    // Loop back to 0s
    expect(tracker.onPositionUpdate(0), isNull);
    expect(tracker.countedThisCycle, isFalse);

    // Second listen: 1..5s -> counted again
    for (var sec = 1; sec <= 4; sec++) {
      expect(tracker.onPositionUpdate(sec * 1000), isNull);
    }
    expect(tracker.onPositionUpdate(5000), isNotNull);
  });

  test('PlayCountTracker respects dynamic threshold updates', () {
    final tracker = PlayCountTracker(thresholdPercent: 80);
    tracker.startTrack(canonicalId: 'track-4', durationMs: 10000);

    for (var sec = 1; sec <= 5; sec++) {
      expect(tracker.onPositionUpdate(sec * 1000), isNull);
    }
    // Lower threshold to 50% -> next tick counts immediately
    tracker.thresholdPercent = 50;
    expect(tracker.onPositionUpdate(6000), isNotNull);
  });
}
