import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/ai_discovery/smart_playlist_generator.dart';
import 'package:mornye/models/unified_library_item.dart';
import 'package:mornye/providers/library_song_reads.dart';
import 'package:mornye/providers/settings_provider.dart';
import 'package:mornye/utils/nav_bar_inset.dart';
import 'package:mornye/widgets/app_sliver_header.dart';

/// Decade / Year Timeline Browser grouping the user's library by era.
class DecadeTimelineScreen extends ConsumerStatefulWidget {
  const DecadeTimelineScreen({super.key});

  @override
  ConsumerState<DecadeTimelineScreen> createState() =>
      _DecadeTimelineScreenState();
}

class _DecadeTimelineScreenState extends ConsumerState<DecadeTimelineScreen> {
  String? _selectedDecade;

  static String _decadeFor(UnifiedLibraryItem item) {
    final raw =
        item.historyItem?.releaseDate ?? item.localItem?.releaseDate ?? '';
    final match = RegExp(r'\b(19\d\d|20\d\d)\b').firstMatch(raw);
    if (match == null) return 'Unknown Era';
    final year = int.parse(match.group(1)!);
    final decade = (year ~/ 10) * 10;
    return '${decade}s';
  }

  @override
  Widget build(BuildContext context) {
    final includeLocal = ref.watch(
      settingsProvider.select((s) => s.localLibraryEnabled),
    );
    final scheme = Theme.of(context).colorScheme;

    return Scaffold(
      body: CustomScrollView(
        slivers: [
          AppSliverHeader.page(title: 'Decade Timeline'),
          SliverPadding(
            padding: const EdgeInsets.all(16),
            sliver: SliverToBoxAdapter(
              child: FutureBuilder<List<UnifiedLibraryItem>>(
                future: readLibrarySongs(includeLocal: includeLocal),
                builder: (context, snapshot) {
                  if (snapshot.connectionState == ConnectionState.waiting) {
                    return const Center(
                      child: Padding(
                        padding: EdgeInsets.all(32),
                        child: CircularProgressIndicator(),
                      ),
                    );
                  }
                  final songs = snapshot.data ?? const [];
                  if (songs.isEmpty) {
                    return const Center(
                      child: Padding(
                        padding: EdgeInsets.all(32),
                        child: Text('No songs in Library yet.'),
                      ),
                    );
                  }
                  final grouped = <String, List<UnifiedLibraryItem>>{};
                  for (final s in songs) {
                    grouped.putIfAbsent(_decadeFor(s), () => []).add(s);
                  }
                  final decades = grouped.keys.toList()
                    ..sort((a, b) => b.compareTo(a));
                  final active = _selectedDecade ?? decades.first;
                  final activeSongs = grouped[active] ?? const [];

                  return Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      SingleChildScrollView(
                        scrollDirection: Axis.horizontal,
                        child: Row(
                          children: [
                            for (final dec in decades)
                              Padding(
                                padding: const EdgeInsets.only(right: 8),
                                child: ChoiceChip(
                                  selected: dec == active,
                                  label: Text('$dec (${grouped[dec]!.length})'),
                                  onSelected: (_) =>
                                      setState(() => _selectedDecade = dec),
                                ),
                              ),
                          ],
                        ),
                      ),
                      const SizedBox(height: 14),
                      Row(
                        children: [
                          Text(
                            active,
                            style: Theme.of(context).textTheme.titleLarge
                                ?.copyWith(fontWeight: FontWeight.w800),
                          ),
                          const Spacer(),
                          FilledButton.tonalIcon(
                            onPressed: () => SmartPlaylistGenerator.playItems(
                              ref,
                              activeSongs,
                              shuffle: true,
                            ),
                            icon: const Icon(Icons.shuffle_rounded, size: 18),
                            label: const Text('Shuffle Era'),
                          ),
                        ],
                      ),
                      const SizedBox(height: 8),
                      for (final song in activeSongs.take(50))
                        ListTile(
                          contentPadding: EdgeInsets.zero,
                          title: Text(
                            song.trackName,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                          ),
                          subtitle: Text(
                            '${song.artistName} • ${song.albumName}',
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: TextStyle(color: scheme.onSurfaceVariant),
                          ),
                          trailing: IconButton(
                            icon: const Icon(Icons.play_arrow_rounded),
                            onPressed: () => SmartPlaylistGenerator.playItems(
                              ref,
                              [song],
                            ),
                          ),
                        ),
                    ],
                  );
                },
              ),
            ),
          ),
          const NavBarSliverSpacer(),
        ],
      ),
    );
  }
}
