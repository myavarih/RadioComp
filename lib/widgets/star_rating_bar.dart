import 'package:audio_service/audio_service.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/cloud/models/canonical_track.dart';
import 'package:mornye/providers/library_collections_provider.dart';
import 'package:mornye/providers/settings_provider.dart';

/// Poweramp-style inline 5-star rating bar bound to [trackRatingProvider] and
/// [trackStatsProvider] for the active [MediaItem], displaying subtle play
/// count / pin / tag pills beside the stars.
class TrackInlineStarRating extends ConsumerWidget {
  final MediaItem mediaItem;
  final double starSize;
  final Color? activeColor;
  final Color? inactiveColor;

  const TrackInlineStarRating({
    super.key,
    required this.mediaItem,
    this.starSize = 18,
    this.activeColor,
    this.inactiveColor,
  });

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final canonicalId = CanonicalTrack.deriveCanonicalId(
      isrc: mediaItem.extras?['isrc']?.toString(),
      artist: mediaItem.artist ?? '',
      title: mediaItem.title,
      durationMs: mediaItem.duration?.inMilliseconds ?? 0,
    );
    final stats = ref.watch(trackStatsProvider(canonicalId)).value;
    final rating =
        stats?.rating ??
        ref.watch(trackRatingProvider(canonicalId)).value ??
        0.0;
    final playCount = stats?.playCount ?? 0;
    final pinned = stats?.pinned ?? false;
    final firstTag = (stats?.tags.isNotEmpty ?? false) ? stats!.tags.first : null;
    final allowHalf = ref.watch(
      settingsProvider.select((s) => s.allowHalfStarRating),
    );
    final scheme = Theme.of(context).colorScheme;
    final pillBg = scheme.onSurface.withValues(alpha: 0.10);
    final pillFg = scheme.onSurface.withValues(alpha: 0.72);

    return Wrap(
      crossAxisAlignment: WrapCrossAlignment.center,
      spacing: 6,
      runSpacing: 4,
      children: [
        StarRatingBar(
          rating: rating,
          allowHalfStars: allowHalf,
          starSize: starSize,
          activeColor: activeColor,
          inactiveColor: inactiveColor,
          onChanged: (value) {
            HapticFeedback.selectionClick();
            ref
                .read(libraryCollectionsProvider.notifier)
                .setTrackRating(canonicalId, value);
          },
        ),
        if (playCount > 0)
          _StatMiniPill(
            label: '▶ $playCount',
            background: pillBg,
            foreground: pillFg,
          ),
        if (pinned)
          _StatMiniPill(
            label: '📌',
            background: pillBg,
            foreground: pillFg,
          ),
        if (firstTag != null)
          _StatMiniPill(
            label: firstTag.startsWith('#') ? firstTag : '#$firstTag',
            background: pillBg,
            foreground: pillFg,
          ),
      ],
    );
  }
}

class _StatMiniPill extends StatelessWidget {
  final String label;
  final Color background;
  final Color foreground;

  const _StatMiniPill({
    required this.label,
    required this.background,
    required this.foreground,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
      decoration: BoxDecoration(
        color: background,
        borderRadius: BorderRadius.circular(999),
      ),
      child: Text(
        label,
        style: TextStyle(
          fontSize: 10.5,
          fontWeight: FontWeight.w600,
          color: foreground,
        ),
      ),
    );
  }
}

/// Poweramp-style 5-star rating bar supporting whole-star (1..5) and optional
/// half-star (0.5..5.0) ratings. Tapping the active rating clears it to 0.
class StarRatingBar extends StatelessWidget {
  final double rating;
  final bool allowHalfStars;
  final ValueChanged<double>? onChanged;
  final double starSize;
  final Color? activeColor;
  final Color? inactiveColor;

  const StarRatingBar({
    super.key,
    required this.rating,
    this.allowHalfStars = false,
    this.onChanged,
    this.starSize = 24,
    this.activeColor,
    this.inactiveColor,
  });

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final filledColor = activeColor ?? scheme.primary;
    final emptyColor = inactiveColor ?? scheme.onSurfaceVariant.withValues(alpha: 0.45);

    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        for (var i = 1; i <= 5; i++)
          _StarButton(
            index: i,
            rating: rating,
            allowHalfStars: allowHalfStars,
            starSize: starSize,
            filledColor: filledColor,
            emptyColor: emptyColor,
            onChanged: onChanged,
          ),
      ],
    );
  }
}

class _StarButton extends StatelessWidget {
  final int index;
  final double rating;
  final bool allowHalfStars;
  final double starSize;
  final Color filledColor;
  final Color emptyColor;
  final ValueChanged<double>? onChanged;

  const _StarButton({
    required this.index,
    required this.rating,
    required this.allowHalfStars,
    required this.starSize,
    required this.filledColor,
    required this.emptyColor,
    this.onChanged,
  });

  @override
  Widget build(BuildContext context) {
    final IconData icon;
    final Color color;
    if (rating >= index) {
      icon = Icons.star_rounded;
      color = filledColor;
    } else if (allowHalfStars && rating >= index - 0.5) {
      icon = Icons.star_half_rounded;
      color = filledColor;
    } else {
      icon = Icons.star_outline_rounded;
      color = emptyColor;
    }

    return GestureDetector(
      onTap: onChanged == null
          ? null
          : () {
              final target = index.toDouble();
              if (allowHalfStars) {
                if (rating == target) {
                  onChanged!(index - 0.5);
                } else if (rating == index - 0.5) {
                  onChanged!(0);
                } else {
                  onChanged!(target);
                }
              } else {
                onChanged!(rating == target ? 0 : target);
              }
            },
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 2),
        child: Icon(icon, size: starSize, color: color),
      ),
    );
  }
}
