# Implementation Plan: MVP Core Sync, Cache-First Library, Audio Suite & Importers

**Branch**: `001-mvp-core-sync-player` | **Date**: 2026-11-27 | **Spec**: [spec.md](file:///home/emmwhy/Projects/MusicPlayer/specs/001-mvp-core-sync-player/spec.md)

**Input**: Feature specification from `/specs/001-mvp-core-sync-player/spec.md`

---

## Summary

Fork `mornyeapp/Mornye` (Flutter + Rust, LGPL-3.0) and extend it with cleanly isolated modules for:
1. A **unified cache-first library** (`cloud_only` / `partial` / `downloaded`) hooked into Mornye's `UnifiedLibraryItem`, SQLite schema, and playback/download pipeline.
2. **5-star ratings & additive play-count sync** with a configurable playback percentage threshold (default 50%).
3. A **0 Toman/month VPN-free serverless backend** on **Cloudflare Workers + D1** (behind a custom domain), abstracted via `CloudBackendRepository` (allowing easy swap to PocketBase).
4. **Multi-artist splitting** (extending `metadata_separators.dart`), **rich Artist Pages**, **enhanced Queue / Smart Shuffle / Loop / Per-Output EQ + 3D Sound + Slowed/Reverb + Nature Sounds + Smart Sleep Timer**.
5. **Poweramp (`.poweramp-backup` & `.m3u8`) / multi-app importer** + **3-layer Smart Local File Matcher** (tags → Chromaprint/AcoustID → Shazam fallback) + **Quality Upgrader**.

---

## Technical Context

**Language/Version**: Dart 3.10+ / Flutter (client), Rust (Mornye `rust_backend/` + Chromaprint FFI), TypeScript (Cloudflare Worker backend)

**Primary Dependencies**:
- Client: Upstream Mornye stack (`flutter_riverpod`, `go_router`, `sqflite` / `sqflite_common_ffi`, `archive`, `http`, `media_kit` / `media3`, FFmpeg) + `just_audio` or secondary `media_kit` player instance for Nature Sounds ambient layer.
- Backend: Cloudflare Workers (`wrangler`), Cloudflare D1 (SQLite), Hono (lightweight router), Web Crypto JWT auth.

**Storage**:
- Local: Mornye SQLite (`library_database.dart`, `history_database.dart`, `app_state_database.dart`) extended with new migration tables (`user_track_state`, `play_events_outbox`, `audio_profiles`).
- Cloud: Cloudflare D1 (5 GB free SQLite) storing metadata only (zero audio blobs).

**Testing**: `flutter test` (Dart unit & widget tests), `cargo test` (Rust matcher/fingerprint helpers), `vitest` + `miniflare` (Cloudflare Worker + D1 contract tests).

**Target Platform**: Android (primary phone testing), iOS (AltStore/SideStore), Linux, Windows, macOS.

**Project Type**: Multi-platform mobile + desktop app (Flutter/Rust fork) + serverless REST/proxy API (`backend/cf-worker/`).

**Performance Goals**: Library list scrolling at 60/120 fps for 10,000+ tracks; cache-first playback start < 2.5s; delta sync payload < 50 KB typical.

**Constraints**: 100% VPN-free in Iran; offline-first; LGPL-3.0 compliant; minimal diff against upstream Mornye files.

**Scale/Scope**: 10–100 users, ~10k–50k deduplicated `tracks_meta` rows total (< 50 MB D1 DB).

---

## Constitution Check

- [x] **I. VPN-Free First**: Cloudflare Worker behind custom domain handles Auth, D1 Sync, and proxies Spotify/blocked APIs. No Firebase dependencies.
- [x] **II. Local-First Audio, Cloud Metadata**: Audio stays on device; D1 stores only canonical metadata, ratings, play events, playlists, tags.
- [x] **III. Upstream-Friendly Fork (LGPL-3.0)**: New logic isolated in `lib/cloud/`, `lib/audio_suite/`, `lib/importers/`, `backend/cf-worker/`.
- [x] **IV. Ultra-Low Cost**: Cloudflare Free Tier (0 Toman/mo + ~40k/yr `.ir` domain), abstracted behind `CloudBackendRepository`.
- [x] **V. Conflict-Free Sync**: Play counts use append-only `play_events` (idempotent by `event_id`); ratings/notes use LWW timestamps.
- [x] **VI. On-Demand Heavy Fetches**: Artist discography/popular tracks and enrichment cache in SQLite/D1 and avoid redundant background spam.

---

## Project Structure

### Documentation (this feature)

```text
specs/001-mvp-core-sync-player/
├── spec.md              # Feature specification
├── plan.md              # This implementation plan
└── tasks.md             # Actionable dependency-ordered task list
```

### Source Code (repository root after forking Mornye)

```text
# Upstream Mornye (kept clean with minimal surgical hooks)
lib/
├── models/
│   ├── unified_library_item.dart       # Hook: add localState, rating, playCount, canonicalId
│   └── metadata_separators.dart        # Hook: add configurable separators + exception whitelist
├── services/
│   ├── library_database.dart           # Hook: schema migration for sync/rating/play_events
│   ├── music_player_service.dart       # Hook: play-threshold tracker, A-B loop, cache-first trigger
│   └── m3u_playlist_service.dart       # Hook: parse #EXT-X-RATING
├── screens/
│   ├── mornye_library_screen.dart      # Hook: status badges & All/Downloaded/Partial/Cloud filters
│   ├── artist_screen.dart              # Hook: Library songs + Full Discography + Popular tracks
│   └── now_playing_screen.dart         # Hook: 5-star quick rating, ambient mixer, A-B loop, DSP
│
# Our Isolated New Modules
├── cloud/
│   ├── cloud_backend_repository.dart   # Abstract interface (CF Worker impl + future PocketBase impl)
│   ├── cf_worker_backend.dart          # HTTP client for custom-domain CF Worker
│   ├── auth_provider.dart              # Login/register/token storage (flutter_secure_storage)
│   ├── sync_service.dart               # Delta sync engine + play_events outbox
│   └── models/                         # CanonicalTrack, UserTrackState, PlayEvent, SyncDelta
├── audio_suite/
│   ├── play_count_tracker.dart         # Elapsed-time % threshold tracker (default 50%)
│   ├── smart_shuffle_engine.dart       # True Random, Favorites, Recency, Least-Played, Album Shuffle
│   ├── ab_loop_controller.dart         # Point A / Point B loop state
│   ├── audio_profile_service.dart      # Per-output (Wired/BT/Car/Speaker) EQ + 3D + Tempo/Pitch/Reverb
│   └── nature_sounds_service.dart      # Secondary ambient audio mixer + Smart Sleep Timer integration
├── importers/
│   ├── poweramp_backup_importer.dart   # .poweramp-backup ZIP + SQLite parser
│   ├── tag_stats_reader.dart           # POPM / RATING / PLAY_COUNT embedded tag reader
│   ├── lastfm_history_importer.dart    # Last.fm play count & loved tracks import
│   ├── local_file_matcher.dart         # 3-tier matcher: tags -> Chromaprint/AcoustID -> Shazam
│   └── quality_upgrader_service.dart   # Low-bitrate detector + lossless swap preserving stats
└── rust_backend/                       # Existing Mornye Rust core (+ optional Chromaprint helper)

backend/
└── cf-worker/                          # Standalone Cloudflare Worker + D1 project (TypeScript)
    ├── wrangler.toml
    ├── migrations/0001_init.sql        # D1 schema: users, tracks_meta, user_library, play_events, playlists
    ├── src/
    │   ├── index.ts                    # Hono router
    │   ├── auth.ts                     # PBKDF2 password hashing + JWT
    │   ├── sync.ts                     # Push/pull delta sync & idempotent play_events
    │   └── proxy.ts                    # Cached Spotify metadata / popular tracks proxy
    └── tests/                          # Vitest + Miniflare contract tests
```

**Structure Decision**: Keeping our new code in `lib/cloud/`, `lib/audio_suite/`, `lib/importers/`, and `backend/cf-worker/` isolates ~90% of our work from upstream Mornye, making upstream merges straightforward and letting Mohammad & Sadra work in parallel with minimal git conflicts.

---

## Complexity Tracking

No constitution violations. All architectural choices satisfy the 6 core principles cleanly.
