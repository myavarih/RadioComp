import 'package:material_ui/material_ui.dart';

/// Poweramp-style 5-star rating bar supporting whole-star (1..5) and optional
/// half-star (0.5..5.0) ratings. Tapping the active rating clears it to 0.
class StarRatingBar extends StatelessWidget {
  final double rating;
  final bool allowHalfStars;
  final ValueChanged<double>? onChanged;
  final double starSize;
  final Color? activeColor;
  final Color? inactiveColor;

  const StarRatingBar({
    super.key,
    required this.rating,
    this.allowHalfStars = false,
    this.onChanged,
    this.starSize = 24,
    this.activeColor,
    this.inactiveColor,
  });

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final filledColor = activeColor ?? scheme.primary;
    final emptyColor = inactiveColor ?? scheme.onSurfaceVariant.withValues(alpha: 0.45);

    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        for (var i = 1; i <= 5; i++)
          _StarButton(
            index: i,
            rating: rating,
            allowHalfStars: allowHalfStars,
            starSize: starSize,
            filledColor: filledColor,
            emptyColor: emptyColor,
            onChanged: onChanged,
          ),
      ],
    );
  }
}

class _StarButton extends StatelessWidget {
  final int index;
  final double rating;
  final bool allowHalfStars;
  final double starSize;
  final Color filledColor;
  final Color emptyColor;
  final ValueChanged<double>? onChanged;

  const _StarButton({
    required this.index,
    required this.rating,
    required this.allowHalfStars,
    required this.starSize,
    required this.filledColor,
    required this.emptyColor,
    this.onChanged,
  });

  @override
  Widget build(BuildContext context) {
    final IconData icon;
    final Color color;
    if (rating >= index) {
      icon = Icons.star_rounded;
      color = filledColor;
    } else if (allowHalfStars && rating >= index - 0.5) {
      icon = Icons.star_half_rounded;
      color = filledColor;
    } else {
      icon = Icons.star_outline_rounded;
      color = emptyColor;
    }

    return GestureDetector(
      onTap: onChanged == null
          ? null
          : () {
              final target = index.toDouble();
              if (allowHalfStars) {
                if (rating == target) {
                  onChanged!(index - 0.5);
                } else if (rating == index - 0.5) {
                  onChanged!(0);
                } else {
                  onChanged!(target);
                }
              } else {
                onChanged!(rating == target ? 0 : target);
              }
            },
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 2),
        child: Icon(icon, size: starSize, color: color),
      ),
    );
  }
}
