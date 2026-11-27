# MusicPlayer (Mornye Fork) Constitution

## Core Principles

### I. VPN-Free First (Iran Accessibility — NON-NEGOTIABLE)
Every core user flow — audio downloading, cache-first streaming, lyrics, cover art, authentication, cloud metadata sync, and real-time Listen Together — MUST work reliably from Iranian ISPs **without requiring a VPN**. Any geo-blocked or sanctioned third-party API (e.g., Spotify metadata, Spotify Canvas, US LLM providers) MUST be proxied through an unblocked backend relay (e.g., Cloudflare Worker on a custom domain or Iranian LLM gateway) and cached aggressively.

### II. Local-First Audio, Cloud-Synced Metadata
Audio files MUST NEVER be uploaded to cloud storage. Each device stores its own local/cached audio files (`cloud_only`, `partial`, `downloaded`), while the cloud stores only lightweight metadata (ISRC-keyed track info, playlists, 5-star ratings, additive play-count events, personal tags, pins, and room state). The app MUST remain fully playable offline at all times.

### III. Upstream-Friendly Mornye Fork (LGPL-3.0)
This project forks `mornyeapp/Mornye` (Flutter + Rust) and MUST remain open-source under **LGPL-3.0**. All custom functionality MUST live in cleanly isolated modules (`lib/cloud/`, `lib/social/`, `lib/ai_discovery/`, `lib/importers/`, `backend/`) with minimal, surgical hooks into upstream Mornye files so upstream updates can be merged cleanly.

### IV. Ultra-Low Cost Architecture (10–100 Users)
Infrastructure MUST be designed for a tight circle of 10–100 users at near-zero monthly cost (targeting 0 Toman/month on Cloudflare Workers + D1 + Durable Objects behind a custom domain, with a clean `CloudBackendRepository` abstraction allowing a 1-file swap to self-hosted PocketBase if needed).

### V. Conflict-Free & Deterministic Sync
Multi-device sync (Phone + PC) MUST handle offline edits gracefully. Play counts MUST sync via additive play events (never last-write-wins overwrites); ratings, playlists, and personal notes MUST use timestamped conflict resolution.

### VI. On-Demand Heavy Fetches & Respectful Resource Use
Expensive or external enrichment calls (Song Facts, Critics & Reviews, Samples/Covers, AI lyrics explanations, Spotify popularity) MUST be fetched **on demand** (when tapped) and cached locally/in-cloud — never spammed automatically on library scan.

## Platform & Technical Constraints

- **Client Stack:** Flutter (Dart 3.10+) + Rust (`rust_backend/`), targeting Android, iOS, Windows, macOS, and Linux.
- **Language & Script Support:** First-class Persian/Farsi + Finglish search and mixed RTL/LTR typography alongside English.
- **Backend Abstraction:** All cloud calls pass through `CloudBackendRepository` so the app is never locked into a single hosting provider.

## Development Workflow & Quality Gates

- **Spec-Driven Development:** Every milestone follows `spec.md` → `plan.md` → `tasks.md` before implementation begins.
- **Independent User Stories:** Each user story MUST be independently testable and leave the app in a working, buildable state.
- **No Broken Builds:** `flutter analyze` and unit tests for new Dart/backend modules MUST pass before merging feature branches into `main`.

## Governance

This Constitution supersedes ad-hoc design choices. Any amendment requires updating this file and noting the rationale in the affected `plan.md` Complexity Tracking table.

**Version**: 1.0.0 | **Ratified**: 2026-11-27 | **Last Amended**: 2026-11-27
