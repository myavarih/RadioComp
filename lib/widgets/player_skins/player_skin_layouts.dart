import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';
import 'package:mornye/theme/skins/skin_models.dart';

/// Animated stage widget rendering the 6 switchable Now-Playing layouts:
/// `Classic`, `Ring` (Neon Spectrum Ring), `FullArt`, `VinylRecord`,
/// `Cassette`, and `MotionVideoArt`.
class PlayerSkinStage extends StatefulWidget {
  final NowPlayingLayoutId layout;
  final String title;
  final String artist;
  final Widget artwork;
  final bool isPlaying;
  final double progress;

  const PlayerSkinStage({
    super.key,
    required this.layout,
    required this.title,
    required this.artist,
    required this.artwork,
    this.isPlaying = false,
    this.progress = 0.0,
  });

  @override
  State<PlayerSkinStage> createState() => _PlayerSkinStageState();
}

class _PlayerSkinStageState extends State<PlayerSkinStage>
    with SingleTickerProviderStateMixin {
  late final AnimationController _spinController = AnimationController(
    vsync: this,
    duration: const Duration(seconds: 12),
  );

  bool get _needsAnimation =>
      widget.layout == NowPlayingLayoutId.vinylRecord ||
      widget.layout == NowPlayingLayoutId.cassette ||
      widget.layout == NowPlayingLayoutId.ring ||
      widget.layout == NowPlayingLayoutId.motionVideoArt;

  void _syncAnimation() {
    final disabled = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    if (widget.isPlaying && _needsAnimation && !disabled) {
      if (!_spinController.isAnimating) {
        _spinController.repeat();
      }
    } else {
      if (_spinController.isAnimating) {
        _spinController.stop();
      }
    }
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _syncAnimation();
  }

  @override
  void didUpdateWidget(covariant PlayerSkinStage oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.isPlaying != widget.isPlaying ||
        oldWidget.layout != widget.layout) {
      _syncAnimation();
    }
  }

  @override
  void dispose() {
    _spinController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;

    return switch (widget.layout) {
      NowPlayingLayoutId.classic => ClipRRect(
        borderRadius: BorderRadius.circular(18),
        child: AspectRatio(aspectRatio: 1, child: widget.artwork),
      ),
      NowPlayingLayoutId.fullArt => ClipRRect(
        borderRadius: BorderRadius.circular(14),
        child: Stack(
          fit: StackFit.expand,
          children: [
            widget.artwork,
            DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [
                    Colors.transparent,
                    Colors.black.withValues(alpha: 0.55),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
      NowPlayingLayoutId.ring => AnimatedBuilder(
        animation: _spinController,
        builder: (context, _) => LayoutBuilder(
          builder: (context, constraints) {
            final side = math.min(constraints.maxWidth, constraints.maxHeight);
            final ringPad = (side * 0.10).clamp(8.0, 22.0);
            return Center(
              child: SizedBox(
                width: side,
                height: side,
                child: CustomPaint(
                  painter: _SpectrumRingPainter(
                    phase: _spinController.value * 2 * math.pi,
                    progress: widget.progress.clamp(0.0, 1.0),
                    primary: scheme.primary,
                    secondary: scheme.tertiary,
                    isPlaying: widget.isPlaying,
                  ),
                  child: Padding(
                    padding: EdgeInsets.all(ringPad),
                    child: DecoratedBox(
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        boxShadow: [
                          BoxShadow(
                            color: scheme.primary.withValues(alpha: 0.35),
                            blurRadius: 22,
                            spreadRadius: 2,
                          ),
                        ],
                      ),
                      child: ClipOval(child: widget.artwork),
                    ),
                  ),
                ),
              ),
            );
          },
        ),
      ),
      NowPlayingLayoutId.vinylRecord => AnimatedBuilder(
        animation: _spinController,
        builder: (context, child) => LayoutBuilder(
          builder: (context, constraints) {
            final side = math.min(constraints.maxWidth, constraints.maxHeight);
            return Center(
              child: SizedBox(
                width: side,
                height: side,
                child: Stack(
                  alignment: Alignment.center,
                  children: [
                    Transform.rotate(
                      angle: _spinController.value * 2 * math.pi,
                      child: CustomPaint(
                        size: Size.square(side),
                        painter: _VinylDiscPainter(accent: scheme.primary),
                        child: Center(
                          child: SizedBox.square(
                            dimension: side * 0.46,
                            child: Stack(
                              alignment: Alignment.center,
                              children: [
                                ClipOval(child: widget.artwork),
                                Container(
                                  width: side * 0.08,
                                  height: side * 0.08,
                                  decoration: BoxDecoration(
                                    shape: BoxShape.circle,
                                    color: const Color(0xFF141414),
                                    border: Border.all(
                                      color: Colors.white.withValues(alpha: 0.45),
                                      width: 1.5,
                                    ),
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                      ),
                    ),
                    // Subtle stationary tonearm accent in top-right
                    Positioned(
                      right: side * 0.04,
                      top: side * 0.04,
                      child: IgnorePointer(
                        child: CustomPaint(
                          size: Size(side * 0.24, side * 0.34),
                          painter: _TonearmPainter(engaged: widget.isPlaying),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            );
          },
        ),
      ),
      NowPlayingLayoutId.cassette => AnimatedBuilder(
        animation: _spinController,
        builder: (context, _) => LayoutBuilder(
          builder: (context, constraints) {
            final w = constraints.maxWidth;
            final h = math.min(constraints.maxHeight, w * 0.72);
            final reelSize = (h * 0.26).clamp(18.0, 44.0);
            final compact = h < 140;
            return Center(
              child: Container(
                width: w,
                height: h,
                padding: EdgeInsets.all(compact ? 8 : 12),
                decoration: BoxDecoration(
                  gradient: const LinearGradient(
                    begin: Alignment.topLeft,
                    end: Alignment.bottomRight,
                    colors: [Color(0xFF282A30), Color(0xFF17181C)],
                  ),
                  borderRadius: BorderRadius.circular(18),
                  border: Border.all(
                    color: Colors.white.withValues(alpha: 0.16),
                    width: 1.2,
                  ),
                  boxShadow: const [
                    BoxShadow(
                      color: Color(0x55000000),
                      blurRadius: 20,
                      offset: Offset(0, 10),
                    ),
                  ],
                ),
                child: Column(
                  children: [
                    // Cream/accent cassette top label strip
                    Container(
                      width: double.infinity,
                      padding: EdgeInsets.symmetric(
                        horizontal: 10,
                        vertical: compact ? 3 : 6,
                      ),
                      decoration: BoxDecoration(
                        color: const Color(0xFFF3EAD8),
                        borderRadius: BorderRadius.circular(8),
                        border: Border(
                          top: BorderSide(color: scheme.primary, width: 3),
                        ),
                      ),
                      child: Text(
                        widget.artist.isEmpty
                            ? widget.title
                            : '${widget.title} — ${widget.artist}',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        textAlign: TextAlign.center,
                        style: TextStyle(
                          fontSize: compact ? 10 : 12,
                          fontWeight: FontWeight.w700,
                          color: const Color(0xFF1C1B18),
                          letterSpacing: 0.2,
                        ),
                      ),
                    ),
                    SizedBox(height: compact ? 6 : 10),
                    // Smoked tape window with artwork & dual spinning reels
                    Expanded(
                      child: Container(
                        decoration: BoxDecoration(
                          color: const Color(0xFF0E0F12),
                          borderRadius: BorderRadius.circular(10),
                          border: Border.all(
                            color: Colors.white.withValues(alpha: 0.12),
                          ),
                        ),
                        child: Stack(
                          fit: StackFit.expand,
                          children: [
                            ClipRRect(
                              borderRadius: BorderRadius.circular(9),
                              child: Opacity(
                                opacity: 0.55,
                                child: widget.artwork,
                              ),
                            ),
                            Row(
                              mainAxisAlignment: MainAxisAlignment.spaceEvenly,
                              children: [
                                _TapeReel(
                                  size: reelSize,
                                  angle: _spinController.value * 2 * math.pi,
                                ),
                                _TapeReel(
                                  size: reelSize,
                                  angle: _spinController.value * 2 * math.pi,
                                ),
                              ],
                            ),
                          ],
                        ),
                      ),
                    ),
                    SizedBox(height: compact ? 4 : 8),
                    // Bottom cassette head bridge
                    Container(
                      height: compact ? 10 : 16,
                      width: w * 0.58,
                      decoration: BoxDecoration(
                        color: const Color(0xFF121316),
                        borderRadius: BorderRadius.circular(6),
                        border: Border.all(
                          color: Colors.white.withValues(alpha: 0.10),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            );
          },
        ),
      ),
      NowPlayingLayoutId.motionVideoArt => AnimatedBuilder(
        animation: _spinController,
        builder: (context, _) {
          final pulse = 0.5 + 0.5 * math.sin(_spinController.value * 2 * math.pi);
          return Container(
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(24),
              boxShadow: [
                BoxShadow(
                  color: scheme.primary.withValues(alpha: 0.25 + 0.25 * pulse),
                  blurRadius: 24 + 14 * pulse,
                  spreadRadius: 2 + 3 * pulse,
                ),
              ],
            ),
            child: ClipRRect(
              borderRadius: BorderRadius.circular(24),
              child: AspectRatio(
                aspectRatio: 1,
                child: Stack(
                  fit: StackFit.expand,
                  children: [
                    widget.artwork,
                    Positioned(
                      right: 10,
                      top: 10,
                      child: Container(
                        padding: const EdgeInsets.all(5),
                        decoration: BoxDecoration(
                          color: Colors.black.withValues(alpha: 0.45),
                          shape: BoxShape.circle,
                        ),
                        child: Icon(
                          Icons.motion_photos_on_rounded,
                          size: 16,
                          color: Colors.white.withValues(alpha: 0.9),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          );
        },
      ),
    };
  }
}

class _VinylDiscPainter extends CustomPainter {
  final Color accent;
  const _VinylDiscPainter({required this.accent});

  @override
  void paint(Canvas canvas, Size size) {
    final center = size.center(Offset.zero);
    final radius = size.width / 2;

    // Outer matte-black vinyl disc
    canvas.drawCircle(
      center,
      radius,
      Paint()
        ..shader = RadialGradient(
          colors: [
            const Color(0xFF222226),
            const Color(0xFF0E0E10),
            const Color(0xFF19191D),
            const Color(0xFF08080A),
          ],
          stops: const [0.44, 0.60, 0.84, 1.0],
        ).createShader(Rect.fromCircle(center: center, radius: radius)),
    );

    // Subtle specular sheen arc
    canvas.drawArc(
      Rect.fromCircle(center: center, radius: radius * 0.85),
      -0.6,
      0.8,
      false,
      Paint()
        ..color = Colors.white.withValues(alpha: 0.08)
        ..style = PaintingStyle.stroke
        ..strokeWidth = radius * 0.22,
    );

    // Concentric micro-grooves
    final groovePaint = Paint()
      ..color = Colors.white.withValues(alpha: 0.055)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.8;
    for (var frac = 0.52; frac <= 0.94; frac += 0.055) {
      canvas.drawCircle(center, radius * frac, groovePaint);
    }

    // Outer accent rim
    canvas.drawCircle(
      center,
      radius - 1,
      Paint()
        ..color = accent.withValues(alpha: 0.28)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.5,
    );
  }

  @override
  bool shouldRepaint(covariant _VinylDiscPainter old) => old.accent != accent;
}

class _TonearmPainter extends CustomPainter {
  final bool engaged;
  const _TonearmPainter({required this.engaged});

  @override
  void paint(Canvas canvas, Size size) {
    final pivot = Offset(size.width * 0.78, size.height * 0.14);
    final tip = engaged
        ? Offset(size.width * 0.22, size.height * 0.88)
        : Offset(size.width * 0.65, size.height * 0.90);

    canvas.drawCircle(
      pivot,
      size.width * 0.14,
      Paint()..color = const Color(0xFFD0D4DC),
    );
    canvas.drawLine(
      pivot,
      tip,
      Paint()
        ..color = const Color(0xFFE6E9F0)
        ..strokeWidth = 3.2
        ..strokeCap = StrokeCap.round,
    );
    canvas.drawCircle(
      tip,
      3.5,
      Paint()..color = const Color(0xFFFFCA28),
    );
  }

  @override
  bool shouldRepaint(covariant _TonearmPainter old) => old.engaged != engaged;
}

class _TapeReel extends StatelessWidget {
  final double size;
  final double angle;

  const _TapeReel({required this.size, required this.angle});

  @override
  Widget build(BuildContext context) {
    return Transform.rotate(
      angle: angle,
      child: CustomPaint(
        size: Size.square(size),
        painter: _TapeReelPainter(),
      ),
    );
  }
}

class _TapeReelPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    final r = size.width / 2;
    canvas.drawCircle(
      c,
      r,
      Paint()..color = Colors.white.withValues(alpha: 0.88),
    );
    canvas.drawCircle(
      c,
      r * 0.42,
      Paint()..color = const Color(0xFF141519),
    );
    final spoke = Paint()
      ..color = const Color(0xFF141519)
      ..strokeWidth = 2.2
      ..strokeCap = StrokeCap.round;
    for (var i = 0; i < 6; i++) {
      final a = i * math.pi / 3;
      canvas.drawLine(
        c + Offset(math.cos(a) * r * 0.45, math.sin(a) * r * 0.45),
        c + Offset(math.cos(a) * r * 0.88, math.sin(a) * r * 0.88),
        spoke,
      );
    }
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

class _SpectrumRingPainter extends CustomPainter {
  final double phase;
  final double progress;
  final Color primary;
  final Color secondary;
  final bool isPlaying;

  const _SpectrumRingPainter({
    required this.phase,
    required this.progress,
    required this.primary,
    required this.secondary,
    required this.isPlaying,
  });

  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    final outerR = size.width / 2;
    final baseR = outerR * 0.82;

    // 48 animated radial spectrum bars
    const barCount = 48;
    final barPaint = Paint()
      ..strokeCap = StrokeCap.round
      ..strokeWidth = (outerR * 0.025).clamp(1.8, 3.6);

    for (var i = 0; i < barCount; i++) {
      final a = (i / barCount) * 2 * math.pi - math.pi / 2;
      final wave = isPlaying
          ? 0.35 +
                0.35 * math.sin(phase * 3 + i * 0.65) +
                0.30 * math.cos(phase * 5 - i * 0.4)
          : 0.18;
      final len = (outerR - baseR) * wave.clamp(0.15, 0.95);
      barPaint.color = Color.lerp(primary, secondary, i / barCount)!
          .withValues(alpha: 0.82);
      canvas.drawLine(
        c + Offset(math.cos(a) * baseR, math.sin(a) * baseR),
        c + Offset(math.cos(a) * (baseR + len), math.sin(a) * (baseR + len)),
        barPaint,
      );
    }

    // Track progress arc
    canvas.drawCircle(
      c,
      baseR - 3,
      Paint()
        ..color = primary.withValues(alpha: 0.18)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 3,
    );
    if (progress > 0) {
      canvas.drawArc(
        Rect.fromCircle(center: c, radius: baseR - 3),
        -math.pi / 2,
        progress * 2 * math.pi,
        false,
        Paint()
          ..color = primary
          ..style = PaintingStyle.stroke
          ..strokeCap = StrokeCap.round
          ..strokeWidth = 3.5,
      );
    }
  }

  @override
  bool shouldRepaint(covariant _SpectrumRingPainter old) =>
      old.phase != phase ||
      old.progress != progress ||
      old.isPlaying != isPlaying ||
      old.primary != primary;
}
