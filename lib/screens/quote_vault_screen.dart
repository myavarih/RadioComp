import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/cloud/models/canonical_track.dart';
import 'package:mornye/providers/music_player_provider.dart';
import 'package:mornye/services/library_database.dart';
import 'package:mornye/utils/nav_bar_inset.dart';
import 'package:mornye/widgets/app_sliver_header.dart';
import 'package:share_plus/share_plus.dart';

/// Lyrics Search & Personal Lyrics Quote Vault persisted in `lyrics_quote_vault`.
class QuoteVaultScreen extends ConsumerStatefulWidget {
  const QuoteVaultScreen({super.key});

  @override
  ConsumerState<QuoteVaultScreen> createState() => _QuoteVaultScreenState();
}

class _QuoteVaultScreenState extends ConsumerState<QuoteVaultScreen> {
  final _quoteCtrl = TextEditingController();
  List<Map<String, Object?>> _quotes = const [];
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _loadQuotes();
  }

  @override
  void dispose() {
    _quoteCtrl.dispose();
    super.dispose();
  }

  Future<void> _loadQuotes() async {
    try {
      final db = await LibraryDatabase.instance.database;
      final rows = await db.query(
        'lyrics_quote_vault',
        orderBy: 'created_at DESC',
      );
      if (mounted) {
        setState(() {
          _quotes = rows;
          _loading = false;
        });
      }
    } catch (_) {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _saveQuote() async {
    final text = _quoteCtrl.text.trim();
    if (text.isEmpty) return;
    HapticFeedback.selectionClick();
    final media = ref.read(currentMediaItemProvider).value;
    final title = media?.title ?? 'Unknown Track';
    final artist = media?.artist ?? 'Unknown Artist';
    final cid = media == null
        ? null
        : CanonicalTrack.deriveCanonicalId(
            isrc: media.extras?['isrc']?.toString(),
            artist: artist,
            title: title,
            durationMs: media.duration?.inMilliseconds ?? 0,
          );
    final now = DateTime.now().toUtc().toIso8601String();
    final id = 'q_${DateTime.now().microsecondsSinceEpoch}';
    final db = await LibraryDatabase.instance.database;
    await db.insert('lyrics_quote_vault', {
      'id': id,
      'canonical_id': cid,
      'track_title': title,
      'artist_name': artist,
      'album_name': media?.album,
      'quote_text': text,
      'created_at': now,
    });
    _quoteCtrl.clear();
    await _loadQuotes();
  }

  Future<void> _deleteQuote(String id) async {
    final db = await LibraryDatabase.instance.database;
    await db.delete('lyrics_quote_vault', where: 'id = ?', whereArgs: [id]);
    await _loadQuotes();
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final current = ref.watch(currentMediaItemProvider).value;

    return Scaffold(
      body: CustomScrollView(
        slivers: [
          AppSliverHeader.page(title: 'Lyrics Quote Vault'),
          SliverPadding(
            padding: const EdgeInsets.all(16),
            sliver: SliverList.list(
              children: [
                TextField(
                  controller: _quoteCtrl,
                  maxLines: 2,
                  decoration: InputDecoration(
                    hintText: current != null
                        ? 'Save a lyric line from "${current.title}"...'
                        : 'Save a favorite lyric line...',
                    border: const OutlineInputBorder(),
                  ),
                ),
                const SizedBox(height: 8),
                Align(
                  alignment: Alignment.centerRight,
                  child: FilledButton.icon(
                    onPressed: _saveQuote,
                    icon: const Icon(Icons.bookmark_add_rounded, size: 18),
                    label: const Text('Save Quote'),
                  ),
                ),
                const SizedBox(height: 16),
                if (_loading)
                  const Center(child: CircularProgressIndicator())
                else if (_quotes.isEmpty)
                  Padding(
                    padding: const EdgeInsets.symmetric(vertical: 24),
                    child: Text(
                      'Your saved lyric quotes will appear here as shareable cards.',
                      textAlign: TextAlign.center,
                      style: TextStyle(color: scheme.onSurfaceVariant),
                    ),
                  )
                else
                  for (final row in _quotes)
                    Card(
                      margin: const EdgeInsets.only(bottom: 10),
                      child: Padding(
                        padding: const EdgeInsets.all(14),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              '“${row['quote_text']}”',
                              style: Theme.of(context).textTheme.titleMedium
                                  ?.copyWith(fontStyle: FontStyle.italic),
                            ),
                            const SizedBox(height: 8),
                            Row(
                              children: [
                                Expanded(
                                  child: Text(
                                    '${row['track_title']} — ${row['artist_name']}',
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: TextStyle(
                                      fontSize: 12,
                                      color: scheme.onSurfaceVariant,
                                    ),
                                  ),
                                ),
                                IconButton(
                                  icon: const Icon(Icons.share_outlined, size: 18),
                                  onPressed: () {
                                    SharePlus.instance.share(
                                      ShareParams(
                                        text:
                                            '“${row['quote_text']}”\n— ${row['artist_name']} (${row['track_title']})',
                                      ),
                                    );
                                  },
                                ),
                                IconButton(
                                  icon: const Icon(Icons.delete_outline, size: 18),
                                  onPressed: () =>
                                      _deleteQuote(row['id'] as String),
                                ),
                              ],
                            ),
                          ],
                        ),
                      ),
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
