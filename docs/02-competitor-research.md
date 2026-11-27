# Competitor & Open-Source Player Inspection

Research conducted on **Mornye** and standout applications from [`chayotic/Open-Source-Music-Streaming-Apps`](https://github.com/chayotic/Open-Source-Music-Streaming-Apps).

---

## 1. Deep Dive: Mornye (`mornyeapp/Mornye`)

### Quick Facts
- **Stack:** **Flutter (Dart 3.10+) + Rust (`rust_backend/`)** with thin Android/iOS platform bridges (Riverpod, GoRouter, SQLite/sqflite, FFmpeg, Material 3 Expressive).
- **Stars:** ~8,250+
- **License:** **LGPL-3.0-only** (with incorporated GPL-3.0 terms).
  - *Implication:* If you fork Mornye and distribute it, you must keep the modified source open under LGPL/GPL.
- **Companion Repos:**
  - [`mornyeapp/Mornye`](https://github.com/mornyeapp/Mornye) — Mobile app (Android, iOS via AltStore/SideStore) + cross-platform scaffolding.
  - [`mornyeapp/Mornye-Desktop`](https://github.com/mornyeapp/Mornye-Desktop) — Windows, macOS, Linux.
  - [`mornyeapp/Mornye-Extension`](https://github.com/mornyeapp/Mornye-Extension) — Community extension registry (`registry.json`) for Tidal, Qobuz, Deezer, Amazon Music, lyrics, and metadata providers.
  - [`mornyeapp/Mornye-Python`](https://github.com/mornyeapp/Mornye-Python) — Python CLI/module using the same backends (**ideal for building a companion Telegram bot!**).

### What Mornye Already Does Well
- **Decentralized Extension System**: Users add GitHub repo URLs containing `registry.json`. Supports provider priority & automatic fallback (Tidal -> Deezer -> Amazon -> Qobuz). **This is why it works in Iran without VPN** — no single central blocked server, and several upstream providers/mirrors remain reachable.
- **Full Album / Playlist / Discography Downloads**: Paste a Spotify/album/playlist/artist link or import CSV/M3U8 to queue entire collections with embedded tags & cover art.
- **Audiophile-Grade Audio Engine**:
  - USB bit-perfect playback (Android 14+), AAudio exclusive mode, native DSD on compatible DACs.
  - **AutoMix**: Beat-detection crossfade/blending between tracks.
  - Multiband Equalizer, volume normalization, and **EBU R128 ReplayGain** scanning.
- **Lyrics**: Word-by-word synced lyrics, translation/romanization, reorderable provider chain (Zarz-LRC, etc.), and **shareable 5-line lyric cards**.
- **Local & Network Library**: Local folder scanning, duplicate detection, metadata editing, M3U8 export, plus SMB/WebDAV/Subsonic/OpenSubsonic streaming.
- **Extras**: On-device personalized autoplay, "Rewind" listening recap, music haptics, mic-based song recognition (Shazam-like), Discord Rich Presence, home screen widgets, and Mornye Link (local mDNS desktop sync).

### What Mornye Is Missing (Our Opportunity!)
1. **No Cloud Accounts or Cross-Device Sync**: Only local manual backup/restore archives and local LAN sync (mDNS). No automatic cloud playlist/metadata sync across devices.
2. **No Social / "Listen Together"**: No shared rooms, friend activity, or collaborative playlists.
3. **No AI Recommendations / Discovery**: Has basic on-device autoplay, but no LLM/AI taste profiling, mood-based playlist creation, or Spotify-style smart discovery.
4. **No Last.fm / Rich Popularity Stats**: Doesn't surface Spotify stream counts, Last.fm genre tags, or scrobbling social graphs.
5. **UX / Polish**: Built as a power-user "music utility & downloader" first, rather than a sleek, effortless streaming-style music player.
6. **No Telegram Workflow**: No companion Telegram bot or frictionless Telegram audio/playlist sharing.

---

## 2. Standout Players From `chayotic/Open-Source-Music-Streaming-Apps`

Why most of these failed in Iran without VPN: almost all "Online Streaming Clients" in that list wrap **YouTube Music** (blocked in Iran) or **Spotify** (blocked/geo-restricted in Iran). However, their **features and UX** are a goldmine of inspiration:

### A. SimpMusic (`maxrave-dev/SimpMusic`) — *Best for AI & Social*
- **AI Features**:
  - **AI Taste Analysis** (reads your listening history and describes your music taste).
  - **AI Song Suggestions** (recommends new tracks based on mood/history).
  - **AI Lyrics Translation** (uses BYOK — Bring Your Own API Key for Gemini, OpenAI, DeepSeek, Groq, OpenRouter).
- **Listen Together**: Real-time synchronized playback rooms (cross-compatible with Metrolist).
- **Visuals & UX**: Spotify Canvas (looping animated background videos), DJ-style crossfade, LRCLIB/Spotify/YT lyrics, smart downloads, Android Auto.

### B. Metrolist (`mostafaalagamy/Metrolist`) — *Best for Listen Together Architecture*
- **Listen Together (`metroserver`)**: Uses a lightweight companion **Go WebSocket server** so friends stay locked to the exact track and timestamp with low latency.
- **Scrobbling & Recognition**: Built-in Last.fm & ListenBrainz scrobbling, Discord RPC, Shazam recognition, SponsorBlock (skips non-music intros/outros).
- **Playback Controls**: Pitch & tempo control, crossfade, equalizer.

### C. BloomeeTunes (`HemantKArya/BloomeeTunes`) — *Closest Tech Stack*
- **Stack**: **Flutter + Rust** plugin-first architecture (very similar to Mornye).
- **Highlights**: Seamless blend of **local offline files (MP3/FLAC)** and **online plugin sources** in one unified library, fullscreen synced lyrics, portable backups.

### D. Spotube (`KRTirtho/spotube`) — *Metadata/Audio Separation Pattern*
- **Architecture Pattern**: Separates **Catalog/Metadata** (Spotify API) from **Audio Source** (alternative providers).
- *Lesson for us:* We can decouple **Discovery/Metadata** (Last.fm, MusicBrainz, Deezer/Spotify metadata mirrors) from **Audio Acquisition** (Mornye extensions: Tidal/Deezer/Amazon/Qobuz).

### E. Offline Audiophile & UX Benchmarks
- **Booming Music (`mardous/BoomingMusic`)**: Best-in-class word-by-word synced lyrics (TTML/LRC) + built-in lyrics editor, smart auto-playlists (Most Played, History, Recently Added), built-in tag editor, Last.fm/ListenBrainz scrobbling.
- **PixelPlayerOSS (`PixelPlayerHQ/PixelPlayerOSS`)**: Material 3 dynamic theming, AMOLED mode, gapless playback, Navidrome/Subsonic + Jellyfin support, MusicBrainz auto-tagging.
- **Auxio (`OxygenCobalt/Auxio`)**: Ultra-fast indexing for huge local libraries, multi-artist parsing, fluid spring animations, clean rational UX.
- **Poweramp (Proprietary Reference)**: Legendary 10-band/parametric EQ, DVC (Direct Volume Control), visualizations (Milkdrop), swipe-to-change-track gestures, deep customization.
- **Monochrome (`monochrome.st`)**: Minimalist, clutter-free Hi-Res FLAC aesthetic.

---

## 3. Summary Comparison Matrix

| Feature | Mornye | SimpMusic | Metrolist | Booming / Auxio | **Our Target App** |
| :--- | :---: | :---: | :---: | :---: | :---: |
| Works in Iran (No VPN) | **Yes** | No (YTM) | No (YTM) | Offline only | **Yes** |
| Flutter + Rust Stack | **Yes** | No (Kotlin) | No (Kotlin) | No (Kotlin) | **Yes** |
| Multi-Source Lossless DL | **Yes** | No | No | No | **Yes** |
| Cloud Metadata Sync | No | YTM only | YTM only | No | **Yes (VPN-free)** |
| Listen Together (Sync) | No | **Yes** | **Yes** | No | **Yes** |
| AI Recommendations | No | **Yes** | Lyrics only | No | **Yes** |
| Last.fm / Rich Metadata | Partial | Partial | **Yes** | **Yes** | **Yes** |
| Telegram Bot / Sharing | No | No | No | No | **Yes** |
| Audiophile EQ / AutoMix | **Yes** | Basic | Basic | **Yes** | **Yes** |
