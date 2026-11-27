import 'package:audio_service/audio_service.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/cloud/models/canonical_track.dart';
import 'package:mornye/cloud/song_deep_info_service.dart';
import 'package:mornye/providers/library_collections_provider.dart';
import 'package:mornye/widgets/app_bottom_sheet.dart';

const _quickTagPresets = ['driving', 'gym', 'chill', 'latenight', 'study', 'persian'];

/// On-Demand Song Facts, MusicBrainz Credits, Pin Offline, Personal `#tags`,
/// and Song Memory / Note editor sheet.
Future<void> showSongDeepInfoSheet(
  BuildContext context,
  WidgetRef ref,
  MediaItem mediaItem,
) {
  final canonicalId = CanonicalTrack.deriveCanonicalId(
    isrc: mediaItem.extras?['isrc']?.toString(),
    artist: mediaItem.artist ?? '',
    title: mediaItem.title,
    durationMs: mediaItem.duration?.inMilliseconds ?? 0,
  );
  final scheme = Theme.of(context).colorScheme;
  final noteController = TextEditingController();
  final tagController = TextEditingController();
  var initializedNote = false;

  return showAppBottomSheet<void>(
    context: context,
    useRootNavigator: true,
    backgroundColor: scheme.surfaceContainerHigh,
    title: mediaItem.title,
    subtitle: mediaItem.artist,
    maxHeightFactor: 0.88,
    builder: (sheetCtx) => Consumer(
      builder: (sheetCtx, ref, _) {
        final stats = ref.watch(trackStatsProvider(canonicalId)).value;
        final tags = stats?.tags ?? const <String>[];
        final pinned = stats?.pinned ?? false;
        if (!initializedNote && stats?.note != null) {
          noteController.text = stats!.note!;
          initializedNote = true;
        }

        void toggleTag(String raw) {
          HapticFeedback.selectionClick();
          final clean = raw.replaceAll('#', '').trim().toLowerCase();
          if (clean.isEmpty) return;
          final next = List<String>.from(tags);
          if (next.contains(clean)) {
            next.remove(clean);
          } else {
            next.add(clean);
          }
          ref
              .read(libraryCollectionsProvider.notifier)
              .setTrackTagsAndNote(canonicalId, tags: next);
        }

        return SingleChildScrollView(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 24),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              // Pin Offline Toggle
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                secondary: Icon(
                  pinned ? Icons.push_pin_rounded : Icons.push_pin_outlined,
                  color: pinned ? scheme.primary : scheme.onSurfaceVariant,
                ),
                title: const Text('Pin Offline'),
                subtitle: const Text(
                  'Keep audio file protected from cache cap eviction',
                ),
                value: pinned,
                onChanged: (value) {
                  HapticFeedback.selectionClick();
                  ref
                      .read(libraryCollectionsProvider.notifier)
                      .setTrackTagsAndNote(canonicalId, pinned: value);
                },
              ),
              const Divider(height: 20),
              // Personal #Tags
              Text(
                'Personal Tags',
                style: Theme.of(sheetCtx).textTheme.titleMedium?.copyWith(
                  fontWeight: FontWeight.w700,
                ),
              ),
              const SizedBox(height: 8),
              Wrap(
                spacing: 8,
                runSpacing: 6,
                children: [
                  for (final preset in {
                    ..._quickTagPresets,
                    ...tags,
                  })
                    FilterChip(
                      selected: tags.contains(preset),
                      label: Text('#$preset'),
                      onSelected: (_) => toggleTag(preset),
                    ),
                ],
              ),
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(
                    child: TextField(
                      controller: tagController,
                      decoration: const InputDecoration(
                        isDense: true,
                        hintText: 'Add custom tag (e.g. roadtrip)',
                        border: OutlineInputBorder(),
                      ),
                    ),
                  ),
                  const SizedBox(width: 8),
                  FilledButton.tonal(
                    onPressed: () {
                      final text = tagController.text.trim();
                      if (text.isEmpty) return;
                      tagController.clear();
                      toggleTag(text);
                    },
                    child: const Text('Add'),
                  ),
                ],
              ),
              const SizedBox(height: 16),
              // Song Memory / Note
              Text(
                'Song Memory / Note',
                style: Theme.of(sheetCtx).textTheme.titleMedium?.copyWith(
                  fontWeight: FontWeight.w700,
                ),
              ),
              const SizedBox(height: 8),
              Row(
                children: [
                  Expanded(
                    child: TextField(
                      controller: noteController,
                      maxLines: 2,
                      decoration: const InputDecoration(
                        isDense: true,
                        hintText: 'Write a personal memory or note...',
                        border: OutlineInputBorder(),
                      ),
                    ),
                  ),
                  const SizedBox(width: 8),
                  FilledButton(
                    onPressed: () {
                      HapticFeedback.selectionClick();
                      ref
                          .read(libraryCollectionsProvider.notifier)
                          .setTrackTagsAndNote(
                            canonicalId,
                            note: noteController.text.trim(),
                          );
                      ScaffoldMessenger.of(sheetCtx).showSnackBar(
                        const SnackBar(content: Text('Note saved')),
                      );
                    },
                    child: const Text('Save'),
                  ),
                ],
              ),
              const SizedBox(height: 20),
              // On-Demand Song Facts & MusicBrainz Credits
              Text(
                'Song Facts & Credits (On-Demand)',
                style: Theme.of(sheetCtx).textTheme.titleMedium?.copyWith(
                  fontWeight: FontWeight.w700,
                ),
              ),
              const SizedBox(height: 8),
              FutureBuilder<SongDeepInfo>(
                future: SongDeepInfoService.fetch(
                  title: mediaItem.title,
                  artist: mediaItem.artist ?? '',
                ),
                builder: (sheetCtx, snapshot) {
                  if (snapshot.connectionState == ConnectionState.waiting) {
                    return const Padding(
                      padding: EdgeInsets.symmetric(vertical: 16),
                      child: Center(child: CircularProgressIndicator()),
                    );
                  }
                  final info = snapshot.data;
                  if (info == null || info.isEmpty) {
                    return Text(
                      'No extra facts found for this track offline/online.',
                      style: TextStyle(color: scheme.onSurfaceVariant),
                    );
                  }
                  return Container(
                    width: double.infinity,
                    padding: const EdgeInsets.all(14),
                    decoration: BoxDecoration(
                      color: scheme.surfaceContainerHighest.withValues(alpha: 0.6),
                      borderRadius: BorderRadius.circular(16),
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        if (info.releaseDate != null)
                          Padding(
                            padding: const EdgeInsets.only(bottom: 6),
                            child: Text(
                              'First Released: ${info.releaseDate}${info.country != null ? ' (${info.country})' : ''}',
                              style: const TextStyle(fontWeight: FontWeight.w600),
                            ),
                          ),
                        if (info.summary != null)
                          Padding(
                            padding: const EdgeInsets.only(bottom: 8),
                            child: Text(
                              info.summary!,
                              maxLines: 6,
                              overflow: TextOverflow.ellipsis,
                            ),
                          ),
                        for (final credit in info.credits)
                          Text(
                            '• $credit',
                            style: TextStyle(
                              fontSize: 12.5,
                              color: scheme.onSurfaceVariant,
                            ),
                          ),
                      ],
                    ),
                  );
                },
              ),
            ],
          ),
        );
      },
    ),
  );
}
