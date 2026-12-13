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
    : `public, max-age=${ttl}`;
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

    if (incomingUrl.pathname === "/health" || incomingUrl.pathname === "/") {
      return jsonResponse({
        ok: true,
        service: "levyra-mornye-proxy",
        tokenRequired: Boolean(env.WORKER_TOKEN),
      });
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
    try {
      upstream = await fetch(targetUrl.toString(), fetchInit);
    } catch (err) {
      return jsonResponse({ ok: false, error: `Upstream fetch failed: ${err.message}` }, 502);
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
