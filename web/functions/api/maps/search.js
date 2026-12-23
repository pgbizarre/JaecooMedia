import { jsonResponse } from "../_shared.js";
import { authenticatePremiumSession, requireDb, sha256Hex } from "../_premium.js";

let cacheSchemaReady = false;

async function ensureMapsCacheTable(db) {
  if (cacheSchemaReady) return;
  await db
    .prepare(
      `CREATE TABLE IF NOT EXISTS maps_cache (
        cache_key TEXT PRIMARY KEY,
        payload_json TEXT NOT NULL,
        expires_at TEXT NOT NULL,
        updated_at TEXT NOT NULL
      )`
    )
    .run();
  cacheSchemaReady = true;
}

function haversineMeters(lat1, lon1, lat2, lon2) {
  const toRad = (deg) => (deg * Math.PI) / 180;
  const R = 6371000;
  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) ** 2;
  return 2 * R * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

function detectCategoryTag(query) {
  const q = String(query || "").toLowerCase();
  if (q.includes("ev") || q.includes("ชาร์จ")) {
    return { osmFilter: '["amenity"="charging_station"]', photonQ: "EV charging station", longdoTag: "ev" };
  }
  if (q.includes("ปั๊ม") || q.includes("น้ำมัน") || q.includes("gas") || q.includes("fuel")) {
    return { osmFilter: '["amenity"="fuel"]', photonQ: "gas station", longdoTag: "gas" };
  }
  if (q.includes("อาหาร") || q.includes("restaurant")) {
    return { osmFilter: '["amenity"="restaurant"]', photonQ: "restaurant", longdoTag: "restaurant" };
  }
  if (q.includes("คาเฟ่") || q.includes("กาแฟ") || q.includes("cafe") || q.includes("coffee")) {
    return { osmFilter: '["amenity"="cafe"]', photonQ: "cafe", longdoTag: "cafe" };
  }
  if (q.includes("จอดรถ") || q.includes("parking")) {
    return { osmFilter: '["amenity"="parking"]', photonQ: "parking", longdoTag: "parking" };
  }
  if (q.includes("โรงพยาบาล") || q.includes("hospital")) {
    return { osmFilter: '["amenity"="hospital"]', photonQ: "hospital", longdoTag: "hospital" };
  }
  if (q.includes("ห้าง") || q.includes("mall") || q.includes("shopping") || q.includes("เซ็นทรัล")) {
    return { osmFilter: '["shop"="mall"]', photonQ: "shopping mall", longdoTag: "mall" };
  }
  return null;
}

async function searchLongdo(query, lat, lon, apiKey) {
  if (!apiKey) return [];
  const params = new URLSearchParams({
    keyword: query,
    key: apiKey,
    limit: "25",
    locale: "th",
    span: "25km"
  });
  if (Number.isFinite(lat) && Number.isFinite(lon)) {
    params.set("lat", String(lat));
    params.set("lon", String(lon));
  }
  const url = `https://search.longdo.com/mapsearch/json/search?${params.toString()}`;
  const res = await fetch(url, {
    headers: { "User-Agent": "JaecooGMaps/1.5" }
  });
  if (!res.ok) return [];
  const data = await res.json().catch(() => null);
  const items = Array.isArray(data?.data) ? data.data : [];
  return items
    .map((item) => {
      const pLat = Number(item.lat);
      const pLon = Number(item.lon);
      if (!Number.isFinite(pLat) || !Number.isFinite(pLon)) return null;
      return {
        name: String(item.name || item.address || "สถานที่").trim(),
        address: String(item.address || item.tag?.join?.(", ") || "").trim(),
        lat: pLat,
        lon: pLon,
        source: "longdo",
        category: String(item.type || "").trim()
      };
    })
    .filter(Boolean);
}

async function searchOverpassCategory(osmFilter, lat, lon) {
  if (!osmFilter || !Number.isFinite(lat) || !Number.isFinite(lon)) return [];
  const ql = `[out:json][timeout:6];(node${osmFilter}(around:12000,${lat},${lon});way${osmFilter}(around:12000,${lat},${lon}););out center 25;`;
  const res = await fetch("https://overpass-api.de/api/interpreter", {
    method: "POST",
    headers: {
      "Content-Type": "application/x-www-form-urlencoded",
      "User-Agent": "JaecooGMaps/1.5"
    },
    body: `data=${encodeURIComponent(ql)}`
  });
  if (!res.ok) return [];
  const data = await res.json().catch(() => null);
  const elems = Array.isArray(data?.elements) ? data.elements : [];
  return elems
    .map((el) => {
      const pLat = Number(el.lat ?? el.center?.lat);
      const pLon = Number(el.lon ?? el.center?.lon);
      if (!Number.isFinite(pLat) || !Number.isFinite(pLon)) return null;
      const tags = el.tags || {};
      const name = String(tags["name:th"] || tags.name || tags.brand || tags.operator || "").trim();
      if (!name) return null;
      const addr = [tags.operator, tags["addr:street"], tags["addr:subdistrict"], tags["addr:district"]]
        .filter(Boolean)
        .join(" • ");
      return {
        name,
        address: addr,
        lat: pLat,
        lon: pLon,
        source: "osm-poi",
        category: String(tags.amenity || tags.shop || "").trim()
      };
    })
    .filter(Boolean);
}

async function searchPhoton(query, lat, lon) {
  const params = new URLSearchParams({
    q: query,
    limit: "15"
  });
  if (Number.isFinite(lat) && Number.isFinite(lon)) {
    params.set("lat", String(lat));
    params.set("lon", String(lon));
  }
  const url = `https://photon.komoot.io/api/?${params.toString()}`;
  const res = await fetch(url, {
    headers: { "User-Agent": "JaecooGMaps/1.5" }
  });
  if (!res.ok) return [];
  const data = await res.json().catch(() => null);
  const features = Array.isArray(data?.features) ? data.features : [];
  return features
    .map((f) => {
      const coords = f?.geometry?.coordinates;
      const pLon = Number(coords?.[0]);
      const pLat = Number(coords?.[1]);
      if (!Number.isFinite(pLat) || !Number.isFinite(pLon)) return null;
      const p = f.properties || {};
      const addrParts = [p.street, p.district, p.city, p.state, p.country].filter(Boolean);
      const name = String(p.name || addrParts[0] || "สถานที่").trim();
      return {
        name,
        address: addrParts.join(" • "),
        lat: pLat,
        lon: pLon,
        source: "osm",
        category: String(p.osm_value || p.osm_key || "").trim()
      };
    })
    .filter(Boolean);
}

function deduplicatePlaces(list, refLat, refLon) {
  const out = [];
  for (const item of list) {
    const dup = out.some(
      (existing) =>
        existing.name.toLowerCase() === item.name.toLowerCase() &&
        haversineMeters(existing.lat, existing.lon, item.lat, item.lon) < 120
    );
    if (!dup) {
      const distanceMeters =
        Number.isFinite(refLat) && Number.isFinite(refLon)
          ? Math.round(haversineMeters(refLat, refLon, item.lat, item.lon))
          : null;
      out.push({ ...item, distanceMeters });
    }
  }
  if (Number.isFinite(refLat) && Number.isFinite(refLon)) {
    out.sort((a, b) => (a.distanceMeters ?? 9999999) - (b.distanceMeters ?? 9999999));
  }
  return out.slice(0, 30);
}

export async function onRequestGet(context) {
  const { request, env } = context;
  const dbErr = requireDb(env);
  if (dbErr) return dbErr;

  const auth = await authenticatePremiumSession(request, env);
  if (!auth.ok) {
    return jsonResponse({ ok: false, code: auth.code, error: auth.error }, auth.status);
  }

  const url = new URL(request.url);
  const q = String(url.searchParams.get("q") || "").trim();
  if (!q) {
    return jsonResponse({ ok: false, error: "กรุณาระบุคำค้นหา" }, 400);
  }

  const latRaw = url.searchParams.get("lat");
  const lonRaw = url.searchParams.get("lon");
  const lat = latRaw !== null && latRaw !== "" ? Number(latRaw) : NaN;
  const lon = lonRaw !== null && lonRaw !== "" ? Number(lonRaw) : NaN;

  const latBucket = Number.isFinite(lat) ? lat.toFixed(2) : "none";
  const lonBucket = Number.isFinite(lon) ? lon.toFixed(2) : "none";
  const cacheKey = await sha256Hex(`search:v2:${q.toLowerCase()}:${latBucket}:${lonBucket}`);

  const db = env.JAECOO_DB;
  await ensureMapsCacheTable(db);

  const cached = await db
    .prepare(`SELECT payload_json, expires_at FROM maps_cache WHERE cache_key = ?`)
    .bind(cacheKey)
    .first();

  if (cached && Date.now() < Date.parse(cached.expires_at)) {
    const parsed = JSON.parse(cached.payload_json);
    return jsonResponse({ ok: true, cached: true, results: parsed });
  }

  const catInfo = detectCategoryTag(q);
  const tasks = [
    searchLongdo(q, lat, lon, env.LONGDO_API_KEY).catch(() => []),
    searchPhoton(q, lat, lon).catch(() => [])
  ];
  if (catInfo) {
    tasks.push(searchOverpassCategory(catInfo.osmFilter, lat, lon).catch(() => []));
    if (catInfo.photonQ) {
      tasks.push(searchPhoton(catInfo.photonQ, lat, lon).catch(() => []));
    }
  }

  const settled = await Promise.all(tasks);
  const merged = settled.flat();
  const combined = deduplicatePlaces(merged, lat, lon);

  if (combined.length > 0) {
    const now = new Date().toISOString();
    const expiresAt = new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString();
    await db
      .prepare(
        `INSERT INTO maps_cache (cache_key, payload_json, expires_at, updated_at)
         VALUES (?, ?, ?, ?)
         ON CONFLICT(cache_key) DO UPDATE SET
           payload_json = excluded.payload_json,
           expires_at = excluded.expires_at,
           updated_at = excluded.updated_at`
      )
      .bind(cacheKey, JSON.stringify(combined), expiresAt, now)
      .run();
  }

  return jsonResponse({
    ok: true,
    cached: false,
    longdoEnabled: Boolean(env.LONGDO_API_KEY),
    results: combined
  });
}
