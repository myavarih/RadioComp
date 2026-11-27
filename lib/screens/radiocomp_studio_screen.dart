import 'dart:math' as math;

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/ai_discovery/smart_playlist_generator.dart';
import 'package:mornye/models/unified_library_item.dart';
import 'package:mornye/screens/car_mode_screen.dart';
import 'package:mornye/screens/decade_timeline_screen.dart';
import 'package:mornye/screens/import_wizard_screen.dart';
import 'package:mornye/screens/look_and_feel_screen.dart';
import 'package:mornye/screens/quote_vault_screen.dart';
import 'package:mornye/utils/nav_bar_inset.dart';
import 'package:mornye/widgets/app_sliver_header.dart';

/// Flagship Studio & Discovery Hub featuring:
/// 1. Interactive "Library Taste Galaxy"
/// 2. Interactive 2D Touch Mood Pad
/// 3. Smart Auto-Playlist & Prompt Generator
/// 4. Quick launchers for Time Machine, Quote Vault, Driving Mode & Importer
class RadioCompStudioScreen extends ConsumerStatefulWidget {
  const RadioCompStudioScreen({super.key});

  @override
  ConsumerState<RadioCompStudioScreen> createState() =>
      _RadioCompStudioScreenState();
}

class _RadioCompStudioScreenState extends ConsumerState<RadioCompStudioScreen> {
  MoodPoint _mood = const MoodPoint(0.65, 0.7);
  final _promptCtrl = TextEditingController();
  late Future<
    ({
      List<UnifiedLibraryItem> songs,
      Map<String, TrackMixStats> stats,
      List<TasteCluster> clusters,
    })
  >
  _dataFuture;

  @override
  void initState() {
    super.initState();
    _dataFuture = _loadData();
  }

  @override
  void dispose() {
    _promptCtrl.dispose();
    super.dispose();
  }

  Future<
    ({
      List<UnifiedLibraryItem> songs,
      Map<String, TrackMixStats> stats,
      List<TasteCluster> clusters,
    })
  >
  _loadData() async {
    final data = await SmartPlaylistGenerator.loadLibraryAndStats(ref);
    final clusters = SmartPlaylistGenerator.buildTasteClusters(data.songs);
    return (songs: data.songs, stats: data.stats, clusters: clusters);
  }

  Future<void> _playMix(String label, List<UnifiedLibraryItem> items) async {
    if (items.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('No matching tracks in Library yet.')),
      );
      return;
    }
    await SmartPlaylistGenerator.playItems(ref, items, shuffle: true);
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text('Playing $label (${items.length} tracks)')),
    );
  }

  Future<void> _saveMix(String label, List<UnifiedLibraryItem> items) async {
    if (items.isEmpty) return;
    await SmartPlaylistGenerator.saveAsPlaylist(ref, label, items);
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text('Saved playlist "$label" (${items.length} tracks)')),
    );
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Scaffold(
      body: CustomScrollView(
        slivers: [
          AppSliverHeader.page(title: 'Studio & Discovery'),
          SliverPadding(
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 20),
            sliver: SliverList.list(
              children: [
                FutureBuilder(
                  future: _dataFuture,
                  builder: (context, snapshot) {
                    final songs = snapshot.data?.songs ?? const [];
                    final stats = snapshot.data?.stats ?? const {};
                    final clusters = snapshot.data?.clusters ?? const <TasteCluster>[];

                    return Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        // 1. Library Taste Galaxy
                        Text(
                          'Library Taste Galaxy',
                          style: Theme.of(context).textTheme.titleMedium
                              ?.copyWith(fontWeight: FontWeight.w800),
                        ),
                        const SizedBox(height: 8),
                        _TasteGalaxyCard(
                          clusters: clusters,
                          totalTracks: songs.length,
                          onTapCluster: (cluster) => _playMix(
                            cluster.label,
                            cluster.tracks,
                          ),
                        ),
                        const SizedBox(height: 22),

                        // 2. 2D Touch Mood Pad
                        Text(
                          '2-Tap Mood Pad',
                          style: Theme.of(context).textTheme.titleMedium
                              ?.copyWith(fontWeight: FontWeight.w800),
                        ),
                        const SizedBox(height: 8),
                        _MoodPadCard(
                          mood: _mood,
                          onChanged: (next) => setState(() => _mood = next),
                          onPlayMood: () => _playMix(
                            'Mood Mix',
                            SmartPlaylistGenerator.generateMoodMix(
                              songs,
                              stats,
                              _mood,
                            ),
                          ),
                          onSaveMood: () => _saveMix(
                            'Mood ${( _mood.energy * 100 ).round()}E-${( _mood.valence * 100 ).round()}V',
                            SmartPlaylistGenerator.generateMoodMix(
                              songs,
                              stats,
                              _mood,
                            ),
                          ),
                        ),
                        const SizedBox(height: 22),

                        // 3. Prompt & Tag Mix Builder
                        Text(
                          'Smart Prompt & Tag Mix',
                          style: Theme.of(context).textTheme.titleMedium
                              ?.copyWith(fontWeight: FontWeight.w800),
                        ),
                        const SizedBox(height: 8),
                        Row(
                          children: [
                            Expanded(
                              child: TextField(
                                controller: _promptCtrl,
                                decoration: const InputDecoration(
                                  isDense: true,
                                  hintText:
                                      'e.g. "rock", "#driving", "shajarian chill"...',
                                  border: OutlineInputBorder(),
                                ),
                              ),
                            ),
                            const SizedBox(width: 8),
                            FilledButton(
                              onPressed: () {
                                HapticFeedback.selectionClick();
                                final mix =
                                    SmartPlaylistGenerator.generatePromptMix(
                                      songs,
                                      stats,
                                      _promptCtrl.text,
                                    );
                                _playMix('Custom Mix', mix);
                              },
                              child: const Text('Play'),
                            ),
                          ],
                        ),
                        const SizedBox(height: 16),

                        // 4. Smart Auto-Playlists
                        Text(
                          'Smart Auto-Mixes',
                          style: Theme.of(context).textTheme.titleMedium
                              ?.copyWith(fontWeight: FontWeight.w800),
                        ),
                        const SizedBox(height: 8),
                        Wrap(
                          spacing: 8,
                          runSpacing: 8,
                          children: [
                            for (final preset in SmartMixPreset.values)
                              ActionChip(
                                avatar: Icon(
                                  Icons.playlist_play_rounded,
                                  size: 18,
                                  color: scheme.primary,
                                ),
                                label: Text(preset.title),
                                onPressed: () => _playMix(
                                  preset.title,
                                  SmartPlaylistGenerator.generatePresetMix(
                                    songs,
                                    stats,
                                    preset,
                                  ),
                                ),
                              ),
                          ],
                        ),
                        const SizedBox(height: 22),

                        // 5. Power Tools Grid
                        Text(
                          'Tools & Experiences',
                          style: Theme.of(context).textTheme.titleMedium
                              ?.copyWith(fontWeight: FontWeight.w800),
                        ),
                        const SizedBox(height: 10),
                        GridView.count(
                          crossAxisCount: 2,
                          shrinkWrap: true,
                          physics: const NeverScrollableScrollPhysics(),
                          mainAxisSpacing: 10,
                          crossAxisSpacing: 10,
                          childAspectRatio: 2.3,
                          children: [
                            _ToolCard(
                              icon: Icons.history_toggle_off_rounded,
                              title: 'Decade Timeline',
                              onTap: () => Navigator.of(context).push(
                                MaterialPageRoute<void>(
                                  builder: (_) => const DecadeTimelineScreen(),
                                ),
                              ),
                            ),
                            _ToolCard(
                              icon: Icons.format_quote_rounded,
                              title: 'Lyrics & Quote Vault',
                              onTap: () => Navigator.of(context).push(
                                MaterialPageRoute<void>(
                                  builder: (_) => const QuoteVaultScreen(),
                                ),
                              ),
                            ),
                            _ToolCard(
                              icon: Icons.style_rounded,
                              title: 'Look & Feel Hub',
                              onTap: () => Navigator.of(context).push(
                                MaterialPageRoute<void>(
                                  builder: (_) => const LookAndFeelScreen(),
                                ),
                              ),
                            ),
                            _ToolCard(
                              icon: Icons.directions_car_rounded,
                              title: 'Driving Mode',
                              onTap: () => Navigator.of(context).push(
                                MaterialPageRoute<void>(
                                  builder: (_) => const CarModeScreen(),
                                ),
                              ),
                            ),
                            _ToolCard(
                              icon: Icons.archive_outlined,
                              title: 'Import & Upgrade',
                              onTap: () => Navigator.of(context).push(
                                MaterialPageRoute<void>(
                                  builder: (_) => const ImportWizardScreen(),
                                ),
                              ),
                            ),
                          ],
                        ),
                      ],
                    );
                  },
                ),
              ],
            ),
          ),
          const NavBarSliverSpacer(),
        ],
      ),
    );
  }
}

class _TasteGalaxyCard extends StatelessWidget {
  final List<TasteCluster> clusters;
  final int totalTracks;
  final ValueChanged<TasteCluster> onTapCluster;

  const _TasteGalaxyCard({
    required this.clusters,
    required this.totalTracks,
    required this.onTapCluster,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      height: 190,
      decoration: BoxDecoration(
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [Color(0xFF0B0E17), Color(0xFF15192B)],
        ),
        borderRadius: BorderRadius.circular(22),
        border: Border.all(color: Colors.white.withValues(alpha: 0.14)),
      ),
      child: clusters.isEmpty
          ? const Center(
              child: Text(
                'Scan or download tracks to map your Taste Galaxy',
                style: TextStyle(color: Colors.white70),
              ),
            )
          : LayoutBuilder(
              builder: (context, constraints) {
                final w = constraints.maxWidth;
                final h = constraints.maxHeight;
                return Stack(
                  children: [
                    CustomPaint(
                      size: Size(w, h),
                      painter: _StarfieldPainter(clusters.length),
                    ),
                    for (var i = 0; i < clusters.length; i++)
                      _buildNode(clusters[i], i, clusters.length, w, h),
                    Positioned(
                      left: 12,
                      bottom: 10,
                      child: Text(
                        '$totalTracks tracks mapped • Tap a nebula to play',
                        style: const TextStyle(
                          color: Colors.white54,
                          fontSize: 11,
                        ),
                      ),
                    ),
                  ],
                );
              },
            ),
    );
  }

  Widget _buildNode(
    TasteCluster cluster,
    int index,
    int count,
    double w,
    double h,
  ) {
    final angle = (index / math.max(1, count)) * 2 * math.pi - math.pi / 4;
    final rx = w * 0.34;
    final ry = h * 0.28;
    final cx = w * 0.5 + math.cos(angle) * rx;
    final cy = h * 0.46 + math.sin(angle) * ry;
    return Positioned(
      left: (cx - 46).clamp(8.0, w - 100),
      top: (cy - 18).clamp(8.0, h - 46),
      child: GestureDetector(
        onTap: () {
          HapticFeedback.selectionClick();
          onTapCluster(cluster);
        },
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
          decoration: BoxDecoration(
            color: cluster.color.withValues(alpha: 0.28),
            borderRadius: BorderRadius.circular(999),
            border: Border.all(color: cluster.color.withValues(alpha: 0.85)),
            boxShadow: [
              BoxShadow(
                color: cluster.color.withValues(alpha: 0.35),
                blurRadius: 12,
              ),
            ],
          ),
          child: Text(
            '${cluster.label} (${cluster.tracks.length})',
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(
              color: Colors.white,
              fontSize: 11,
              fontWeight: FontWeight.w700,
            ),
          ),
        ),
      ),
    );
  }
}

class _StarfieldPainter extends CustomPainter {
  final int seed;
  const _StarfieldPainter(this.seed);

  @override
  void paint(Canvas canvas, Size size) {
    final rng = math.Random(seed * 41 + 3);
    final paint = Paint()..color = Colors.white.withValues(alpha: 0.35);
    for (var i = 0; i < 36; i++) {
      canvas.drawCircle(
        Offset(rng.nextDouble() * size.width, rng.nextDouble() * size.height),
        rng.nextDouble() * 1.4 + 0.4,
        paint,
      );
    }
  }

  @override
  bool shouldRepaint(covariant _StarfieldPainter old) => old.seed != seed;
}

class _MoodPadCard extends StatelessWidget {
  final MoodPoint mood;
  final ValueChanged<MoodPoint> onChanged;
  final VoidCallback onPlayMood;
  final VoidCallback onSaveMood;

  const _MoodPadCard({
    required this.mood,
    required this.onChanged,
    required this.onPlayMood,
    required this.onSaveMood,
  });

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Column(
      children: [
        LayoutBuilder(
          builder: (context, constraints) {
            final w = constraints.maxWidth;
            const h = 165.0;
            void handleOffset(Offset local) {
              final valence = (local.dx / w).clamp(0.0, 1.0);
              final energy = (1.0 - local.dy / h).clamp(0.0, 1.0);
              onChanged(MoodPoint(energy, valence));
            }

            return GestureDetector(
              onPanDown: (d) => handleOffset(d.localPosition),
              onPanUpdate: (d) => handleOffset(d.localPosition),
              child: Container(
                width: w,
                height: h,
                decoration: BoxDecoration(
                  gradient: const LinearGradient(
                    begin: Alignment.bottomLeft,
                    end: Alignment.topRight,
                    colors: [
                      Color(0xFF1A237E),
                      Color(0xFF4A148C),
                      Color(0xFF00897B),
                      Color(0xFFFF8F00),
                    ],
                  ),
                  borderRadius: BorderRadius.circular(20),
                ),
                child: Stack(
                  children: [
                    const Positioned(
                      left: 12,
                      top: 10,
                      child: Text(
                        'Intense',
                        style: TextStyle(color: Colors.white70, fontSize: 11),
                      ),
                    ),
                    const Positioned(
                      right: 12,
                      top: 10,
                      child: Text(
                        'Euphoric',
                        style: TextStyle(color: Colors.white70, fontSize: 11),
                      ),
                    ),
                    const Positioned(
                      left: 12,
                      bottom: 10,
                      child: Text(
                        'Melancholic',
                        style: TextStyle(color: Colors.white70, fontSize: 11),
                      ),
                    ),
                    const Positioned(
                      right: 12,
                      bottom: 10,
                      child: Text(
                        'Warm Chill',
                        style: TextStyle(color: Colors.white70, fontSize: 11),
                      ),
                    ),
                    Positioned(
                      left: (mood.valence * w - 16).clamp(4.0, w - 36),
                      top: ((1.0 - mood.energy) * h - 16).clamp(4.0, h - 36),
                      child: Container(
                        width: 32,
                        height: 32,
                        decoration: BoxDecoration(
                          shape: BoxShape.circle,
                          color: Colors.white,
                          border: Border.all(color: scheme.primary, width: 3),
                          boxShadow: const [
                            BoxShadow(color: Colors.black45, blurRadius: 10),
                          ],
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            );
          },
        ),
        const SizedBox(height: 10),
        Row(
          children: [
            Expanded(
              child: FilledButton.icon(
                onPressed: onPlayMood,
                icon: const Icon(Icons.play_arrow_rounded),
                label: const Text('Play Mood Mix'),
              ),
            ),
            const SizedBox(width: 8),
            FilledButton.tonalIcon(
              onPressed: onSaveMood,
              icon: const Icon(Icons.playlist_add_rounded),
              label: const Text('Save'),
            ),
          ],
        ),
      ],
    );
  }
}

class _ToolCard extends StatelessWidget {
  final IconData icon;
  final String title;
  final VoidCallback onTap;

  const _ToolCard({
    required this.icon,
    required this.title,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Material(
      color: scheme.surfaceContainerHighest.withValues(alpha: 0.6),
      borderRadius: BorderRadius.circular(16),
      child: InkWell(
        borderRadius: BorderRadius.circular(16),
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12),
          child: Row(
            children: [
              Icon(icon, size: 20, color: scheme.primary),
              const SizedBox(width: 10),
              Expanded(
                child: Text(
                  title,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontWeight: FontWeight.w700,
                    fontSize: 13,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
