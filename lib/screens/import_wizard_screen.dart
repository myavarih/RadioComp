import 'package:file_picker/file_picker.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/importers/lastfm_history_importer.dart';
import 'package:mornye/importers/poweramp_backup_importer.dart';
import 'package:sqflite/sqflite.dart';

/// Unified "Import & Match" wizard for Poweramp backups, M3U8 playlists,
/// Last.fm history, Smart Local File Matcher, and Quality Upgrader.
class ImportWizardScreen extends StatefulWidget {
  const ImportWizardScreen({super.key});

  @override
  State<ImportWizardScreen> createState() => _ImportWizardScreenState();
}

class _ImportWizardScreenState extends State<ImportWizardScreen> {
  String _status = 'Select a source to import your library history.';
  bool _busy = false;

  Future<void> _importPoweramp() async {
    final picked = await FilePicker.pickFile(type: FileType.any);
    final path = picked?.path;
    if (path == null) return;

    setState(() {
      _busy = true;
      _status = 'Reading Poweramp backup...';
    });
    try {
      final result = await PowerampBackupImporter.importFromFile(
        path,
        openDatabase: (dbPath) => openDatabase(dbPath, readOnly: true),
      );
      if (!mounted) return;
      setState(() {
        _status =
            'Imported ${result.tracks.length} tracks and ${result.playlists.length} playlists.';
      });
    } catch (e) {
      if (!mounted) return;
      setState(() => _status = 'Poweramp import failed: $e');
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
      _status = 'Fetching Last.fm top tracks...';
    });
    try {
      final stats = await LastfmHistoryImporter().fetchTopTracks(
        username: userCtrl.text.trim(),
        apiKey: keyCtrl.text.trim(),
      );
      if (!mounted) return;
      setState(() => _status = 'Fetched ${stats.length} tracks from Last.fm.');
    } catch (e) {
      if (!mounted) return;
      setState(() => _status = 'Last.fm import failed: $e');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Import & Match Wizard')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          if (_busy) const LinearProgressIndicator(),
          Padding(
            padding: const EdgeInsets.only(bottom: 16),
            child: Text(_status),
          ),
          ListTile(
            leading: const Icon(Icons.archive_outlined),
            title: const Text('Poweramp Backup (.poweramp-backup)'),
            subtitle: const Text('Playlists, 1–5 star ratings & play counts'),
            onTap: _busy ? null : _importPoweramp,
          ),
          ListTile(
            leading: const Icon(Icons.history_rounded),
            title: const Text('Last.fm History'),
            subtitle: const Text('Seed play counts & loved tracks'),
            onTap: _busy ? null : _importLastfm,
          ),
        ],
      ),
    );
  }
}
