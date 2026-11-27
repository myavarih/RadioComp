import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/ai_discovery/smart_playlist_generator.dart';
import 'package:mornye/screens/car_mode_screen.dart';
import 'package:mornye/screens/decade_timeline_screen.dart';
import 'package:mornye/screens/look_and_feel_screen.dart';
import 'package:mornye/screens/quote_vault_screen.dart';
import 'package:mornye/screens/radiocomp_studio_screen.dart';
import 'package:mornye/theme/skins/skin_provider.dart';

/// Bold "Sonic Pulse" Aurora Hero Deck at the top of HomeTab featuring 1-tap
/// Vibe Orbs and a 2×2 Glass Bento launchpad into RadioComp's flagship tools.
class SonicPulseHeroDeck extends ConsumerWidget {
  final double horizontalInset;

  const SonicPulseHeroDeck({super.key, this.horizontalInset = 0});

  Future<void> _launchVibe(
    BuildContext context,
    WidgetRef ref,
    SmartMixPreset preset,
  ) async {
    HapticFeedback.selectionClick();
    final data = await SmartPlaylistGenerator.loadLibraryAndStats(ref);
    final mix = SmartPlaylistGenerator.generatePresetMix(
      data.songs,
      data.stats,
      preset,
    );
    if (!context.mounted) return;
    if (mix.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Add or scan some songs in your Library first!'),
        ),
      );
      return;
    }
    await SmartPlaylistGenerator.playItems(ref, mix, shuffle: true);
    if (context.mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Playing ${preset.title} (${mix.length} tracks)')),
      );
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final scheme = Theme.of(context).colorScheme;
    final skin = ref.watch(skinProvider);

    return Padding(
      padding: EdgeInsets.fromLTRB(
        16 + horizontalInset,
        8,
        16 + horizontalInset,
        14,
      ),
      child: Container(
        decoration: BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.topLeft,
            end: Alignment.bottomRight,
            colors: [
              scheme.primary.withValues(alpha: 0.24),
              scheme.tertiary.withValues(alpha: 0.16),
              scheme.surfaceContainerHigh.withValues(alpha: 0.92),
            ],
          ),
          borderRadius: BorderRadius.circular(24),
          border: Border.all(
            color: scheme.primary.withValues(alpha: 0.28),
            width: 1,
          ),
        ),
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Icon(Icons.auto_awesome_rounded, size: 18, color: scheme.primary),
                const SizedBox(width: 6),
                Text(
                  'Sonic Pulse',
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const Spacer(),
                TextButton.icon(
                  style: TextButton.styleFrom(
                    visualDensity: VisualDensity.compact,
                    padding: const EdgeInsets.symmetric(horizontal: 8),
                  ),
                  onPressed: () => Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (_) => const QuoteVaultScreen(),
                    ),
                  ),
                  icon: const Icon(Icons.format_quote_rounded, size: 16),
                  label: const Text('Quotes'),
                ),
              ],
            ),
            const SizedBox(height: 8),
            // 1-Tap Instant Vibe Orbs
            SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              child: Row(
                children: [
                  for (final entry in const [
                    ('⚡ Energetic', SmartMixPreset.highVoltage),
                    ('🌙 Late Night', SmartMixPreset.lateNight),
                    ('💎 Rare Gems', SmartMixPreset.forgottenGems),
                    ('★ Top Rated', SmartMixPreset.favorites),
                  ])
                    Padding(
                      padding: const EdgeInsets.only(right: 8),
                      child: ActionChip(
                        backgroundColor: scheme.surface.withValues(alpha: 0.65),
                        label: Text(
                          entry.$1,
                          style: const TextStyle(
                            fontSize: 12,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                        onPressed: () => _launchVibe(context, ref, entry.$2),
                      ),
                    ),
                ],
              ),
            ),
            const SizedBox(height: 10),
            // 2x2 Bento Grid
            Row(
              children: [
                Expanded(
                  child: _BentoTile(
                    icon: Icons.hub_rounded,
                    title: 'Studio & Galaxy',
                    subtitle: 'Mood Pad & Mixes',
                    accent: scheme.primary,
                    onTap: () => Navigator.of(context).push(
                      MaterialPageRoute<void>(
                        builder: (_) => const RadioCompStudioScreen(),
                      ),
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: _BentoTile(
                    icon: Icons.album_rounded,
                    title: 'Stage & Skins',
                    subtitle: skin.playerLayout.displayName,
                    accent: const Color(0xFFAB47BC),
                    onTap: () => Navigator.of(context).push(
                      MaterialPageRoute<void>(
                        builder: (_) => const LookAndFeelScreen(),
                      ),
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            Row(
              children: [
                Expanded(
                  child: _BentoTile(
                    icon: Icons.history_toggle_off_rounded,
                    title: 'Time Machine',
                    subtitle: 'Browse by Decade',
                    accent: const Color(0xFF26A69A),
                    onTap: () => Navigator.of(context).push(
                      MaterialPageRoute<void>(
                        builder: (_) => const DecadeTimelineScreen(),
                      ),
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: _BentoTile(
                    icon: Icons.directions_car_rounded,
                    title: 'Driving Deck',
                    subtitle: 'Oversized Car UI',
                    accent: const Color(0xFFFFA726),
                    onTap: () => Navigator.of(context).push(
                      MaterialPageRoute<void>(
                        builder: (_) => const CarModeScreen(),
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

class _BentoTile extends StatelessWidget {
  final IconData icon;
  final String title;
  final String subtitle;
  final Color accent;
  final VoidCallback onTap;

  const _BentoTile({
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.accent,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Material(
      color: scheme.surface.withValues(alpha: 0.62),
      borderRadius: BorderRadius.circular(16),
      child: InkWell(
        borderRadius: BorderRadius.circular(16),
        onTap: () {
          HapticFeedback.selectionClick();
          onTap();
        },
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
          child: Row(
            children: [
              Container(
                padding: const EdgeInsets.all(7),
                decoration: BoxDecoration(
                  color: accent.withValues(alpha: 0.18),
                  borderRadius: BorderRadius.circular(10),
                ),
                child: Icon(icon, size: 18, color: accent),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      title,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        fontSize: 12.5,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    Text(
                      subtitle,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        fontSize: 10.5,
                        color: scheme.onSurfaceVariant,
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
