import { jsonResponse } from "../_shared.js";
import { authenticatePremiumSession, requireDb } from "../_premium.js";

async function probeTomTomTraffic(apiKey) {
  if (!apiKey) return { ok: false, reason: "missing-key" };
  const key = encodeURIComponent(apiKey);
  const probes = [
    ["v4-relative0", `https://api.tomtom.com/traffic/map/4/tile/flow/relative0/14/12770/7580.png?key=${key}&tileSize=256`],
    ["orbis-flow", `https://api.tomtom.com/maps/orbis/traffic/tile/flow/14/12770/7580.png?apiVersion=1&key=${key}&style=relative0&tileSize=256`]
  ];
  for (const [label, url] of probes) {
    const res = await fetch(url, { headers: { "User-Agent": "JaecooGMaps/1.5" } }).catch(() => null);
    if (res && res.ok) {
      return { ok: true, reason: label };
    }
  }
  return { ok: false, reason: "upstream-rejected" };
}

export async function onRequestGet(context) {
  const { request, env } = context;
  const dbErr = requireDb(env);
  if (dbErr) return dbErr;

  const auth = await authenticatePremiumSession(request, env);
  if (!auth.ok) {
    return jsonResponse({ ok: false, code: auth.code, error: auth.error }, auth.status);
  }

  const probe = await probeTomTomTraffic(env.TOMTOM_API_KEY);

  return jsonResponse({
    ok: true,
    longdoEnabled: Boolean(env.LONGDO_API_KEY),
    trafficEnabled: Boolean(env.TOMTOM_API_KEY),
    trafficProbe: probe.reason,
    orsEnabled: Boolean(env.ORS_API_KEY),
    basemapDarkStyle: "https://tiles.openfreemap.org/styles/dark",
    basemapLightStyle: "https://tiles.openfreemap.org/styles/liberty"
  });
}
