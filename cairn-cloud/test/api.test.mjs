// Runs against a local `wrangler dev --var DEV_INSECURE_AUTH:1` (CAIRN_CLOUD_URL, default http://localhost:8799).
import test from "node:test";
import assert from "node:assert/strict";
import zlib from "node:zlib";
import { cleanPng, parseActivity } from "../src/worker.js";

const BASE = process.env.CAIRN_CLOUD_URL || "http://localhost:8799";
const live = await fetch(BASE + "/healthz").then(r => r.ok, () => false);
async function call(method, path, token, body, raw) {
    const headers = {};
    if (token) headers.authorization = "Bearer " + token;
    if (body !== undefined && !raw) headers["content-type"] = "application/json";
    const r = await fetch(BASE + path, { method, headers, body: raw ? body : body === undefined ? undefined : JSON.stringify(body) });
    const text = await r.text();
    let json = null; try { json = JSON.parse(text); } catch { }
    return { status: r.status, json, text };
}
async function signIn(name) {
    const start = await call("POST", "/v1/auth/start", null, { name });
    assert.equal(start.status, 200);
    const finish = await call("POST", "/v1/auth/finish", null, { name, serverId: start.json.serverId });
    assert.equal(finish.status, 200, finish.text);
    const replay = await call("POST", "/v1/auth/finish", null, { name, serverId: start.json.serverId });
    assert.equal(replay.status, 401, "a challenge works once");
    return finish.json;
}
function png(width, height, extra = []) {
    const crcTable = Array.from({ length: 256 }, (_, n) => { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; return c >>> 0; });
    const crc = b => { let c = 0xffffffff; for (const x of b) c = crcTable[(c ^ x) & 255] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0; };
    const chunk = (type, data) => { const out = Buffer.alloc(12 + data.length); out.writeUInt32BE(data.length, 0); out.write(type, 4); data.copy(out, 8); out.writeUInt32BE(crc(out.subarray(4, 8 + data.length)), 8 + data.length); return out; };
    const ihdr = Buffer.alloc(13); ihdr.writeUInt32BE(width, 0); ihdr.writeUInt32BE(height, 4); ihdr[8] = 8; ihdr[9] = 6;
    const rows = Buffer.alloc((width * 4 + 1) * height, 0x80);
    for (let y = 0; y < height; y++) rows[y * (width * 4 + 1)] = 0;
    return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk("IHDR", ihdr), ...extra.map(([t, d]) => chunk(t, Buffer.from(d))), chunk("IDAT", zlib.deflateSync(rows)), chunk("IEND", Buffer.alloc(0))]);
}

test("png cleaning keeps pixels and drops metadata", () => {
    const parsed = cleanPng(new Uint8Array(png(64, 64, [["tEXt", "Author\0someone"]])), "120");
    assert.equal(parsed.frames, 2); assert.equal(parsed.frameMs, 120);
    assert.ok(!Buffer.from(parsed.png).includes("tEXt"));
    assert.throws(() => cleanPng(new Uint8Array(png(60, 30)), null), /multiple of 64/);
    assert.throws(() => cleanPng(new Uint8Array([1, 2, 3]), null), /PNG/);
});
test("activity is validated and the server kept only in multiplayer", () => {
    assert.equal(parseActivity({}), null);
    assert.equal(parseActivity({ activity: { version: "26.4.1", mode: "singleplayer", server: "x" } }).server, null);
    assert.equal(parseActivity({ activity: { version: "1.21.11", mode: "multiplayer", server: "Play.Example.net" } }).server, "play.example.net");
    assert.throws(() => parseActivity({ activity: { version: "<b>", mode: "menu" } }));
});

test("api", { skip: !live && "no local wrangler dev" }, async t => {
    const alex = await signIn("CairnAlex" + Math.floor(Math.random() * 1000));
    const bob = await signIn("CairnBob" + Math.floor(Math.random() * 1000));
    await t.test("me and equip", async () => {
        const me = await call("GET", "/v1/me", alex.token);
        assert.equal(me.status, 200); assert.ok(me.json.unlocked.capes.includes("classic"));
        assert.equal((await call("PUT", "/v1/me/equipped", alex.token, { cape: "ember", badge: "classic" })).status, 200);
        assert.equal((await call("PUT", "/v1/me/equipped", alex.token, { cape: "staff" })).status, 400, "staff cape needs a role");
        const players = await call("GET", `/v1/players?uuids=${alex.uuid},${bob.uuid}`);
        assert.equal(players.json.players[alex.uuid].cape.id, "ember");
        assert.equal((await call("GET", "/v1/me", "nope")).status, 401);
    });
    await t.test("heartbeat and stats count players", async () => {
        const beat = await call("POST", "/v1/heartbeat", alex.token, { activity: { version: "26.4.1", mode: "multiplayer", server: "mc.example.net" } });
        assert.equal(beat.status, 200); assert.ok(beat.json.online >= 1);
        const stats = await call("GET", "/v1/stats");
        assert.ok(stats.json.total >= 2 && stats.json.online >= 1);
        const page = await call("GET", "/");
        assert.match(page.text, /players in game with Cairn Client/);
    });
    await t.test("sync stores the newest copy per account", async () => {
        assert.equal((await call("GET", "/v1/sync", alex.token)).status, 404);
        const put = await call("PUT", "/v1/sync", alex.token, { files: { "cairn-client.properties": "FPS.enabled=true\n", "cairn-waypoints.json": "{}" } });
        assert.equal(put.status, 200, put.text);
        const got = await call("GET", "/v1/sync", alex.token);
        assert.equal(got.json.files["cairn-client.properties"], "FPS.enabled=true\n");
        assert.equal(got.json.updated, put.json.updated);
        assert.equal((await call("GET", "/v1/sync", bob.token)).status, 404, "accounts never see each other's data");
        assert.equal((await call("PUT", "/v1/sync", alex.token, { files: { "../evil": "x" } })).status, 400);
    });
    await t.test("friends, events and blocks", async () => {
        const cursor = (await call("GET", "/v1/events", bob.token)).json.cursor;
        const sent = await call("POST", "/v1/friends/requests", alex.token, { target: bob.name });
        assert.equal(sent.json.status, "sent");
        const ev = await call("GET", `/v1/events?after=${cursor}&wait=3`, bob.token);
        assert.equal(ev.json.events[0].type, "request");
        assert.equal((await call("POST", `/v1/friends/requests/${alex.uuid}/accept`, bob.token)).status, 200);
        const list = await call("GET", "/v1/friends", bob.token);
        assert.equal(list.json.friends[0].uuid, alex.uuid);
        assert.equal(list.json.friends[0].status, "online");
        assert.equal(list.json.friends[0].activity.server, "mc.example.net");
        assert.equal((await call("PUT", "/v1/me/social", alex.token, { share: "game" })).status, 200);
        assert.equal((await call("GET", "/v1/friends", bob.token)).json.friends[0].activity.server, null, "share=game hides the server");
        assert.equal((await call("PUT", `/v1/blocks/${alex.uuid}`, bob.token)).status, 204);
        assert.equal((await call("GET", "/v1/friends", bob.token)).json.friends.length, 0);
    });
    await t.test("custom cape upload waits for review", async () => {
        const up = await call("POST", "/v1/me/cape?frameMs=100", alex.token, png(64, 32), true);
        assert.equal(up.status, 200, up.text); assert.equal(up.json.status, "pending");
        assert.equal((await call("GET", up.json.url)).status, 404, "pending capes stay private");
        assert.equal((await call("GET", "/v1/admin/capes")).status, 404, "admin is off without a token");
    });
});
