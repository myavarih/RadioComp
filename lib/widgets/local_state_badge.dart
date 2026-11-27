import 'package:material_ui/material_ui.dart';
import 'package:mornye/cloud/models/user_track_state.dart';

/// Compact indicator showing whether a library track is `cloud_only`,
/// actively caching (`partial`), or available offline (`downloaded`).
class LocalStateBadge extends StatelessWidget {
  final LocalTrackState state;
  final double size;

  const LocalStateBadge({
    super.key,
    required this.state,
    this.size = 16,
  });

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return switch (state) {
      LocalTrackState.cloudOnly => Tooltip(
        message: 'Cloud only',
        child: Icon(
          Icons.cloud_outlined,
          size: size,
          color: scheme.onSurfaceVariant,
        ),
      ),
      LocalTrackState.partial => Tooltip(
        message: 'Caching...',
        child: SizedBox(
          width: size,
          height: size,
          child: CircularProgressIndicator(
            strokeWidth: 2,
            color: scheme.primary,
          ),
        ),
      ),
      LocalTrackState.downloaded => Tooltip(
        message: 'Downloaded',
        child: Icon(
          Icons.offline_pin_outlined,
          size: size,
          color: scheme.primary,
        ),
      ),
    };
  }
}
