/**
 * Levyra + Mornye Cloudflare Worker API Proxy
 *
 * Routes non-streaming Levyra API traffic (lyrics, charts, metadata, artwork,
 * SponsorBlock, DeArrow, Shazam/AudD, scrobbling, RSS news, Radio Browser,
 * playlist imports, YouTube browse/search JSON, and GitHub updates) without
 * requiring a VPN on the client device.
 */

const EXACT_ALLOWED_HOSTS = new Set([
  // YouTube / YouTube Music API & thumbnails (not googlevideo.com media streams)
  "music.youtube.com",
  "www.youtube.com",
  "youtubei.googleapis.com",
  "i.ytimg.com",
  "lh3.googleusercontent.com",
  "yt3.ggpht.com",
  "suggestqueries.google.com",
  "translate.googleapis.com",

  // Lyrics providers
  "lrclib.net",
  "lyrics-api.binimum.org",
  "lyricsplus.atomix.one",
  "lyricsplus.binimum.org",
  "lyricsplus.prjktla.my.id",
  "lyricsplus-seven.vercel.app",
  "lyrics.kugou.com",
  "music.163.com",
  "api.lyrics.ovh",

  // Apple Music / iTunes editorial & artwork
  "music.apple.com",
  "amp-api.music.apple.com",
  "itunes.apple.com",
  "rss.marketingtools.apple.com",
  "is1-ssl.mzstatic.com",

  // Spotify metadata, playlist import & Canvas
  "open.spotify.com",
  "api.spotify.com",
  "api-partner.spotify.com",
  "clienttoken.spotify.com",
  "spclient.wg.spotify.com",
  "i.scdn.co",
  "p.scdn.co",
  "canvaz.scdn.co",
  "canvas.levyra.org",

  // Deezer, Qobuz, JioSaavn metadata
  "api.deezer.com",
  "www.deezer.com",
  "www.qobuz.com",
  "play.qobuz.com",
  "static.qobuz.com",
  "www.jiosaavn.com",

  // Scrobbling, credits, artist lore & recognition
  "ws.audioscrobbler.com",
  "www.last.fm",
  "api.listenbrainz.org",
  "listenbrainz.org",
  "musicbrainz.org",
  "www.wikidata.org",
  "upload.wikimedia.org",
  "assets.fanart.tv",
  "amp.shazam.com",
  "api.audd.io",

  // SponsorBlock & DeArrow
  "sponsor.ajay.app",
  "dearrow-thumb.ajay.app",

  // Music News RSS feeds
  "pitchfork.com",
  "stereogum.com",
  "www.nme.com",
  "consequence.net",
  "www.rollingstone.it",
  "www.rockol.it",
  "www.allmusicitalia.it",
  "www.lesinrocks.com",
  "www.mondosonoro.com",
  "www.musikexpress.de",
  "www.intermedia.ru",

  // GitHub releases, AutoEQ & remote compatibility policy
  "api.github.com",
  "raw.githubusercontent.com",
  "github.com",
]);

const SUFFIX_ALLOWED_HOSTS = [
  ".api.radio-browser.info",
  ".mzstatic.com",
  ".ytimg.com",
];

const IMAGE_CACHE_HOSTS = new Set([
  "i.ytimg.com",
  "lh3.googleusercontent.com",
  "yt3.ggpht.com",
  "i.scdn.co",
  "is1-ssl.mzstatic.com",
  "assets.fanart.tv",
  "static.qobuz.com",
]);

const LYRICS_CACHE_HOSTS = new Set([
  "lrclib.net",
  "lyrics-api.binimum.org",
  "lyricsplus.atomix.one",
  "lyricsplus.binimum.org",
  "lyricsplus.prjktla.my.id",
  "lyricsplus-seven.vercel.app",
  "sponsor.ajay.app",
  "dearrow-thumb.ajay.app",
]);

const CACHEABLE_HOSTS = new Set([
  ...IMAGE_CACHE_HOSTS,
  ...LYRICS_CACHE_HOSTS,
  "open.spotify.com",
  "music.apple.com",
  "amp-api.music.apple.com",
  "itunes.apple.com",
  "api.deezer.com",
  "rss.marketingtools.apple.com",
  "ws.audioscrobbler.com",
  "musicbrainz.org",
  "www.qobuz.com",
  "play.qobuz.com",
  "raw.githubusercontent.com",
  "pitchfork.com",
  "stereogum.com",
  "www.nme.com",
]);

function cacheTtlForHost(hostname) {
  const lower = hostname.toLowerCase();
  if (IMAGE_CACHE_HOSTS.has(lower)) return 604800; // 7 days
  if (LYRICS_CACHE_HOSTS.has(lower)) return 21600; // 6 hours
  return 3600; // 1 hour
}

function cacheControlForHost(hostname) {
  const ttl = cacheTtlForHost(hostname);
  return IMAGE_CACHE_HOSTS.has(hostname.toLowerCase())
    ? `public, max-age=${ttl}, immutable`
    : `public, max-age=${ttl}, stale-while-revalidate=86400`;
}

const STRIP_REQUEST_HEADERS = new Set([
  "host",
  "connection",
  "keep-alive",
  "transfer-encoding",
  "upgrade",
  "x-levyra-token",
  "x-levyra-target",
  "cf-connecting-ip",
  "cf-ipcountry",
  "cf-ray",
  "cf-visitor",
  "x-forwarded-for",
  "x-forwarded-proto",
  "x-real-ip",
]);

function isHostAllowed(hostname) {
  const lower = hostname.toLowerCase();
  if (EXACT_ALLOWED_HOSTS.has(lower)) return true;
  return SUFFIX_ALLOWED_HOSTS.some((suffix) => lower.endsWith(suffix));
}

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "access-control-allow-origin": "*",
    },
  });
}

export default {
  async fetch(request, env, ctx) {
    const incomingUrl = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, {
        status: 204,
        headers: {
          "access-control-allow-origin": "*",
          "access-control-allow-methods": "GET, HEAD, POST, PUT, DELETE, OPTIONS",
          "access-control-allow-headers": "*",
          "access-control-max-age": "86400",
        },
      });
    }

    // Playable deep-link landing page: https://<worker>/play?t=...&a=...&v=...&s=...
    if (incomingUrl.pathname === "/play") {
      const esc = (s) =>
        (s || "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
      const t = incomingUrl.searchParams.get("t") || "Track";
      const a = incomingUrl.searchParams.get("a") || "";
      const deepLink = `levyra://play${incomingUrl.search}`;
      const html = `<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${esc(t)}${a ? " — " + esc(a) : ""}</title><style>body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#0d0e14;color:#fff;font-family:system-ui,-apple-system,sans-serif;text-align:center;padding:24px}.card{max-width:360px;width:100%;background:#171923;border:1px solid rgba(255,255,255,.1);border-radius:24px;padding:28px 24px}h1{font-size:20px;margin:0 0 6px}p{color:rgba(255,255,255,.68);margin:0 0 22px;font-size:14px}a.btn{display:inline-block;background:#22d3ee;color:#090c12;font-weight:700;text-decoration:none;padding:12px 24px;border-radius:14px;font-size:15px}</style></head><body><div class="card"><h1>${esc(t)}</h1><p>${esc(a)}</p><a class="btn" href="${esc(deepLink)}">Open in RadioComp</a></div><script>setTimeout(function(){window.location.href=${JSON.stringify(deepLink)};},150);</script></body></html>`;
      return new Response(html, {
        status: 200,
        headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" },
      });
    }

    // Remote Unison WebSocket room relay: wss://<worker>/unison/<roomId>?role=host|guest&secret=...
    if (incomingUrl.pathname.startsWith("/unison/")) {
      if (!env || !env.UNISON_ROOMS) {
        return jsonResponse({ error: "UNISON_ROOMS Durable Object binding not configured" }, 503);
      }
      const roomId = incomingUrl.pathname.slice("/unison/".length).split("/")[0].trim().toUpperCase();
      if (!/^[A-Z0-9]{4,16}$/.test(roomId)) {
        return jsonResponse({ error: "Invalid room id" }, 400);
      }
      const id = env.UNISON_ROOMS.idFromName(roomId);
      const stub = env.UNISON_ROOMS.get(id);
      return stub.fetch(request);
    }

    // Remote Unison join link landing page: https://<worker>/jam/<roomId>/<secret>
    if (incomingUrl.pathname.startsWith("/jam/")) {
      const parts = incomingUrl.pathname.slice("/jam/".length).split("/").filter(Boolean);
      const roomId = (parts[0] || "").toUpperCase();
      const secret = parts[1] || "";
      const deepLink = `levyra://jam/cf/${encodeURIComponent(roomId)}/${encodeURIComponent(secret)}`;
      const html = `<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Join Unison · ${roomId}</title><style>body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#0d0e14;color:#fff;font-family:system-ui,-apple-system,sans-serif;text-align:center;padding:24px}.card{max-width:360px;width:100%;background:#171923;border:1px solid rgba(255,255,255,.1);border-radius:24px;padding:28px 24px}h1{font-size:20px;margin:0 0 8px}p{color:rgba(255,255,255,.68);margin:0 0 22px;font-size:14px}a.btn{display:inline-block;background:#22d3ee;color:#090c12;font-weight:700;text-decoration:none;padding:12px 24px;border-radius:14px;font-size:15px}</style></head><body><div class="card"><h1>Join Unison Session</h1><p>Room ${roomId}</p><a class="btn" href="${deepLink}">Open in RadioComp</a></div><script>setTimeout(function(){window.location.href=${JSON.stringify(deepLink)};},150);</script></body></html>`;
      return new Response(html, {
        status: 200,
        headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" },
      });
    }

    if (incomingUrl.pathname === "/health" || incomingUrl.pathname === "/") {
      return jsonResponse({
        ok: true,
        service: "levyra-mornye-proxy",
        tokenRequired: Boolean(env.WORKER_TOKEN),
        syncEnabled: Boolean(env.STATS_SYNC),
      });
    }

    // Cross-device stats/ratings/playlists/history sync: GET|POST /sync/<syncId>
    if (incomingUrl.pathname.startsWith("/sync/")) {
      if (env.WORKER_TOKEN) {
        const provided = request.headers.get("x-levyra-token") || "";
        if (provided !== env.WORKER_TOKEN) {
          return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
        }
      }
      if (!env || !env.STATS_SYNC) {
        return jsonResponse({ ok: false, error: "STATS_SYNC Durable Object binding not configured" }, 503);
      }
      const syncId = incomingUrl.pathname.slice("/sync/".length).split("/")[0].trim();
      if (!/^[a-zA-Z0-9_-]{8,64}$/.test(syncId)) {
        return jsonResponse({ ok: false, error: "Invalid syncId (8-64 chars: a-z, A-Z, 0-9, _, -)" }, 400);
      }
      const id = env.STATS_SYNC.idFromName(syncId);
      const stub = env.STATS_SYNC.get(id);
      return stub.fetch(request);
    }

    if (incomingUrl.pathname !== "/proxy") {
      return jsonResponse({ ok: false, error: "Not found. Use /health or /proxy?url=..." }, 404);
    }

    if (env.WORKER_TOKEN) {
      const provided = request.headers.get("x-levyra-token") || "";
      if (provided !== env.WORKER_TOKEN) {
        return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
      }
    }

    const rawTarget =
      incomingUrl.searchParams.get("url") || request.headers.get("x-levyra-target") || "";
    if (!rawTarget) {
      return jsonResponse({ ok: false, error: "Missing url parameter" }, 400);
    }

    let targetUrl;
    try {
      targetUrl = new URL(rawTarget);
    } catch {
      return jsonResponse({ ok: false, error: "Invalid target URL" }, 400);
    }

    if (targetUrl.protocol !== "https:" && targetUrl.protocol !== "http:") {
      return jsonResponse({ ok: false, error: "Only HTTP(S) targets are allowed" }, 400);
    }

    if (!isHostAllowed(targetUrl.hostname)) {
      return jsonResponse(
        { ok: false, error: `Host not in allowlist: ${targetUrl.hostname}` },
        403
      );
    }

    const shouldCache =
      request.method === "GET" && CACHEABLE_HOSTS.has(targetUrl.hostname.toLowerCase());
    const cacheKey = shouldCache ? new Request(targetUrl.toString(), { method: "GET" }) : null;

    if (cacheKey) {
      const cached = await caches.default.match(cacheKey);
      if (cached) {
        const hit = new Response(cached.body, cached);
        hit.headers.set("x-levyra-worker-cache", "HIT");
        return hit;
      }
    }

    const forwardHeaders = new Headers();
    for (const [key, value] of request.headers.entries()) {
      const lower = key.toLowerCase();
      if (!STRIP_REQUEST_HEADERS.has(lower) && !lower.startsWith("cf-")) {
        forwardHeaders.set(key, value);
      }
    }
    if (!forwardHeaders.has("user-agent")) {
      forwardHeaders.set(
        "user-agent",
        "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Mobile Safari/537.36"
      );
    }

    const hasBody = request.method !== "GET" && request.method !== "HEAD";
    const fetchInit = {
      method: request.method,
      headers: forwardHeaders,
      body: hasBody ? request.body : undefined,
      redirect: "follow",
    };
    if (shouldCache) {
      fetchInit.cf = {
        cacheEverything: true,
        cacheTtl: cacheTtlForHost(targetUrl.hostname),
      };
    }
    let upstream;
    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), 12000);
    fetchInit.signal = controller.signal;
    try {
      upstream = await fetch(targetUrl.toString(), fetchInit);
    } catch (err) {
      const isTimeout = err && err.name === "AbortError";
      return jsonResponse(
        { ok: false, error: isTimeout ? "Upstream request timed out" : `Upstream fetch failed: ${err.message}` },
        isTimeout ? 504 : 502
      );
    } finally {
      clearTimeout(timeoutId);
    }

    const responseHeaders = new Headers(upstream.headers);
    responseHeaders.set("access-control-allow-origin", "*");
    responseHeaders.set("x-levyra-worker-cache", "MISS");
    if (cacheKey && upstream.status >= 200 && upstream.status < 300) {
      responseHeaders.set("cache-control", cacheControlForHost(targetUrl.hostname));
      responseHeaders.delete("pragma");
      responseHeaders.delete("expires");
    }

    const result = new Response(upstream.body, {
      status: upstream.status,
      statusText: upstream.statusText,
      headers: responseHeaders,
    });

    if (cacheKey && upstream.status >= 200 && upstream.status < 300) {
      const toCache = result.clone();
      ctx.waitUntil(
        caches.default.put(
          cacheKey,
          new Response(toCache.body, { status: toCache.status, headers: new Headers(toCache.headers) })
        )
      );
    }

    return result;
  },
};


/**
 * Durable Object powering multi-user Remote Unison rooms (1 host + unlimited guests).
 * Relays Levyra's existing JamProtocol JSON envelopes over real-time WebSockets.
 */
export class UnisonRoom {
  constructor(state) {
    this.state = state;
    this.hostSocket = null;
    this.roomSecret = "";
    this.guests = new Map(); // connId -> WebSocket
  }

  async fetch(request) {
    if (request.headers.get("Upgrade") !== "websocket") {
      return new Response("Expected WebSocket upgrade", { status: 426 });
    }
    const url = new URL(request.url);
    const role = (url.searchParams.get("role") || "").toLowerCase();
    const secret = (url.searchParams.get("secret") || "").trim().toLowerCase();
    if (!secret || secret.length < 16) {
      return new Response("Missing secret", { status: 400 });
    }

    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    server.accept();

    if (role === "host") {
      if (this.hostSocket) {
        try { this.hostSocket.close(1000, "Replaced"); } catch {}
      }
      this.hostSocket = server;
      this.roomSecret = secret;

      server.addEventListener("message", (event) => {
        if (typeof event.data !== "string") return;
        let msg;
        try { msg = JSON.parse(event.data); } catch { return; }
        const relay = msg.relay;
        if (relay === "ping") {
          try { server.send(JSON.stringify({ relay: "pong" })); } catch {}
          return;
        }
        if (relay === "to_guest" && msg.connId && typeof msg.payload === "string") {
          const g = this.guests.get(msg.connId);
          if (g) {
            try { g.send(msg.payload); } catch { this.guests.delete(msg.connId); }
          }
        } else if (relay === "broadcast" && typeof msg.payload === "string") {
          for (const [cid, g] of this.guests.entries()) {
            try { g.send(msg.payload); } catch { this.guests.delete(cid); }
          }
        } else if (relay === "close_guest" && msg.connId) {
          const g = this.guests.get(msg.connId);
          if (g) {
            this.guests.delete(msg.connId);
            try { g.close(1000, "Disconnected by host"); } catch {}
          }
        }
      });

      const onHostClose = () => {
        if (this.hostSocket === server) {
          this.hostSocket = null;
          for (const [, g] of this.guests.entries()) {
            try { g.close(1000, "Host ended session"); } catch {}
          }
          this.guests.clear();
        }
      };
      server.addEventListener("close", onHostClose);
      server.addEventListener("error", onHostClose);
      return new Response(null, { status: 101, webSocket: client });
    }

    if (role === "guest") {
      if (!this.hostSocket || this.roomSecret !== secret) {
        try { server.close(4001, "Invalid room or host offline"); } catch {}
        return new Response(null, { status: 101, webSocket: client });
      }
      const connId = crypto.randomUUID();
      this.guests.set(connId, server);
      try {
        this.hostSocket.send(JSON.stringify({ relay: "guest_open", connId }));
      } catch {}

      server.addEventListener("message", (event) => {
        if (typeof event.data !== "string") return;
        if (event.data === "__ping__") {
          try { server.send("__pong__"); } catch {}
          return;
        }
        if (this.hostSocket) {
          try {
            this.hostSocket.send(JSON.stringify({ relay: "from_guest", connId, payload: event.data }));
          } catch {}
        }
      });

      const onGuestClose = () => {
        if (this.guests.delete(connId) && this.hostSocket) {
          try {
            this.hostSocket.send(JSON.stringify({ relay: "guest_close", connId }));
          } catch {}
        }
      };
      server.addEventListener("close", onGuestClose);
      server.addEventListener("error", onGuestClose);
      return new Response(null, { status: 101, webSocket: client });
    }

    server.close(4000, "Invalid role");
    return new Response(null, { status: 101, webSocket: client });
  }
}

export function emptySyncSnapshot() {
  return {
    version: 2,
    updatedAt: 0,
    playCounts: {},
    lifetimeArtists: {},
    listenEvents: [],
    ratings: {},
    favorites: {},
    playlists: {},
    followedArtists: {},
    excludedArtists: {},
    history: [],
  };
}

export function mergeSyncSnapshots(existing, incoming) {
  const base = existing || emptySyncSnapshot();
  const inc = incoming || emptySyncSnapshot();
  const now = Date.now();

  const playCounts = { ...(base.playCounts || {}) };
  for (const [trackId, entry] of Object.entries(inc.playCounts || {})) {
    if (!trackId || !entry || typeof entry !== "object") continue;
    const prev = playCounts[trackId];
    const mergedByDevice = { ...(prev?.byDevice || {}) };
    if (entry.byDevice && typeof entry.byDevice === "object") {
      for (const [devId, devCount] of Object.entries(entry.byDevice)) {
        if (!devId) continue;
        const n = Math.max(0, Number(devCount) || 0);
        if (n > (Number(mergedByDevice[devId]) || 0)) {
          mergedByDevice[devId] = n;
        }
      }
    }
    const deviceSum = Object.values(mergedByDevice).reduce((sum, v) => sum + (Number(v) || 0), 0);
    const hasDeviceCounts = Object.keys(mergedByDevice).length > 0;
    const baseCount = Math.max(
      Math.max(0, Number(prev?.baseCount) || 0),
      Math.max(0, Number(entry.baseCount) || 0)
    );
    const computedCount = hasDeviceCounts
      ? Math.max(baseCount + deviceSum, Number(prev?.count) || 0, Number(entry.count) || 0)
      : Math.max(Number(prev?.count) || 0, Number(entry.count) || 0);
    const incPlayed = Math.max(0, Number(entry.lastPlayedAt) || 0);
    const prevPlayed = Math.max(0, Number(prev?.lastPlayedAt) || 0);
    playCounts[trackId] = {
      count: computedCount,
      baseCount,
      byDevice: mergedByDevice,
      lastPlayedAt: Math.max(prevPlayed, incPlayed),
      title: incPlayed >= prevPlayed && entry.title ? String(entry.title) : String(prev?.title || entry.title || ""),
      artist: incPlayed >= prevPlayed && entry.artist ? String(entry.artist) : String(prev?.artist || entry.artist || ""),
      artworkUrl: incPlayed >= prevPlayed && entry.artworkUrl ? String(entry.artworkUrl) : String(prev?.artworkUrl || entry.artworkUrl || ""),
      durationMs: Math.max(Number(prev?.durationMs) || 0, Number(entry.durationMs) || 0),
    };
  }

  const ratings = { ...(base.ratings || {}) };
  for (const [key, entry] of Object.entries(inc.ratings || {})) {
    if (!key || !entry || typeof entry !== "object") continue;
    const prev = ratings[key];
    const incTs = Number(entry.updatedAt) || 0;
    const prevTs = prev ? Number(prev.updatedAt) || 0 : -1;
    if (incTs > prevTs || (incTs === prevTs && !prev)) {
      ratings[key] = {
        stars: Math.max(0, Math.min(5, Number(entry.stars) || 0)),
        updatedAt: incTs,
      };
    }
  }

  const favorites = { ...(base.favorites || {}) };
  for (const [trackId, entry] of Object.entries(inc.favorites || {})) {
    if (!trackId || !entry || typeof entry !== "object") continue;
    const prev = favorites[trackId];
    const incTs = Number(entry.updatedAt) || 0;
    const prevTs = prev ? Number(prev.updatedAt) || 0 : -1;
    if (incTs > prevTs || (incTs === prevTs && !prev)) {
      favorites[trackId] = {
        active: Boolean(entry.active),
        updatedAt: incTs,
        title: String(entry.title || prev?.title || ""),
        artist: String(entry.artist || prev?.artist || ""),
        artworkUrl: String(entry.artworkUrl || prev?.artworkUrl || ""),
        durationMs: Math.max(0, Number(entry.durationMs) || Number(prev?.durationMs) || 0),
      };
    }
  }

  const playlists = { ...(base.playlists || {}) };
  for (const [pid, entry] of Object.entries(inc.playlists || {})) {
    if (!pid || !entry || typeof entry !== "object") continue;
    const prev = playlists[pid];
    const incTs = Number(entry.updatedAt) || 0;
    const prevTs = prev ? Number(prev.updatedAt) || 0 : -1;
    if (incTs > prevTs || (incTs === prevTs && !prev)) {
      playlists[pid] = {
        id: String(entry.id || pid),
        name: String(entry.name || prev?.name || ""),
        createdAt: Number(entry.createdAt) || Number(prev?.createdAt) || incTs,
        updatedAt: incTs,
        deleted: Boolean(entry.deleted),
        tracks: Array.isArray(entry.tracks) ? entry.tracks.slice(0, 1000) : [],
      };
    }
  }

  const historyMap = new Map();
  for (const list of [base.history || [], inc.history || []]) {
    if (!Array.isArray(list)) continue;
    for (const item of list) {
      if (!item || !item.trackId) continue;
      const prev = historyMap.get(item.trackId);
      const playedAt = Math.max(0, Number(item.playedAt) || 0);
      const playCount = Math.max(1, Number(item.playCount) || 1);
      if (!prev) {
        historyMap.set(item.trackId, {
          trackId: String(item.trackId),
          title: String(item.title || ""),
          artist: String(item.artist || ""),
          artworkUrl: String(item.artworkUrl || ""),
          durationMs: Math.max(0, Number(item.durationMs) || 0),
          playedAt,
          playCount,
        });
      } else {
        const useNew = playedAt >= prev.playedAt;
        historyMap.set(item.trackId, {
          trackId: prev.trackId,
          title: useNew && item.title ? String(item.title) : prev.title,
          artist: useNew && item.artist ? String(item.artist) : prev.artist,
          artworkUrl: useNew && item.artworkUrl ? String(item.artworkUrl) : prev.artworkUrl,
          durationMs: Math.max(prev.durationMs, Number(item.durationMs) || 0),
          playedAt: Math.max(prev.playedAt, playedAt),
          playCount: Math.max(prev.playCount, playCount),
        });
      }
    }
  }
  const history = Array.from(historyMap.values())
    .sort((a, b) => b.playedAt - a.playedAt)
    .slice(0, 200);

  const lifetimeArtists = { ...(base.lifetimeArtists || {}) };
  for (const [key, entry] of Object.entries(inc.lifetimeArtists || {})) {
    if (!key || !entry || typeof entry !== "object") continue;
    const prev = lifetimeArtists[key];
    if (!prev) {
      lifetimeArtists[key] = {
        name: String(entry.name || key),
        listenedMs: Math.max(0, Number(entry.listenedMs) || 0),
        countedPlays: Math.max(0, Number(entry.countedPlays) || 0),
        completedCount: Math.max(0, Number(entry.completedCount) || 0),
        eventCount: Math.max(0, Number(entry.eventCount) || 0),
        firstPlayedAt: Math.max(0, Number(entry.firstPlayedAt) || 0),
        lastPlayedAt: Math.max(0, Number(entry.lastPlayedAt) || 0),
      };
    } else {
      const f1 = Number(prev.firstPlayedAt) || 0;
      const f2 = Number(entry.firstPlayedAt) || 0;
      lifetimeArtists[key] = {
        name: String(entry.name || prev.name || key),
        listenedMs: Math.max(Number(prev.listenedMs) || 0, Number(entry.listenedMs) || 0),
        countedPlays: Math.max(Number(prev.countedPlays) || 0, Number(entry.countedPlays) || 0),
        completedCount: Math.max(Number(prev.completedCount) || 0, Number(entry.completedCount) || 0),
        eventCount: Math.max(Number(prev.eventCount) || 0, Number(entry.eventCount) || 0),
        firstPlayedAt: f1 > 0 && f2 > 0 ? Math.min(f1, f2) : Math.max(f1, f2),
        lastPlayedAt: Math.max(Number(prev.lastPlayedAt) || 0, Number(entry.lastPlayedAt) || 0),
      };
    }
  }

  const eventMap = new Map();
  for (const list of [base.listenEvents || [], inc.listenEvents || []]) {
    if (!Array.isArray(list)) continue;
    for (const ev of list) {
      if (!ev || !ev.trackId || !ev.startedAt) continue;
      const k = `${ev.trackId}:${ev.startedAt}`;
      const prev = eventMap.get(k);
      if (!prev || (Number(ev.listenedMs) || 0) >= (Number(prev.listenedMs) || 0)) {
        eventMap.set(k, {
          trackId: String(ev.trackId),
          title: String(ev.title || ""),
          artist: String(ev.artist || ""),
          album: String(ev.album || ""),
          durationMs: Math.max(0, Number(ev.durationMs) || 0),
          videoUrl: String(ev.videoUrl || ""),
          thumbnailUrl: String(ev.thumbnailUrl || ""),
          source: String(ev.source || "YOUTUBE"),
          listenedMs: Math.max(0, Number(ev.listenedMs) || 0),
          completed: Boolean(ev.completed),
          startedAt: Math.max(0, Number(ev.startedAt) || 0),
          artistBrowseIds: String(ev.artistBrowseIds || ""),
        });
      }
    }
  }
  const listenEvents = Array.from(eventMap.values())
    .sort((a, b) => b.startedAt - a.startedAt)
    .slice(0, 1000);

  const eventPlaysByTrack = new Map();
  for (const ev of listenEvents) {
    const qualified = ev.durationMs > 0
      ? ev.listenedMs >= 5000 && ev.listenedMs * 2 >= ev.durationMs
      : ev.listenedMs >= 30000 || ev.completed;
    if (qualified) {
      eventPlaysByTrack.set(ev.trackId, (eventPlaysByTrack.get(ev.trackId) || 0) + 1);
    }
  }
  for (const [trackId, evPlays] of eventPlaysByTrack.entries()) {
    const cur = playCounts[trackId];
    if (!cur) continue;
    const byDevice = { ...(cur.byDevice || {}) };
    const hasExplicitAndroid = Object.keys(byDevice).some((k) => k.startsWith("android-") && k !== "android-events");
    if (!hasExplicitAndroid && evPlays > (Number(byDevice["android-events"]) || 0)) {
      byDevice["android-events"] = evPlays;
      const devSum = Object.values(byDevice).reduce((sum, v) => sum + (Number(v) || 0), 0);
      playCounts[trackId] = {
        ...cur,
        byDevice,
        count: Math.max(Number(cur.count) || 0, (Number(cur.baseCount) || 0) + devSum),
      };
    }
  }

  const followedArtists = { ...(base.followedArtists || {}) };
  for (const [key, entry] of Object.entries(inc.followedArtists || {})) {
    if (!key || !entry || typeof entry !== "object") continue;
    const prev = followedArtists[key];
    const incTs = Number(entry.updatedAt ?? entry.followedAt) || 0;
    const prevTs = prev ? Number(prev.updatedAt ?? prev.followedAt) || 0 : -1;
    if (incTs > prevTs || (incTs === prevTs && !prev)) {
      followedArtists[key] = {
        artistKey: String(entry.artistKey || key),
        browseId: String(entry.browseId || prev?.browseId || ""),
        name: String(entry.name || prev?.name || key),
        thumbnailUrl: String(entry.thumbnailUrl || prev?.thumbnailUrl || ""),
        followedAt: Number(entry.followedAt) || incTs,
        updatedAt: incTs,
        active: entry.active === undefined ? true : Boolean(entry.active),
      };
    }
  }

  const excludedArtists = { ...(base.excludedArtists || {}) };
  for (const [key, entry] of Object.entries(inc.excludedArtists || {})) {
    if (!key || !entry || typeof entry !== "object") continue;
    const prev = excludedArtists[key];
    const incTs = Number(entry.updatedAt ?? entry.excludedAt) || 0;
    const prevTs = prev ? Number(prev.updatedAt ?? prev.excludedAt) || 0 : -1;
    if (incTs > prevTs || (incTs === prevTs && !prev)) {
      excludedArtists[key] = {
        artistKey: String(entry.artistKey || key),
        browseId: String(entry.browseId || prev?.browseId || ""),
        name: String(entry.name || prev?.name || key),
        excludedAt: Number(entry.excludedAt) || incTs,
        updatedAt: incTs,
        active: entry.active === undefined ? true : Boolean(entry.active),
      };
    }
  }

  return {
    version: 2,
    updatedAt: Math.max(now, Number(base.updatedAt) || 0, Number(inc.updatedAt) || 0),
    playCounts,
    lifetimeArtists,
    listenEvents,
    ratings,
    favorites,
    playlists,
    followedArtists,
    excludedArtists,
    history,
  };
}

export class StatsSyncVault {
  constructor(state) {
    this.state = state;
    this.sql = state.storage.sql;
    this.sql.exec(
      "CREATE TABLE IF NOT EXISTS sync_vault (id INTEGER PRIMARY KEY CHECK (id = 1), payload TEXT NOT NULL, updated_at INTEGER NOT NULL)"
    );
  }

  readSnapshot() {
    const cursor = this.sql.exec("SELECT payload FROM sync_vault WHERE id = 1");
    for (const row of cursor) {
      try {
        return JSON.parse(row.payload);
      } catch {
        return emptySyncSnapshot();
      }
    }
    return emptySyncSnapshot();
  }

  writeSnapshot(snapshot) {
    const payload = JSON.stringify(snapshot);
    this.sql.exec(
      "INSERT INTO sync_vault (id, payload, updated_at) VALUES (1, ?, ?) ON CONFLICT(id) DO UPDATE SET payload = excluded.payload, updated_at = excluded.updated_at",
      payload,
      snapshot.updatedAt || Date.now()
    );
  }

  async fetch(request) {
    if (request.method === "GET") {
      const current = this.readSnapshot();
      return jsonResponse({ ok: true, snapshot: current }, 200);
    }
    if (request.method === "POST") {
      let body;
      try {
        body = await request.json();
      } catch {
        return jsonResponse({ ok: false, error: "Invalid JSON body" }, 400);
      }
      const incoming = body && typeof body === "object" && body.snapshot ? body.snapshot : body;
      const merged = mergeSyncSnapshots(this.readSnapshot(), incoming);
      this.writeSnapshot(merged);
      return jsonResponse({ ok: true, snapshot: merged }, 200);
    }
    return jsonResponse({ ok: false, error: "Method not allowed" }, 405);
  }
}
