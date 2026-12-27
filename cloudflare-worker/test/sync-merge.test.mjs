import test from "node:test";
import assert from "node:assert/strict";
import { emptySyncSnapshot, mergeSyncSnapshots } from "../src/index.js";

test("playCounts sum across devices without inflating on repeated syncs", () => {
  const desktopSnap = {
    ...emptySyncSnapshot(),
    playCounts: {
      t1: { count: 5, baseCount: 0, byDevice: { "desktop-1": 5 }, lastPlayedAt: 1000, title: "Song", artist: "Artist" },
    },
  };
  const androidSnap = {
    ...emptySyncSnapshot(),
    playCounts: {
      t1: { count: 2, baseCount: 0, byDevice: { "android-1": 2 }, lastPlayedAt: 1200, title: "Song", artist: "Artist" },
    },
  };

  const merged1 = mergeSyncSnapshots(desktopSnap, androidSnap);
  assert.equal(merged1.playCounts.t1.count, 7);
  assert.equal(merged1.playCounts.t1.baseCount, 0);

  // Repeated sync from Android with preserved baseCount = 0 must keep count = 7 (no inflation)
  const androidResync = {
    ...emptySyncSnapshot(),
    playCounts: {
      t1: { count: 7, baseCount: 0, byDevice: { "android-1": 2 }, lastPlayedAt: 1200, title: "Song", artist: "Artist" },
    },
  };
  const merged2 = mergeSyncSnapshots(merged1, androidResync);
  assert.equal(merged2.playCounts.t1.count, 7);
});

test("favorites and playlists respect strict timestamps and deletion tombstones", () => {
  const initial = {
    ...emptySyncSnapshot(),
    favorites: {
      t1: { active: true, updatedAt: 1000, title: "Song", artist: "Artist", artworkUrl: "", durationMs: 120000 },
    },
    playlists: {
      p1: { id: "p1", name: "Roadtrip", createdAt: 500, updatedAt: 1000, deleted: false, tracks: [{ id: "t1" }] },
    },
  };

  // Newer tombstones win
  const deleted = mergeSyncSnapshots(initial, {
    ...emptySyncSnapshot(),
    favorites: {
      t1: { active: false, updatedAt: 2000, title: "", artist: "", artworkUrl: "", durationMs: 0 },
    },
    playlists: {
      p1: { id: "p1", name: "", createdAt: 0, updatedAt: 2000, deleted: true, tracks: [] },
    },
  });
  assert.equal(deleted.favorites.t1.active, false);
  assert.equal(deleted.playlists.p1.deleted, true);

  // Equal-timestamp stale incoming does not flip tombstone back to active
  const afterEqual = mergeSyncSnapshots(deleted, {
    ...emptySyncSnapshot(),
    favorites: {
      t1: { active: true, updatedAt: 2000, title: "Song", artist: "Artist", artworkUrl: "", durationMs: 120000 },
    },
    playlists: {
      p1: { id: "p1", name: "Roadtrip", createdAt: 500, updatedAt: 2000, deleted: false, tracks: [{ id: "t1" }] },
    },
  });
  assert.equal(afterEqual.favorites.t1.active, false);
  assert.equal(afterEqual.playlists.p1.deleted, true);
});
