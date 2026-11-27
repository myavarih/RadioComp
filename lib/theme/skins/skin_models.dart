import 'package:material_ui/material_ui.dart';

/// App-wide surface skin presets (Convx, Levyra, N-Zik, Blazify).
enum SurfaceSkinId {
  calmGlass('Calm Glass', 'Convx-inspired soft frosted glass'),
  expressive('Expressive', 'Levyra-inspired vibrant Material 3'),
  sleekDark('Sleek Dark', 'N-Zik-inspired high-contrast AMOLED'),
  studio('Studio', 'Blazify-inspired crisp studio cards');

  final String displayName;
  final String description;
  const SurfaceSkinId(this.displayName, this.description);
}

/// 6 mix-and-match Now-Playing artwork/stage layouts.
enum NowPlayingLayoutId {
  classic('Classic'),
  ring('Ring'),
  fullArt('Full Art'),
  vinylRecord('Vinyl Record'),
  cassette('Cassette'),
  motionVideoArt('Motion Art');

  final String displayName;
  const NowPlayingLayoutId(this.displayName);
}

enum SkinColorMode { system, dynamicAlbum, amoledBlack, customAccent }

/// Persisted user skin configuration.
class RadioCompSkinConfig {
  final SurfaceSkinId surfaceSkin;
  final NowPlayingLayoutId playerLayout;
  final SkinColorMode colorMode;
  final int customAccentArgb;

  const RadioCompSkinConfig({
    this.surfaceSkin = SurfaceSkinId.calmGlass,
    this.playerLayout = NowPlayingLayoutId.classic,
    this.colorMode = SkinColorMode.system,
    this.customAccentArgb = 0xFF1E4E4F,
  });

  RadioCompSkinConfig copyWith({
    SurfaceSkinId? surfaceSkin,
    NowPlayingLayoutId? playerLayout,
    SkinColorMode? colorMode,
    int? customAccentArgb,
  }) => RadioCompSkinConfig(
    surfaceSkin: surfaceSkin ?? this.surfaceSkin,
    playerLayout: playerLayout ?? this.playerLayout,
    colorMode: colorMode ?? this.colorMode,
    customAccentArgb: customAccentArgb ?? this.customAccentArgb,
  );
}

/// Design tokens exposed via [ThemeData.extension] for surface skins.
class SurfaceSkinTokens extends ThemeExtension<SurfaceSkinTokens> {
  final SurfaceSkinId skinId;
  final double cardRadius;
  final double blurSigma;
  final double surfaceOpacity;
  final double borderWidth;

  const SurfaceSkinTokens({
    required this.skinId,
    required this.cardRadius,
    required this.blurSigma,
    required this.surfaceOpacity,
    required this.borderWidth,
  });

  @override
  SurfaceSkinTokens copyWith({
    SurfaceSkinId? skinId,
    double? cardRadius,
    double? blurSigma,
    double? surfaceOpacity,
    double? borderWidth,
  }) => SurfaceSkinTokens(
    skinId: skinId ?? this.skinId,
    cardRadius: cardRadius ?? this.cardRadius,
    blurSigma: blurSigma ?? this.blurSigma,
    surfaceOpacity: surfaceOpacity ?? this.surfaceOpacity,
    borderWidth: borderWidth ?? this.borderWidth,
  );

  @override
  SurfaceSkinTokens lerp(ThemeExtension<SurfaceSkinTokens>? other, double t) {
    if (other is! SurfaceSkinTokens) return this;
    return SurfaceSkinTokens(
      skinId: t < 0.5 ? skinId : other.skinId,
      cardRadius: lerpDouble(cardRadius, other.cardRadius, t),
      blurSigma: lerpDouble(blurSigma, other.blurSigma, t),
      surfaceOpacity: lerpDouble(surfaceOpacity, other.surfaceOpacity, t),
      borderWidth: lerpDouble(borderWidth, other.borderWidth, t),
    );
  }

  static double lerpDouble(double a, double b, double t) => a + (b - a) * t;
}
