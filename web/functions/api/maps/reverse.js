import { jsonResponse } from "../_shared.js";
import { authenticatePremiumSession, requireDb } from "../_premium.js";

async function reverseLongdo(lat, lon, apiKey) {
  if (!apiKey) return null;
  const url =
    `https://api.longdo.com/map/services/address?lon=${encodeURIComponent(lon)}` +
    `&lat=${encodeURIComponent(lat)}&noelevation=1&key=${encodeURIComponent(apiKey)}`;
  const res = await fetch(url, { headers: { "User-Agent": "JaecooGMaps/1.5" } });
  if (!res.ok) return null;
  const data = await res.json().catch(() => null);
  if (!data) return null;

  const parts = [data.road, data.subdistrict, data.district, data.province].filter(Boolean);
  const name = String(data.aoi || data.road || data.subdistrict || "จุดที่เลือกบนแผนที่").trim();
  const address = parts.join(" ");
  return { name, address, source: "longdo" };
}

async function reversePhoton(lat, lon) {
  const url = `https://photon.komoot.io/reverse?lat=${encodeURIComponent(lat)}&lon=${encodeURIComponent(lon)}`;
  const res = await fetch(url, { headers: { "User-Agent": "JaecooGMaps/1.5" } });
  if (!res.ok) return null;
  const data = await res.json().catch(() => null);
  const props = data?.features?.[0]?.properties;
  if (!props) return null;
  const parts = [props.street, props.district, props.city, props.state, props.country].filter(Boolean);
  const name = String(props.name || props.street || props.district || "จุดที่เลือกบนแผนที่").trim();
  return { name, address: parts.join(" • "), source: "osm" };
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
  const lat = Number(url.searchParams.get("lat"));
  const lon = Number(url.searchParams.get("lon"));
  if (!Number.isFinite(lat) || !Number.isFinite(lon)) {
    return jsonResponse({ ok: false, error: "พิกัดไม่ถูกต้อง" }, 400);
  }

  const result =
    (await reverseLongdo(lat, lon, env.LONGDO_API_KEY).catch(() => null)) ||
    (await reversePhoton(lat, lon).catch(() => null)) || {
      name: "จุดที่ปักหมุดบนแผนที่",
      address: `${lat.toFixed(5)}, ${lon.toFixed(5)}`,
      source: "coords"
    };

  return jsonResponse({
    ok: true,
    lat,
    lon,
    ...result
  });
}
