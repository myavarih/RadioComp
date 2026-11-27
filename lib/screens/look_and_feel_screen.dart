import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/theme/skins/skin_models.dart';
import 'package:mornye/theme/skins/skin_provider.dart';
import 'package:mornye/utils/nav_bar_inset.dart';
import 'package:mornye/widgets/app_sliver_header.dart';
import 'package:mornye/widgets/player_skins/player_skin_layouts.dart';

/// Blazify-inspired live-preview Look & Feel Hub for switching surface skins,
/// animated Now-Playing stages, and color/accent modes.
class LookAndFeelScreen extends ConsumerStatefulWidget {
  const LookAndFeelScreen({super.key});

  @override
  ConsumerState<LookAndFeelScreen> createState() => _LookAndFeelScreenState();
}

class _LookAndFeelScreenState extends ConsumerState<LookAndFeelScreen> {
  bool _previewPlaying = true;

  static const _accentSwatches = [
    0xFF1E4E4F, // Mornye Teal
    0xFFE53935, // Crimson
    0xFF7C4DFF, // Neon Violet
    0xFFFFA000, // Warm Amber
    0xFF00BFA5, // Jade
    0xFFEC407A, // Rose
  ];

  @override
  Widget build(BuildContext context) {
    final config = ref.watch(skinProvider);
    final notifier = ref.read(skinProvider.notifier);
    final scheme = Theme.of(context).colorScheme;

    return Scaffold(
      body: CustomScrollView(
        slivers: [
          AppSliverHeader.page(title: 'Look & Feel Hub'),
          SliverPadding(
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 16),
            sliver: SliverList.list(
              children: [
                // Live Animated Preview Card
                Container(
                  padding: const EdgeInsets.all(16),
                  decoration: BoxDecoration(
                    gradient: LinearGradient(
                      begin: Alignment.topLeft,
                      end: Alignment.bottomRight,
                      colors: [
                        scheme.primaryContainer.withValues(alpha: 0.72),
                        scheme.surfaceContainerHighest.withValues(alpha: 0.85),
                      ],
                    ),
                    borderRadius: BorderRadius.circular(24),
                    border: Border.all(
                      color: scheme.primary.withValues(alpha: 0.25),
                    ),
                  ),
                  child: Column(
                    children: [
                      SizedBox(
                        height: 190,
                        child: Center(
                          child: SizedBox(
                            width: 190,
                            height: 190,
                            child: PlayerSkinStage(
                              layout: config.playerLayout,
                              title: 'Morgh-e Sahar',
                              artist: 'Mohammad Reza Shajarian',
                              isPlaying: _previewPlaying,
                              progress: 0.62,
                              artwork: Container(
                                decoration: BoxDecoration(
                                  gradient: LinearGradient(
                                    colors: [
                                      scheme.primary,
                                      scheme.tertiary,
                                    ],
                                  ),
                                ),
                                child: const Icon(
                                  Icons.music_note_rounded,
                                  size: 56,
                                  color: Colors.white,
                                ),
                              ),
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(height: 12),
                      Row(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          Flexible(
                            child: Text(
                              '${config.surfaceSkin.displayName} • ${config.playerLayout.displayName}',
                              style: Theme.of(context).textTheme.titleSmall
                                  ?.copyWith(fontWeight: FontWeight.w700),
                            ),
                          ),
                          const SizedBox(width: 8),
                          IconButton.filledTonal(
                            visualDensity: VisualDensity.compact,
                            tooltip: _previewPlaying
                                ? 'Pause preview'
                                : 'Play preview',
                            onPressed: () => setState(
                              () => _previewPlaying = !_previewPlaying,
                            ),
                            icon: Icon(
                              _previewPlaying
                                  ? Icons.pause_rounded
                                  : Icons.play_arrow_rounded,
                              size: 18,
                            ),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 22),
                Text(
                  'App Surface Skin',
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 10),
                GridView.count(
                  crossAxisCount: 2,
                  shrinkWrap: true,
                  physics: const NeverScrollableScrollPhysics(),
                  mainAxisSpacing: 10,
                  crossAxisSpacing: 10,
                  childAspectRatio: 2.1,
                  children: [
                    for (final skin in SurfaceSkinId.values)
                      _SkinCard(
                        title: skin.displayName,
                        subtitle: skin.description,
                        selected: config.surfaceSkin == skin,
                        onTap: () {
                          HapticFeedback.selectionClick();
                          notifier.setSurfaceSkin(skin);
                        },
                      ),
                  ],
                ),
                const SizedBox(height: 22),
                Text(
                  'Now-Playing Stage Layout',
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 10),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    for (final layout in NowPlayingLayoutId.values)
                      ChoiceChip(
                        avatar: Icon(_layoutIcon(layout), size: 17),
                        selected: config.playerLayout == layout,
                        label: Text(layout.displayName),
                        onSelected: (_) {
                          HapticFeedback.selectionClick();
                          notifier.setPlayerLayout(layout);
                        },
                      ),
                  ],
                ),
                const SizedBox(height: 22),
                Text(
                  'Color Mode & Accent',
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 10),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    for (final entry in const [
                      (SkinColorMode.system, 'System'),
                      (SkinColorMode.dynamicAlbum, 'Album Art'),
                      (SkinColorMode.amoledBlack, 'AMOLED Black'),
                      (SkinColorMode.customAccent, 'Custom Accent'),
                    ])
                      ChoiceChip(
                        selected: config.colorMode == entry.$1,
                        label: Text(entry.$2),
                        onSelected: (_) {
                          HapticFeedback.selectionClick();
                          notifier.setColorMode(entry.$1);
                        },
                      ),
                  ],
                ),
                const SizedBox(height: 12),
                Row(
                  children: [
                    for (final argb in _accentSwatches)
                      Padding(
                        padding: const EdgeInsets.only(right: 10),
                        child: GestureDetector(
                          onTap: () {
                            HapticFeedback.selectionClick();
                            notifier.setCustomAccent(argb);
                          },
                          child: Container(
                            width: 34,
                            height: 34,
                            decoration: BoxDecoration(
                              color: Color(argb),
                              shape: BoxShape.circle,
                              border: Border.all(
                                color: config.colorMode ==
                                            SkinColorMode.customAccent &&
                                        config.customAccentArgb == argb
                                    ? Colors.white
                                    : Colors.transparent,
                                width: 2.5,
                              ),
                            ),
                          ),
                        ),
                      ),
                  ],
                ),
              ],
            ),
          ),
          const NavBarSliverSpacer(),
        ],
      ),
    );
  }

  static IconData _layoutIcon(NowPlayingLayoutId id) => switch (id) {
    NowPlayingLayoutId.classic => Icons.crop_square_rounded,
    NowPlayingLayoutId.ring => Icons.graphic_eq_rounded,
    NowPlayingLayoutId.fullArt => Icons.fullscreen_rounded,
    NowPlayingLayoutId.vinylRecord => Icons.album_rounded,
    NowPlayingLayoutId.cassette => Icons.radio_rounded,
    NowPlayingLayoutId.motionVideoArt => Icons.motion_photos_on_rounded,
  };
}

class _SkinCard extends StatelessWidget {
  final String title;
  final String subtitle;
  final bool selected;
  final VoidCallback onTap;

  const _SkinCard({
    required this.title,
    required this.subtitle,
    required this.selected,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Material(
      color: selected
          ? scheme.primaryContainer
          : scheme.surfaceContainerHighest.withValues(alpha: 0.55),
      borderRadius: BorderRadius.circular(16),
      child: InkWell(
        borderRadius: BorderRadius.circular(16),
        onTap: onTap,
        child: Container(
          padding: const EdgeInsets.all(10),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(16),
            border: Border.all(
              color: selected
                  ? scheme.primary
                  : scheme.outlineVariant.withValues(alpha: 0.35),
              width: selected ? 1.6 : 1,
            ),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Text(
                title,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                  fontWeight: FontWeight.w700,
                  fontSize: 13.5,
                  color: selected ? scheme.onPrimaryContainer : scheme.onSurface,
                ),
              ),
              const SizedBox(height: 2),
              Text(
                subtitle,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                  fontSize: 11,
                  color: selected
                      ? scheme.onPrimaryContainer.withValues(alpha: 0.8)
                      : scheme.onSurfaceVariant,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
