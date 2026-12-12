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
