import 'dart:math';
import 'dart:typed_data';

import 'package:mornye/audio_suite/nature_sounds_service.dart';

/// Synthesizes seamless 4-second 22.05 kHz 16-bit mono PCM WAV loops in memory
/// for each [NatureSoundPreset] so ambient sounds are immediately audible
/// offline without bundling large audio assets.
abstract final class AmbientWavSynthesizer {
  static const int sampleRate = 22050;
  static const int durationSeconds = 4;
  static const int sampleCount = sampleRate * durationSeconds;

  static final Map<NatureSoundPreset, Uint8List> _cache = {};

  static Uint8List wavFor(NatureSoundPreset preset) =>
      _cache.putIfAbsent(preset, () => _synthesizeWav(preset));

  static Uint8List _synthesizeWav(NatureSoundPreset preset) {
    final samples = Float64List(sampleCount);
    final rng = Random(preset.index * 9973 + 17);

    switch (preset) {
      case NatureSoundPreset.rain:
        var lp = 0.0;
        for (var i = 0; i < sampleCount; i++) {
          final white = rng.nextDouble() * 2 - 1;
          lp = lp * 0.78 + white * 0.22;
          final drop = rng.nextDouble() < 0.0025
              ? (rng.nextDouble() * 0.45)
              : 0.0;
          samples[i] = (lp * 0.42 + drop).clamp(-0.9, 0.9);
        }
      case NatureSoundPreset.ocean:
        var brown = 0.0;
        for (var i = 0; i < sampleCount; i++) {
          final white = rng.nextDouble() * 2 - 1;
          brown = (brown + white * 0.08).clamp(-1.0, 1.0) * 0.96;
          final t = i / sampleRate;
          // Full 1-cycle or 2-cycle swell in 4s for seamless loop.
          final swell = 0.35 + 0.65 * pow((sin(2 * pi * 0.25 * t) + 1) * 0.5, 1.6);
          samples[i] = (brown * swell * 0.65).clamp(-0.9, 0.9);
        }
      case NatureSoundPreset.fireplace:
        var rumble = 0.0;
        var crackle = 0.0;
        for (var i = 0; i < sampleCount; i++) {
          final white = rng.nextDouble() * 2 - 1;
          rumble = rumble * 0.93 + white * 0.07;
          if (rng.nextDouble() < 0.004) {
            crackle = (rng.nextDouble() * 0.7 + 0.15) * (rng.nextBool() ? 1 : -1);
          } else {
            crackle *= 0.82;
          }
          samples[i] = (rumble * 0.55 + crackle * 0.55).clamp(-0.9, 0.9);
        }
      case NatureSoundPreset.forest:
        var breeze = 0.0;
        for (var i = 0; i < sampleCount; i++) {
          final t = i / sampleRate;
          final white = rng.nextDouble() * 2 - 1;
          breeze = breeze * 0.88 + white * 0.12;
          final windEnv = 0.4 + 0.3 * sin(2 * pi * 0.25 * t);
          // Occasional soft bird-like harmonic chirp
          final chirpGate = (t > 1.0 && t < 1.18) || (t > 2.7 && t < 2.86);
          final chirp = chirpGate
              ? 0.14 * sin(2 * pi * (2400 + 500 * sin(2 * pi * 8 * t)) * t)
              : 0.0;
          samples[i] = (breeze * windEnv * 0.35 + chirp).clamp(-0.9, 0.9);
        }
      case NatureSoundPreset.cafe:
        var murmur = 0.0;
        for (var i = 0; i < sampleCount; i++) {
          final t = i / sampleRate;
          final white = rng.nextDouble() * 2 - 1;
          murmur = murmur * 0.85 + white * 0.15;
          final mod = 0.55 + 0.25 * sin(2 * pi * 0.5 * t) + 0.15 * sin(2 * pi * 1.25 * t);
          samples[i] = (murmur * mod * 0.45).clamp(-0.9, 0.9);
        }
      case NatureSoundPreset.vinyl:
        var floor = 0.0;
        var pop = 0.0;
        for (var i = 0; i < sampleCount; i++) {
          final white = rng.nextDouble() * 2 - 1;
          floor = floor * 0.90 + white * 0.10;
          if (rng.nextDouble() < 0.0022) {
            pop = (rng.nextDouble() * 0.5 + 0.2) * (rng.nextBool() ? 1 : -1);
          } else {
            pop *= 0.72;
          }
          samples[i] = (floor * 0.16 + pop * 0.55).clamp(-0.9, 0.9);
        }
    }

    // Equal-power crossfade over first/last 0.4s so loop boundary is click-free.
    const fadeSamples = (sampleRate * 0.4) ~/ 1;
    for (var i = 0; i < fadeSamples; i++) {
      final alpha = i / fadeSamples;
      final tailIdx = sampleCount - fadeSamples + i;
      final blended = samples[i] * alpha + samples[tailIdx] * (1.0 - alpha);
      samples[i] = blended;
      samples[tailIdx] = blended;
    }

    final dataBytes = sampleCount * 2;
    final byteData = ByteData(44 + dataBytes);
    // RIFF header
    byteData.setUint8(0, 0x52); // R
    byteData.setUint8(1, 0x49); // I
    byteData.setUint8(2, 0x46); // F
    byteData.setUint8(3, 0x46); // F
    byteData.setUint32(4, 36 + dataBytes, Endian.little);
    byteData.setUint8(8, 0x57); // W
    byteData.setUint8(9, 0x41); // A
    byteData.setUint8(10, 0x56); // V
    byteData.setUint8(11, 0x45); // E
    // fmt chunk
    byteData.setUint8(12, 0x66); // f
    byteData.setUint8(13, 0x6D); // m
    byteData.setUint8(14, 0x74); // t
    byteData.setUint8(15, 0x20); // space
    byteData.setUint32(16, 16, Endian.little); // PCM
    byteData.setUint16(20, 1, Endian.little); // Linear PCM
    byteData.setUint16(22, 1, Endian.little); // Mono
    byteData.setUint32(24, sampleRate, Endian.little);
    byteData.setUint32(28, sampleRate * 2, Endian.little); // Byte rate
    byteData.setUint16(32, 2, Endian.little); // Block align
    byteData.setUint16(34, 16, Endian.little); // Bits per sample
    // data chunk
    byteData.setUint8(36, 0x64); // d
    byteData.setUint8(37, 0x61); // a
    byteData.setUint8(38, 0x74); // t
    byteData.setUint8(39, 0x61); // a
    byteData.setUint32(40, dataBytes, Endian.little);

    for (var i = 0; i < sampleCount; i++) {
      final pcm = (samples[i] * 32767).round().clamp(-32768, 32767);
      byteData.setInt16(44 + i * 2, pcm, Endian.little);
    }

    return byteData.buffer.asUint8List();
  }
}
