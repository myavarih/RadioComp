# Mornye Fork Map & Execution Roadmap

After inspecting [`mornyeapp/Mornye`](https://github.com/mornyeapp/Mornye)'s actual `lib/` structure, we discovered Mornye **already includes** several features we were planning to build from scratch — which dramatically shrinks our workload!

---

## 1. Already Built Into Mornye (Reuse & Polish)

| Area | Existing Mornye Modules | What We Should Do |
| :--- | :--- | :--- |
| **Last.fm & ListenBrainz** | `lib/services/lastfm/`, `lib/services/listenbrainz/` | Reuse! Surface genre tags & similar tracks more prominently in UI & recommendations. |
| **AI Lyrics Translation** | `lib/services/lyrics_ai_client.dart`, `lyrics_translation.dart` | Reuse the AI client plumbing for Persian translations + extend it for AI playlists/taste. |
| **Motion Artwork (Canvas)** | `lib/services/motion_artwork_*.dart`, `player_motion_artwork_provider.dart` | Already built! Just polish UX defaults. |
| **Unified Library & Identity** | `lib/models/unified_library_item.dart`, `library_media_identity.dart`, `library_collections_database.dart` | **Key hook** for adding `cloud_only` and `partial` states alongside local files. |
| **Local Recommendations & Rewind** | `autoplay_taste.dart`, `home_recommendations.dart`, `listening_rewind.dart` | Feed synced cross-device history into these so Rewind & Mixes work across all devices. |
| **Prefetch & Cache** | `music_player_prefetch.dart`, `content_uri_playback_cache.dart` | Extend for **cache-first** streaming + promoting partial downloads to the Library. |
| **Extras** | `discord_presence_service.dart`, `music_recognition.dart`, `weekly_releases_provider.dart`, `automix_*.dart` | Keep and streamline in the UI. |

---

## 2. What We Actually Need to Build (Clean Modular Additions)

To keep merging upstream Mornye updates painless, put all new features in isolated folders (`lib/cloud/`, `lib/social/`, `lib/ai_discovery/`) with minimal hooks into Mornye's existing files:

### Milestone 1 — Fork Setup & Dev Environment
- Fork `mornyeapp/Mornye` on GitHub and clone into `/home/emmwhy/Projects/MusicPlayer`.
- Verify Flutter + Rust toolchain builds cleanly on your primary target (Android + Linux/Windows).
- Set up a clean git branching workflow (`upstream` remote -> `main` -> feature branches).

### Milestone 2 — Cache-First & Partial Downloads in Library
- Extend `UnifiedLibraryItem` (`lib/models/unified_library_item.dart`) and `library_schema.dart` with:
  - `localState`: `cloudOnly | partial | downloaded`
  - `cachedBytes` / `totalBytes` & `cloudTrackId` / `isrc`
- Hook `download_queue_provider.dart` so newly queued & in-progress downloads immediately appear in the Library with a progress ring (instead of hiding only in the Queue tab).
- Wire `music_player_service.dart` so tapping a `cloudOnly` or `partial` track starts streaming/caching immediately and upgrades to `downloaded` upon completion.

### Milestone 3 — Cloud Accounts & Cross-Device Metadata Sync
- Stand up **PocketBase** (single Go binary, ~40 MB RAM, works locally in dev and deploys to a cheap Iranian host with 0 VPN needed; or swap behind `CloudBackendRepository` if testing Firebase).
- Collections:
  - `users` (built-in auth)
  - `tracks_meta` (deduplicated by `isrc`: title, artist, album, duration, cover_url, source_ids, genres, popularity)
  - `user_library` (user_id, track_id, liked, added_at, play_count)
  - `playlists` & `playlist_tracks` (supports collaborative playlists!)
- Build delta sync service (`lib/cloud/sync_service.dart`) that syncs metadata into Mornye's SQLite DB on app launch / playlist edit / realtime SSE event.

### Milestone 4 — Listen Together (Synchronized Playback Rooms)
- Embed a lightweight Go WebSocket hub directly into the PocketBase binary (inspired by Metrolist's `metroserver`).
- Room state: `{ roomCode, hostUserId, queue[], currentIsrc, positionMs, isPlaying, updatedAtServerMs }`.
- Client (`lib/social/listen_together_service.dart`):
  - Join via 6-char code or deep link.
  - Auto-triggers cache-first stream/download if a guest doesn't have the current track locally, then seeks to `positionMs + (now - updatedAtServerMs) + rtt/2`.
  - Soft drift correction (only seek if drift > 600ms so audio doesn't stutter).

### Milestone 5 — UX Overhaul, Rich Metadata, AI & Telegram
- **UI/UX Streamlining**: Simplify Mornye's dense utility tabs into a sleek music-first navigation (Home / Search / Library / Jam / Profile) with smooth gestures and quick filters (`All` / `Downloaded` / `Partial` / `Cloud`).
- **AI Discovery**: Extend `lyrics_ai_client.dart` to support natural-language playlist generation (*"late-night Persian indie + synthwave"*) + AI taste profile using your synced history + Last.fm tags.
- **Spotify Stream Counts**: Lightweight cached lookup on the backend so Iranian clients see stream counts/popularity without VPN.
- **Telegram Integration**:
  - One-tap share audio file or deep-link card (`https://yourdomain/t/<isrc>`).
  - Companion Telegram Bot using `Mornye-Python` that downloads tracks (replacing dead Deezload bots) and has an **"Add to My Library"** button hooked into PocketBase!

---

## 3. Suggested Work Split (Mohammad & Sadra)

Since both of you can work across the stack, the cleanest way to avoid merge conflicts is splitting by **vertical slice**:

- **Track A (Player & UX):** Cache-first playback, partial/full Library UI badges & filters, UI/UX streamlining of Home/Library/Now Playing.
- **Track B (Cloud & Social):** PocketBase schema + auth + metadata delta sync + Listen Together WebSocket hub & client.
- **Track C (Later — AI & Telegram):** LLM playlist/taste features, Spotify popularity cache, and `Mornye-Python` Telegram bot.
