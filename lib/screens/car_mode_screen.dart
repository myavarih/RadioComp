import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/providers/music_player_provider.dart';
import 'package:mornye/widgets/player_artwork.dart';
import 'package:mornye/widgets/star_rating_bar.dart';

/// Oversized, high-contrast Car / Driving Mode UI with 72dp transport
/// controls, large 5-star quick rating, and bold track readout.
class CarModeScreen extends ConsumerWidget {
  const CarModeScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final mediaItem = ref.watch(currentMediaItemProvider).value;
    final playing = ref.watch(playbackPlayingProvider);
    final controller = ref.read(musicPlayerControllerProvider);

    return Theme(
      data: ThemeData.dark().copyWith(
        scaffoldBackgroundColor: Colors.black,
        colorScheme: const ColorScheme.dark(
          primary: Color(0xFFFFCA28),
          surface: Color(0xFF111114),
        ),
      ),
      child: Scaffold(
        backgroundColor: Colors.black,
        appBar: AppBar(
          backgroundColor: Colors.black,
          title: const Text(
            'Driving Mode',
            style: TextStyle(fontWeight: FontWeight.w800),
          ),
          actions: [
            IconButton(
              iconSize: 28,
              tooltip: 'Exit Driving Mode',
              icon: const Icon(Icons.close_rounded),
              onPressed: () => Navigator.of(context).pop(),
            ),
          ],
        ),
        body: SafeArea(
          child: mediaItem == null
              ? const Center(
                  child: Text(
                    'No track playing',
                    style: TextStyle(fontSize: 22, color: Colors.white70),
                  ),
                )
              : Padding(
                  padding: const EdgeInsets.fromLTRB(24, 12, 24, 24),
                  child: Column(
                    children: [
                      Expanded(
                        child: Center(
                          child: AspectRatio(
                            aspectRatio: 1,
                            child: ClipRRect(
                              borderRadius: BorderRadius.circular(24),
                              child: PlayerArtwork(
                                artUri: mediaItem.artUri?.toString(),
                                colorScheme: Theme.of(context).colorScheme,
                                cacheWidth: 512,
                              ),
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(height: 18),
                      Text(
                        mediaItem.title,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        textAlign: TextAlign.center,
                        style: const TextStyle(
                          fontSize: 26,
                          fontWeight: FontWeight.w800,
                          color: Colors.white,
                        ),
                      ),
                      const SizedBox(height: 4),
                      Text(
                        mediaItem.artist ?? '',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        textAlign: TextAlign.center,
                        style: const TextStyle(
                          fontSize: 18,
                          color: Colors.white70,
                        ),
                      ),
                      const SizedBox(height: 14),
                      TrackInlineStarRating(
                        mediaItem: mediaItem,
                        starSize: 34,
                        activeColor: const Color(0xFFFFCA28),
                        inactiveColor: Colors.white24,
                      ),
                      const SizedBox(height: 24),
                      Row(
                        mainAxisAlignment: MainAxisAlignment.spaceEvenly,
                        children: [
                          _CarTransportButton(
                            icon: Icons.skip_previous_rounded,
                            size: 72,
                            onTap: () {
                              HapticFeedback.mediumImpact();
                              controller.previous();
                            },
                          ),
                          _CarTransportButton(
                            icon: playing
                                ? Icons.pause_rounded
                                : Icons.play_arrow_rounded,
                            size: 92,
                            filled: true,
                            onTap: () {
                              HapticFeedback.mediumImpact();
                              controller.togglePlayPause(playing);
                            },
                          ),
                          _CarTransportButton(
                            icon: Icons.skip_next_rounded,
                            size: 72,
                            onTap: () {
                              HapticFeedback.mediumImpact();
                              controller.next();
                            },
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
        ),
      ),
    );
  }
}

class _CarTransportButton extends StatelessWidget {
  final IconData icon;
  final double size;
  final bool filled;
  final VoidCallback onTap;

  const _CarTransportButton({
    required this.icon,
    required this.size,
    this.filled = false,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return Material(
      color: filled ? const Color(0xFFFFCA28) : const Color(0xFF1E1E24),
      shape: const CircleBorder(),
      child: InkWell(
        customBorder: const CircleBorder(),
        onTap: onTap,
        child: SizedBox.square(
          dimension: size,
          child: Icon(
            icon,
            size: size * 0.55,
            color: filled ? Colors.black : Colors.white,
          ),
        ),
      ),
    );
  }
}
