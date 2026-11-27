import 'package:flutter_test/flutter_test.dart';
import 'package:mornye/models/metadata_separators.dart';
import 'package:mornye/models/unified_library_item.dart';
import 'package:mornye/providers/library_artist_songs_provider.dart';
import 'package:mornye/services/sqlite_helpers.dart' show normalizeLookupText;
import 'package:mornye/utils/artist_utils.dart';

void main() {
  test('ArtistSplitter splits configured separators and preserves exceptions', () {
    expect(
      ArtistSplitter.split('Eminem / Rihanna'),
      ['Eminem', 'Rihanna'],
    );
    expect(
      ArtistSplitter.split('Kendrick Lamar feat. SZA'),
      ['Kendrick Lamar', 'SZA'],
    );
    expect(
      ArtistSplitter.split('Drake & 21 Savage'),
      ['Drake', '21 Savage'],
    );
    expect(
      ArtistSplitter.split('AC/DC'),
      ['AC/DC'],
    );
    expect(
      ArtistSplitter.split('Tyler, The Creator / Kali Uchis'),
      ['Tyler, The Creator', 'Kali Uchis'],
    );
    expect(
      ArtistSplitter.split('Simon & Garfunkel; Bob Dylan'),
      ['Simon & Garfunkel', 'Bob Dylan'],
    );
  });

  test('ArtistSplitter supports custom separators and exceptions', () {
    expect(
      ArtistSplitter.split(
        'Artist A | Artist B',
        separators: ['|'],
        exceptions: const [],
      ),
      ['Artist A', 'Artist B'],
    );
    expect(
      ArtistSplitter.split(
        'A/B',
        separators: const ['/'],
        exceptions: const ['A/B'],
      ),
      ['A/B'],
    );
  });

  test('splitArtistNames and libraryItemCreditsArtist match split collabs', () {
    expect(splitArtistNames('Eminem / Rihanna'), ['Eminem', 'Rihanna']);
    expect(splitArtistNames('AC/DC'), ['AC/DC']);

    final collabItem = UnifiedLibraryItem(
      id: '1',
      trackName: 'Love The Way You Lie',
      artistName: 'Eminem / Rihanna',
      albumName: 'Recovery',
      filePath: '/music/ltwyl.flac',
      addedAt: DateTime(2026),
      source: LibraryItemSource.local,
    );
    expect(
      libraryItemCreditsArtist(collabItem, normalizeLookupText('Rihanna')),
      isTrue,
    );
    expect(
      libraryItemCreditsArtist(collabItem, normalizeLookupText('Eminem')),
      isTrue,
    );
  });
}
