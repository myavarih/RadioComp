import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/theme/skins/skin_models.dart';
import 'package:mornye/theme/skins/skin_provider.dart';
import 'package:mornye/widgets/player_skins/player_skin_layouts.dart';

/// Blazify-inspired live-preview Look & Feel Hub for switching surface skins
/// and Now-Playing layouts.
class LookAndFeelScreen extends ConsumerWidget {
  const LookAndFeelScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final config = ref.watch(skinProvider);
    final notifier = ref.read(skinProvider.notifier);
    final scheme = Theme.of(context).colorScheme;

    return Scaffold(
      appBar: AppBar(title: const Text('Look & Feel Hub')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          // Live Preview Card
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                children: [
                  SizedBox(
                    height: 160,
                    child: Center(
                      child: PlayerSkinStage(
                        layout: config.playerLayout,
                        title: 'Morgh-e Sahar',
                        artist: 'Mohammad Reza Shajarian',
                        artwork: Container(
                          color: scheme.primaryContainer,
                          child: Icon(
                            Icons.music_note_rounded,
                            size: 56,
                            color: scheme.onPrimaryContainer,
                          ),
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(height: 12),
                  Text(
                    '${config.surfaceSkin.displayName} • ${config.playerLayout.displayName}',
                    style: Theme.of(context).textTheme.titleSmall,
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 20),
          Text(
            'App Surface Skin',
            style: Theme.of(context).textTheme.titleMedium,
          ),
          const SizedBox(height: 8),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: [
              for (final skin in SurfaceSkinId.values)
                ChoiceChip(
                  selected: config.surfaceSkin == skin,
                  label: Text(skin.displayName),
                  onSelected: (_) => notifier.setSurfaceSkin(skin),
                ),
            ],
          ),
          const SizedBox(height: 20),
          Text(
            'Now-Playing Layout',
            style: Theme.of(context).textTheme.titleMedium,
          ),
          const SizedBox(height: 8),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: [
              for (final layout in NowPlayingLayoutId.values)
                ChoiceChip(
                  selected: config.playerLayout == layout,
                  label: Text(layout.displayName),
                  onSelected: (_) => notifier.setPlayerLayout(layout),
                ),
            ],
          ),
        ],
      ),
    );
  }
}
