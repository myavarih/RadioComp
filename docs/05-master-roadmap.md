# Master Product Roadmap (MVP → V1 → V2 → Fun & Bonus)

**Project:** Mornye Fork (Open-Source, Multi-Platform, VPN-Free Music Player & Social Library)  
**Target Circle:** 10–100 friends (ultra-low / 0 Toman/mo cost via Cloudflare Workers + D1 + Durable Objects on a custom domain, or PocketBase on Iranian host)  
**Platforms:** Android, iOS, Windows, macOS, Linux (Flutter + Rust)

---

## Phase 1 — MVP (Daily Driver + Cloud Sync + Core UX)
*Goal: Replace Mornye & Poweramp as your daily driver on Phone + PC with VPN-free downloads, cache-first playback, synced ratings/play counts/playlists, and clean UI.*

1. **Fork & Dev Baseline**
   - Fork `mornyeapp/Mornye` (LGPL-3.0), preserve clean upstream merge path, modularize new code under `lib/cloud/`, `lib/social/`, `lib/ai_discovery/`, `lib/importers/`.
2. **Unified Cache-First Library (`cloud_only` / `partial` / `downloaded`)**
   - Show cloud-synced, partially downloaded, and fully downloaded songs seamlessly in Library with status badges & quick filters.
   - Cache-first playback: tap any track to stream immediately while caching to disk; promote to `downloaded` on completion.
   - Smart storage cache cap (auto-evict unpinned cached audio while preserving metadata).
3. **5-Star Ratings & Configurable Play Count Sync**
   - Poweramp-style 1–5 star rating system (optional half-stars).
   - Configurable play-count threshold (default **50%** actual elapsed playback time, user-settable; counts loops).
   - Additive play-event sync so offline Phone + PC listening merges cleanly without conflicts.
4. **Cloud Auth & Cross-Device Metadata Sync (VPN-Free)**
   - Serverless backend on **Cloudflare Workers + D1** behind a custom `.ir` domain (0 Toman/mo) — or swappable `CloudBackendRepository` for PocketBase.
   - Sync user library (ISRC-keyed track metadata), playlists, 5-star ratings, play counts, personal tags, and pins.
5. **Core Playback, Queue & Audio Essentials**
   - Queue management: Play Next, Add to End, drag-to-reorder, save queue as playlist.
   - Loop modes: Off / Loop Queue / Loop One + **A–B Section Loop**.
   - **Smart Shuffle Modes:** True Random (anti-repeat + artist spacing), Favorites-Weighted (4–5 stars), Recency-Weighted, Least-Played/Forgotten, Album Shuffle.
   - Multiband EQ + **Per-Output EQ & 3D Sound Profiles** (Wired / Bluetooth / Car / Speaker) + AutoEQ headphone presets.
   - **3D Sound / Spatializer** DSP + **Tempo, Pitch & 1-Tap "Slowed + Reverb" / "Nightcore"**.
   - **Nature Sounds / Ambient Layer** (rain, ocean, fireplace, café, vinyl crackle) with independent volume slider + **Smart Sleep Timer** (End of Current Track + fade-out + option to keep Nature Sounds playing).
6. **Multi-Artist Splitting & Rich Artist Pages**
   - Configurable artist separators (`A/B`, `feat.`, `&`, `;`, `,`) + exception whitelist (`AC/DC`, `Tyler, The Creator`, etc.).
   - Rich Artist Pages: Artist pic, Bio, **Songs in My Library**, **Full Discography** (not necessarily in library), and **Most Popular Songs**.
7. **Poweramp & Multi-App Importer + Smart Local File Matcher**
   - 1-tap **`.poweramp-backup` (ZIP+SQLite)** importer (playlists + ratings + play counts) + Poweramp `.m3u8` (`#EXT-X-RATING`).
   - Read embedded `POPM` / `RATING` / `PLAY_COUNT` tags + M3U8/CSV/Last.fm/Spotify JSON imports.
   - **Phone & PC Smart File Matcher:** Tags/filename → **Chromaprint/AcoustID** audio fingerprinting → Shazam fallback to match messy local files to canonical ISRCs.
   - **Quality Upgrader:** Flag low-bitrate local files and 1-tap upgrade to FLAC/320kbps while keeping ratings, play counts & playlists.

---

## Phase 2 — V1 (Polish, Discovery, AI & Persian Craft)
*Goal: Make the app feel magical, deeply personal, and tailored for Persian + international music lovers.*

8. **First-Class Persian Experience & Circle-Shared Metadata**
   - Seamless Persian / Finglish search + crisp mixed RTL/LTR lyrics (Vazirmatn typography).
   - **Circle-Shared Metadata Corrections:** When anyone in the 10–100 circle fixes a Persian/obscure track's tags, cover, or lyrics, others can opt in to inherit it.
9. **Auto-Enrichment, Scrobbling & On-Demand Deep Info**
   - Automatic rich **genre & mood/feel tags** (Last.fm + MusicBrainz + optional AI tagger) + Last.fm/ListenBrainz scrobbling.
   - **On-Demand** (fetched only when tapped): **Song Facts**, **Critics & Reviews**, **Samples & Covers (WhoSampled-style)**, and **Tap-a-Verse Lyrics Explanation** (Persian/English).
   - Spotify stream counts & popularity via CF Worker proxy (cached in D1).
10. **AI-Backed Auto Playlist Maker & Discovery**
    - Generate smart playlists from tags, genres, mood/feel, 5-star ratings, personal tags, and natural-language prompts — with **Energy/BPM "Flow" Ordering**.
    - **2-Tap Mood Pad** (Energy × Mood + Local / New / Mix toggle).
    - **Long-Press "Vibe Radio"**, **"Forgotten Gems"** auto-mixes, and **Ratings-Driven Release Radar**.
    - **Smart "Offline Trip" Packer** (pack `X hours` / `X MB` using Local only, Cloud/New only, or Mix of both).
11. **UX, Visuals & Everyday Power-User Polish**
    - **Now-Playing Skins:** Spinning Vinyl, Retro Cassette, Liquid Glass Blur, AMOLED Minimal.
    - **Waveform Seekbar & Spectrum Visualizer**.
    - **Customizable Now-Playing Gestures**, **Volume-Button Track Skip & Shake-to-Shuffle**, **Car / Driving Mode** (auto on Car Bluetooth).
    - **Quick-Rate Everywhere** (home widgets, notification, desktop tray) + **PC Global Hotkeys**.
    - **Lyrics Search** ("find song by a remembered line"), **Personal Lyrics Quote Vault**, **Custom Shareable Story/Poster Cards**.
    - **Pin to Top**, **Custom Playlist Covers**, **Personal Tags & Song Memories**, and **Decade / Year Timeline Browser**.
    - **Listening Heatmap, 24h Music Clock & Top Charts** (Week / Month / Year / All-Time).

---

## Phase 3 — V2 (Social, Listen Together & Telegram)
*Goal: Turn your personal player into a private social music hub for your 10–100 friends.*

12. **Listen Together (Synchronized Rooms + Democratic DJ)**
    - Real-time synced playback via **Cloudflare Durable Objects WebSockets** (or PocketBase Go WebSocket).
    - 6-char room code / deep link, auto cache-first streaming for guests, drift correction, and **Democratic DJ Queue** (suggest & upvote next track + host lock).
13. **Friend Circle Culture**
    - **Friends' "Blend" Playlists** (1–5 friends + Taste Match %).
    - **Song "Gifts" with Timestamp Bookmarks** (e.g., *"check out 1:42"* → lands in friend's inbox).
    - **Circle "Billboard" Charts & Weekly Awards** (Top 10 in the circle, Night Owl, etc.).
    - **Album Scoring & Friend Rating Comparison** (auto-computed album scores from track ratings + opt-in circle averages).
14. **Telegram Integration**
    - One-tap audio share (MP3/FLAC) & OpenGraph deep-link cards.
    - Companion **Telegram Bot** (`Mornye-Python`) with **"Add to My App Library"** button linked to your account.

---

## Phase 4 — Fun & Bonus
*Goal: Delightful, unique features that make the app unforgettable.*

15. **Interactive "Taste Map" (Library Galaxy)**
    - 2D visual cluster map grouping your library by mood/genre/similarity; tap any cluster to play a mix.
16. **"Guess the Song" & Song Trivia Mini-Games**
    - Solo or competitive multiplayer with friends: 5-second audio clips from your library, Finish the Lyric, Guess the Release Year, blurred album cover, and Song Facts trivia!
