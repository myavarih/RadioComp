import 'dart:io';

import 'package:file_picker/file_picker.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/cloud/models/canonical_track.dart';
import 'package:mornye/cloud/models/user_track_state.dart';
import 'package:mornye/cloud/unified_library_cache_store.dart';
import 'package:mornye/importers/lastfm_history_importer.dart';
import 'package:mornye/importers/local_file_matcher.dart';
import 'package:mornye/importers/poweramp_backup_importer.dart';
import 'package:mornye/importers/quality_upgrader_service.dart';
import 'package:mornye/models/track.dart';
import 'package:mornye/providers/library_collections_provider.dart';
import 'package:mornye/services/library_database.dart';
import 'package:mornye/services/m3u_playlist_service.dart';
import 'package:mornye/utils/nav_bar_inset.dart';
import 'package:mornye/widgets/app_sliver_header.dart';
import 'package:mornye/widgets/settings_group.dart';
import 'package:path/path.dart' as p;
import 'package:sqflite/sqflite.dart';

/// Unified "Import, Match & Upgrade" center persisting Poweramp backups,
/// M3U8 playlists (`#EXT-X-RATING`), Last.fm history, Smart Local File Matcher,
/// and Quality Upgrader candidates.
class ImportWizardScreen extends ConsumerStatefulWidget {
  const ImportWizardScreen({super.key});

  @override
  ConsumerState<ImportWizardScreen> createState() => _ImportWizardScreenState();
}

class _ImportWizardScreenState extends ConsumerState<ImportWizardScreen> {
  String _status = 'Choose an importer or run Smart File Matcher below.';
  bool _busy = false;
  List<Map<String, Object?>> _upgradeCandidates = const [];

  @override
  void initState() {
    super.initState();
    _loadUpgradeCandidates();
  }

  Future<void> _loadUpgradeCandidates() async {
    try {
      final db = await LibraryDatabase.instance.database;
      final rows = await QualityUpgraderService.findUpgradeCandidates(db);
      if (mounted) setState(() => _upgradeCandidates = rows);
    } catch (_) {}
  }

  Future<void> _importPoweramp() async {
    final picked = await FilePicker.pickFile(type: FileType.any);
    final path = picked?.path;
    if (path == null) return;

    setState(() {
      _busy = true;
      _status = 'Importing Poweramp backup...';
    });
    try {
      final result = await PowerampBackupImporter.importFromFile(
        path,
        openDatabase: (dbPath) => openDatabase(dbPath, readOnly: true),
      );
      final db = await LibraryDatabase.instance.database;
      final collections = ref.read(libraryCollectionsProvider.notifier);

      for (final t in result.tracks) {
        final cid = CanonicalTrack.deriveCanonicalId(
          artist: t.artist,
          title: t.title,
        );
        await UnifiedLibraryCacheStore.upsertTrackState(
          db,
          UserTrackState(
            canonicalId: cid,
            rating: t.rating,
            ratingUpdatedAt: DateTime.now().toUtc(),
            playCount: t.playCount,
            localState: LocalTrackState.cloudOnly,
          ),
          track: CanonicalTrack(
            canonicalId: cid,
            title: t.title,
            artists: [if (t.artist.isNotEmpty) t.artist],
            album: t.album,
          ),
        );
      }

      for (final pl in result.playlists) {
        if (pl.trackPaths.isEmpty) continue;
        final plId = await collections.createPlaylist(pl.name);
        final tracks = [
          for (var i = 0; i < pl.trackPaths.length; i++)
            Track(
              id: 'pa_${plId}_$i',
              name: p.basenameWithoutExtension(pl.trackPaths[i]),
              artistName: 'Imported',
              albumName: '',
              duration: 0,
            ),
        ];
        await collections.addTracksToPlaylist(plId, tracks);
      }

      if (!mounted) return;
      setState(() {
        _status =
            'Persisted ${result.tracks.length} tracks & ${result.playlists.length} playlists from Poweramp.';
      });
    } catch (e) {
      if (!mounted) return;
      setState(() => _status = 'Poweramp import failed: $e');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _importM3u8() async {
    final picked = await FilePicker.pickFile(type: FileType.any);
    final path = picked?.path;
    if (path == null) return;

    setState(() {
      _busy = true;
      _status = 'Importing M3U8 playlist & ratings...';
    });
    try {
      final content = await File(path).readAsString();
      final entries = M3uPlaylistService.parseM3uEntriesWithRatings(content);
      final db = await LibraryDatabase.instance.database;
      final collections = ref.read(libraryCollectionsProvider.notifier);
      final plName = p.basenameWithoutExtension(path);
      final plId = await collections.createPlaylist(plName);
      await collections.addTracksToPlaylist(
        plId,
        entries.map((e) => e.track),
      );
      for (final entry in entries) {
        if (entry.rating <= 0) continue;
        final cid = CanonicalTrack.deriveCanonicalId(
          artist: entry.track.artistName,
          title: entry.track.name,
        );
        await collections.setTrackRating(cid, entry.rating);
        await UnifiedLibraryCacheStore.upsertTrackState(
          db,
          UserTrackState(
            canonicalId: cid,
            rating: entry.rating,
            ratingUpdatedAt: DateTime.now().toUtc(),
            localState: LocalTrackState.downloaded,
            localFilePath: entry.path,
          ),
          track: CanonicalTrack(
            canonicalId: cid,
            title: entry.track.name,
            artists: [entry.track.artistName],
          ),
        );
      }
      if (!mounted) return;
      setState(() {
        _status = 'Imported "$plName" with ${entries.length} tracks.';
      });
    } catch (e) {
      if (!mounted) return;
      setState(() => _status = 'M3U8 import failed: $e');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _importLastfm() async {
    final userCtrl = TextEditingController();
    final keyCtrl = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Import Last.fm History'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(
              controller: userCtrl,
              decoration: const InputDecoration(labelText: 'Username'),
            ),
            TextField(
              controller: keyCtrl,
              decoration: const InputDecoration(labelText: 'Last.fm API Key'),
            ),
          ],
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: const Text('Import'),
          ),
        ],
      ),
    );
    if (ok != true || userCtrl.text.trim().isEmpty) return;

    setState(() {
      _busy = true;
      _status = 'Fetching Last.fm top & loved tracks...';
    });
    try {
      final importer = LastfmHistoryImporter();
      final stats = await importer.fetchTopTracks(
        username: userCtrl.text.trim(),
        apiKey: keyCtrl.text.trim(),
      );
      final loved = await importer.fetchLovedTrackKeys(
        username: userCtrl.text.trim(),
        apiKey: keyCtrl.text.trim(),
      );
      final db = await LibraryDatabase.instance.database;
      for (final s in stats) {
        final cid = CanonicalTrack.deriveCanonicalId(
          artist: s.artist,
          title: s.title,
        );
        final isLoved = loved.contains(
          '${s.artist.trim().toLowerCase()}|${s.title.trim().toLowerCase()}',
        );
        await UnifiedLibraryCacheStore.upsertTrackState(
          db,
          UserTrackState(
            canonicalId: cid,
            playCount: s.playCount,
            liked: isLoved,
            localState: LocalTrackState.cloudOnly,
          ),
          track: CanonicalTrack(
            canonicalId: cid,
            title: s.title,
            artists: [s.artist],
          ),
        );
      }
      if (!mounted) return;
      setState(() => _status = 'Synced ${stats.length} Last.fm tracks.');
    } catch (e) {
      if (!mounted) return;
      setState(() => _status = 'Last.fm import failed: $e');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _runSmartFileMatcher() async {
    setState(() {
      _busy = true;
      _status = 'Matching local library files to canonical IDs...';
    });
    try {
      final db = await LibraryDatabase.instance.database;
      final rows = await db.query(
        'library',
        columns: [
          'id',
          'file_path',
          'track_name',
          'artist_name',
          'album_name',
          'isrc',
          'duration',
        ],
        where: 'canonical_id IS NULL OR canonical_id = ""',
        limit: 500,
      );
      const matcher = LocalFileMatcher();
      var matched = 0;
      for (final row in rows) {
        final res = await matcher.matchFile(
          row['file_path'] as String? ?? '',
          tagTitle: row['track_name'] as String?,
          tagArtist: row['artist_name'] as String?,
          tagAlbum: row['album_name'] as String?,
          tagIsrc: row['isrc'] as String?,
          durationMs: ((row['duration'] as num?)?.toInt() ?? 0) * 1000,
        );
        if (res != null) {
          await db.update(
            'library',
            {'canonical_id': res.track.canonicalId},
            where: 'id = ?',
            whereArgs: [row['id']],
          );
          matched++;
        }
      }
      if (!mounted) return;
      setState(() {
        _status = 'Matched $matched / ${rows.length} local tracks.';
      });
    } catch (e) {
      if (!mounted) return;
      setState(() => _status = 'Matcher error: $e');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Scaffold(
      body: CustomScrollView(
        slivers: [
          AppSliverHeader.page(title: 'Import, Match & Upgrade'),
          SliverPadding(
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 12),
            sliver: SliverToBoxAdapter(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  if (_busy) const LinearProgressIndicator(),
                  Container(
                    width: double.infinity,
                    padding: const EdgeInsets.all(12),
                    decoration: BoxDecoration(
                      color: scheme.surfaceContainerHighest.withValues(alpha: 0.6),
                      borderRadius: BorderRadius.circular(14),
                    ),
                    child: Text(_status),
                  ),
                ],
              ),
            ),
          ),
          SliverToBoxAdapter(
            child: SettingsGroup(
              children: [
                SettingsItem(
                  icon: Icons.archive_outlined,
                  title: 'Poweramp Backup (.poweramp-backup)',
                  subtitle: 'Playlists, 1–5 star ratings & play counts',
                  onTap: _busy ? null : _importPoweramp,
                ),
                SettingsItem(
                  icon: Icons.playlist_add_check_rounded,
                  title: 'Poweramp / M3U8 Playlist',
                  subtitle: 'Parses #EXT-X-RATING directives & tracks',
                  onTap: _busy ? null : _importM3u8,
                ),
                SettingsItem(
                  icon: Icons.history_rounded,
                  title: 'Last.fm History',
                  subtitle: 'Seed play counts & loved tracks',
                  onTap: _busy ? null : _importLastfm,
                ),
                SettingsItem(
                  icon: Icons.auto_fix_high_rounded,
                  title: 'Smart Local File Matcher',
                  subtitle: 'Link untagged local files to canonical IDs',
                  showDivider: false,
                  onTap: _busy ? null : _runSmartFileMatcher,
                ),
              ],
            ),
          ),
          SliverPadding(
            padding: const EdgeInsets.fromLTRB(16, 20, 16, 8),
            sliver: SliverToBoxAdapter(
              child: Text(
                'Quality Upgrader (< 256 kbps: ${_upgradeCandidates.length})',
                style: Theme.of(context).textTheme.titleMedium?.copyWith(
                  fontWeight: FontWeight.w700,
                ),
              ),
            ),
          ),
          if (_upgradeCandidates.isEmpty)
            SliverPadding(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              sliver: SliverToBoxAdapter(
                child: Text(
                  'No low-bitrate non-lossless files flagged.',
                  style: TextStyle(color: scheme.onSurfaceVariant),
                ),
              ),
            )
          else
            SliverPadding(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              sliver: SliverList.builder(
                itemCount: _upgradeCandidates.length.clamp(0, 30),
                itemBuilder: (context, index) {
                  final row = _upgradeCandidates[index];
                  final bitrate = (row['bitrate'] as num?)?.toInt();
                  final format = (row['format'] as String? ?? 'audio').toUpperCase();
                  return ListTile(
                    contentPadding: EdgeInsets.zero,
                    leading: const Icon(Icons.high_quality_outlined),
                    title: Text(
                      row['track_name'] as String? ?? '',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                    ),
                    subtitle: Text(
                      '${row['artist_name'] ?? ''} • $format ${bitrate != null ? '${bitrate}kbps' : ''}',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                    ),
                  );
                },
              ),
            ),
          const NavBarSliverSpacer(),
        ],
      ),
    );
  }
}
