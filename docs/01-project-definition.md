# Project Definition & Brainstorming Notes

**Founders:** Mohammad Y & Sadra Sefidgari  
**Date:** 2026-11-26  
**Status:** Initial Ideation & Research

---

## 1. Core Vision

Build a **cross-platform music player & downloader app** (primarily **Flutter**) that combines:
1. **VPN-free high-quality music downloading** (inspired by / leveraging **Mornye**'s multi-source approach: Tidal, Deezer, Amazon Music, Qobuz).
2. **Local-first audio + Cloud-synced metadata**: Audio files live locally on each device (saving cloud storage & bandwidth); only **metadata** (playlists, library index, favorites, listening history, tags) syncs to the cloud. When you open a synced playlist on another device, it knows which tracks are missing and downloads them locally on demand (or automatically).
3. **Modern, user-friendly UI & rich player features**: Taking the best UX and features from top open-source players (e.g. Metrolist, SimpMusic, Poweramp, Spotify) while fixing Mornye's "utility-first / less user-friendly" feel.
4. **Social & Smart Discovery**: Synchronized "Listen Together" rooms, easy sharing (including Telegram workflows), rich metadata (cover art, lyrics, Spotify stream counts, Last.fm genres/tags), and an AI recommendation engine.

---

## 2. Hard Constraints (From Brainstorming)

| Constraint | Details |
| :--- | :--- |
| **VPN-Free in Iran** | Must work reliably inside Iran **without a VPN**. This applies to downloading, metadata fetching, lyrics, cloud sync, auth, and realtime features. |
| **No Firebase (Filtered)** | Sadra originally suggested Firebase (10 GB free DB, Realtime DB for Listen Together), but **Firebase is filtered/blocked in Iran**. We need a VPN-free, free or ultra-low-cost alternative. |
| **Low / Zero Budget** | Avoid expensive backend hosting ("نمی صرفد" — shouldn't cost much to run for friends/early users). |
| **Tech Stack Preference** | **Flutter** (Dart) for cross-platform mobile (and optionally desktop). |
| **Storage Model** | **Metadata in cloud, audio files local.** Each device downloads its own audio files using track identifiers (ISRC / Tidal / Deezer / Spotify IDs). |

---

## 3. Ideas Captured From the Chat

### Must-Have / Core Ideas
- **Downloader Engine**: Port or integrate Mornye's VPN-free multi-source downloader (Amazon, Tidal, Deezer, Qobuz).
- **Cloud Metadata Sync**: Sync playlists, liked tracks, and library metadata across devices; prompt/auto-download missing tracks per device.
- **User Accounts**: Sign in to sync library, playlists, and join social features.
- **Lyrics Plugin**: Synced lyrics support (karaoke / word-by-word, translations).
- **Cover Art Loading**: High-resolution album art fetching & embedding.
- **Polished UI/UX**: Cleaner, more enjoyable listening experience than Mornye (taking cues from Poweramp & modern OSS players).

### Metadata & Discovery Ideas
- **Spotify Metadata**: Fetch stream counts / popularity / track IDs / playlists.
- **Last.fm Integration**: Fetch genres, mood tags, similar tracks/artists, and scrobbling.
- **AI Recommendation System**: Spotify-like personalized recommendations, mood/prompt playlists, and taste analysis.

### Social & Sharing Ideas
- **Listen Together (Synchronized Playback)**: Listen to music in real time with friends (requires realtime DB / WebSockets).
- **Sharing & Telegram Integration**:
  - Easy track/playlist sharing to friends.
  - Telegram integration: Since Deezload bots no longer allow automated bot downloads, explore having our own **Telegram companion bot** (e.g. powered by `Mornye-Python`) or one-tap **Share audio file / deep-link card** directly to Telegram.

---

## 4. Locked-In Decisions (2026-11-27)

| Decision | Choice | Implications |
| :--- | :--- | :--- |
| **Strategy & License** | **Fork Mornye** & keep open-source (LGPL-3.0) | Personal / friends use; instant access to Flutter + Rust downloader, hi-res audio engine, EQ, AutoMix, and synced lyrics. |
| **Scale & Budget** | **10–100 users**, as cheap as possible | Tiny database footprint (<50 MB total metadata for 100 users). Can use PocketBase on a minimal Iranian host (~100k Toman/mo) for 100% VPN-free sync, or Firebase Spark (free) if VPN/proxy is acceptable for sync. |
| **Playback & Library** | **Cache-first**; both **partial and full** downloads appear in Library | Unified library showing `cloud_only`, `partial`, and `downloaded` tracks seamlessly; tapping plays immediately while caching locally. |
| **Target Platforms** | **Multi-platform** (Android, iOS, Windows, macOS, Linux) | Mornye already scaffolds all 5 platforms with Flutter + Rust FFI. |
| **Team Split** | **Full-stack flexible** (both Mohammad & Sadra can work on any layer) | Clean module boundaries allow parallel work (e.g., Sync/Backend vs. UI/UX & Social). |
