import 'package:mornye/cloud/models/canonical_track.dart';
import 'package:path/path.dart' as p;

enum MatchTier { tagsOrFilename, acoustIdFingerprint, recognitionFallback }

class LocalFileMatchResult {
  final String filePath;
  final CanonicalTrack track;
  final MatchTier tier;
  final double confidence;

  const LocalFileMatchResult({
    required this.filePath,
    required this.track,
    required this.tier,
    required this.confidence,
  });
}

/// 3-tier local file matcher:
/// 1. Normalized embedded tags / filename parsing (`Artist - Title`)
/// 2. Chromaprint / AcoustID acoustic fingerprint lookup
/// 3. Recognition fallback (e.g. Mornye Shazam/recognition)
class LocalFileMatcher {
  final Future<CanonicalTrack?> Function(String filePath)? lookupByTags;
  final Future<CanonicalTrack?> Function(String filePath)? lookupByAcoustId;
  final Future<CanonicalTrack?> Function(String filePath)? lookupByRecognition;

  const LocalFileMatcher({
    this.lookupByTags,
    this.lookupByAcoustId,
    this.lookupByRecognition,
  });

  Future<LocalFileMatchResult?> matchFile(
    String filePath, {
    String? tagTitle,
    String? tagArtist,
    String? tagAlbum,
    String? tagIsrc,
    int durationMs = 0,
  }) async {
    // Tier 1: Tags or structured filename (`Artist - Title`)
    final cleanTitle = tagTitle?.trim() ?? '';
    final cleanArtist = tagArtist?.trim() ?? '';
    if (cleanTitle.isNotEmpty && cleanArtist.isNotEmpty) {
      return LocalFileMatchResult(
        filePath: filePath,
        tier: MatchTier.tagsOrFilename,
        confidence: 0.95,
        track: CanonicalTrack(
          canonicalId: CanonicalTrack.deriveCanonicalId(
            isrc: tagIsrc,
            artist: cleanArtist,
            title: cleanTitle,
            durationMs: durationMs,
          ),
          title: cleanTitle,
          artists: [cleanArtist],
          album: tagAlbum?.trim() ?? '',
          durationMs: durationMs,
        ),
      );
    }

    final parsed = parseArtistTitleFromFilename(filePath);
    if (parsed != null) {
      return LocalFileMatchResult(
        filePath: filePath,
        tier: MatchTier.tagsOrFilename,
        confidence: 0.8,
        track: CanonicalTrack(
          canonicalId: CanonicalTrack.deriveCanonicalId(
            isrc: tagIsrc,
            artist: parsed.$1,
            title: parsed.$2,
            durationMs: durationMs,
          ),
          title: parsed.$2,
          artists: [parsed.$1],
          durationMs: durationMs,
        ),
      );
    }

    if (lookupByTags != null) {
      final tagMatch = await lookupByTags!(filePath);
      if (tagMatch != null) {
        return LocalFileMatchResult(
          filePath: filePath,
          track: tagMatch,
          tier: MatchTier.tagsOrFilename,
          confidence: 0.85,
        );
      }
    }

    // Tier 2: Chromaprint / AcoustID
    if (lookupByAcoustId != null) {
      final fpMatch = await lookupByAcoustId!(filePath);
      if (fpMatch != null) {
        return LocalFileMatchResult(
          filePath: filePath,
          track: fpMatch,
          tier: MatchTier.acoustIdFingerprint,
          confidence: 0.9,
        );
      }
    }

    // Tier 3: Recognition fallback
    if (lookupByRecognition != null) {
      final recMatch = await lookupByRecognition!(filePath);
      if (recMatch != null) {
        return LocalFileMatchResult(
          filePath: filePath,
          track: recMatch,
          tier: MatchTier.recognitionFallback,
          confidence: 0.85,
        );
      }
    }

    return null;
  }

  /// Parses `01. Artist - Title.mp3` or `Artist - Title.flac`.
  static (String artist, String title)? parseArtistTitleFromFilename(
    String filePath,
  ) {
    var stem = p.basenameWithoutExtension(filePath).trim();
    stem = stem.replaceFirst(RegExp(r'^\d{1,3}[\s._-]+'), '');
    final sepIdx = stem.indexOf(' - ');
    if (sepIdx <= 0) return null;
    final artist = stem.substring(0, sepIdx).trim();
    final title = stem.substring(sepIdx + 3).trim();
    if (artist.isEmpty || title.isEmpty) return null;
    return (artist, title);
  }
}
