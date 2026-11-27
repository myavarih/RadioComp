---
description: "Actionable, dependency-ordered task list for MVP Core Sync, Cache-First Library, Audio Suite & Importers"
---

# Tasks: MVP Core Sync, Cache-First Library, Audio Suite & Importers

**Input**: Design documents from `/specs/001-mvp-core-sync-player/`  
**Prerequisites**: `plan.md`, `spec.md`, `.specify/memory/constitution.md`  
**Status**: Planning complete — **no implementation started yet**

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: User story traceability (`US1`–`US6`)

---

## Phase 1: Setup (Fork & Dev Environment)

**Purpose**: Fork Mornye, verify multi-platform build, and scaffold isolated directories.

- [x] T001 Fork `mornyeapp/Mornye` on GitHub and clone into workspace with `upstream` remote configured
- [x] T002 Verify Flutter + Rust + Android SDK toolchain builds a debug APK and installs on test phone via `adb`
- [ ] T003 [P] Scaffold new module directories: `lib/cloud/`, `lib/audio_suite/`, `lib/importers/`, `backend/cf-worker/`
- [ ] T004 [P] Initialize Cloudflare Worker + D1 TypeScript project in `backend/cf-worker/` (`wrangler.toml`, `package.json`, `vitest`)

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared data models, local SQLite schema migrations, and backend D1 schema required by all user stories.

- [ ] T005 Design and write Cloudflare D1 SQL migration in `backend/cf-worker/migrations/0001_init.sql` (`users`, `tracks_meta`, `user_library`, `play_events`, `playlists`, `playlist_tracks`)
- [ ] T006 [P] Create shared Dart sync models (`CanonicalTrack`, `UserTrackState`, `PlayEvent`, `SyncDelta`) in `lib/cloud/models/`
- [ ] T007 [P] Extend local SQLite schema migration in `lib/services/library_database.dart` with `local_state`, `canonical_id`, `rating`, `rating_updated_at`, `play_count`, `play_events_outbox`, and `audio_profiles` tables
- [ ] T008 [P] Define `CloudBackendRepository` abstract interface in `lib/cloud/cloud_backend_repository.dart`
- [ ] T009 Configure app settings entries for sync server URL (custom domain), play-count threshold %, cache cap MB, and artist separators in `lib/models/settings.dart`

**Checkpoint**: Local DB migration, shared models, and D1 schema ready — User Stories 1–6 can now proceed in parallel.

---

## Phase 3: User Story 1 — Unified Cache-First Library (Priority: P1) 🎯 MVP

**Goal**: Show `cloud_only`, `partial`, and `downloaded` tracks seamlessly in Library with cache-first playback and storage cap eviction.

**Independent Test**: Insert a `cloud_only` track, tap to play, verify immediate streaming + `partial` badge + promotion to `downloaded` + cache-cap eviction without losing metadata.

- [ ] T010 [P] [US1] Extend `UnifiedLibraryItem` in `lib/models/unified_library_item.dart` with `localState` (`cloudOnly | partial | downloaded`), `cachedBytes`, and `canonicalId`
- [ ] T011 [US1] Hook `lib/providers/download_queue_provider.dart` so queued & in-progress downloads immediately register as `partial` rows in `library_database.dart`
- [ ] T012 [US1] Implement cache-first playback controller in `lib/services/music_player_service.dart` (stream + write local cache simultaneously, promote to `downloaded` on finish)
- [ ] T013 [US1] Implement smart cache cap eviction in `lib/services/cache_maintenance_service.dart` (evict oldest unpinned cached files back to `cloud_only` while retaining DB metadata)
- [ ] T014 [US1] Update `lib/screens/mornye_library_screen.dart` with status badges (cloud / progress ring / offline check) and quick filter chips (`All` / `Downloaded` / `Partial` / `Cloud`)
- [ ] T015 [P] [US1] Add unit tests for `localState` transitions and cache eviction in `test/unit/cache_first_library_test.dart`

---

## Phase 4: User Story 2 — 5-Star Ratings & Configurable Play Count Tracking (Priority: P1) 🎯 MVP

**Goal**: Poweramp-style 5-star ratings and elapsed-time percentage-threshold play counting (default 50%) with additive sync events.

**Independent Test**: Play a track past 50% real elapsed time → count +1; scrub past 50% without listening → count unchanged; rate 4 stars → persists locally & queues sync.

- [ ] T016 [P] [US2] Implement `PlayCountTracker` in `lib/audio_suite/play_count_tracker.dart` (tracks real elapsed playback ms, triggers once per loop at configurable threshold %, ignores scrubs)
- [ ] T017 [US2] Wire `PlayCountTracker` into `lib/services/music_player_service.dart` to write `PlayEvent` rows into `play_events_outbox` and increment local `play_count`
- [ ] T018 [P] [US2] Create 5-star rating widget (supporting integer & optional half-stars) in `lib/widgets/star_rating_bar.dart`
- [ ] T019 [US2] Wire 5-star rating actions into `lib/screens/now_playing_screen.dart`, track context menus, and `lib/providers/library_collections_provider.dart`
- [ ] T020 [US2] Add Play Count Threshold % slider (10%–100%, default 50%) and half-star toggle in `lib/screens/settings/`
- [ ] T021 [P] [US2] Add unit tests for `PlayCountTracker` (threshold, scrubbing, looping, threshold changes) in `test/unit/play_count_tracker_test.dart`

---

## Phase 5: User Story 3 — VPN-Free Cloud Accounts & Cross-Device Metadata Sync (Priority: P1) 🎯 MVP

**Goal**: Serverless Cloudflare Workers + D1 backend behind a custom domain providing VPN-free auth and conflict-free metadata/playlist/rating/play-count sync.

**Independent Test**: Sign in on Phone + PC without VPN; create playlist, rate track, and record plays offline on both; reconnect and verify exact merged counts & synced playlists.

- [ ] T022 [P] [US3] Implement PBKDF2 password auth & JWT endpoints (`/auth/register`, `/auth/login`, `/auth/refresh`) in `backend/cf-worker/src/auth.ts`
- [ ] T023 [P] [US3] Implement delta sync endpoints (`POST /sync/push`, `GET /sync/pull?since=`) with idempotent `play_events` deduplication in `backend/cf-worker/src/sync.ts`
- [ ] T024 [P] [US3] Implement cached Spotify metadata & artist popular-tracks proxy endpoint (`/proxy/spotify/...`) in `backend/cf-worker/src/proxy.ts`
- [ ] T025 [US3] Implement `CfWorkerBackend` (`CloudBackendRepository`) in `lib/cloud/cf_worker_backend.dart`
- [ ] T026 [US3] Implement `AuthProvider` (token persistence via `flutter_secure_storage`) and login/register screen in `lib/cloud/auth_provider.dart` & `lib/screens/account_screen.dart`
- [ ] T027 [US3] Implement `SyncService` in `lib/cloud/sync_service.dart` (push outbox deltas, pull remote changes into local SQLite as `cloud_only` if not local, periodic & on-edit triggers)
- [ ] T028 [P] [US3] Add Vitest + Miniflare contract tests for auth, LWW ratings, and additive `play_events` merge in `backend/cf-worker/tests/sync.test.ts`

---

## Phase 6: User Story 4 — Multi-Artist Splitting & Rich Artist Pages (Priority: P2)

**Goal**: Configurable artist separators with exception whitelist + 5-section Rich Artist Pages.

**Independent Test**: Index `A/B` and `AC/DC` → `A/B` appears under both `A` and `B`, `AC/DC` stays intact; open Artist Page → Photo, Bio, In My Library, Full Discography, Popular Songs all render.

- [ ] T029 [P] [US4] Extend `lib/models/metadata_separators.dart` with user-editable separator list (`/` , `feat.`, `&`, `;`, `,`) and default exception whitelist (`AC/DC`, `Tyler, The Creator`, `Simon & Garfunkel`, etc.)
- [ ] T030 [US4] Update library artist indexing in `lib/services/library_ingestion_store.dart` and `lib/providers/library_artist_songs_provider.dart` to map split artists to many-to-many track links
- [ ] T031 [US4] Add Artist Separators & Exceptions editor in `lib/screens/settings/`
- [ ] T032 [US4] Upgrade `lib/screens/artist_screen.dart` to display: (1) High-res photo, (2) Bio (Last.fm/MusicBrainz), (3) Songs in My Library (including collabs), (4) Full Discography (via extensions), (5) Most Popular Songs (via Last.fm / CF Worker Spotify proxy)
- [ ] T033 [P] [US4] Add unit tests for artist splitting & exception whitelist edge cases in `test/unit/artist_splitter_test.dart`

---

## Phase 7: User Story 5 — Enhanced Queue, Smart Shuffle, Loop, DSP & Nature Sounds (Priority: P2)

**Goal**: Poweramp-grade queue, Smart Shuffle modes, A–B loop, Per-Output EQ/3D/Slowed+Reverb, and independent Nature Sounds ambient mixer + Smart Sleep Timer.

**Independent Test**: Play track + Rain ambient at 30%; verify Play Next/Add to End, A–B loop, Bluetooth→Speaker profile switch, and Sleep Timer stopping music at track end while Rain continues.

- [ ] T034 [P] [US5] Add Play Next, Add to End, Drag-Reorder, and Save Queue as Playlist actions in `lib/screens/queue_tab.dart` & `lib/services/library_queue_store.dart`
- [ ] T035 [P] [US5] Implement `SmartShuffleEngine` in `lib/audio_suite/smart_shuffle_engine.dart` (True Random with anti-repeat + artist spacing, Favorites-Weighted, Recency-Weighted, Least-Played, Album Shuffle)
- [ ] T036 [P] [US5] Implement `AbLoopController` in `lib/audio_suite/ab_loop_controller.dart` and wire Point A / Point B UI into `lib/screens/now_playing_screen.dart`
- [ ] T037 [US5] Implement `AudioProfileService` in `lib/audio_suite/audio_profile_service.dart` (auto-switch EQ + AutoEQ preset + 3D Spatializer + Tempo/Pitch/Slowed+Reverb per audio route: Wired / Bluetooth / Car / Speaker)
- [ ] T038 [P] [US5] Implement `NatureSoundsService` in `lib/audio_suite/nature_sounds_service.dart` (secondary independent loopable audio player for rain/ocean/fireplace/forest/café/vinyl with own volume slider) + bundle/download lightweight ambient loops
- [ ] T039 [US5] Upgrade Sleep Timer to support "End of Current Track", smooth 30s fade-out, and "Keep Nature Sounds playing" toggle
- [ ] T040 [P] [US5] Add unit tests for `SmartShuffleEngine` distribution and `AbLoopController` in `test/unit/audio_suite_test.dart`

---

## Phase 8: User Story 6 — Poweramp / Multi-App Importer & Smart Local File Matcher (Priority: P2)

**Goal**: Lossless migration of playlists, ratings, and play counts from Poweramp/other players + Phone & PC acoustic file matcher + Quality Upgrader.

**Independent Test**: Import `.poweramp-backup` + untagged `Track01.mp3`; verify ratings/plays/playlists import cleanly, `Track01.mp3` matches canonical metadata, and Quality Upgrader preserves stats after FLAC swap.

- [ ] T041 [P] [US6] Implement `PowerampBackupImporter` in `lib/importers/poweramp_backup_importer.dart` (unzip `.poweramp-backup` via `archive`, query SQLite tables for playlists, 1–5 star ratings, and play counts)
- [ ] T042 [P] [US6] Extend `lib/services/m3u_playlist_service.dart` to parse Poweramp `#EXT-X-RATING:[0-5]` directives
- [ ] T043 [P] [US6] Implement `TagStatsReader` in `lib/importers/tag_stats_reader.dart` (read embedded ID3 `POPM` and Vorbis/FLAC `RATING` / `PLAY_COUNT` tags during local scan)
- [ ] T044 [P] [US6] Implement `LastfmHistoryImporter` in `lib/importers/lastfm_history_importer.dart` (pull `user.getTopTracks` / loved tracks to seed play counts)
- [ ] T045 [US6] Implement 3-tier `LocalFileMatcher` in `lib/importers/local_file_matcher.dart` (1: normalized tags/filename → 2: Chromaprint/AcoustID audio fingerprinting → 3: Mornye recognition fallback) with cross-device ISRC linking
- [ ] T046 [US6] Implement `QualityUpgraderService` in `lib/importers/quality_upgrader_service.dart` (flag low-bitrate local files, download high-res replacement, rebind file path while preserving rating, play count, playlists, and notes)
- [ ] T047 [US6] Build unified "Import & Match" wizard UI in `lib/screens/import_wizard_screen.dart`

---

## Phase 9: User Story 7 — Multi-Skin UI & "Look & Feel Hub" (Priority: P2)

**Goal**: 3-layer Skin Engine supporting Convx (Calm Glass), Levyra (Expressive), N-Zik (Sleek Dark), and Blazify (Studio) surface skins + 6 mix-and-match Now-Playing layouts with a live-preview hub.

**Independent Test**: Open Look & Feel Hub, switch between Calm Glass / Expressive / Sleek Dark / Studio skins and Vinyl / Cassette / Ring / Full Art / Classic / Motion player layouts, verify live preview updates and persists across app restart.

- [ ] T048 [P] [US7] Define `RadioCompSkin` & `NowPlayingLayout` token models (`surfaceSkin`, `playerLayout`, `colorMode`, radii, blur, card styles) in `lib/theme/skins/skin_models.dart`
- [ ] T049 [P] [US7] Implement the 4 App Surface Skins (`CalmGlassSkin` / Convx, `ExpressiveSkin` / Levyra, `SleekDarkSkin` / N-Zik, `StudioSkin` / Blazify) in `lib/theme/skins/surface_skins.dart`
- [ ] T050 [P] [US7] Implement the 6 switchable Now-Playing layouts (`Classic`, `Ring`, `FullArt`, `VinylRecord`, `Cassette`, `MotionVideoArt`) in `lib/widgets/player_skins/`
- [ ] T051 [US7] Wire `skinProvider` (persisted in settings & synced across devices) into `lib/app.dart` and `lib/screens/now_playing_screen.dart`
- [ ] T052 [US7] Build the Blazify-inspired live-preview **Look & Feel Hub** screen in `lib/screens/look_and_feel_screen.dart`
- [ ] T053 [P] [US7] Add widget tests verifying all 4 surface skins and 6 player layouts render without overflow in `test/widget/skin_engine_test.dart`

---

## Phase 10: Polish & Cross-Cutting Verification

- [ ] T054 [P] Verify all 5 platforms compile cleanly (`flutter analyze` + Android APK + Linux desktop smoke test)
- [ ] T055 Run full test suite (`flutter test`, `cargo test`, `cd backend/cf-worker && npm test`)
- [ ] T056 Deploy Cloudflare Worker + D1 to custom domain and run end-to-end Iran VPN-free sync test between Phone and PC

---

## Parallel Team Strategy (Mohammad & Sadra)

1. **Together (Phase 1 & 2):** Fork Mornye, verify local builds, finalize SQLite & D1 schemas (`T001`–`T009`).
2. **Parallel Split (Phases 3–8):**
   - **Developer A (Backend + Sync + Importers):** US3 (CF Worker + D1 + Sync) → US2 (Play count & Rating sync) → US6 (Poweramp Importer & File Matcher).
   - **Developer B (Library + Player + Audio Suite):** US1 (Cache-First Library UI/Player) → US4 (Multi-Artist & Rich Artist Pages) → US5 (Queue, Smart Shuffle, DSP, Nature Sounds).
3. **Together (Phase 9):** End-to-end Phone + PC VPN-free test & polish.
