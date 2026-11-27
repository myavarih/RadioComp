import 'package:material_ui/material_ui.dart';
import 'skin_models.dart';

/// Concrete definitions for the 4 App Surface Skins:
/// Calm Glass (Convx), Expressive (Levyra), Sleek Dark (N-Zik), Studio (Blazify).
abstract final class SurfaceSkins {
  static SurfaceSkinTokens tokensFor(SurfaceSkinId id) => switch (id) {
    SurfaceSkinId.calmGlass => const SurfaceSkinTokens(
      skinId: SurfaceSkinId.calmGlass,
      cardRadius: 20,
      blurSigma: 24,
      surfaceOpacity: 0.72,
      borderWidth: 0.8,
    ),
    SurfaceSkinId.expressive => const SurfaceSkinTokens(
      skinId: SurfaceSkinId.expressive,
      cardRadius: 28,
      blurSigma: 8,
      surfaceOpacity: 0.94,
      borderWidth: 0,
    ),
    SurfaceSkinId.sleekDark => const SurfaceSkinTokens(
      skinId: SurfaceSkinId.sleekDark,
      cardRadius: 12,
      blurSigma: 0,
      surfaceOpacity: 1.0,
      borderWidth: 1.0,
    ),
    SurfaceSkinId.studio => const SurfaceSkinTokens(
      skinId: SurfaceSkinId.studio,
      cardRadius: 16,
      blurSigma: 12,
      surfaceOpacity: 0.9,
      borderWidth: 0.6,
    ),
  };

  static ThemeData applyToTheme(ThemeData base, RadioCompSkinConfig config) {
    final tokens = tokensFor(config.surfaceSkin);
    final isDark = base.brightness == Brightness.dark;
    final amoled = config.colorMode == SkinColorMode.amoledBlack && isDark;
    final scaffoldBg =
        (amoled || (config.surfaceSkin == SurfaceSkinId.sleekDark && isDark))
        ? Colors.black
        : base.scaffoldBackgroundColor;

    var colorScheme = base.colorScheme;
    if (config.colorMode == SkinColorMode.customAccent) {
      final accent = Color(config.customAccentArgb);
      colorScheme = colorScheme.copyWith(
        primary: accent,
        secondary: accent.withValues(alpha: 0.85),
      );
    }
    if (amoled) {
      colorScheme = colorScheme.copyWith(
        surface: Colors.black,
        surfaceContainerLowest: Colors.black,
        surfaceContainerLow: const Color(0xFF0A0A0C),
      );
    }

    return base.copyWith(
      colorScheme: colorScheme,
      scaffoldBackgroundColor: scaffoldBg,
      cardTheme: base.cardTheme.copyWith(
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(tokens.cardRadius),
        ),
      ),
      extensions: [
        ...base.extensions.values.where((e) => e is! SurfaceSkinTokens),
        tokens,
      ],
    );
  }
}
