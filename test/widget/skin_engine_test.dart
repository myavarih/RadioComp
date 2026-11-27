import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mornye/screens/look_and_feel_screen.dart';
import 'package:mornye/theme/skins/skin_models.dart';
import 'package:mornye/theme/skins/surface_skins.dart';
import 'package:mornye/widgets/player_skins/player_skin_layouts.dart';

void main() {
  testWidgets('All 4 surface skins and 6 player layouts render without overflow', (
    tester,
  ) async {
    for (final skin in SurfaceSkinId.values) {
      for (final layout in NowPlayingLayoutId.values) {
        final theme = SurfaceSkins.applyToTheme(
          ThemeData.dark(),
          RadioCompSkinConfig(surfaceSkin: skin, playerLayout: layout),
        );
        await tester.pumpWidget(
          MaterialApp(
            theme: theme,
            home: Scaffold(
              body: Center(
                child: SizedBox(
                  width: 240,
                  height: 240,
                  child: PlayerSkinStage(
                    layout: layout,
                    title: 'Test Track',
                    artist: 'Test Artist',
                    artwork: const ColoredBox(color: Colors.teal),
                  ),
                ),
              ),
            ),
          ),
        );
        expect(find.byType(PlayerSkinStage), findsOneWidget);
        expect(tester.takeException(), isNull);
      }
    }
  });

  testWidgets('LookAndFeelScreen switches surface skins and layouts', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(1080, 2400);
    tester.view.devicePixelRatio = 2.0;
    addTearDown(tester.view.reset);

    await tester.pumpWidget(
      const ProviderScope(
        child: MaterialApp(home: LookAndFeelScreen()),
      ),
    );
    expect(find.text('Look & Feel Hub'), findsOneWidget);
    await tester.tap(find.text('Sleek Dark'));
    await tester.pump();
    await tester.tap(find.text('Vinyl Record'));
    await tester.pump();
    expect(find.text('Sleek Dark • Vinyl Record'), findsOneWidget);
  });
}
