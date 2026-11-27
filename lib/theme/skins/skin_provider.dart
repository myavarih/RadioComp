import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'skin_models.dart';

class SkinNotifier extends Notifier<RadioCompSkinConfig> {
  static const _surfaceKey = 'radiocomp_surface_skin';
  static const _layoutKey = 'radiocomp_player_layout';
  static const _colorModeKey = 'radiocomp_color_mode';
  static const _accentKey = 'radiocomp_custom_accent';

  @override
  RadioCompSkinConfig build() {
    _load();
    return const RadioCompSkinConfig();
  }

  Future<void> _load() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      final surfaceIdx = prefs.getInt(_surfaceKey) ?? 0;
      final layoutIdx = prefs.getInt(_layoutKey) ?? 0;
      final colorIdx = prefs.getInt(_colorModeKey) ?? 0;
      final accent = prefs.getInt(_accentKey) ?? 0xFF1E4E4F;
      if (!ref.mounted) return;
      state = RadioCompSkinConfig(
        surfaceSkin: SurfaceSkinId.values[surfaceIdx.clamp(
          0,
          SurfaceSkinId.values.length - 1,
        )],
        playerLayout: NowPlayingLayoutId.values[layoutIdx.clamp(
          0,
          NowPlayingLayoutId.values.length - 1,
        )],
        colorMode: SkinColorMode.values[colorIdx.clamp(
          0,
          SkinColorMode.values.length - 1,
        )],
        customAccentArgb: accent,
      );
    } catch (_) {}
  }

  Future<void> setSurfaceSkin(SurfaceSkinId skin) async {
    state = state.copyWith(surfaceSkin: skin);
    final prefs = await SharedPreferences.getInstance();
    await prefs.setInt(_surfaceKey, skin.index);
  }

  Future<void> setPlayerLayout(NowPlayingLayoutId layout) async {
    state = state.copyWith(playerLayout: layout);
    final prefs = await SharedPreferences.getInstance();
    await prefs.setInt(_layoutKey, layout.index);
  }

  Future<void> setColorMode(SkinColorMode mode) async {
    state = state.copyWith(colorMode: mode);
    final prefs = await SharedPreferences.getInstance();
    await prefs.setInt(_colorModeKey, mode.index);
  }

  Future<void> setCustomAccent(int argb) async {
    state = state.copyWith(
      colorMode: SkinColorMode.customAccent,
      customAccentArgb: argb,
    );
    final prefs = await SharedPreferences.getInstance();
    await prefs.setInt(_colorModeKey, SkinColorMode.customAccent.index);
    await prefs.setInt(_accentKey, argb);
  }
}

final skinProvider = NotifierProvider<SkinNotifier, RadioCompSkinConfig>(
  SkinNotifier.new,
);
