import 'package:material_ui/material_ui.dart';
import 'package:mornye/theme/skins/skin_models.dart';

/// Renders the artwork/stage area for any of the 6 [NowPlayingLayoutId]s
/// (`Classic`, `Ring`, `FullArt`, `VinylRecord`, `Cassette`, `MotionVideoArt`).
class PlayerSkinStage extends StatelessWidget {
  final NowPlayingLayoutId layout;
  final String title;
  final String artist;
  final Widget artwork;

  const PlayerSkinStage({
    super.key,
    required this.layout,
    required this.title,
    required this.artist,
    required this.artwork,
  });

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return switch (layout) {
      NowPlayingLayoutId.classic => ClipRRect(
        borderRadius: BorderRadius.circular(18),
        child: AspectRatio(aspectRatio: 1, child: artwork),
      ),
      NowPlayingLayoutId.ring => AspectRatio(
        aspectRatio: 1,
        child: Container(
          padding: const EdgeInsets.all(10),
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            border: Border.all(color: scheme.primary, width: 4),
          ),
          child: ClipOval(child: artwork),
        ),
      ),
      NowPlayingLayoutId.fullArt => ClipRRect(
        borderRadius: BorderRadius.circular(12),
        child: Stack(
          fit: StackFit.expand,
          children: [
            artwork,
            DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [
                    Colors.transparent,
                    Colors.black.withValues(alpha: 0.55),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
      NowPlayingLayoutId.vinylRecord => AspectRatio(
        aspectRatio: 1,
        child: Container(
          padding: const EdgeInsets.all(20),
          decoration: const BoxDecoration(
            shape: BoxShape.circle,
            color: Color(0xFF141414),
          ),
          child: ClipOval(child: artwork),
        ),
      ),
      NowPlayingLayoutId.cassette => Container(
        padding: const EdgeInsets.all(12),
        decoration: BoxDecoration(
          color: scheme.surfaceContainerHighest,
          borderRadius: BorderRadius.circular(16),
          border: Border.all(color: scheme.outlineVariant),
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(
              '$title — $artist',
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.labelLarge,
            ),
            const SizedBox(height: 8),
            SizedBox(height: 110, child: ClipRRect(borderRadius: BorderRadius.circular(8), child: artwork)),
          ],
        ),
      ),
      NowPlayingLayoutId.motionVideoArt => ClipRRect(
        borderRadius: BorderRadius.circular(24),
        child: AspectRatio(
          aspectRatio: 4 / 5,
          child: Stack(
            fit: StackFit.expand,
            children: [
              artwork,
              Positioned(
                right: 10,
                top: 10,
                child: Icon(
                  Icons.motion_photos_on_rounded,
                  color: Colors.white.withValues(alpha: 0.85),
                ),
              ),
            ],
          ),
        ),
      ),
    };
  }
}
