import { bindings, defineConfig, exports } from "cf/config";

export default defineConfig({
	worker: {
		name: "levyra-mornye-proxy",
		compatibilityDate: "2026-01-01",
		entrypoint: "src/index.js",
		env: {
			UNISON_ROOMS: bindings.durableObject({
				/**
				 * cf migrate: `UNISON_ROOMS` binds to `UnisonRoom`, which this Worker exports. Use `exports.UnisonRoom` from `cloudflare:workers` (or `ctx.exports.UnisonRoom`) instead: it's typed, and in a Preview it stays inside the Preview. Then remove `UNISON_ROOMS` from `worker.env`.
				 * @see https://developers.cloudflare.com/workers/runtime-apis/context/#exports
				 */
				worker: "levyra-mornye-proxy",
				exportName: "UnisonRoom",
			}),
			STATS_SYNC: bindings.durableObject({
				/**
				 * cf migrate: `STATS_SYNC` binds to `StatsSyncVault`, which this Worker exports. Use `exports.StatsSyncVault` from `cloudflare:workers` (or `ctx.exports.StatsSyncVault`) instead: it's typed, and in a Preview it stays inside the Preview. Then remove `STATS_SYNC` from `worker.env`.
				 * @see https://developers.cloudflare.com/workers/runtime-apis/context/#exports
				 */
				worker: "levyra-mornye-proxy",
				exportName: "StatsSyncVault",
			}),
		},
		exports: {
			UnisonRoom: exports.durableObject({
				storage: "sqlite",
			}),
			StatsSyncVault: exports.durableObject({
				storage: "sqlite",
			}),
		},
	},
});
