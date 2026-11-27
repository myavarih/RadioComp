import 'dart:ui';

import 'package:audio_service/audio_service.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/providers/music_player_provider.dart';
import 'package:mornye/providers/settings_provider.dart';
import 'package:mornye/screens/look_and_feel_screen.dart';
import 'package:mornye/theme/skins/skin_models.dart';
import 'package:mornye/theme/skins/skin_provider.dart';
import 'package:mornye/widgets/ambient_and_loop_sheet.dart';
import 'package:mornye/widgets/app_bottom_sheet.dart';
import 'package:mornye/widgets/playback_tempo_sheet.dart';
import 'package:mornye/widgets/settings_group.dart';
import 'package:mornye/widgets/song_deep_info_sheet.dart';

/// Floating frosted-glass Sonic Command Dock sitting above the transport row on
/// Now Playing for 1-tap Stage cycling, Ambience, A–B Loop, Vibe DSP, Smart
/// Shuffle, and On-Demand Song Deep Info.
class NowPlayingCommandDock extends ConsumerStatefulWidget {
  final MediaItem mediaItem;
  final bool overDarkSurface;

  const NowPlayingCommandDock({
    super.key,
    required this.mediaItem,
    this.overDarkSurface = true,
  });

  @override
  ConsumerState<NowPlayingCommandDock> createState() =>
      _NowPlayingCommandDockState();
}

class _NowPlayingCommandDockState extends ConsumerState<NowPlayingCommandDock> {
  void _cycleStage() {
    HapticFeedback.selectionClick();
    final current = ref.read(skinProvider).playerLayout;
    const values = NowPlayingLayoutId.values;
    final next = values[(current.index + 1) % values.length];
    ref.read(skinProvider.notifier).setPlayerLayout(next);
  }

  void _quickToggleAbLoop() {
    final handler = ref.read(musicPlayerRuntimeProvider).handler;
    if (handler == null) return;
    HapticFeedback.selectionClick();
    final ab = handler.abLoop;
    final posMs = handler.playbackState.value.position.inMilliseconds;
    setState(() {
      if (ab.pointAMs == null) {
        ab.setPointA(posMs);
      } else if (ab.pointBMs == null) {
        if (!ab.setPointB(posMs)) {
          ab.clear();
        }
      } else {
        ab.clear();
      }
    });
  }

  @override
  Widget build(BuildContext context) {
    final handler = ref.watch(musicPlayerRuntimeProvider).handler;
    final layout = ref.watch(skinProvider.select((s) => s.playerLayout));
    final speed = ref.watch(settingsProvider.select((s) => s.playbackSpeed));
    final pitch = ref.watch(settingsProvider.select((s) => s.playbackPitch));
    final shuffleMode = ref.watch(
      settingsProvider.select((s) => s.smartShuffleMode),
    );
    final scheme = Theme.of(context).colorScheme;
    final fg = widget.overDarkSurface ? Colors.white : scheme.onSurface;
    final bg = widget.overDarkSurface
        ? Colors.white.withValues(alpha: 0.12)
        : scheme.surfaceContainerHighest.withValues(alpha: 0.72);
    final border = widget.overDarkSurface
        ? Colors.white.withValues(alpha: 0.18)
        : scheme.outlineVariant.withValues(alpha: 0.4);

    final vibeActive = speed != 1.0 || pitch != 0.0;
    final ab = handler?.abLoop;
    final abLabel = ab == null || ab.pointAMs == null
        ? 'A–B'
        : ab.isActive
        ? 'A⇄B'
        : 'A Set';

    Widget buildDock(bool ambientActive, String? ambientName) {
      return Padding(
        padding: const EdgeInsets.fromLTRB(16, 4, 16, 6),
        child: ClipRRect(
          borderRadius: BorderRadius.circular(999),
          child: BackdropFilter(
            filter: ImageFilter.blur(sigmaX: 14, sigmaY: 14),
            child: Container(
              decoration: BoxDecoration(
                color: bg,
                borderRadius: BorderRadius.circular(999),
                border: Border.all(color: border),
              ),
              padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 4),
              child: SingleChildScrollView(
                scrollDirection: Axis.horizontal,
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    _DockPill(
                      icon: Icons.album_rounded,
                      label: layout.displayName,
                      active: layout != NowPlayingLayoutId.classic,
                      fg: fg,
                      accent: scheme.primary,
                      onTap: _cycleStage,
                      onLongPress: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => const LookAndFeelScreen(),
                        ),
                      ),
                    ),
                    _DockPill(
                      icon: Icons.spa_rounded,
                      label: ambientActive ? (ambientName ?? 'On') : 'Ambience',
                      active: ambientActive,
                      fg: fg,
                      accent: const Color(0xFF26A69A),
                      onTap: () => showAmbientAndAbLoopSheet(context, ref),
                    ),
                    _DockPill(
                      icon: Icons.repeat_rounded,
                      label: abLabel,
                      active: ab?.pointAMs != null,
                      fg: fg,
                      accent: const Color(0xFFFFCA28),
                      onTap: _quickToggleAbLoop,
                      onLongPress: () =>
                          showAmbientAndAbLoopSheet(context, ref),
                    ),
                    _DockPill(
                      icon: Icons.auto_awesome_rounded,
                      label: vibeActive ? '${speed.toStringAsFixed(2)}x' : 'Vibe',
                      active: vibeActive,
                      fg: fg,
                      accent: const Color(0xFFAB47BC),
                      onTap: () => showPlaybackTempoSheet(context),
                    ),
                    _DockPill(
                      icon: Icons.shuffle_on_outlined,
                      label: _shortShuffleLabel(shuffleMode),
                      active: shuffleMode != 'true_random',
                      fg: fg,
                      accent: scheme.primary,
                      onTap: () => showSmartShuffleSheet(context, ref),
                    ),
                    _DockPill(
                      icon: Icons.lightbulb_outline_rounded,
                      label: 'Facts',
                      active: false,
                      fg: fg,
                      accent: scheme.primary,
                      onTap: () => showSongDeepInfoSheet(
                        context,
                        ref,
                        widget.mediaItem,
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ),
      );
    }

    final ns = handler?.natureSounds;
    if (ns == null) return buildDock(false, null);
    return ListenableBuilder(
      listenable: ns,
      builder: (_, _) => buildDock(ns.isPlaying, ns.activePreset?.label),
    );
  }

  static String _shortShuffleLabel(String mode) => switch (mode) {
    'favorites' => 'Favs',
    'recency' => 'Recent',
    'least_played' => 'Rare',
    'album' => 'Album',
    _ => 'Smart',
  };
}

class _DockPill extends StatelessWidget {
  final IconData icon;
  final String label;
  final bool active;
  final Color fg;
  final Color accent;
  final VoidCallback onTap;
  final VoidCallback? onLongPress;

  const _DockPill({
    required this.icon,
    required this.label,
    required this.active,
    required this.fg,
    required this.accent,
    required this.onTap,
    this.onLongPress,
  });

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 2),
      child: Material(
        color: active ? accent.withValues(alpha: 0.28) : Colors.transparent,
        borderRadius: BorderRadius.circular(999),
        child: InkWell(
          borderRadius: BorderRadius.circular(999),
          onTap: onTap,
          onLongPress: onLongPress,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                Icon(icon, size: 15, color: active ? accent : fg),
                const SizedBox(width: 5),
                Text(
                  label,
                  style: TextStyle(
                    fontSize: 11.5,
                    fontWeight: active ? FontWeight.w700 : FontWeight.w500,
                    color: fg,
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Picker sheet for Smart Shuffle algorithms.
Future<void> showSmartShuffleSheet(BuildContext context, WidgetRef ref) {
  final current = ref.read(settingsProvider).smartShuffleMode;
  final scheme = Theme.of(context).colorScheme;
  const options = [
    ('true_random', 'True Random', 'Anti-repeat with automatic artist spacing', Icons.shuffle_rounded),
    ('favorites', 'Favorites-Weighted', 'Prioritizes your 4–5 star rated tracks', Icons.star_rounded),
    ('recency', 'Recency-Weighted', 'Biases recently added and discovered tracks', Icons.schedule_rounded),
    ('least_played', 'Forgotten Gems', 'Surfaces tracks with the lowest play counts', Icons.diamond_outlined),
    ('album', 'Album Shuffle', 'Shuffles full albums while preserving track order', Icons.album_outlined),
  ];

  return showAppBottomSheet<void>(
    context: context,
    useRootNavigator: true,
    backgroundColor: scheme.surfaceContainerHigh,
    title: 'Smart Shuffle Mode',
    builder: (sheetCtx) => Padding(
      padding: const EdgeInsets.only(bottom: 16),
      child: SettingsGroup(
        children: [
          for (var i = 0; i < options.length; i++)
            SettingsItem(
              icon: options[i].$4,
              title: options[i].$2,
              subtitle: options[i].$3,
              selected: current == options[i].$1,
              trailing: current == options[i].$1
                  ? Icon(Icons.check_rounded, color: scheme.primary)
                  : null,
              showDivider: i < options.length - 1,
              onTap: () {
                HapticFeedback.selectionClick();
                ref
                    .read(settingsProvider.notifier)
                    .setSmartShuffleMode(options[i].$1);
                Navigator.pop(sheetCtx);
              },
            ),
        ],
      ),
    ),
  );
}
