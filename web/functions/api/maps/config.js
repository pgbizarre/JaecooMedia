import { jsonResponse } from "../_shared.js";
import { authenticatePremiumSession, requireDb } from "../_premium.js";

export async function onRequestGet(context) {
  const { request, env } = context;
  const dbErr = requireDb(env);
  if (dbErr) return dbErr;

  const auth = await authenticatePremiumSession(request, env);
  if (!auth.ok) {
    return jsonResponse({ ok: false, code: auth.code, error: auth.error }, auth.status);
  }

  return jsonResponse({
    ok: true,
    longdoEnabled: Boolean(env.LONGDO_API_KEY),
    trafficEnabled: Boolean(env.TOMTOM_API_KEY),
    orsEnabled: Boolean(env.ORS_API_KEY),
    basemapDarkStyle: "https://tiles.openfreemap.org/styles/dark",
    basemapLightStyle: "https://tiles.openfreemap.org/styles/liberty"
  });
}
