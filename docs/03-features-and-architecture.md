# Feature Roadmap & Technical Blueprint ("What & How")

This document outlines the recommended architecture, how to solve the **Iran VPN-free backend problem**, and a phased list of features (combining Mohammad & Sadra's ideas, Mornye's strengths, and standout features from other OSS players).

---

## 1. Chosen Strategy: Fork & Evolve Mornye (Multi-Platform)

We are **forking [`mornyeapp/Mornye`](https://github.com/mornyeapp/Mornye)** (Flutter + Rust, LGPL-3.0) and keeping our fork open-source for personal & friends use (10–100 users) across **Android, iOS, Windows, macOS, and Linux**.

**Why this wins:**
- Mornye already ships the hardest 70% of the app: Rust downloader core, decentralized extension registry (Tidal/Deezer/Amazon/Qobuz), bit-perfect audio, AutoMix, EQ, ReplayGain, word-by-word lyrics, and all 5 platform builds.
- We keep our additions modular (separate `sync/`, `social/`, `ai/`, `metadata/` providers & services) so pulling upstream Mornye updates stays manageable.

---

## 2. Backend for 10–100 Users (Cheapest Possible)

For 10–100 users storing **metadata only** (playlists, track ISRCs, history, room state), total DB size will be **under 50 MB**. Two practical options:

| Option | Cost | VPN-Free in Iran? | Listen Together | Best For |
| :--- | :--- | :---: | :---: | :--- |
| **PocketBase (Self-Hosted)** on minimal Iranian PaaS/VPS (Liara / Chabokan / Arvan / home server) | ~0–150k Toman/mo | **Yes (100%)** | **Yes** (embed Go WebSocket in same binary) | Best overall UX: zero VPN needed for auth, sync, Listen Together, AND can proxy Spotify/AI calls. |
| **Firebase Spark Plan** (Firestore + RTDB + Auth) | **0 Toman** | **No** (Google/Firebase blocked in Iran; gRPC is hard to proxy) | **Yes** (RTDB) | Only if everyone is fine turning on VPN for cloud sync & Listen Together. |

> **Recommendation:** Build behind a thin `CloudBackendRepository` interface in Flutter. Start with **PocketBase** (takes 10 minutes to run locally during dev, and deploys as 1 binary to an Iranian host when ready), so the entire app stays genuinely VPN-free.

---

## 3. Unified Cache-First Library Model

Every track in the local SQLite database has a unified `localState`:
- `cloud_only` — Synced from your cloud library/playlist, not on this device yet.
- `partial` — Currently downloading or partially cached during streaming.
- `downloaded` — Complete audio file saved locally on disk.

**Behavior:**
- **All three states appear in the Library** (with a subtle badge: cloud / partial-ring / offline checkmark) and can be filtered/sorted.
- **Cache-First Playback:** Tapping a `cloud_only` or `partial` track starts streaming/buffering immediately while writing chunks to the local cache; once finished (or if "Keep Offline" is enabled), it promotes cleanly to `downloaded`.
- **Smart Storage Cap:** Optional cache size limit (e.g., 5 GB) that evicts old `partial`/cached files while preserving `downloaded` pins and cloud metadata.

---

## 3. Feature List & Implementation Plan

### Phase 1: MVP — Core Player, Downloader & Metadata Sync

1. **VPN-Free Multi-Source Downloader & Streamer**
   - *How:* Use Mornye's extension system (Tidal, Deezer, Amazon Music, Qobuz) with configurable fallback priority. Support downloading individual tracks, albums, and playlists in selectable quality (MP3 320 / Opus / FLAC).
2. **Cloud Metadata Sync ("Metadata in Cloud, Audio Local")**
   - *How:* Every track in a user's cloud library/playlist is stored as a lightweight JSON/SQLite record (~1–2 KB):
     ```json
     {
       "isrc": "USUG11904206",
       "title": "Blinding Lights",
       "artist": "The Weeknd",
       "album": "After Hours",
       "duration_ms": 200040,
       "cover_url": "...",
       "source_ids": { "tidal": "...", "deezer": "...", "spotify": "..." }
     }
     ```
   - On any device, the app syncs this metadata from PocketBase into local SQLite.
   - Tracks not present on local storage show a **cloud icon** (tap to stream/download, or toggle **"Auto-download playlist on Wi-Fi"**).
   - **ISRC matching** ensures that even if one source goes down, another provider can still download the exact same song!
3. **User Accounts & Offline-First Sync**
   - *How:* PocketBase Auth (email/username + password, or OTP). Local SQLite is the source of truth for playback; background sync pushes/pulls deltas when online.
4. **Synced Lyrics + High-Res Cover Art**
   - *How:* Chained providers: embedded tags -> **LRCLIB** (free, open, fast) -> Mornye's Zarz-LRC / extensions. Support word-by-word karaoke view and shareable lyric quote cards.
5. **Clean, User-Friendly Player UI**
   - *How:* Material 3 Expressive with Dynamic Color extracted from album art, AMOLED black mode, gesture controls (swipe cover to skip, Poweramp-style smooth mini-player), and queue management.

---

### Phase 2: Rich Metadata, Social & Telegram

6. **Listen Together (Synchronized Jam Rooms)**
   - *How:* Custom WebSocket endpoint embedded in our PocketBase Go binary.
   - Host creates a room (gets a 6-character code or deep link). Friends join.
   - Server broadcasts `{ track_isrc, position_ms, is_playing, server_timestamp }`.
   - Clients compensate for network RTT and seek smoothly. If a guest doesn't have the track locally, the app auto-buffers/downloads it via the downloader engine and jumps to the live timestamp.
   - Bonus: Collaborative room queue + lightweight live emoji reactions / chat.
7. **Rich Metadata Enrichment (Last.fm + MusicBrainz + Spotify)**
   - *How:*
     - **Last.fm API** (free API key): Fetch genre/mood tags, artist bios, similar tracks/artists, and enable automatic **scrobbling** (tracks your listening history globally).
     - **MusicBrainz / AcousticBrainz**: Canonical artist/album metadata, release years, credits.
     - **Spotify Stream Counts / Popularity**: Fetch via public metadata endpoints or a lightweight server-side cache/scraper on our backend (so individual users don't get rate-limited or blocked by Spotify in Iran).
8. **Telegram Integration & Frictionless Sharing**
   - *How (3 complementary layers):*
     1. **One-Tap Audio Share**: Share the downloaded `.flac`/`.mp3` (or a compressed 320kbps MP3 copy for smaller size) directly to Telegram via Android/iOS share sheet with embedded cover art & tags.
     2. **Smart Deep-Link Cards**: Share a link like `https://yourdomain.ir/t/<isrc>` with OpenGraph preview (cover art + title + artist). Tapping it opens the track directly in the app and starts downloading/playing.
     3. **Companion Telegram Bot** (powered by `Mornye-Python` or our Go backend): Send a song name or Spotify/YouTube link to the bot -> it fetches the audio (solving the Deezload bot shutdown!) and optionally has an **"Add to My App Library"** button linked to your PocketBase account!

---

### Phase 3: AI, Discovery & Creative Power Features

9. **AI Recommendations & Taste Engine**
   - *How (Hybrid approach — works even with low/free budget):*
     - **Layer 1 (Free & Fast — Graph-based):** Combine your local play counts + skip rate + Last.fm `track.getSimilar` / `artist.getSimilar` + genre tag overlap to generate instant "Daily Mixes" and "Autoplay Radio" with zero LLM cost.
     - **Layer 2 (LLM-Powered — BYOK or Pooled API):** Inspired by SimpMusic, let users plug in a free/cheap LLM key (Gemini, Groq, DeepSeek, OpenRouter — or routed through our backend proxy so it's VPN-free!) for:
       - **Natural Language Playlist Generator:** *"Make me a 15-song late-night driving playlist mixing Persian alt-rock and dark synthwave."*
       - **AI Taste Roast / Monthly Insights:** Fun breakdown of your listening personality.
       - **AI Lyrics Translation & Explanation:** Translate English/foreign lyrics to natural Persian (not robotic literal translation) and explain metaphors/slang.
10. **Creative & Power-User Ideas (From Top Players & Beyond)**
    - **Smart Auto-Playlists (Rules Engine):** Dynamic playlists like *"Most played this month"*, *"Added in last 30 days"*, *"Unplayed downloads"*, or *"High-energy gym tracks (BPM > 125)"*.
    - **Storage Manager / Smart Cache:** Set a max storage limit (e.g., 5 GB). Auto-evict least-recently-played audio files while keeping their metadata in your library (re-downloadable anytime in 1 tap).
    - **Spotify / YouTube Playlist Importer (VPN-Free):** Paste a public Spotify playlist URL -> our backend resolves the tracklist -> app imports metadata and batch-downloads locally.
    - **Collaborative Playlists with Friends:** Share a playlist in PocketBase so you and Sadra can both add/remove tracks and see who added each song.
    - **Yearly / Monthly "Rewind" (Wrapped):** Beautiful shareable stat cards (top artists, minutes listened, top genres, listening clock) generated locally + from synced history.
    - **Audiophile Suite (Poweramp/Mornye inspired):** 10-band / parametric EQ with **AutoEQ headphone presets** (import profiles for AirPods, Sony XM4/XM5, Galaxy Buds, IEMs!), AutoMix beat-matched transitions, ReplayGain, sleep timer with fade-out.
    - **Shazam-Style Song Recognition:** Hum/listen via mic -> identify track -> instant download into library.
    - **Car Mode / Driving UI:** Oversized buttons, simplified high-contrast layout for safe use while driving.


---

## 5. Ultra-Cheap Serverless Alternative: Cloudflare Free Tier (0 Toman/mo)

For **10–100 users**, you can avoid maintaining any VPS/PocketBase server by using Cloudflare's Free Tier behind a **custom domain** (e.g., a cheap `.ir` domain ~30–50k Toman/year, because default `*.workers.dev` is filtered in Iran):

- **Cloudflare Workers** (`100k req/day` free) → REST API + **VPN-free proxy** for geo-blocked APIs (Spotify, Canvas, AI/LLM).
- **Cloudflare D1** (`5 GB` SQLite free) → User auth, playlists, ratings, play counts, and track metadata sync.
- **Cloudflare Durable Objects** (Free tier with WebSockets) → Real-time **Listen Together** rooms.
- *Fallback:* Put free ArvanCloud CDN in front or support a backup domain in app settings if an ISP throttles a Cloudflare IP range.

---

## 6. Fine-Grained VPN Audit (Iran, No VPN)

| Feature | Upstream Service | Needs VPN? | How to Make It 100% VPN-Free |
| :--- | :--- | :---: | :--- |
| **Audio Downloads & Cache-First** | Tidal / Deezer / Amazon / Qobuz (Mornye extensions) | **No** | Works natively via Mornye fallback chain. |
| **Extension Updates** | `raw.githubusercontent.com` | **Sometimes** | Mirror `registry.json` & bundles via CF Worker / backend. |
| **Motion Artwork (Apple / Tidal)** | `mvod.itunes.apple.com`, `mzstatic.com`, `resources.tidal.com` | **Usually No** | Prefer Apple/Tidal animated covers; Mornye caches loops locally via `MotionArtworkProxy` + FFmpeg. |
| **Motion Artwork (Spotify Canvas)** | `canvaz.scdn.co` + Spotify API | **Yes** | Proxy small `.mp4` loop (~2–4 MB) once via CF Worker & cache locally. |
| **Synced Lyrics & Cover Art** | LRCLIB, Zarz-LRC, Deezer/Tidal/iTunes CDNs | **No** | Open in Iran. |
| **Last.fm & MusicBrainz** | `ws.audioscrobbler.com`, `musicbrainz.org` | **Usually No** | Mostly open; trivially proxied via CF Worker if throttled. |
| **Spotify Stream Counts & Playlist Import** | `api.spotify.com` / `open.spotify.com` | **Yes** | Proxy through CF Worker + cache results in D1/SQLite. |
| **AI Lyrics Translation & Playlists** | OpenAI / Gemini / Anthropic / Groq | **Yes** | Mornye's `lyrics_ai_client.dart` supports custom `baseUrl` — point to an **Iranian OpenAI-compatible gateway** (AvalAI, Liara AI, MetisAI) or your CF Worker. |
| **Song Recognition (Shazam)** | Fingerprint API (Rust core) | **Depends** | Usually open; if blocked, route ~15 KB fingerprint via CF Worker. |
| **Discord Rich Presence** | `discord.com` | **Yes** | Optional; only active if user already runs VPN/DNS for Discord. |
| **Cloud Sync & Listen Together** | PocketBase (Iranian host) or CF Workers + D1 + DO (custom domain) | **No** | Replaces filtered Firebase. |
| **Telegram Sharing / Companion Bot** | OS Share Sheet / `api.telegram.org` | **Share: No**<br>**Bot server: Yes** | Sharing files uses user's Telegram app. Companion `Mornye-Python` bot runs outside Iran or via CF Worker webhook proxy. |

---

## 7. Poweramp & Multi-App Importer (Playlists, Ratings & Play Counts)

Mornye already bundles `archive` (ZIP), `sqflite` (SQLite), `m3u_playlist_service.dart`, and `csv_import_service.dart`.

1. **Poweramp Full Import (`.poweramp-backup`):**
   - `.poweramp-backup` is a **ZIP archive containing SQLite databases**.
   - 1-tap importer unzips → reads SQLite tables → imports **playlists, 1–5 star ratings, and play counts** into local SQLite + cloud sync.
2. **Poweramp `.m3u8` Playlists:**
   - Extend `m3u_playlist_service.dart` to parse Poweramp's `#EXT-X-RATING:[0-5]` line above each track path.
3. **Desktop & Local Players (MusicBee, foobar2000, MediaMonkey, Booming, Retro, Auxio, iTunes):**
   - Parse `.m3u8` / `.pls` / `.xspf` / iTunes `Library.xml`.
   - Automatically read embedded **`POPM`** (ID3v2 MP3 rating + play count) and **`RATING` / `PLAY_COUNT`** (FLAC/Opus/MP4) tags during local library scans.
4. **Streaming & Scrobbling History:**
   - **Last.fm / ListenBrainz:** Pull `user.getTopTracks` / `user.getRecentTracks` (no VPN) for lifetime play counts.
   - **Spotify:** Import public playlist URLs (via CF Worker), Exportify/TuneMyMusic CSVs, and Spotify Privacy `Streaming_History_Audio_*.json` for exact play counts.
5. **3-Tier Cross-Device Track Matching:**
   - Match by (1) exact local path/filename → (2) normalized `Artist + Title + Duration` tags → (3) extension/cloud **ISRC** lookup (adding missing tracks as `cloud_only` so they play cache-first on any device).


---

## 8. Additional Core Requirements (Locked In 2026-11-27)

### Ratings & Play Count Sync
- **5-Star Rating System (Poweramp-style):** Rate any track 1–5 stars (optionally configurable half-stars); synced across all user devices.
- **Configurable Play Count Threshold:** Count a track as "played" only after `X%` of its duration has actually been listened to (e.g., default **50%**, user-configurable in Settings; tracks actual elapsed playback time rather than scrubbing, and counts each loop).
- **Conflict-Free Cross-Device Sync:** Sync play counts using additive **play events / per-device deltas** so offline listening on Phone + PC merges cleanly without overwriting.

### Multi-Artist Splitting & Rich Artist Pages
- **Configurable Artist Separators:** Split multi-artist tags (e.g., `A/B`, `feat.`, `&`, `;`, `,`) so a collab appears under **both** Artist A and Artist B, with a configurable separator list + **exception whitelist** (e.g., `AC/DC`, `Tyler, The Creator`, `Simon & Garfunkel`). *(Extends Mornye's existing `lib/models/metadata_separators.dart`.)*
- **Rich Artist Pages:**
  1. High-res artist photo
  2. Artist bio (Last.fm / MusicBrainz / Wikipedia)
  3. **In My Library** (all local, partial, and cloud-synced tracks by this artist, including collabs)
  4. **Full Discography** (albums, EPs, singles — even ones not yet in library, with 1-tap play/download)
  5. **Most Popular Songs** (ranked top tracks with popularity / stream counts)

### Smart Local File Matcher (Phone & PC)
- Automatically recognizes messy/untagged local audio files on both Phone and PC and links them to their canonical track (ISRC + clean metadata) so ratings, play counts, and playlists sync seamlessly across devices.
- **3-Layer Matching Pipeline:**
  1. Normalized tags + filename parser + duration check.
  2. **Chromaprint / AcoustID audio fingerprinting** (free, open-source, VPN-free) to identify untagged files by acoustic fingerprint.
  3. Shazam-style recognition fallback for anything AcoustID misses.

### Playback Queue, Sound Effects & Ambience
- **Queue Controls:** Play Next, Add to End of Queue, drag-to-reorder, remove, clear, save queue as playlist.
- **Loop Modes:** Loop Off / Loop Queue / Loop Single Track (+ optional A–B section loop).
- **Equalizer (EQ):** Multiband / parametric EQ + AutoEQ headphone presets.
- **3D Sound / Spatializer:** Stereo widening / virtualizer / headphone crossfeed DSP.
- **Nature Sounds / Ambient Layer:** Independent secondary audio mixer (rain, ocean, fireplace, forest, café, vinyl crackle) with its own volume slider playing underneath your music.

### On-Demand Deep Info, Auto-Tagging & AI Playlists
- **Song Facts (On-Demand):** Fetched only when tapped (Genius / Wikipedia / Last.fm + optional AI summary — no wasted auto-requests).
- **Critics & Reviews (On-Demand):** Fetched only when tapped (album/track critic reception & ratings from Wikipedia / Album of the Year / MusicBrainz / web + optional AI TL;DR).
- **Auto Metadata Enrichment & Scrobbling:** Automatically clean/enrich track metadata with rich **genre** and **mood/feel tags** (Last.fm + MusicBrainz + optional AI tagger) + Last.fm / ListenBrainz scrobbling.
- **AI-Backed Auto Playlist Maker:** Build smart playlists automatically from your library (and/or discovery) using genre/mood tags, 5-star ratings, play counts, and natural-language prompts.


### Approved Power-User & Discovery Features (Batch 2)
- **Per-Output EQ & 3D Sound Profiles:** Auto-switch EQ + 3D Sound preset by output device (Wired IEMs / Bluetooth / Car / Speaker) + **AutoEQ** headphone calibration presets.
- **Quality Upgrader:** Detect low-bitrate local files (e.g., 128kbps MP3) and offer 1-tap upgrade to FLAC / 320kbps while preserving 5-star ratings, play counts, and playlists.
- **A–B Section Loop:** Mark custom start/end points to loop a favorite chorus or solo.
- **Personal Tags & Song Memories (Synced):** Custom user tags (`#driving`, `#coding`, `#gym`) + short private notes on songs/albums that feed into the AI Auto-Playlist Maker.
- **Energy / BPM "Flow" Ordering:** Use Mornye's beat/BPM analysis (`automix_analyzer.dart`) to sequence Auto-Playlists along a smooth energy curve (warm-up → peak → cool-down).
- **"Forgotten Gems" & Smart Auto-Mixes:** Dynamic shelves like *"4–5 Star Tracks Unplayed in 6 Months"*, *"Most Skipped"*, and *"New Obsessions"*.
- **On-Demand "Samples & Covers" (WhoSampled-style):** Show samples used, sampled by, and notable covers via MusicBrainz relationships + Genius.
- **Tap-a-Verse Lyrics Explanation:** Tap any synced lyric line for an on-demand Persian or English explanation of slang, metaphors, or cultural references.


### Approved Social, Playback & UX Features (Batch 3)
- **Friends' "Blend" Playlists:** Shared auto-updating playlist for 1–5 friends combining 4–5 star tracks, top genres, and taste overlap + a "Taste Match %" card.
- **Song "Gifts" with Timestamp Bookmarks:** Send a track in-app with a note & timestamp (e.g., `1:42`) that lands in a friend's "Shared With Me" shelf with 1-tap jump.
- **Tempo, Pitch & 1-Tap "Slowed + Reverb" / "Nightcore":** Independent speed/pitch DSP controls + instant presets.
- **Smart Sleep Timer (Music + Nature Sounds):** Stop at "End of Current Track" with smooth fade-out, with an option to keep Nature Sounds playing after music stops.
- **Waveform Seekbar & Visualizer:** Real audio waveform on the seekbar + optional full-screen spectrum visualizer.
- **Long-Press "Vibe Radio":** Endless radio seeded from any track using Last.fm similarity, mood tags, and BPM.
- **Smart Release Radar (Ratings-Driven):** Weekly alerts when artists you rated 4–5 stars release new music (extending Mornye's `weekly_releases_provider.dart`).
- **Quick-Rate Everywhere:** Rate tracks 1–5 stars straight from home widgets, lock-screen notifications, and desktop tray mini-player.


### Approved Persian, Stats & QoL Features (Batch 4)
- **First-Class Persian / Finglish Search & RTL Lyrics:** Seamless Persian/Latin search matching + crisp mixed RTL/LTR lyrics rendering with Persian typography (Vazirmatn).
- **Circle-Shared Metadata & Persian Fallback:** When anyone in the 10–100 user circle fixes a Persian/obscure track's tags, cover, or lyrics, others can opt-in to inherit the cleaned metadata.
- **Lyrics Search:** Search across all cached/embedded lyrics from global search (surfacing Mornye's `library_lyrics_search.dart`).
- **Custom Shareable Story / Poster Cards:** 1-tap Instagram/Telegram cards with album art, 1–5 lyric lines, 5-star rating, and dynamic color blur.
- **Listening Heatmap, Music Clock & Top Charts:** GitHub-style listening calendar, 24-hour genre/mood clock, and Week / Month / Year / All-Time top charts.
- **Volume-Button Track Skip & Shake-to-Shuffle:** Long-press volume keys with screen off to skip tracks (Poweramp-style).
- **Car / Driving Mode:** Oversized high-contrast UI that auto-launches on Car Bluetooth connection.
- **Pin to Top & Custom Playlist Covers:** Pin favorite tracks/albums/playlists to top + custom cover builder (collage, image, or gradient + icon).


### Approved Craft, Interactive & Fun Features (Batch 5)
- **Smart Shuffle Modes:** Configurable shuffle algorithms — *True Random* (anti-repeat + artist spacing), *Favorites-Weighted* (4–5 star bias), *Recency-Weighted* (recent plays/additions), *Forgotten/Least-Played*, and *Album Shuffle*.
- **Smart "Offline Trip" Packer:** Pack `X hours` or `X MB` by mood/rating/tag with source toggle: **Local only**, **Cloud / New discoveries only**, or **Mix of both**.
- **Decade / Year Timeline Browser:** Visual era slider (`1970s → 2020s`) to browse your library by release year.
- **Democratic DJ Queue in "Listen Together":** Friends suggest & upvote upcoming queue tracks (with optional Host-only lock).
- **Customizable Now-Playing Gestures:** Configurable swipe/tap/long-press gestures on album art (skip, quick-rate, lyrics, etc.).
- **PC Global Hotkeys:** System-wide hotkeys on Windows/Linux/macOS (e.g., `Ctrl+Alt+5` to rate 5 stars, skip, lyrics) without leaving games or IDEs.
- **"Guess the Song" & Song Trivia Mini-Games:** Solo or multiplayer with friends — 5-second audio clip guessing, "Finish the Lyric", "Guess the Release Year", blurred-cover guessing, and trivia questions generated from your library & song facts!


### Approved Circle Culture, Visuals & Discovery Features (Batch 6)
- **Circle "Billboard" Charts & Weekly Awards:** Private weekly Top 10 & fun awards for the 10–100 friend circle.
- **Album Scoring & Friend Rating Comparison:** Auto-computed album scores from track ratings, Top Albums of the Year, and opt-in circle average ratings.
- **Interactive "Taste Map" (Library Galaxy):** 2D visual cluster map of your library by mood/genre/similarity; tap any cluster to play a mix.
- **Now-Playing Skins:** Switchable player themes — *Spinning Vinyl*, *Retro Cassette*, *Liquid Glass Blur*, and *AMOLED Minimal*.
- **2-Tap Mood Pad:** 2D touch pad (*Calm ↔ High Energy* × *Melancholic ↔ Happy*) + *Local / New / Mix* toggle for instant 1-second queues.
- **Personal Lyrics "Quote Vault":** Synced collection of favorite lyric lines, searchable and 1-tap exportable as poster cards.


---

## 9. Multi-Skin UI & "Look & Feel Hub" Architecture

Inspired by **Convx**, **Levyra**, **Blazify**, and **N-Zik**, RadioComp will ship a **3-Layer Skin Engine** (`lib/theme/skins/`) with a **Blazify-style Live Preview "Look & Feel Hub"** (reusing Mornye's bundled `liquid_glass_widgets`, `material_3_expressive`, and `dynamic_color`):

1. **App Surface Skins (Mix & Match):**
   - **Calm Glass** *(Convx-inspired)* — frosted liquid-glass surfaces, ambient album blur, minimal typography.
   - **Expressive** *(Levyra-inspired)* — Material 3 Expressive bold pills, fluid cards, unified local+streamed shelves.
   - **Sleek Dark** *(N-Zik-inspired)* — crisp, high-density dark/AMOLED layout with minimal chrome.
   - **Studio** *(Blazify-inspired)* — warm accent-driven, deeply customizable surfaces.
2. **Switchable Now-Playing Layouts:**
   - **Classic** · **Ring** · **Full Art** · **Spinning Vinyl (Record)** · **Retro Cassette** · **Motion / Video Art** — each adapting colors dynamically to the current track.
3. **Color Modes:** Dynamic Album Art · System Wallpaper Dynamic Color · Pure AMOLED Black · Custom Accent.
