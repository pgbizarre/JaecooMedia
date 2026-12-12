// Shared Analytics Engine: Supports Cloudflare D1 (JAECOO_DB) with automatic JAECOO_KV fallback.

const KV_INDEX_KEY = "analytics_months_v1";
const KV_LOGS_KEY = "analytics_recent_logs_v1";
const KV_DONATIONS_KEY = "analytics_donations_v1";

let d1Initialized = false;

export function getBangkokDateParts(date = new Date()) {
  // Shift to Asia/Bangkok (UTC+7)
  const bkk = new Date(date.getTime() + 7 * 60 * 60 * 1000);
  const iso = bkk.toISOString();
  const day = iso.slice(0, 10); // YYYY-MM-DD
  const month = iso.slice(0, 7); // YYYY-MM
  const year = iso.slice(0, 4); // YYYY
  return { day, month, year, createdAt: date.toISOString() };
}

export function detectDeviceOs(ua = "") {
  const s = String(ua).toLowerCase();
  if (s.includes("iphone") || s.includes("ipad") || s.includes("ipod")) return "iOS";
  if (s.includes("android")) return "Android";
  if (s.includes("windows")) return "Windows";
  if (s.includes("macintosh") || s.includes("mac os")) return "macOS";
  if (s.includes("linux")) return "Linux";
  return "Other";
}

export function getCountryFromRequest(request) {
  return (
    request?.cf?.country ||
    request?.headers?.get("CF-IPCountry") ||
    "TH"
  );
}

async function ensureD1Schema(db) {
  if (d1Initialized) return;
  await db.batch([
    db.prepare(`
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
      )
    `),
    db.prepare(`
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
      )
    `),
    db.prepare(`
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
      )
    `),
    db.prepare(`CREATE INDEX IF NOT EXISTS idx_logs_day ON event_logs(day DESC, id DESC)`),
    db.prepare(`CREATE INDEX IF NOT EXISTS idx_daily_ym ON daily_stats(year, month, day)`),
    db.prepare(`CREATE INDEX IF NOT EXISTS idx_donations_day ON donations(day DESC, id DESC)`)
  ]);
  d1Initialized = true;
}

export async function recordDonation(env, payload) {
  let txDate = payload?.timestamp ? new Date(payload.timestamp) : new Date();
  if (Number.isNaN(txDate.getTime())) txDate = new Date();
  const { day, month, year, createdAt } = getBangkokDateParts(txDate);

  const txId = String(
    payload?.kofi_transaction_id || payload?.message_id || `kofi_${Date.now()}`
  ).slice(0, 120);
  const fromName = String(payload?.from_name || "Supporter").slice(0, 100);
  const amount = Math.max(0, Number(payload?.amount || 0));
  const currency = String(payload?.currency || "USD").toUpperCase().slice(0, 10);
  const message = String(payload?.message || "").slice(0, 260);
  const type = String(payload?.type || "Donation").slice(0, 40);

  const amtStr = Number.isFinite(amount) ? amount.toFixed(2) : "0.00";
  const logLabel = `${amtStr} ${currency} จาก ${fromName}${message ? ` — "${message}"` : ""}`.slice(0, 160);
  const metaJson = JSON.stringify({ txId, source: "kofi", amount, currency, type }).slice(0, 300);

  if (env.JAECOO_DB) {
    try {
      await ensureD1Schema(env.JAECOO_DB);
      const inserted = await env.JAECOO_DB.prepare(`
        INSERT OR IGNORE INTO donations (tx_id, source, day, month, year, from_name, amount, currency, message, type, created_at)
        VALUES (?, 'kofi', ?, ?, ?, ?, ?, ?, ?, ?, ?)
      `).bind(txId, day, month, year, fromName, amount, currency, message, type, createdAt).run();

      if (inserted?.meta?.changes > 0) {
        await env.JAECOO_DB.prepare(`
          INSERT INTO event_logs (created_at, day, event_type, target, label, version, device_os, country, meta)
          VALUES (?, ?, 'kofi_donation', 'kofi', ?, '', '', '', ?)
        `).bind(createdAt, day, logLabel, metaJson).run();
      }
      return { engine: "d1", duplicate: !(inserted?.meta?.changes > 0) };
    } catch (err) {
      console.error("D1 recordDonation failed, falling back to KV:", err);
    }
  }

  if (env.JAECOO_KV) {
    const rawDon = await env.JAECOO_KV.get(KV_DONATIONS_KEY);
    const list = rawDon ? JSON.parse(rawDon) : [];
    if (list.some((d) => d.tx_id === txId)) {
      return { engine: "kv", duplicate: true };
    }
    const row = {
      id: Date.now(),
      tx_id: txId,
      source: "kofi",
      day,
      month,
      year,
      from_name: fromName,
      amount,
      currency,
      message,
      type,
      created_at: createdAt
    };
    list.unshift(row);
    await env.JAECOO_KV.put(KV_DONATIONS_KEY, JSON.stringify(list.slice(0, 500)));

    const rawLogs = await env.JAECOO_KV.get(KV_LOGS_KEY);
    const logs = rawLogs ? JSON.parse(rawLogs) : [];
    logs.unshift({
      id: Date.now(),
      created_at: createdAt,
      day,
      event_type: "kofi_donation",
      target: "kofi",
      label: logLabel,
      version: "",
      device_os: "",
      country: "",
      meta: metaJson
    });
    await env.JAECOO_KV.put(KV_LOGS_KEY, JSON.stringify(logs.slice(0, 400)));
    return { engine: "kv", duplicate: false };
  }

  return { engine: "none", duplicate: false };
}

export async function recordEvent(env, request, event) {
  const { day, month, year, createdAt } = getBangkokDateParts();
  const eventType = String(event.eventType || "page_view").slice(0, 40);
  const target = String(event.target || "/").slice(0, 120);
  const label = String(event.label || target).slice(0, 160);
  const version = String(event.version || "").slice(0, 40);
  const deviceOs = String(
    event.deviceOs || detectDeviceOs(request?.headers?.get("User-Agent") || "")
  ).slice(0, 32);
  const country = String(event.country || getCountryFromRequest(request)).slice(0, 8);
  const meta = event.meta ? JSON.stringify(event.meta).slice(0, 300) : "";

  if (env.JAECOO_DB) {
    try {
      await ensureD1Schema(env.JAECOO_DB);
      await env.JAECOO_DB.batch([
        env.JAECOO_DB.prepare(`
          INSERT INTO daily_stats (day, month, year, event_type, target, version, device_os, country, count)
          VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1)
          ON CONFLICT(day, event_type, target, version, device_os, country)
          DO UPDATE SET count = count + 1
        `).bind(day, month, year, eventType, target, version, deviceOs, country),
        env.JAECOO_DB.prepare(`
          INSERT INTO event_logs (created_at, day, event_type, target, label, version, device_os, country, meta)
          VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
        `).bind(createdAt, day, eventType, target, label, version, deviceOs, country, meta)
      ]);
      return { engine: "d1" };
    } catch (err) {
      console.error("D1 recordEvent failed, falling back to KV:", err);
    }
  }

  if (env.JAECOO_KV) {
    const monthKey = `analytics_m_${month}`;
    const rawMonth = await env.JAECOO_KV.get(monthKey);
    const bucket = rawMonth ? JSON.parse(rawMonth) : { month, rows: {} };
    const rowKey = `${day}|${eventType}|${target}|${version}|${deviceOs}|${country}`;
    if (!bucket.rows[rowKey]) {
      bucket.rows[rowKey] = {
        day,
        month,
        year,
        event_type: eventType,
        target,
        version,
        device_os: deviceOs,
        country,
        count: 0
      };
    }
    bucket.rows[rowKey].count += 1;
    await env.JAECOO_KV.put(monthKey, JSON.stringify(bucket));

    const rawIdx = await env.JAECOO_KV.get(KV_INDEX_KEY);
    const months = rawIdx ? JSON.parse(rawIdx) : [];
    if (!months.includes(month)) {
      months.push(month);
      months.sort();
      await env.JAECOO_KV.put(KV_INDEX_KEY, JSON.stringify(months));
    }

    const rawLogs = await env.JAECOO_KV.get(KV_LOGS_KEY);
    const logs = rawLogs ? JSON.parse(rawLogs) : [];
    logs.unshift({
      id: Date.now(),
      created_at: createdAt,
      day,
      event_type: eventType,
      target,
      label,
      version,
      device_os: deviceOs,
      country,
      meta
    });
    if (logs.length > 250) logs.length = 250;
    await env.JAECOO_KV.put(KV_LOGS_KEY, JSON.stringify(logs));
    return { engine: "kv" };
  }

  return { engine: "none" };
}

function addDays(dayStr, delta) {
  const d = new Date(`${dayStr}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + delta);
  return d.toISOString().slice(0, 10);
}

export function resolveDateRange(params) {
  const { day: today, month: curMonth, year: curYear } = getBangkokDateParts();
  const mode = params.get("mode") || "30d";

  if (mode === "all") {
    return { mode, startDay: "2020-01-01", endDay: "2099-12-31", prevStart: null, prevEnd: null, granularity: "month" };
  }
  if (mode === "today") {
    const prev = addDays(today, -1);
    return { mode, startDay: today, endDay: today, prevStart: prev, prevEnd: prev, granularity: "day" };
  }
  if (mode === "7d") {
    const startDay = addDays(today, -6);
    return { mode, startDay, endDay: today, prevStart: addDays(startDay, -7), prevEnd: addDays(startDay, -1), granularity: "day" };
  }
  if (mode === "30d") {
    const startDay = addDays(today, -29);
    return { mode, startDay, endDay: today, prevStart: addDays(startDay, -30), prevEnd: addDays(startDay, -1), granularity: "day" };
  }
  if (mode === "month") {
    const y = Number(params.get("year") || curYear);
    const m = Number(params.get("month") || curMonth.slice(5, 7));
    const mm = String(m).padStart(2, "0");
    const lastDay = new Date(Date.UTC(y, m, 0)).getUTCDate();
    const startDay = `${y}-${mm}-01`;
    const endDay = `${y}-${mm}-${String(lastDay).padStart(2, "0")}`;

    const prevDate = new Date(Date.UTC(y, m - 2, 1));
    const py = prevDate.getUTCFullYear();
    const pm = prevDate.getUTCMonth() + 1;
    const pLast = new Date(Date.UTC(py, pm, 0)).getUTCDate();
    const prevStart = `${py}-${String(pm).padStart(2, "0")}-01`;
    const prevEnd = `${py}-${String(pm).padStart(2, "0")}-${String(pLast).padStart(2, "0")}`;
    return { mode, startDay, endDay, prevStart, prevEnd, granularity: "day" };
  }
  if (mode === "year") {
    const y = Number(params.get("year") || curYear);
    return {
      mode,
      startDay: `${y}-01-01`,
      endDay: `${y}-12-31`,
      prevStart: `${y - 1}-01-01`,
      prevEnd: `${y - 1}-12-31`,
      granularity: "month"
    };
  }
  // Custom range
  const startDay = params.get("start") || addDays(today, -29);
  const endDay = params.get("end") || today;
  const diffDays = Math.max(1, Math.round((new Date(endDay) - new Date(startDay)) / 86400000) + 1);
  const granularity = diffDays <= 45 ? "day" : diffDays <= 400 ? "month" : "year";
  return {
    mode: "custom",
    startDay,
    endDay,
    prevStart: addDays(startDay, -diffDays),
    prevEnd: addDays(startDay, -1),
    granularity
  };
}

function summarizeRows(rows, granularityOverride, defaultGranularity) {
  const gran = granularityOverride || defaultGranularity || "day";
  let downloads = 0;
  let pageViews = 0;
  let coffeeViews = 0;
  let coffeeClicks = 0;
  let adminEdits = 0;

  const platforms = { macos: 0, windows: 0, android_installer: 0, android_media: 0 };
  const devices = {};
  const coffeeDevices = {};
  const countries = {};
  const pages = {};
  const howtoTabs = {};
  const versions = {};
  const timelineMap = {};

  for (const r of rows) {
    const c = Number(r.count || 0);
    const et = r.event_type;
    const period = gran === "year" ? r.year : gran === "month" ? r.month : r.day;

    if (!timelineMap[period]) {
      timelineMap[period] = { period, downloads: 0, pageViews: 0, coffee: 0 };
    }

    if (et === "download") {
      downloads += c;
      timelineMap[period].downloads += c;
      if (platforms[r.target] !== undefined) {
        platforms[r.target] += c;
      } else {
        platforms[r.target] = (platforms[r.target] || 0) + c;
      }
      if (r.version) {
        const vk = `${r.target} • v${r.version}`;
        versions[vk] = (versions[vk] || 0) + c;
      }
    } else if (et === "page_view") {
      pageViews += c;
      timelineMap[period].pageViews += c;
      pages[r.target] = (pages[r.target] || 0) + c;
    } else if (et === "coffee_view") {
      coffeeViews += c;
      timelineMap[period].coffee += c;
      if (r.device_os) coffeeDevices[r.device_os] = (coffeeDevices[r.device_os] || 0) + c;
    } else if (et === "coffee_click") {
      coffeeClicks += c;
    } else if (et === "howto_tab") {
      howtoTabs[r.target] = (howtoTabs[r.target] || 0) + c;
    } else if (et === "admin_edit") {
      adminEdits += c;
    }

    if (et === "page_view" || et === "download" || et === "coffee_view") {
      if (r.device_os) devices[r.device_os] = (devices[r.device_os] || 0) + c;
      if (r.country) countries[r.country] = (countries[r.country] || 0) + c;
    }
  }

  const timeline = Object.values(timelineMap).sort((a, b) => a.period.localeCompare(b.period));

  return {
    kpi: {
      downloads,
      pageViews,
      coffeeViews,
      coffeeClicks,
      adminEdits,
      conversionRate: pageViews > 0 ? Number(((downloads / pageViews) * 100).toFixed(1)) : 0,
      coffeeRate: pageViews > 0 ? Number(((coffeeViews / pageViews) * 100).toFixed(1)) : 0
    },
    platforms,
    devices,
    coffeeDevices,
    countries,
    pages,
    howtoTabs,
    versions,
    timeline
  };
}

function calcGrowth(curr, prev) {
  if (prev === null || prev === undefined) return null;
  if (prev === 0) return curr > 0 ? 100 : 0;
  return Number((((curr - prev) / prev) * 100).toFixed(1));
}

function buildCalendarSummary(rows, calMonth, donationRows = []) {
  const days = {};
  let pageViews = 0;
  let downloads = 0;
  let coffee = 0;
  let donationCount = 0;
  const donationByCurrency = {};

  for (const r of rows || []) {
    const dayKey = String(r.day || "");
    if (!dayKey.startsWith(calMonth)) continue;
    const c = Number(r.count || 0);
    const et = r.event_type;
    if (!days[dayKey]) {
      days[dayKey] = { pageViews: 0, downloads: 0, coffee: 0, total: 0, donationCount: 0, donationByCurrency: {} };
    }
    if (et === "page_view") {
      days[dayKey].pageViews += c;
      days[dayKey].total += c;
      pageViews += c;
    } else if (et === "download") {
      days[dayKey].downloads += c;
      days[dayKey].total += c;
      downloads += c;
    } else if (et === "coffee_view") {
      days[dayKey].coffee += c;
      days[dayKey].total += c;
      coffee += c;
    }
  }

  for (const d of donationRows || []) {
    const dayKey = String(d.day || "");
    if (!dayKey.startsWith(calMonth)) continue;
    if (!days[dayKey]) {
      days[dayKey] = { pageViews: 0, downloads: 0, coffee: 0, total: 0, donationCount: 0, donationByCurrency: {} };
    }
    const amt = Number(d.amount || 0);
    const cur = String(d.currency || "USD").toUpperCase();
    days[dayKey].donationCount += 1;
    days[dayKey].donationByCurrency[cur] = Number(((days[dayKey].donationByCurrency[cur] || 0) + amt).toFixed(2));
    donationCount += 1;
    donationByCurrency[cur] = Number(((donationByCurrency[cur] || 0) + amt).toFixed(2));
  }

  return {
    month: calMonth,
    days,
    totals: {
      pageViews,
      downloads,
      coffee,
      total: pageViews + downloads + coffee,
      donationCount,
      donationByCurrency
    }
  };
}

export async function queryAnalytics(env, searchParams) {
  const range = resolveDateRange(searchParams);
  const bkkNow = getBangkokDateParts();
  const rawCalMonth = (searchParams.get("calMonth") || "").trim();
  const calMonth = /^\d{4}-\d{2}$/.test(rawCalMonth)
    ? rawCalMonth
    : searchParams.get("mode") === "month"
    ? `${searchParams.get("year") || bkkNow.year}-${String(searchParams.get("month") || Number(bkkNow.month.slice(5))).padStart(2, "0")}`
    : bkkNow.month;
  const granOverride = searchParams.get("granularity") || "";
  const logTypeFilter = searchParams.get("logType") || "all";
  const logSearch = (searchParams.get("q") || "").trim().toLowerCase();
  const hasPageParam = searchParams.has("page") || searchParams.has("pageSize");
  const pageSize = hasPageParam
    ? Math.min(100, Math.max(5, Number(searchParams.get("pageSize") || 15)))
    : Math.min(200, Math.max(10, Number(searchParams.get("limit") || 60)));
  let page = Math.max(1, Number(searchParams.get("page") || 1));

  let engine = "none";
  let currentRows = [];
  let prevRows = [];
  let calRows = [];
  let calDonations = [];
  let rangeDonations = [];
  let logs = [];
  let totalLogs = 0;
  const yearsSet = new Set([bkkNow.year]);

  if (env.JAECOO_DB) {
    engine = "d1";
    await ensureD1Schema(env.JAECOO_DB);

    const curRes = await env.JAECOO_DB.prepare(
      `SELECT day, month, year, event_type, target, version, device_os, country, count
       FROM daily_stats WHERE day >= ? AND day <= ?`
    ).bind(range.startDay, range.endDay).all();
    currentRows = curRes.results || [];

    const calRes = await env.JAECOO_DB.prepare(
      `SELECT day, month, year, event_type, count
       FROM daily_stats WHERE month = ?`
    ).bind(calMonth).all();
    calRows = calRes.results || [];

    const donRangeRes = await env.JAECOO_DB.prepare(
      `SELECT tx_id, source, day, month, year, from_name, amount, currency, message, type, created_at
       FROM donations WHERE day >= ? AND day <= ? ORDER BY created_at DESC, id DESC LIMIT 100`
    ).bind(range.startDay, range.endDay).all();
    rangeDonations = donRangeRes.results || [];

    const donCalRes = await env.JAECOO_DB.prepare(
      `SELECT day, amount, currency FROM donations WHERE month = ?`
    ).bind(calMonth).all();
    calDonations = donCalRes.results || [];

    if (range.prevStart && range.prevEnd) {
      const prevRes = await env.JAECOO_DB.prepare(
        `SELECT day, month, year, event_type, target, version, device_os, country, count
         FROM daily_stats WHERE day >= ? AND day <= ?`
      ).bind(range.prevStart, range.prevEnd).all();
      prevRows = prevRes.results || [];
    }

    const yearsRes = await env.JAECOO_DB.prepare(`SELECT DISTINCT year FROM daily_stats ORDER BY year DESC`).all();
    for (const y of yearsRes.results || []) {
      if (y.year) yearsSet.add(y.year);
    }

    let whereSql = `WHERE day >= ? AND day <= ?`;
    const whereBinds = [range.startDay, range.endDay];
    if (logTypeFilter && logTypeFilter !== "all") {
      if (logTypeFilter === "coffee") {
        whereSql += ` AND event_type IN ('coffee_view', 'coffee_click')`;
      } else if (logTypeFilter === "tips") {
        whereSql += ` AND (event_type = 'tips_tab' OR (event_type = 'page_view' AND target = '/faq.html'))`;
      } else if (logTypeFilter === "goodies") {
        whereSql += ` AND (event_type = 'goodie_click' OR (event_type = 'page_view' AND target = '/goodies.html'))`;
      } else {
        whereSql += ` AND event_type = ?`;
        whereBinds.push(logTypeFilter);
      }
    }
    if (logSearch) {
      whereSql += ` AND LOWER(event_type || ' ' || target || ' ' || label || ' ' || version || ' ' || device_os || ' ' || country) LIKE ?`;
      whereBinds.push(`%${logSearch}%`);
    }

    const countRes = await env.JAECOO_DB.prepare(
      `SELECT COUNT(*) AS total FROM event_logs ${whereSql}`
    ).bind(...whereBinds).first();
    totalLogs = Number(countRes?.total || 0);

    const totalPages = Math.max(1, Math.ceil(totalLogs / pageSize));
    if (page > totalPages) page = totalPages;
    const offset = (page - 1) * pageSize;

    const logsRes = await env.JAECOO_DB.prepare(
      `SELECT id, created_at, day, event_type, target, label, version, device_os, country, meta
       FROM event_logs ${whereSql} ORDER BY id DESC LIMIT ? OFFSET ?`
    ).bind(...whereBinds, pageSize, offset).all();
    logs = logsRes.results || [];
  } else if (env.JAECOO_KV) {
    engine = "kv";
    const rawIdx = await env.JAECOO_KV.get(KV_INDEX_KEY);
    const months = rawIdx ? JSON.parse(rawIdx) : [];
    const allRows = [];

    for (const m of months) {
      yearsSet.add(m.slice(0, 4));
      const raw = await env.JAECOO_KV.get(`analytics_m_${m}`);
      if (!raw) continue;
      const parsed = JSON.parse(raw);
      for (const row of Object.values(parsed.rows || {})) {
        allRows.push(row);
      }
    }

    currentRows = allRows.filter((r) => r.day >= range.startDay && r.day <= range.endDay);
    calRows = allRows.filter((r) => r.month === calMonth || String(r.day || "").startsWith(calMonth));

    const rawDon = await env.JAECOO_KV.get(KV_DONATIONS_KEY);
    const allDon = rawDon ? JSON.parse(rawDon) : [];
    rangeDonations = allDon.filter((d) => d.day >= range.startDay && d.day <= range.endDay);
    calDonations = allDon.filter((d) => d.month === calMonth || String(d.day || "").startsWith(calMonth));
    if (range.prevStart && range.prevEnd) {
      prevRows = allRows.filter((r) => r.day >= range.prevStart && r.day <= range.prevEnd);
    }

    const rawLogs = await env.JAECOO_KV.get(KV_LOGS_KEY);
    const allLogs = rawLogs ? JSON.parse(rawLogs) : [];
    let filteredLogs = allLogs.filter((l) => {
      if (l.day < range.startDay || l.day > range.endDay) return false;
      if (logTypeFilter === "coffee") return l.event_type === "coffee_view" || l.event_type === "coffee_click";
      if (logTypeFilter === "tips") {
        return l.event_type === "tips_tab" || (l.event_type === "page_view" && l.target === "/faq.html");
      }
      if (logTypeFilter === "goodies") {
        return l.event_type === "goodie_click" || (l.event_type === "page_view" && l.target === "/goodies.html");
      }
      if (logTypeFilter !== "all" && l.event_type !== logTypeFilter) return false;
      return true;
    });

    if (logSearch) {
      filteredLogs = filteredLogs.filter((l) =>
        `${l.event_type} ${l.target} ${l.label} ${l.version} ${l.device_os} ${l.country}`.toLowerCase().includes(logSearch)
      );
    }

    totalLogs = filteredLogs.length;
    const totalPages = Math.max(1, Math.ceil(totalLogs / pageSize));
    if (page > totalPages) page = totalPages;
    const offset = (page - 1) * pageSize;
    logs = filteredLogs.slice(offset, offset + pageSize);
  }

  const totalPages = Math.max(1, Math.ceil(totalLogs / pageSize));
  const current = summarizeRows(currentRows, granOverride, range.granularity);
  const previous = range.prevStart ? summarizeRows(prevRows, granOverride, range.granularity) : null;
  const calendar = buildCalendarSummary(calRows, calMonth, calDonations);

  const donByCurrency = {};
  for (const d of rangeDonations) {
    const cur = String(d.currency || "USD").toUpperCase();
    donByCurrency[cur] = Number(((donByCurrency[cur] || 0) + Number(d.amount || 0)).toFixed(2));
  }

  return {
    engine,
    range: {
      ...range,
      activeGranularity: granOverride || range.granularity
    },
    availableYears: Array.from(yearsSet).sort().reverse(),
    summary: current,
    calendar,
    donations: {
      count: rangeDonations.length,
      byCurrency: donByCurrency,
      recent: rangeDonations.slice(0, 20)
    },
    growth: {
      downloads: previous ? calcGrowth(current.kpi.downloads, previous.kpi.downloads) : null,
      pageViews: previous ? calcGrowth(current.kpi.pageViews, previous.kpi.pageViews) : null,
      coffeeViews: previous ? calcGrowth(current.kpi.coffeeViews, previous.kpi.coffeeViews) : null
    },
    logs,
    logsPagination: {
      page,
      pageSize,
      total: totalLogs,
      totalPages
    }
  };
}

export async function getPublicDownloadCounts(env) {
  const platforms = {
    macos: 0,
    windows: 0,
    android_installer: 0,
    android_media: 0
  };
  let total = 0;

  if (env.JAECOO_DB) {
    try {
      await ensureD1Schema(env.JAECOO_DB);
      const res = await env.JAECOO_DB.prepare(
        `SELECT target, SUM(count) AS total
         FROM daily_stats
         WHERE event_type = 'download'
         GROUP BY target`
      ).all();
      for (const row of res.results || []) {
        const c = Number(row.total || 0);
        if (platforms[row.target] !== undefined) {
          platforms[row.target] = c;
        }
        total += c;
      }
      return { engine: "d1", total, platforms };
    } catch (err) {
      console.error("D1 getPublicDownloadCounts failed, falling back to KV:", err);
    }
  }

  if (env.JAECOO_KV) {
    const rawIdx = await env.JAECOO_KV.get(KV_INDEX_KEY);
    const months = rawIdx ? JSON.parse(rawIdx) : [];
    for (const m of months) {
      const raw = await env.JAECOO_KV.get(`analytics_m_${m}`);
      if (!raw) continue;
      const parsed = JSON.parse(raw);
      for (const row of Object.values(parsed.rows || {})) {
        if (row.event_type === "download") {
          const c = Number(row.count || 0);
          if (platforms[row.target] !== undefined) {
            platforms[row.target] += c;
          }
          total += c;
        }
      }
    }
    return { engine: "kv", total, platforms };
  }

  return { engine: "none", total, platforms };
}

export async function clearAllAnalytics(env) {
  const cleared = [];
  if (env.JAECOO_DB) {
    try {
      await ensureD1Schema(env.JAECOO_DB);
      await env.JAECOO_DB.batch([
        env.JAECOO_DB.prepare("DELETE FROM daily_stats"),
        env.JAECOO_DB.prepare("DELETE FROM event_logs"),
        env.JAECOO_DB.prepare("DELETE FROM donations")
      ]);
      cleared.push("d1");
    } catch (err) {
      console.error("D1 clearAllAnalytics failed:", err);
    }
  }
  if (env.JAECOO_KV) {
    const rawIdx = await env.JAECOO_KV.get(KV_INDEX_KEY);
    const months = rawIdx ? JSON.parse(rawIdx) : [];
    for (const m of months) {
      await env.JAECOO_KV.delete(`analytics_m_${m}`);
    }
    try {
      const listed = await env.JAECOO_KV.list({ prefix: "analytics_m_" });
      for (const k of listed.keys || []) {
        await env.JAECOO_KV.delete(k.name);
      }
    } catch (_) {}
    await env.JAECOO_KV.delete(KV_INDEX_KEY);
    await env.JAECOO_KV.delete(KV_LOGS_KEY);
    await env.JAECOO_KV.delete(KV_DONATIONS_KEY);
    cleared.push("kv");
  }
  return { ok: true, cleared };
}
