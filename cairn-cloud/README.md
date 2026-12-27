# Cairn Cloud

The Cairn Client backend at **https://cairn-client.rexsystems.me**, running on Cloudflare Workers with a D1 database. It replaces the old self-hosted `cosmetics-server` with the same API, plus settings sync and a public page with live player counts.

## What it serves

| Path | What |
| --- | --- |
| `/` | Public page with players online now, total players, players today and the most online at once. Refreshes every 30 seconds. |
| `/v1/stats` | The same counts as JSON. |
| `/v1/auth/start`, `/v1/auth/finish` | Microsoft account sign-in through Mojang's `hasJoined` check. |
| `/v1/me`, `/v1/me/equipped`, `/v1/me/cape` | Profile, equipped cosmetics and custom cape upload (PNG checked and stripped of extra chunks). |
| `/v1/players`, `/v1/capes/{hash}.png`, `/v1/catalog` | Other players' cosmetics, cape images and the cape catalog. |
| `/v1/heartbeat` | Presence, used for the online counts. |
| `/v1/friends…`, `/v1/blocks/{uuid}`, `/v1/me/social`, `/v1/events` | Friends, requests, blocks, privacy and the event stream. |
| `/v1/sync` | Settings and waypoint sync: GET returns the saved files, PUT stores them (1 MB limit). |
| `/v1/admin/…` | Off unless an `ADMIN_TOKEN` secret of at least 32 characters is set. |

An hourly cron trims old presence rows, sessions, challenges and events.

## Develop

```sh
npm install
npm run build          # regenerates src/catalog.js from the mod's catalog.json
npx wrangler d1 execute cairn-client --local --file=schema.sql
npx wrangler dev --var DEV_INSECURE_AUTH:1
npm test               # unit tests, plus the live API test when wrangler dev runs on :8799
```

`DEV_INSECURE_AUTH=1` lets offline test accounts sign in. Never set it in production.

## Deploy

`wrangler.toml` holds the D1 binding, the cron and the custom domain. Run `npm run build` and then `npx wrangler deploy`. After a schema change, apply `schema.sql` to the remote database with `npx wrangler d1 execute cairn-client --remote --file=schema.sql`.

Custom capes wait for approval (`MODERATION=approval`). With no admin token set, approve one directly in D1 by setting its `status` to `approved`.
