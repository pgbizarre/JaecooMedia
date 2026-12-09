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

CREATE INDEX IF NOT EXISTS idx_logs_day ON event_logs(day DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_daily_ym ON daily_stats(year, month, day);
