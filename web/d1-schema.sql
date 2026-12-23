-- Cloudflare D1 Schema for JaecooMedia Executive Analytics & Log Dashboard
-- Note: web/functions/api/_analytics.js also runs CREATE TABLE IF NOT EXISTS automatically.

CREATE TABLE IF NOT EXISTS daily_stats (
  day TEXT NOT NULL,
  month TEXT NOT NULL,
  year TEXT NOT NULL,
  event_type TEXT NOT NULL,
  target TEXT NOT NULL,
  version TEXT NOT NULL DEFAULT '',
  device_os TEXT NOT NULL DEFAULT '',
  country TEXT NOT NULL DEFAULT '',
  count INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (day, event_type, target, version, device_os, country)
);

CREATE TABLE IF NOT EXISTS event_logs (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  created_at TEXT NOT NULL,
  day TEXT NOT NULL,
  event_type TEXT NOT NULL,
  target TEXT NOT NULL,
  label TEXT NOT NULL DEFAULT '',
  version TEXT NOT NULL DEFAULT '',
  device_os TEXT NOT NULL DEFAULT '',
  country TEXT NOT NULL DEFAULT '',
  meta TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS donations (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  tx_id TEXT UNIQUE NOT NULL,
  source TEXT NOT NULL DEFAULT 'kofi',
  day TEXT NOT NULL,
  month TEXT NOT NULL,
  year TEXT NOT NULL,
  from_name TEXT NOT NULL DEFAULT '',
  amount REAL NOT NULL DEFAULT 0,
  currency TEXT NOT NULL DEFAULT 'USD',
  message TEXT NOT NULL DEFAULT '',
  type TEXT NOT NULL DEFAULT 'Donation',
  created_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_logs_day ON event_logs(day DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_daily_ym ON daily_stats(year, month, day);
CREATE INDEX IF NOT EXISTS idx_donations_day ON donations(day DESC, id DESC);

-- Premium Users (1 Account = 1 Device License for JaecooGMaps)
CREATE TABLE IF NOT EXISTS premium_users (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  email TEXT UNIQUE NOT NULL,
  password_hash TEXT NOT NULL,
  display_name TEXT NOT NULL DEFAULT '',
  is_active INTEGER NOT NULL DEFAULT 1,
  expires_at TEXT,
  bound_device_id TEXT,
  bound_device_label TEXT NOT NULL DEFAULT '',
  bound_at TEXT,
  reset_code_hash TEXT,
  reset_code_hint TEXT,
  reset_expires_at TEXT,
  note TEXT NOT NULL DEFAULT '',
  last_login_at TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS premium_sessions (
  token_hash TEXT PRIMARY KEY,
  user_id INTEGER NOT NULL,
  device_id TEXT NOT NULL,
  expires_at TEXT NOT NULL,
  created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS premium_config (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  gmaps_apk_key TEXT NOT NULL DEFAULT '',
  gmaps_version_name TEXT NOT NULL DEFAULT '',
  gmaps_version_code INTEGER NOT NULL DEFAULT 0,
  gmaps_size_bytes INTEGER NOT NULL DEFAULT 0,
  updated_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_premium_users_email ON premium_users(email);
CREATE INDEX IF NOT EXISTS idx_premium_sessions_user ON premium_sessions(user_id);

-- Cached Place Search results to minimize external API quota (Longdo / Photon)
CREATE TABLE IF NOT EXISTS maps_cache (
  cache_key TEXT PRIMARY KEY,
  payload_json TEXT NOT NULL,
  expires_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);
