-- Cairn Cloud (Cloudflare D1). Same model as cosmetics-server, plus settings sync and presence rows.
CREATE TABLE IF NOT EXISTS users (
    uuid TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    role TEXT NOT NULL DEFAULT 'player',
    cape TEXT,
    badge TEXT,
    custom_cape TEXT,
    first_seen INTEGER NOT NULL,
    last_seen INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS users_name ON users(name COLLATE NOCASE);
CREATE TABLE IF NOT EXISTS capes (
    hash TEXT PRIMARY KEY,
    owner TEXT NOT NULL,
    status TEXT NOT NULL,
    frames INTEGER NOT NULL,
    frame_ms INTEGER NOT NULL,
    width INTEGER NOT NULL,
    height INTEGER NOT NULL,
    created INTEGER NOT NULL,
    reviewed_at INTEGER,
    png BLOB NOT NULL
);
CREATE INDEX IF NOT EXISTS capes_status ON capes(status);
CREATE INDEX IF NOT EXISTS capes_owner ON capes(owner);
CREATE TABLE IF NOT EXISTS sessions (token_hash TEXT PRIMARY KEY, uuid TEXT NOT NULL, expires INTEGER NOT NULL);
CREATE INDEX IF NOT EXISTS sessions_expires ON sessions(expires);
CREATE TABLE IF NOT EXISTS challenges (server_id TEXT PRIMARY KEY, name TEXT NOT NULL, created INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS stats (key TEXT PRIMARY KEY, value INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS presence (uuid TEXT PRIMARY KEY, at INTEGER NOT NULL, activity TEXT);
CREATE INDEX IF NOT EXISTS presence_at ON presence(at);
CREATE TABLE IF NOT EXISTS friends (owner TEXT NOT NULL, friend TEXT NOT NULL, since INTEGER NOT NULL, PRIMARY KEY (owner, friend));
CREATE TABLE IF NOT EXISTS friend_requests (sender TEXT NOT NULL, target TEXT NOT NULL, created INTEGER NOT NULL, PRIMARY KEY (sender, target));
CREATE INDEX IF NOT EXISTS friend_requests_target ON friend_requests(target);
CREATE TABLE IF NOT EXISTS blocks (owner TEXT NOT NULL, blocked TEXT NOT NULL, created INTEGER NOT NULL, PRIMARY KEY (owner, blocked));
CREATE TABLE IF NOT EXISTS social_events (id INTEGER PRIMARY KEY AUTOINCREMENT, recipient TEXT NOT NULL, sender TEXT NOT NULL, created INTEGER NOT NULL, body TEXT NOT NULL);
CREATE INDEX IF NOT EXISTS social_events_recipient ON social_events(recipient, id);
CREATE INDEX IF NOT EXISTS social_events_created ON social_events(created);
CREATE TABLE IF NOT EXISTS social_settings (uuid TEXT PRIMARY KEY, share TEXT NOT NULL DEFAULT 'full', appear_offline INTEGER NOT NULL DEFAULT 0, requests TEXT NOT NULL DEFAULT 'everyone', dnd INTEGER NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS sync (uuid TEXT PRIMARY KEY, updated INTEGER NOT NULL, size INTEGER NOT NULL, body TEXT NOT NULL);
