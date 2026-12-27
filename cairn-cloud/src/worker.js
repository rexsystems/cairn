// Cairn Cloud: the Cairn Client backend on Cloudflare Workers + D1.
// Same API as cosmetics-server (Mojang-verified sign-in, capes, badges, friends, presence)
// plus /v1/sync for settings and waypoints, and a public page with the player count.
import CATALOG from "./catalog.js";
import PAGE from "./page.js";

const ONLINE_WINDOW = 90, TOKEN_TTL = 3600, CHALLENGE_TTL = 120, EVENT_TTL = 600, INBOX = 50;
const MAX_FRIENDS = 200, MAX_OUTGOING = 100, MAX_LOOKUP = 100, SYNC_LIMIT = 1 << 20, CAPE_LIMIT = 1 << 20;
const SESSION_SERVER = "https://sessionserver.mojang.com";

class ApiError extends Error { constructor(status, message) { super(message); this.status = status; } }
const now = () => Math.floor(Date.now() / 1000);
const json = (body, status = 200, extra = {}) => new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json; charset=utf-8", ...extra } });
const cached = (body, seconds) => json(body, 200, { "cache-control": `public, max-age=${seconds}` });
const validName = n => typeof n === "string" && /^[A-Za-z0-9_]{1,16}$/.test(n);
const normalizeUuid = raw => { if (typeof raw !== "string") return null; const s = raw.trim().replace(/-/g, "").toLowerCase(); return /^[0-9a-f]{32}$/.test(s) ? s : null; };
const hex = bytes => [...new Uint8Array(bytes)].map(b => b.toString(16).padStart(2, "0")).join("");
const sha256 = async data => hex(await crypto.subtle.digest("SHA-256", typeof data === "string" ? new TextEncoder().encode(data) : data));
const randomHex = n => hex(crypto.getRandomValues(new Uint8Array(n)));
const randomToken = () => btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(32)))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const roleAllows = (required, role) => !required || (required === "staff" ? role === "staff" || role === "admin" : required === role);
const capeAllowed = (id, role) => CATALOG.capes.find(c => c.id === id && roleAllows(c.role, role));
const badgeAllowed = (id, role) => id === "none" || CATALOG.badges.some(b => b.id === id && roleAllows(b.role, role));

async function body(request, limit = 16384) {
    const text = await request.text();
    if (text.length > limit) throw new ApiError(413, "Request body too large.");
    if (!text.trim()) return {};
    try { return JSON.parse(text); } catch { throw new ApiError(400, "Body must be JSON."); }
}
function moderation(env) { return env.MODERATION === "instant" ? "instant" : "approval"; }
const capePublic = (env, status) => status === "approved" || (status === "pending" && moderation(env) === "instant");

async function stat(db, key) { const row = await db.prepare("SELECT value FROM stats WHERE key = ?").bind(key).first(); return row ? row.value : 0; }
const setStat = (db, key, value) => db.prepare("INSERT INTO stats (key, value) VALUES (?1, ?2) ON CONFLICT(key) DO UPDATE SET value = excluded.value").bind(key, value);
async function online(db) { return (await db.prepare("SELECT COUNT(*) AS n FROM presence WHERE at > ?").bind(now() - ONLINE_WINDOW).first()).n; }

async function session(env, request) {
    const header = request.headers.get("authorization") || "";
    const token = header.startsWith("Bearer ") ? header.slice(7).trim() : null;
    if (!token) throw new ApiError(401, "Sign in first.");
    const user = await env.DB.prepare("SELECT u.* FROM sessions s JOIN users u ON u.uuid = s.uuid WHERE s.token_hash = ? AND s.expires > ?").bind(await sha256(token), now()).first();
    if (!user) throw new ApiError(401, "Session expired. Sign in again.");
    if (user.role === "banned") throw new ApiError(403, "This account is banned from cosmetics.");
    return user;
}
async function requireAdmin(env, request) {
    const header = request.headers.get("authorization") || "";
    const token = header.startsWith("Bearer ") ? header.slice(7) : "";
    if (!env.ADMIN_TOKEN || env.ADMIN_TOKEN.length < 32) throw new ApiError(404, "Not found.");
    const a = new TextEncoder().encode(await sha256(token)), b = new TextEncoder().encode(await sha256(env.ADMIN_TOKEN));
    let diff = 0; for (let i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
    if (diff) throw new ApiError(401, "Admin token required.");
}

// ---------- sign-in ----------
async function authStart(env, request) {
    const { name } = await body(request);
    if (!validName(name)) throw new ApiError(400, "Invalid player name.");
    const serverId = randomHex(20);
    await env.DB.prepare("INSERT INTO challenges (server_id, name, created) VALUES (?1, ?2, ?3)").bind(serverId, name, now()).run();
    return json({ serverId });
}
async function authFinish(env, request) {
    const { name, serverId } = await body(request);
    const invalid = new ApiError(401, "Sign-in could not be verified.");
    if (typeof serverId !== "string" || !validName(name)) throw invalid;
    // One use per challenge, whatever the outcome, so a captured serverId cannot be replayed.
    const challenge = await env.DB.prepare("DELETE FROM challenges WHERE server_id = ? RETURNING name, created").bind(serverId).first();
    if (!challenge || challenge.name !== name || challenge.created < now() - CHALLENGE_TTL) throw invalid;
    let joined;
    if (env.DEV_INSECURE_AUTH === "1") joined = { id: await offlineUuid(name), name }; // local tests only, never set in production
    else {
    let response;
    try {
        response = await fetch(`${SESSION_SERVER}/session/minecraft/hasJoined?username=${encodeURIComponent(name)}&serverId=${encodeURIComponent(serverId)}`, { headers: { "user-agent": "cairn-cloud" } });
    } catch { throw new ApiError(502, "Mojang could not be reached, try again."); }
    if (response.status !== 200) throw invalid;
    try { joined = await response.json(); } catch { throw invalid; }
    }
    const uuid = normalizeUuid(joined.id);
    if (!uuid || !validName(joined.name) || joined.name.toLowerCase() !== name.toLowerCase()) throw invalid;
    const existing = await env.DB.prepare("SELECT role FROM users WHERE uuid = ?").bind(uuid).first();
    if (existing && existing.role === "banned") throw new ApiError(403, "This account is banned from cosmetics.");
    const token = randomToken(), t = now();
    await env.DB.batch([
        env.DB.prepare("INSERT INTO users (uuid, name, first_seen, last_seen) VALUES (?1, ?2, ?3, ?3) ON CONFLICT(uuid) DO UPDATE SET name = excluded.name, last_seen = excluded.last_seen").bind(uuid, joined.name, t),
        env.DB.prepare("INSERT INTO sessions (token_hash, uuid, expires) VALUES (?1, ?2, ?3)").bind(await sha256(token), uuid, t + TOKEN_TTL),
    ]);
    const role = existing ? existing.role : "player";
    return json({ token, expiresIn: TOKEN_TTL, uuid, name: joined.name, role });
}

// The UUID an offline-mode server gives a name (MD5 v3), for the local dev bypass only.
async function offlineUuid(name) {
    const { createHash } = await import("node:crypto");
    const hash = createHash("md5").update("OfflinePlayer:" + name).digest();
    hash[6] = (hash[6] & 0x0f) | 0x30; hash[8] = (hash[8] & 0x3f) | 0x80;
    return hash.toString("hex");
}

// ---------- cosmetics ----------
const customJson = (env, c) => c && { hash: c.hash, status: c.status, visible: capePublic(env, c.status), frames: c.frames, frameMs: c.frame_ms, url: `/v1/capes/${c.hash}.png` };
const capeRow = (env, hash) => env.DB.prepare("SELECT hash, owner, status, frames, frame_ms, width, height, created FROM capes WHERE hash = ?").bind(hash).first();
async function me(env, request) {
    const user = await session(env, request);
    const custom = user.custom_cape ? customJson(env, await capeRow(env, user.custom_cape)) : null;
    const cape = user.cape && (user.cape === "custom" || capeAllowed(user.cape, user.role)) ? user.cape : null;
    const badge = user.badge && badgeAllowed(user.badge, user.role) ? user.badge : null;
    return json({
        uuid: user.uuid, name: user.name, role: user.role,
        equipped: { cape, badge }, customCape: custom || null,
        unlocked: { capes: CATALOG.capes.filter(c => roleAllows(c.role, user.role)).map(c => c.id), badges: CATALOG.badges.filter(b => roleAllows(b.role, user.role)).map(b => b.id) },
        moderation: moderation(env),
    });
}
async function setEquipped(env, request) {
    const user = await session(env, request);
    const { cape = null, badge = null } = await body(request);
    if (cape !== null) {
        let ok;
        if (cape === "custom") { const c = user.custom_cape && await capeRow(env, user.custom_cape); ok = !!c && c.status !== "rejected"; }
        else ok = typeof cape === "string" && !!capeAllowed(cape, user.role);
        if (!ok) throw new ApiError(400, "That cape is not available to you.");
    }
    if (badge !== null && (typeof badge !== "string" || !badgeAllowed(badge, user.role))) throw new ApiError(400, "That badge is not available to you.");
    await env.DB.prepare("UPDATE users SET cape = ?2, badge = ?3 WHERE uuid = ?1").bind(user.uuid, cape, badge).run();
    return json({ cape, badge });
}
async function players(env, url) {
    const raw = (url.searchParams.get("uuids") || "").split(",").filter(s => s.trim());
    const uuids = [...new Set(raw.map(r => { const u = normalizeUuid(r); if (!u) throw new ApiError(400, "Invalid UUID in the list."); return u; }))];
    if (uuids.length > MAX_LOOKUP) throw new ApiError(400, `Look up at most ${MAX_LOOKUP} players per request.`);
    const out = {};
    if (uuids.length) {
        const rows = await env.DB.prepare(`SELECT u.uuid, u.name, u.role, u.cape, u.badge, c.hash, c.status, c.frames, c.frame_ms FROM users u LEFT JOIN capes c ON c.hash = u.custom_cape WHERE u.uuid IN (${uuids.map(() => "?").join(",")})`).bind(...uuids).all();
        for (const u of rows.results) {
            if (u.role === "banned" || !u.name) continue;
            let cape = null;
            if (u.cape === "custom") { if (u.hash && capePublic(env, u.status)) cape = { id: "custom", url: `/v1/capes/${u.hash}.png`, frames: u.frames, frameMs: u.frame_ms }; }
            else if (u.cape) { const c = capeAllowed(u.cape, u.role); if (c) cape = { id: c.id, frames: c.frames, frameMs: c.frameMs }; }
            out[u.uuid] = { name: u.name, role: u.role, badge: u.badge && badgeAllowed(u.badge, u.role) ? u.badge : "classic", cape };
        }
    }
    return cached({ players: out }, 60);
}
async function capeImage(env, file) {
    const hash = /^([0-9a-f]{64})\.png$/.exec(file)?.[1];
    const row = hash && await env.DB.prepare("SELECT status, png FROM capes WHERE hash = ?").bind(hash).first();
    if (!row || !capePublic(env, row.status)) throw new ApiError(404, "No such cape.");
    return new Response(new Uint8Array(row.png), { headers: { "content-type": "image/png", "cache-control": "public, max-age=86400, immutable" } });
}

// PNG check without a decoder: valid chunks and CRCs, RGBA-friendly header, ancillary chunks
// (text, EXIF, timestamps) dropped, so no original metadata is stored. The client draws it.
const CRC = (() => { const t = new Uint32Array(256); for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; t[n] = c >>> 0; } return t; })();
const crc32 = bytes => { let c = 0xffffffff; for (const b of bytes) c = CRC[(c ^ b) & 255] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0; };
function cleanPng(data, frameMsRaw) {
    const sig = [137, 80, 78, 71, 13, 10, 26, 10];
    if (data.length < 33 || sig.some((b, i) => data[i] !== b)) throw new ApiError(422, "Capes must be PNG images.");
    const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
    const keep = [new Uint8Array(sig)];
    let offset = 8, width = 0, height = 0, sawEnd = false, idat = 0;
    while (offset + 12 <= data.length) {
        const length = view.getUint32(offset), type = String.fromCharCode(...data.subarray(offset + 4, offset + 8));
        if (offset + 12 + length > data.length) throw new ApiError(422, "The PNG is cut short.");
        const chunk = data.subarray(offset, offset + 12 + length);
        if (crc32(data.subarray(offset + 4, offset + 8 + length)) !== view.getUint32(offset + 8 + length)) throw new ApiError(422, "The PNG is damaged.");
        if (type === "IHDR") {
            width = view.getUint32(offset + 8); height = view.getUint32(offset + 12);
            const depth = data[offset + 16], color = data[offset + 17], interlace = data[offset + 20];
            if (depth !== 8 || ![2, 3, 6].includes(color) || interlace !== 0) throw new ApiError(422, "Use an 8-bit RGB or RGBA PNG without interlacing.");
        }
        if (["IHDR", "PLTE", "tRNS", "IDAT", "IEND"].includes(type)) keep.push(chunk);
        if (type === "IDAT") idat += length;
        if (type === "IEND") { sawEnd = true; break; }
        offset += 12 + length;
    }
    if (!sawEnd || !idat || !width) throw new ApiError(422, "The PNG is incomplete.");
    if (width % 64 || width < 64 || width > 1024) throw new ApiError(422, "Cape width must be a multiple of 64, up to 1024.");
    const frameH = width / 2;
    if (height % frameH) throw new ApiError(422, "Each frame must be width by width/2.");
    const frames = height / frameH;
    if (frames > 32 || width * height > 4_000_000) throw new ApiError(422, "At most 32 frames and 4 megapixels.");
    const frameMs = frames > 1 ? Math.min(1000, Math.max(50, Number(frameMsRaw) || 100)) : 0;
    const out = new Uint8Array(keep.reduce((n, c) => n + c.length, 0));
    let at = 0; for (const c of keep) { out.set(c, at); at += c.length; }
    return { png: out, width, height, frames, frameMs };
}
async function uploadCape(env, request, url) {
    const user = await session(env, request);
    const data = new Uint8Array(await request.arrayBuffer());
    if (data.length > CAPE_LIMIT) throw new ApiError(413, "Capes are limited to 1 MiB.");
    const parsed = cleanPng(data, url.searchParams.get("frameMs"));
    const hash = await sha256(parsed.png), t = now();
    const status = moderation(env) === "instant" ? "approved" : "pending";
    const existing = await capeRow(env, hash);
    if (existing) {
        if (existing.status === "rejected") throw new ApiError(422, "This cape was rejected by a moderator.");
        if (existing.status === "pending" && status === "approved") await env.DB.prepare("UPDATE capes SET status = 'approved', reviewed_at = ?2 WHERE hash = ?1").bind(hash, t).run();
    } else {
        await env.DB.prepare("INSERT INTO capes (hash, owner, status, frames, frame_ms, width, height, created, png) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)")
            .bind(hash, user.uuid, status, parsed.frames, parsed.frameMs, parsed.width, parsed.height, t, parsed.png).run();
    }
    // Replacing a cape withdraws the old pending one so the review queue cannot be flooded.
    await env.DB.batch([
        env.DB.prepare("DELETE FROM capes WHERE owner = ?1 AND status = 'pending' AND hash != ?2").bind(user.uuid, hash),
        env.DB.prepare("UPDATE users SET custom_cape = ?2, cape = 'custom' WHERE uuid = ?1").bind(user.uuid, hash),
    ]);
    return json(customJson(env, await capeRow(env, hash)));
}
async function deleteCape(env, request) {
    const user = await session(env, request);
    await env.DB.prepare("UPDATE users SET custom_cape = NULL, cape = CASE WHEN cape = 'custom' THEN NULL ELSE cape END WHERE uuid = ?1").bind(user.uuid).run();
    return new Response(null, { status: 204 });
}
async function stats(env) {
    const on = await online(env.DB);
    const total = (await env.DB.prepare("SELECT COUNT(*) AS n FROM users WHERE name != ''").first()).n;
    const day = (await env.DB.prepare("SELECT COUNT(*) AS n FROM users WHERE last_seen > ?").bind(now() - 86400).first()).n;
    return cached({ online: on, peak: Math.max(on, await stat(env.DB, "peak_online")), peakAt: await stat(env.DB, "peak_at"), total, today: day }, 30);
}

// ---------- friends and presence ----------
const DEFAULT_SETTINGS = { share: "full", appear_offline: 0, requests: "everyone", dnd: 0 };
const settingsJson = s => ({ share: s.share, appearOffline: !!s.appear_offline, requests: s.requests, dnd: !!s.dnd });
async function socialSettings(env, uuid) { return (await env.DB.prepare("SELECT share, appear_offline, requests, dnd FROM social_settings WHERE uuid = ?").bind(uuid).first()) || { ...DEFAULT_SETTINGS }; }
const person = (uuid, name) => ({ uuid, name });
function push(env, to, from, event) {
    return [
        env.DB.prepare("INSERT INTO social_events (recipient, sender, created, body) VALUES (?1, ?2, ?3, ?4)").bind(to, from, now(), JSON.stringify(event)),
        env.DB.prepare("DELETE FROM social_events WHERE recipient = ?1 AND id NOT IN (SELECT id FROM social_events WHERE recipient = ?1 ORDER BY id DESC LIMIT ?2)").bind(to, INBOX),
    ];
}
const purge = (env, a, b) => env.DB.prepare("DELETE FROM social_events WHERE (recipient = ?1 AND sender = ?2) OR (recipient = ?2 AND sender = ?1)").bind(a, b);
async function friendIds(env, uuid) { return (await env.DB.prepare("SELECT friend FROM friends WHERE owner = ?").bind(uuid).all()).results.map(r => r.friend); }
function view(presence, s) {
    if (!presence || presence.at <= now() - ONLINE_WINDOW || s.appear_offline) return ["offline", null];
    const a = presence.activity ? JSON.parse(presence.activity) : null;
    const activity = !a ? null : s.share === "full" ? { version: a.version, mode: a.mode, server: a.server ?? null } : s.share === "game" ? { version: a.version, mode: a.mode, server: null } : null;
    return [s.dnd ? "dnd" : "online", activity];
}
function parseActivity(raw) {
    const a = raw && raw.activity;
    if (!a) return null;
    const version = String(a.version || "").trim(), mode = String(a.mode || "");
    if (!/^[A-Za-z0-9.\-_+ ]{1,32}$/.test(version)) throw new ApiError(400, "Invalid game version.");
    if (!["menu", "singleplayer", "multiplayer"].includes(mode)) throw new ApiError(400, "mode must be menu, singleplayer or multiplayer.");
    let server = typeof a.server === "string" ? a.server.trim() : "";
    if (mode !== "multiplayer" || !server) server = null;
    else if (!/^[A-Za-z0-9.\-_:\[\]]{1,255}$/.test(server)) throw new ApiError(400, "Invalid server address.");
    else server = server.toLowerCase();
    return { version, mode, server };
}
async function heartbeat(env, request) {
    const user = await session(env, request);
    const activity = parseActivity(await body(request, 4096));
    const s = await socialSettings(env, user.uuid);
    const previous = await env.DB.prepare("SELECT at, activity FROM presence WHERE uuid = ?").bind(user.uuid).first();
    const t = now();
    const ops = [
        env.DB.prepare("INSERT INTO presence (uuid, at, activity) VALUES (?1, ?2, ?3) ON CONFLICT(uuid) DO UPDATE SET at = excluded.at, activity = excluded.activity").bind(user.uuid, t, activity ? JSON.stringify(activity) : null),
        env.DB.prepare("UPDATE users SET last_seen = ?2 WHERE uuid = ?1").bind(user.uuid, t),
    ];
    if (!s.appear_offline) {
        const was = view(previous, s)[0] !== "offline";
        const oldServer = previous && previous.at > t - ONLINE_WINDOW && previous.activity ? JSON.parse(previous.activity).server : null;
        const joined = s.share === "full" && activity && activity.server && activity.server !== oldServer;
        if (!was || joined) for (const friend of await friendIds(env, user.uuid)) {
            if (!was) ops.push(...push(env, friend, user.uuid, { type: "online", from: person(user.uuid, user.name), dnd: !!s.dnd }));
            if (joined) ops.push(...push(env, friend, user.uuid, { type: "server", from: person(user.uuid, user.name), server: activity.server, version: activity.version }));
        }
    }
    await env.DB.batch(ops);
    const on = await online(env.DB);
    if (on > await stat(env.DB, "peak_online")) await env.DB.batch([setStat(env.DB, "peak_online", on), setStat(env.DB, "peak_at", t)]);
    return json({ online: on, next: 60 });
}
async function people(env, sql, uuid) { return (await env.DB.prepare(sql).bind(uuid).all()).results.map(r => ({ uuid: r.uuid, name: r.name, at: r.at })); }
async function friendsList(env, request) {
    const user = await session(env, request);
    const rows = (await env.DB.prepare(`SELECT f.friend AS uuid, u.name, f.since, p.at, p.activity, s.share, s.appear_offline, s.requests, s.dnd
        FROM friends f JOIN users u ON u.uuid = f.friend LEFT JOIN presence p ON p.uuid = f.friend LEFT JOIN social_settings s ON s.uuid = f.friend
        WHERE f.owner = ? AND u.role != 'banned' ORDER BY u.name COLLATE NOCASE`).bind(user.uuid).all()).results;
    const friends = rows.map(r => {
        const [status, activity] = view(r.at ? { at: r.at, activity: r.activity } : null, r.share ? r : DEFAULT_SETTINGS);
        return { uuid: r.uuid, name: r.name, since: r.since, status, activity };
    });
    return json({
        friends,
        incoming: await people(env, "SELECT r.sender AS uuid, u.name, r.created AS at FROM friend_requests r JOIN users u ON u.uuid = r.sender WHERE r.target = ? ORDER BY r.created", user.uuid),
        outgoing: await people(env, "SELECT r.target AS uuid, u.name, r.created AS at FROM friend_requests r JOIN users u ON u.uuid = r.target WHERE r.sender = ? ORDER BY r.created", user.uuid),
        blocked: await people(env, "SELECT b.blocked AS uuid, COALESCE(u.name, '') AS name, b.created AS at FROM blocks b LEFT JOIN users u ON u.uuid = b.blocked WHERE b.owner = ? ORDER BY b.created", user.uuid),
        settings: settingsJson(await socialSettings(env, user.uuid)),
    });
}
const exists = async (env, sql, a, b) => !!(await env.DB.prepare(sql).bind(a, b).first());
async function resolve(env, target) {
    target = String(target || "").trim();
    let found;
    const uuid = normalizeUuid(target);
    if (uuid) found = await env.DB.prepare("SELECT uuid, name FROM users WHERE uuid = ? AND name != '' AND role != 'banned'").bind(uuid).first();
    else if (validName(target)) found = await env.DB.prepare("SELECT uuid, name FROM users WHERE name = ? COLLATE NOCASE AND role != 'banned' ORDER BY last_seen DESC LIMIT 1").bind(target).first();
    else throw new ApiError(400, "Enter a Minecraft name or UUID.");
    if (!found) throw new ApiError(404, "No Cairn Client player with that name has signed in yet.");
    return found;
}
async function acceptFrom(env, me, myName, sender) {
    const count = async u => (await env.DB.prepare("SELECT COUNT(*) AS n FROM friends WHERE owner = ?").bind(u).first()).n;
    if (await count(me) >= MAX_FRIENDS || await count(sender) >= MAX_FRIENDS) throw new ApiError(409, `Friend lists are limited to ${MAX_FRIENDS} players.`);
    const t = now();
    await env.DB.batch([
        env.DB.prepare("DELETE FROM friend_requests WHERE (sender = ?1 AND target = ?2) OR (sender = ?2 AND target = ?1)").bind(me, sender),
        env.DB.prepare("INSERT OR IGNORE INTO friends (owner, friend, since) VALUES (?1, ?2, ?3), (?2, ?1, ?3)").bind(me, sender, t),
        ...push(env, sender, me, { type: "accepted", from: person(me, myName) }),
    ]);
}
async function sendRequest(env, request) {
    const user = await session(env, request);
    const { target: raw } = await body(request);
    const target = await resolve(env, raw);
    if (target.uuid === user.uuid) throw new ApiError(400, "You can't add yourself.");
    if (await exists(env, "SELECT 1 FROM blocks WHERE owner = ?1 AND blocked = ?2", user.uuid, target.uuid)) throw new ApiError(409, "Unblock this player first.");
    if (await exists(env, "SELECT 1 FROM blocks WHERE owner = ?1 AND blocked = ?2", target.uuid, user.uuid)) return json({ status: "sent", uuid: target.uuid, name: target.name });
    if (await exists(env, "SELECT 1 FROM friends WHERE owner = ?1 AND friend = ?2", user.uuid, target.uuid)) throw new ApiError(409, "You are already friends.");
    if (await exists(env, "SELECT 1 FROM friend_requests WHERE sender = ?1 AND target = ?2", target.uuid, user.uuid)) {
        await acceptFrom(env, user.uuid, user.name, target.uuid);
        return json({ status: "accepted", uuid: target.uuid, name: target.name });
    }
    if ((await socialSettings(env, target.uuid)).requests === "none") throw new ApiError(403, "This player isn't accepting friend requests.");
    if ((await env.DB.prepare("SELECT COUNT(*) AS n FROM friend_requests WHERE sender = ?").bind(user.uuid).first()).n >= MAX_OUTGOING) throw new ApiError(429, "Too many pending requests. Cancel some first.");
    const added = await env.DB.prepare("INSERT OR IGNORE INTO friend_requests (sender, target, created) VALUES (?1, ?2, ?3)").bind(user.uuid, target.uuid, now()).run();
    if (added.meta.changes > 0) await env.DB.batch(push(env, target.uuid, user.uuid, { type: "request", from: person(user.uuid, user.name) }));
    return json({ status: "sent", uuid: target.uuid, name: target.name });
}
async function answerRequest(env, request, otherRaw, action) {
    const user = await session(env, request);
    const other = normalizeUuid(otherRaw);
    if (!other) throw new ApiError(400, "Invalid UUID.");
    if (!["accept", "decline", "cancel"].includes(action)) throw new ApiError(404, "Unknown action.");
    const [sender, target] = action === "cancel" ? [user.uuid, other] : [other, user.uuid];
    if (!await exists(env, "SELECT 1 FROM friend_requests WHERE sender = ?1 AND target = ?2", sender, target)) throw new ApiError(404, "No such friend request.");
    if (action === "accept") await acceptFrom(env, user.uuid, user.name, other);
    else await env.DB.batch([env.DB.prepare("DELETE FROM friend_requests WHERE sender = ?1 AND target = ?2").bind(sender, target), purge(env, sender, target)]);
    return json({ ok: true });
}
const unfriend = (env, a, b) => env.DB.prepare("DELETE FROM friends WHERE (owner = ?1 AND friend = ?2) OR (owner = ?2 AND friend = ?1)").bind(a, b);
async function removeFriend(env, request, otherRaw) {
    const user = await session(env, request);
    const other = normalizeUuid(otherRaw);
    if (!other) throw new ApiError(400, "Invalid UUID.");
    await env.DB.batch([unfriend(env, user.uuid, other), purge(env, user.uuid, other)]);
    return new Response(null, { status: 204 });
}
async function block(env, request, otherRaw, on) {
    const user = await session(env, request);
    const other = normalizeUuid(otherRaw);
    if (!other) throw new ApiError(400, "Invalid UUID.");
    if (!on) { await env.DB.prepare("DELETE FROM blocks WHERE owner = ?1 AND blocked = ?2").bind(user.uuid, other).run(); return new Response(null, { status: 204 }); }
    if (other === user.uuid) throw new ApiError(400, "You can't block yourself.");
    if ((await env.DB.prepare("SELECT COUNT(*) AS n FROM blocks WHERE owner = ?").bind(user.uuid).first()).n >= 1000) throw new ApiError(409, "Your block list is full.");
    await env.DB.batch([
        unfriend(env, user.uuid, other),
        env.DB.prepare("DELETE FROM friend_requests WHERE (sender = ?1 AND target = ?2) OR (sender = ?2 AND target = ?1)").bind(user.uuid, other),
        env.DB.prepare("INSERT OR IGNORE INTO blocks (owner, blocked, created) VALUES (?1, ?2, ?3)").bind(user.uuid, other, now()),
        purge(env, user.uuid, other),
    ]);
    return new Response(null, { status: 204 });
}
async function putSocial(env, request) {
    const user = await session(env, request);
    const b = await body(request);
    for (const key of Object.keys(b)) if (!["share", "appearOffline", "requests", "dnd"].includes(key)) throw new ApiError(400, `Unknown field ${key}.`);
    if (b.share !== undefined && !["full", "game", "status"].includes(b.share)) throw new ApiError(400, "share must be full, game or status.");
    if (b.requests !== undefined && !["everyone", "none"].includes(b.requests)) throw new ApiError(400, "requests must be everyone or none.");
    const old = await socialSettings(env, user.uuid);
    const next = { share: b.share ?? old.share, appear_offline: b.appearOffline === undefined ? old.appear_offline : b.appearOffline ? 1 : 0, requests: b.requests ?? old.requests, dnd: b.dnd === undefined ? old.dnd : b.dnd ? 1 : 0 };
    const ops = [env.DB.prepare(`INSERT INTO social_settings (uuid, share, appear_offline, requests, dnd) VALUES (?1, ?2, ?3, ?4, ?5)
        ON CONFLICT(uuid) DO UPDATE SET share = excluded.share, appear_offline = excluded.appear_offline, requests = excluded.requests, dnd = excluded.dnd`).bind(user.uuid, next.share, next.appear_offline, next.requests, next.dnd)];
    if (old.share !== next.share || !!old.appear_offline !== !!next.appear_offline)
        ops.push(env.DB.prepare("DELETE FROM social_events WHERE sender = ?1 AND json_extract(body, '$.type') IN ('online', 'server', 'presence')").bind(user.uuid));
    if (JSON.stringify(settingsJson(old)) !== JSON.stringify(settingsJson(next))) ops.push(...push(env, user.uuid, user.uuid, { type: "settings", settings: settingsJson(next) }));
    const presence = await env.DB.prepare("SELECT at, activity FROM presence WHERE uuid = ?").bind(user.uuid).first();
    const was = view(presence, old)[0] !== "offline", is = view(presence, next)[0] !== "offline";
    const event = !was && is ? { type: "online", from: person(user.uuid, user.name), dnd: !!next.dnd }
        : was && (!is || old.share !== next.share || !!old.dnd !== !!next.dnd) ? { type: "presence", from: person(user.uuid, user.name) } : null;
    if (event) for (const friend of await friendIds(env, user.uuid)) ops.push(...push(env, friend, user.uuid, event));
    await env.DB.batch(ops);
    return json(settingsJson(next));
}
async function newer(env, uuid, after) {
    const latest = (await env.DB.prepare("SELECT COALESCE((SELECT seq FROM sqlite_sequence WHERE name = 'social_events'), 0) AS n").first()).n;
    const rows = (await env.DB.prepare("SELECT id, body FROM social_events WHERE recipient = ?1 AND id > ?2 AND created > ?3 ORDER BY id").bind(uuid, after, now() - EVENT_TTL).all()).results;
    return { events: rows.map(r => ({ ...JSON.parse(r.body), id: r.id })), latest };
}
async function events(env, request, url) {
    const user = await session(env, request);
    const wait = Math.min(15, Math.max(0, Number(url.searchParams.get("wait")) || 0));
    const afterRaw = url.searchParams.get("after");
    if (afterRaw === null) return json({ events: [], cursor: (await newer(env, user.uuid, Number.MAX_SAFE_INTEGER)).latest });
    const after = Math.max(0, Number(afterRaw) || 0), deadline = Date.now() + wait * 1000;
    for (;;) {
        const { events: list, latest } = await newer(env, user.uuid, after);
        if (list.length || after > latest || Date.now() >= deadline) return json({ events: list, cursor: latest });
        await new Promise(r => setTimeout(r, 2000));
    }
}

// ---------- settings and waypoint sync ----------
async function getSync(env, request) {
    const user = await session(env, request);
    const row = await env.DB.prepare("SELECT updated, body FROM sync WHERE uuid = ?").bind(user.uuid).first();
    if (!row) throw new ApiError(404, "Nothing synced yet.");
    return new Response(`{"updated":${row.updated},"files":${row.body}}`, { headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" } });
}
async function putSync(env, request) {
    const user = await session(env, request);
    const text = await request.text();
    if (text.length > SYNC_LIMIT) throw new ApiError(413, "Sync data is limited to 1 MB.");
    let parsed; try { parsed = JSON.parse(text); } catch { throw new ApiError(400, "Body must be JSON."); }
    const files = parsed && parsed.files;
    if (!files || typeof files !== "object" || Array.isArray(files)) throw new ApiError(400, "files must be an object.");
    const names = Object.keys(files);
    if (names.length > 200) throw new ApiError(400, "At most 200 files.");
    for (const name of names) {
        if (!/^[A-Za-z0-9._\/ -]{1,200}$/.test(name) || name.includes("..") || name.startsWith("/")) throw new ApiError(400, `Bad file name ${name}.`);
        if (typeof files[name] !== "string") throw new ApiError(400, `${name} must be text.`);
    }
    const serialized = JSON.stringify(files), updated = Date.now();
    await env.DB.prepare("INSERT INTO sync (uuid, updated, size, body) VALUES (?1, ?2, ?3, ?4) ON CONFLICT(uuid) DO UPDATE SET updated = excluded.updated, size = excluded.size, body = excluded.body")
        .bind(user.uuid, updated, serialized.length, serialized).run();
    return json({ updated, files: names.length });
}

// ---------- admin ----------
async function admin(env, request, parts) {
    await requireAdmin(env, request);
    if (parts[0] === "capes" && parts.length === 1 && request.method === "GET") {
        const status = new URL(request.url).searchParams.get("status") || "pending";
        if (!["pending", "approved", "rejected"].includes(status)) throw new ApiError(400, "status must be pending, approved or rejected.");
        return json({ capes: (await env.DB.prepare("SELECT hash, owner, status, frames, frame_ms AS frameMs, width, height, created FROM capes WHERE status = ? ORDER BY created DESC LIMIT 200").bind(status).all()).results });
    }
    if (parts[0] === "capes" && parts[2] === "image" && request.method === "GET") {
        const row = await env.DB.prepare("SELECT png FROM capes WHERE hash = ?").bind(parts[1]).first();
        if (!row) throw new ApiError(404, "No such cape.");
        return new Response(new Uint8Array(row.png), { headers: { "content-type": "image/png", "cache-control": "no-store" } });
    }
    if (parts[0] === "capes" && parts.length === 3 && request.method === "POST") {
        const status = { approve: "approved", reject: "rejected" }[parts[2]];
        if (!status) throw new ApiError(404, "Unknown action.");
        const done = await env.DB.prepare("UPDATE capes SET status = ?2, reviewed_at = ?3 WHERE hash = ?1").bind(parts[1], status, now()).run();
        if (!done.meta.changes) throw new ApiError(404, "No such cape.");
        return json({ hash: parts[1], status });
    }
    if ((parts[0] === "users" || parts[0] === "players") && parts[2] === "role" && request.method === "PUT") {
        const { role } = await body(request);
        if (!["player", "staff", "admin", "banned"].includes(role)) throw new ApiError(400, "role must be player, staff, admin or banned.");
        const where = parts[0] === "users" ? "uuid = ?2" : "name = ?2 COLLATE NOCASE";
        const key = parts[0] === "users" ? normalizeUuid(parts[1]) : parts[1];
        const done = await env.DB.prepare(`UPDATE users SET role = ?1 WHERE ${where}`).bind(role, key).run();
        if (!done.meta.changes) throw new ApiError(404, "That player has not signed in yet.");
        if (role === "banned") await env.DB.prepare(`DELETE FROM sessions WHERE uuid IN (SELECT uuid FROM users WHERE ${where.replace("?2", "?1")})`).bind(key).run();
        return json({ player: parts[1], role });
    }
    if (parts[0] === "users" && parts.length === 2 && request.method === "GET") {
        const user = await env.DB.prepare("SELECT uuid, name, role, cape, badge, custom_cape AS customCape FROM users WHERE uuid = ?").bind(normalizeUuid(parts[1])).first();
        if (!user) throw new ApiError(404, "No such player.");
        return json(user);
    }
    throw new ApiError(404, "Not found.");
}

// ---------- routing ----------
const SECURITY = { "x-content-type-options": "nosniff", "referrer-policy": "no-referrer" };
async function route(request, env, url) {
    const path = url.pathname, method = request.method;
    if (path === "/" && method === "GET") return new Response(PAGE, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "public, max-age=300", "content-security-policy": "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; img-src 'self' data:" } });
    if (path === "/healthz") return new Response("ok");
    if (path === "/v1/catalog") return cached(CATALOG, 3600);
    if (path === "/v1/stats") return stats(env);
    if (path === "/v1/auth/start" && method === "POST") return authStart(env, request);
    if (path === "/v1/auth/finish" && method === "POST") return authFinish(env, request);
    if (path === "/v1/me" && method === "GET") return me(env, request);
    if (path === "/v1/me/equipped" && method === "PUT") return setEquipped(env, request);
    if (path === "/v1/me/cape" && method === "POST") return uploadCape(env, request, url);
    if (path === "/v1/me/cape" && method === "DELETE") return deleteCape(env, request);
    if (path === "/v1/heartbeat" && method === "POST") return heartbeat(env, request);
    if (path === "/v1/players" && method === "GET") return players(env, url);
    if (path === "/v1/sync" && method === "GET") return getSync(env, request);
    if (path === "/v1/sync" && method === "PUT") return putSync(env, request);
    if (path === "/v1/friends" && method === "GET") return friendsList(env, request);
    if (path === "/v1/friends/requests" && method === "POST") return sendRequest(env, request);
    if (path === "/v1/me/social" && method === "GET") return json(settingsJson(await socialSettings(env, (await session(env, request)).uuid)));
    if (path === "/v1/me/social" && method === "PUT") return putSocial(env, request);
    if (path === "/v1/events" && method === "GET") return events(env, request, url);
    let m;
    if ((m = /^\/v1\/friends\/requests\/([^/]+)\/([a-z]+)$/.exec(path)) && method === "POST") return answerRequest(env, request, m[1], m[2]);
    if ((m = /^\/v1\/friends\/([^/]+)$/.exec(path)) && method === "DELETE") return removeFriend(env, request, m[1]);
    if ((m = /^\/v1\/blocks\/([^/]+)$/.exec(path)) && (method === "PUT" || method === "DELETE")) return block(env, request, m[1], method === "PUT");
    if ((m = /^\/v1\/capes\/([^/]+)$/.exec(path)) && method === "GET") return capeImage(env, m[1]);
    if (path.startsWith("/v1/admin/")) return admin(env, request, path.slice(10).split("/").filter(Boolean));
    throw new ApiError(404, "Not found.");
}
export default {
    async fetch(request, env) {
        const url = new URL(request.url);
        let response;
        try { response = await route(request, env, url); }
        catch (error) {
            if (error instanceof ApiError) response = json({ error: error.message }, error.status);
            else { console.error(error); response = json({ error: "Internal error." }, 500); }
        }
        const headers = new Headers(response.headers);
        for (const [k, v] of Object.entries(SECURITY)) headers.set(k, v);
        return new Response(response.body, { status: response.status, headers });
    },
    // Hourly cleanup, the same sweep the self-hosted server runs.
    async scheduled(_, env) {
        const t = now();
        await env.DB.batch([
            env.DB.prepare("DELETE FROM sessions WHERE expires <= ?").bind(t),
            env.DB.prepare("DELETE FROM challenges WHERE created <= ?").bind(t - CHALLENGE_TTL),
            env.DB.prepare("DELETE FROM social_events WHERE created <= ?").bind(t - EVENT_TTL),
            env.DB.prepare("DELETE FROM presence WHERE at <= ?").bind(t - 86400),
        ]);
    },
};
export { cleanPng, parseActivity, view };
