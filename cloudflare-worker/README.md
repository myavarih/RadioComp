# Levyra + Mornye Cloudflare Worker Proxy

This Worker proxies Levyra's non-streaming API calls (lyrics, charts, metadata, artwork, Spotify/Apple/Deezer playlist imports, SponsorBlock, DeArrow, Shazam/AudD, Radio Browser, Music News RSS, Google Translate, scrobbling, and YouTube browse/search JSON) so they work **without a VPN**.

## Step-by-Step Setup (Free Cloudflare Account)

### Option A: Browser-only (No CLI needed — fastest)
1. Go to [https://dash.cloudflare.com/sign-up](https://dash.cloudflare.com/sign-up) and create a free Cloudflare account (no credit card required for the free Workers tier: 100,000 requests/day).
2. In the Cloudflare Dashboard sidebar, open **Workers & Pages** → **Create** → **Create Worker**.
3. Give it a name (e.g. `levyra-mornye-proxy`) and click **Deploy**.
4. Click **Edit code**, replace all code in `worker.js` with the contents of `src/index.js` from this folder, and click **Deploy**.
5. Copy your Worker URL (e.g. `https://levyra-mornye-proxy.<your-subdomain>.workers.dev`).

### Option B: CLI deploy (`wrangler`)
```bash
cd cloudflare-worker
npx wrangler login
npx wrangler deploy
```

### Important Note for Restricted Networks (Iran)
- `*.workers.dev` is frequently throttled or blocked without a VPN.
- **Recommended:** Bind a cheap/free custom domain to your Cloudflare account (Dashboard → **Workers & Pages** → your Worker → **Settings** → **Domains & Routes** → **Add** → **Custom domain**, e.g. `proxy.yourdomain.com`). Custom domains on Cloudflare usually work cleanly without a VPN.

### Optional Security Token
To prevent anyone else from using your Worker:
- In Dashboard → your Worker → **Settings** → **Variables and Secrets** → add a Secret named `WORKER_TOKEN` with any random string (or run `npx wrangler secret put WORKER_TOKEN`).
- Paste the same token into Levyra's **Settings → Network → Cloudflare Worker Proxy → Token**.

## Connecting It in the App
1. Open **Levyra** on your phone.
2. Go to **Settings → Network**.
3. Under **Cloudflare Worker Proxy**, enable it, paste your Worker URL (e.g. `https://proxy.yourdomain.com`), and tap **Test Worker**.
4. Once it shows **Connected**, tap **Apply** — all supported APIs will route through your Worker automatically.
