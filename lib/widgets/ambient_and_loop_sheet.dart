import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/audio_suite/nature_sounds_service.dart';
import 'package:mornye/providers/music_player_provider.dart';
import 'package:mornye/widgets/app_bottom_sheet.dart';

String _fmtMs(int ms) {
  final totalSec = ms ~/ 1000;
  final m = totalSec ~/ 60;
  final s = totalSec % 60;
  final tenths = (ms % 1000) ~/ 100;
  return '${m.toString().padLeft(2, '0')}:${s.toString().padLeft(2, '0')}.$tenths';
}

IconData _iconForPreset(NatureSoundPreset preset) => switch (preset) {
  NatureSoundPreset.rain => Icons.water_drop_rounded,
  NatureSoundPreset.ocean => Icons.waves_rounded,
  NatureSoundPreset.fireplace => Icons.local_fire_department_rounded,
  NatureSoundPreset.forest => Icons.park_rounded,
  NatureSoundPreset.cafe => Icons.local_cafe_rounded,
  NatureSoundPreset.vinyl => Icons.album_rounded,
};

/// Polished Studio A–B Section Loop & Audible Nature Sounds Mixer sheet.
Future<void> showAmbientAndAbLoopSheet(BuildContext context, WidgetRef ref) {
  final handler = ref.read(musicPlayerRuntimeProvider).handler;
  if (handler == null) return Future.value();
  final scheme = Theme.of(context).colorScheme;

  return showAppBottomSheet<void>(
    context: context,
    useRootNavigator: true,
    backgroundColor: scheme.surfaceContainerHigh,
    title: 'Ambience & A–B Loop',
    maxHeightFactor: 0.85,
    builder: (sheetCtx) => StatefulBuilder(
      builder: (sheetCtx, setSheetState) => ListenableBuilder(
        listenable: handler.natureSounds,
        builder: (sheetCtx, _) {
          final ns = handler.natureSounds;
          final ab = handler.abLoop;
          final curPosMs = handler.playbackState.value.position.inMilliseconds;

          return SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 20),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                // A-B Loop Card
                Container(
                  padding: const EdgeInsets.all(14),
                  decoration: BoxDecoration(
                    color: ab.isActive
                        ? scheme.primaryContainer.withValues(alpha: 0.55)
                        : scheme.surfaceContainerHighest.withValues(alpha: 0.5),
                    borderRadius: BorderRadius.circular(18),
                    border: Border.all(
                      color: ab.isActive
                          ? scheme.primary.withValues(alpha: 0.5)
                          : scheme.outlineVariant.withValues(alpha: 0.35),
                    ),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          Icon(
                            Icons.repeat_rounded,
                            size: 20,
                            color: ab.isActive
                                ? scheme.primary
                                : scheme.onSurfaceVariant,
                          ),
                          const SizedBox(width: 8),
                          Text(
                            'A–B Section Loop',
                            style: Theme.of(sheetCtx).textTheme.titleMedium
                                ?.copyWith(fontWeight: FontWeight.w700),
                          ),
                          const Spacer(),
                          Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 8,
                              vertical: 3,
                            ),
                            decoration: BoxDecoration(
                              color: ab.isActive
                                  ? scheme.primary
                                  : scheme.surfaceContainer,
                              borderRadius: BorderRadius.circular(999),
                            ),
                            child: Text(
                              ab.isActive ? 'LOOPING' : _fmtMs(curPosMs),
                              style: TextStyle(
                                fontSize: 11,
                                fontWeight: FontWeight.w700,
                                color: ab.isActive
                                    ? scheme.onPrimary
                                    : scheme.onSurfaceVariant,
                              ),
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 12),
                      Row(
                        children: [
                          Expanded(
                            child: FilledButton.tonal(
                              onPressed: () {
                                HapticFeedback.selectionClick();
                                final posMs = handler
                                    .playbackState
                                    .value
                                    .position
                                    .inMilliseconds;
                                ab.setPointA(posMs);
                                setSheetState(() {});
                              },
                              child: Text(
                                ab.pointAMs == null
                                    ? 'Set Point A'
                                    : 'A: ${_fmtMs(ab.pointAMs!)}',
                              ),
                            ),
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: FilledButton.tonal(
                              onPressed: () {
                                HapticFeedback.selectionClick();
                                final posMs = handler
                                    .playbackState
                                    .value
                                    .position
                                    .inMilliseconds;
                                ab.setPointB(posMs);
                                setSheetState(() {});
                              },
                              child: Text(
                                ab.pointBMs == null
                                    ? 'Set Point B'
                                    : 'B: ${_fmtMs(ab.pointBMs!)}',
                              ),
                            ),
                          ),
                          if (ab.pointAMs != null) ...[
                            const SizedBox(width: 8),
                            IconButton.filledTonal(
                              tooltip: 'Clear A–B',
                              onPressed: () {
                                ab.clear();
                                setSheetState(() {});
                              },
                              icon: const Icon(Icons.close_rounded),
                            ),
                          ],
                        ],
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 18),
                // Nature Sounds Grid
                Row(
                  children: [
                    Icon(Icons.spa_rounded, size: 20, color: scheme.primary),
                    const SizedBox(width: 8),
                    Text(
                      'Nature Sounds Layer',
                      style: Theme.of(sheetCtx).textTheme.titleMedium
                          ?.copyWith(fontWeight: FontWeight.w700),
                    ),
                    const Spacer(),
                    if (ns.isPlaying)
                      TextButton.icon(
                        onPressed: ns.stop,
                        icon: const Icon(Icons.stop_rounded, size: 18),
                        label: const Text('Stop'),
                      ),
                  ],
                ),
                const SizedBox(height: 10),
                GridView.count(
                  crossAxisCount: 3,
                  shrinkWrap: true,
                  physics: const NeverScrollableScrollPhysics(),
                  mainAxisSpacing: 8,
                  crossAxisSpacing: 8,
                  childAspectRatio: 1.45,
                  children: [
                    for (final preset in NatureSoundPreset.values)
                      _AmbientPresetTile(
                        preset: preset,
                        selected: ns.activePreset == preset && ns.isPlaying,
                        onTap: () {
                          HapticFeedback.selectionClick();
                          if (ns.activePreset == preset && ns.isPlaying) {
                            ns.stop();
                          } else {
                            ns.selectPreset(preset);
                          }
                        },
                      ),
                  ],
                ),
                const SizedBox(height: 12),
                Row(
                  children: [
                    Icon(
                      Icons.volume_down_rounded,
                      size: 20,
                      color: scheme.onSurfaceVariant,
                    ),
                    Expanded(
                      child: Slider(
                        value: ns.volume,
                        onChanged: ns.setVolume,
                      ),
                    ),
                    SizedBox(
                      width: 40,
                      child: Text(
                        '${(ns.volume * 100).round()}%',
                        textAlign: TextAlign.end,
                        style: Theme.of(sheetCtx).textTheme.labelMedium,
                      ),
                    ),
                  ],
                ),
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('Keep Nature Sounds on Sleep Timer'),
                  subtitle: const Text(
                    'Continue ambient layer after music fades out',
                  ),
                  value: ns.keepPlayingOnSleepTimer,
                  onChanged: ns.setKeepPlayingOnSleepTimer,
                ),
              ],
            ),
          );
        },
      ),
    ),
  );
}

class _AmbientPresetTile extends StatelessWidget {
  final NatureSoundPreset preset;
  final bool selected;
  final VoidCallback onTap;

  const _AmbientPresetTile({
    required this.preset,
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
      borderRadius: BorderRadius.circular(14),
      child: InkWell(
        borderRadius: BorderRadius.circular(14),
        onTap: onTap,
        child: Container(
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(14),
            border: Border.all(
              color: selected ? scheme.primary : Colors.transparent,
              width: 1.5,
            ),
          ),
          padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 8),
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Icon(
                _iconForPreset(preset),
                size: 22,
                color: selected ? scheme.primary : scheme.onSurfaceVariant,
              ),
              const SizedBox(height: 4),
              Text(
                preset.label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                  fontSize: 11.5,
                  fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                  color: selected
                      ? scheme.onPrimaryContainer
                      : scheme.onSurface,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
