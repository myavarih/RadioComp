# Feature Specification: MVP Core Sync, Cache-First Library, Audio Suite & Importers

**Feature Branch**: `001-mvp-core-sync-player`

**Created**: 2026-11-27

**Status**: Draft

**Input**: Master Roadmap Phase 1 (MVP) for the open-source multi-platform Mornye fork: unified cache-first library (`cloud_only` / `partial` / `downloaded`), 5-star ratings & configurable play count sync, VPN-free cloud metadata sync, enhanced queue/shuffle/loop/EQ/3D/nature sounds/sleep timer, multi-artist splitting & rich artist pages, and Poweramp/multi-app importer + smart local file matcher.

---

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Unified Cache-First Library (`cloud_only` / `partial` / `downloaded`) (Priority: P1)

A user opens their Library on any device and sees all their tracks in one unified list — whether a track is only synced from the cloud, currently mid-download/partially cached, or fully downloaded on disk. Tapping a cloud-only or partial track starts playing immediately while caching to disk in the background, and once fully cached/downloaded it automatically becomes available offline.

**Why this priority**: This is the foundational storage & playback model of the entire app ("metadata in cloud, audio local, cache-first").

**Independent Test**: Add a `cloud_only` track record to local state, tap it in Library, verify it begins playback immediately, shows a `partial` progress indicator while caching, and transitions to `downloaded` upon completion without disappearing from the Library.

**Acceptance Scenarios**:

1. **Given** a track exists in the user's library as `cloud_only`, **When** the user taps it, **Then** playback starts via cache-first streaming while caching chunks locally and its badge updates to `partial`.
2. **Given** a track is actively downloading (`partial`), **When** the user views the Library tab, **Then** the track is visible in Library (not hidden only in Queue) with a progress ring.
3. **Given** the user sets a local cache cap (e.g., 5 GB), **When** cached non-pinned audio exceeds the cap, **Then** the oldest unpinned cached files are evicted back to `cloud_only` while preserving all metadata, ratings, play counts, and playlists.

---

### User Story 2 - 5-Star Ratings & Configurable Play Count Tracking (Priority: P1)

A user rates any track 1–5 stars (Poweramp-style) from the player, library, or quick actions. As the user listens, the app increments the track's play count only once the user has actually listened to at least their configured percentage of the track's duration (default 50%, settable in Settings). Scrubbing past 50% without listening does not count; looping a track counts each qualifying listen.

**Why this priority**: Ratings and play counts drive smart shuffle, auto-playlists, album scores, and cross-device personal stats.

**Independent Test**: Set threshold to 50% in Settings, play a 60-second track for 31 seconds of real playback → play count increments by 1. Scrub a second track directly to 45 seconds and listen for 5 seconds → play count does NOT increment.

**Acceptance Scenarios**:

1. **Given** a track has no rating, **When** the user taps 4 stars, **Then** the rating persists locally and queues a cloud sync update.
2. **Given** play-count threshold is set to 50%, **When** elapsed listening time reaches 50% of track duration, **Then** a play event is recorded once for that play cycle.
3. **Given** the user plays a track offline on Phone (2 plays) and offline on PC (3 plays), **When** both devices reconnect and sync, **Then** total play count equals previous count + 5 (no overwrite).

---

### User Story 3 - VPN-Free Cloud Accounts & Cross-Device Metadata Sync (Priority: P1)

A user signs into their account from Iran without a VPN on both their Android phone and Linux/Windows PC. Playlists, library track metadata (keyed by canonical ISRC), 5-star ratings, play counts, personal tags, and pins sync automatically across devices while audio files remain strictly local.

**Why this priority**: Core differentiator over upstream Mornye and solves the Firebase-filtered-in-Iran blocker.

**Independent Test**: Sign in on Device A and Device B without VPN, create a playlist and rate a track on Device A, verify Device B receives the playlist, track metadata (as `cloud_only`), and rating within seconds.

**Acceptance Scenarios**:

1. **Given** a user is in Iran without a VPN, **When** they register/login and create a playlist, **Then** auth and metadata sync succeed without errors.
2. **Given** Device A adds a track to "Gym" playlist, **When** Device B syncs, **Then** "Gym" appears on Device B with the track shown as `cloud_only` (unless already matched locally).

---

### User Story 4 - Multi-Artist Splitting & Rich Artist Pages (Priority: P2)

Tracks with multiple artists (e.g., `Artist A / Artist B`, `A feat. B`, `A & B`) appear automatically under both Artist A and Artist B based on user-configurable separators and an exception whitelist (e.g., `AC/DC`). Opening any Artist Page shows the artist photo, bio, songs in the user's library, full discography (including tracks not yet in library), and most popular songs.

**Why this priority**: Essential for clean library organization and discovery.

**Independent Test**: Scan a track tagged `Eminem / Rihanna` and a track tagged `AC/DC`. Verify the first appears under both `Eminem` and `Rihanna`, while `AC/DC` stays intact. Open `Eminem`'s artist page and verify all 5 sections render.

**Acceptance Scenarios**:

1. **Given** `/` is in the configured separator list and `AC/DC` is in the exception list, **When** tracks are indexed, **Then** `A/B` splits into `A` and `B` while `AC/DC` remains a single artist.
2. **Given** the user opens an Artist Page, **When** online, **Then** the page displays Artist Photo, Bio, Songs in My Library, Full Discography, and Most Popular Songs.

---

### User Story 5 - Enhanced Queue, Smart Shuffle, Loop, DSP & Nature Sounds (Priority: P2)

A user manages playback with Play Next / Add to End of Queue, Loop Off/All/One + A–B section loop, Smart Shuffle modes (True Random, Favorites-Weighted, Recency-Weighted, Least-Played, Album Shuffle), Per-Output EQ + 3D Sound + Slowed/Reverb presets, and an independent Nature Sounds ambient mixer with a Smart Sleep Timer (stop at end of track with fade-out, optionally keeping Nature Sounds playing).

**Why this priority**: Delivers the Poweramp-grade listening experience that makes the app a true daily driver.

**Independent Test**: Enable Rain ambient sound at 30% volume while playing a song, set Sleep Timer to "End of Current Track" with "Keep Nature Sounds" ON, verify music fades out and stops at track end while Rain continues playing.

**Acceptance Scenarios**:

1. **Given** a queue is playing, **When** the user selects "Play Next" on Song X and "Add to End" on Song Y, **Then** Song X plays immediately after the current track and Song Y is appended to the tail.
2. **Given** Smart Shuffle is set to "Favorites-Weighted", **When** shuffling a mixed library, **Then** 4–5 star tracks appear at a higher statistical probability and the same artist is spaced apart.
3. **Given** the user saves an EQ + 3D Sound preset for Bluetooth Headphones, **When** Bluetooth disconnects and switches to Phone Speaker, **Then** the Speaker profile activates automatically.

---

### User Story 6 - Poweramp / Multi-App Importer & Smart Local File Matcher (Priority: P2)

A user migrating from Poweramp (or another local/streaming player) imports a `.poweramp-backup` file (or `.m3u8` with `#EXT-X-RATING`, CSV, or Last.fm history) to bring over playlists, 5-star ratings, and play counts. For messy local files on Phone or PC, a Smart File Matcher identifies untagged/poorly-named audio files via tags + acoustic fingerprinting and links them to canonical tracks.

**Why this priority**: Eliminates migration friction so Mohammad, Sadra, and friends can switch immediately without losing years of Poweramp history.

**Independent Test**: Import a sample `.poweramp-backup` ZIP and a folder with an untagged MP3 (`Track01.mp3`). Verify playlists, ratings, and play counts import cleanly and `Track01.mp3` is matched to its canonical song metadata.

**Acceptance Scenarios**:

1. **Given** a valid `.poweramp-backup` file, **When** the user selects it in Import, **Then** playlists, 1–5 star ratings, and play counts are extracted and merged into the library.
2. **Given** a local folder on Phone or PC contains poorly named audio files, **When** the user runs Smart File Matcher, **Then** files are matched via tag normalization and acoustic fingerprinting and linked to canonical ISRC records.

---

### Edge Cases

- What happens when a `partial` download is interrupted by network loss? → Resumes cleanly or falls back to `cloud_only` without corrupting the Library entry.
- What happens when two devices rate the same song differently offline? → Latest `rating_updated_at` timestamp wins deterministically.
- What happens when a track has no ISRC (e.g., obscure Persian bootleg)? → Generates a deterministic fallback content/metadata hash (`local:<hash>`) so it still syncs across devices.
- What happens when a Poweramp `.poweramp-backup` has paths from an old SD card? → 3-tier matcher falls back from path → `Artist + Title + Duration` → ISRC lookup (`cloud_only`).

---

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST represent every library track with a `localState` of `cloud_only`, `partial`, or `downloaded`, displaying all three in Library with distinct indicators and filters.
- **FR-002**: System MUST support cache-first playback that streams and writes audio to local cache simultaneously, promoting completed caches to `downloaded` (subject to configurable storage cap).
- **FR-003**: Users MUST be able to rate tracks from 1 to 5 stars (with optional half-star setting) and sync ratings across devices.
- **FR-004**: System MUST record a play event only when actual elapsed playback time reaches the user-configured threshold percentage (default 50%, range 10%–100%) and sync play counts additively across devices.
- **FR-005**: System MUST provide VPN-free authentication and delta metadata synchronization for libraries, playlists, ratings, play events, personal tags, and pins.
- **FR-006**: System MUST split multi-artist strings using user-configurable separators while respecting a user-editable exception whitelist.
- **FR-007**: Artist pages MUST display Artist Photo, Bio, Songs in My Library, Full Discography, and Most Popular Songs.
- **FR-008**: Queue MUST support Play Next, Add to End, Reorder, Remove, Clear, and Save as Playlist.
- **FR-009**: Player MUST support Loop Off/All/One, A–B Section Loop, Smart Shuffle modes (True Random, Favorites-Weighted, Recency-Weighted, Least-Played, Album Shuffle), Per-Output EQ + 3D Sound profiles, Tempo/Pitch/Slowed+Reverb, Nature Sounds secondary audio layer, and Smart Sleep Timer.
- **FR-010**: System MUST import playlists, ratings, and play counts from `.poweramp-backup` (ZIP+SQLite), Poweramp `.m3u8` (`#EXT-X-RATING`), standard `.m3u8`/`.pls`/`.csv`, embedded `POPM`/`RATING`/`PLAY_COUNT` tags, and Last.fm history.
- **FR-011**: System MUST include a Smart Local File Matcher (tags/filename + acoustic fingerprinting + recognition fallback) for both Phone and PC, plus a Quality Upgrader that swaps low-bitrate files for high-res downloads while preserving ratings, play counts, and playlists.

### Key Entities

- **CanonicalTrack**: Deduplicated track identity (`canonicalId` / `isrc`, title, artists[], album, durationMs, coverUrl, sourceIds{}, genres[], moodTags[], popularity).
- **UserTrackState**: Per-user synced state (`userId`, `canonicalId`, `rating`, `ratingUpdatedAt`, `playCount`, `liked`, `pinned`, `personalTags[]`, `note`, `localState`, `localFilePath`, `cachedBytes`).
- **PlayEvent**: Immutable append-only listen record (`eventId`, `userId`, `canonicalId`, `deviceId`, `playedAt`, `listenRatio`) for conflict-free additive play count sync.
- **Playlist & PlaylistEntry**: User/collaborative playlist metadata and ordered `canonicalId` entries.
- **AudioProfile**: Per-output-device saved DSP settings (`outputType`, `eqBands`, `autoEqId`, `spatial3dLevel`, `tempo`, `pitch`, `reverbEnabled`).

---

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: All MVP cloud features (auth, sync, proxy lookups) succeed with **0% VPN usage** from Iranian ISPs.
- **SC-002**: Tapping a `cloud_only` track begins audio output within **< 2.5 seconds** on a standard broadband/4G connection and persists locally upon completion.
- **SC-003**: Offline play counts from 2+ devices merge with **100% accuracy** (zero lost plays) after reconnect.
- **SC-004**: Importing a `.poweramp-backup` with 1,000+ tracks completes in **< 10 seconds** and preserves >= 95% of ratings, play counts, and playlist entries for matched tracks.
- **SC-005**: Smart Local File Matcher correctly identifies >= 90% of untagged mainstream tracks via acoustic fingerprinting.

## Assumptions

- Target user circle is 10–100 friends; cloud storage & request volume stays comfortably inside free-tier limits.
- Users own or acquire a custom domain (e.g., `.ir`) to avoid `*.workers.dev` filtering in Iran.
- Upstream Mornye extensions remain the primary audio acquisition mechanism.
