# RadioComp — Session Handoff Guide

**Read this file first when starting a new AI session.**

## 1. Project Snapshot
- **Repo:** `https://github.com/myavarih/RadioComp` (LGPL-3.0 fork of `mornyeapp/Mornye`)
- **Workspace:** `/home/emmwhy/Projects/MusicPlayer`
- **Remotes:** `origin` → `myavarih/RadioComp`, `upstream` → `mornyeapp/Mornye`
- **Team:** Mohammad Y (`myavarih`) & Sadra Sefidgari (`Sdrf1445`, invited)
- **Scale & Goal:** Personal/friends music player for **10–100 users**, **100% VPN-free in Iran**, ultra-cheap (**Cloudflare Workers + D1 + Durable Objects** on a custom domain), multi-platform (Android, iOS, Linux, Windows, macOS).

## 2. Local Dev Environment (Already Verified & Working!)
- **OS / Shell:** CachyOS (Arch Linux), `fish` shell
- **Flutter:** `3.50.1` at `~/flutter` (already patched with `dart scripts/prepare_flutter_sdk.dart`, `flutter pub get`, and `dart scripts/gen_l10n.dart`)
- **Java / Android:** OpenJDK 25, Android SDK `37.0.0`, NDK `30.0.16248370` (`ANDROID_HOME=~/Android/Sdk`, `ANDROID_NDK_HOME=~/Android/Sdk/ndk/30.0.16248370`)
- **Rust:** Installed via `rustup` + `aarch64-linux-android` target; Android ARM64 Rust artifacts already compiled & cached in `rust_backend/target`.
- **Phone Testing Command (`fish`):**
  ```fish
  MORNYE_RUST_ANDROID_ABIS=arm64-v8a flutter run -d RFCWA056EMZ --dart-define="GIT_COMMIT="(git rev-parse --short=8 HEAD)
  ```

## 3. Source of Truth (Read These Before Coding)
1. `.specify/memory/constitution.md` — Non-negotiable project rules (VPN-free, local audio + cloud metadata, isolated fork modules, conflict-free sync).
2. `specs/001-mvp-core-sync-player/spec.md` — MVP user stories & acceptance criteria.
3. `specs/001-mvp-core-sync-player/plan.md` — Technical architecture & exact file layout.
4. `specs/001-mvp-core-sync-player/tasks.md` — **Your exact checklist (`T001`–`T056`)**.
5. `docs/05-master-roadmap.md` — Full multi-phase roadmap (MVP → V1 → V2 → Fun/Bonus).

## 4. Current Status & Next Step
- **Completed:** `T001` (Fork created & cloned) and `T002` (Flutter + Rust + Android build verified live on phone `RFCWA056EMZ`).
- **Next Task:** Create feature branch `git checkout -b 001-mvp-core-sync-player` and start **Step 1 (`T003`–`T009`)** in `specs/001-mvp-core-sync-player/tasks.md`.

## 5. Guardrails for Implementation
- Work **one phase / user story at a time**; check off `[x]` in `tasks.md` as tasks finish.
- Keep new code isolated in `lib/cloud/`, `lib/audio_suite/`, `lib/importers/`, `lib/theme/skins/`, and `backend/cf-worker/` — minimize diffs to upstream Mornye files.
- Note Mornye's existing hooks already inspected:
  - `lib/services/library_schema.dart` (currently `version = 22`, uses `sqlite.addColumnIfMissing`)
  - `lib/models/unified_library_item.dart` (already has `collectionKey` preferring ISRC)
  - `lib/models/metadata_separators.dart` (already exists for artist splitting)
  - `lib/models/settings.dart` (already has `playbackSpeed` & `playbackPitch`)
  - `pubspec.yaml` (already bundles `archive`, `sqflite`, `liquid_glass_widgets`, `material_3_expressive`, `dynamic_color`, `flutter_secure_storage`)
- After each phase, run `flutter analyze` and `flutter test` before committing.
