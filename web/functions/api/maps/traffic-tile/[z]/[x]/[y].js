import { authenticatePremiumSession, requireDb } from "../../../../_premium.js";

// Transparent 1x1 PNG fallback when TOMTOM_API_KEY is not configured yet
const TRANSPARENT_PNG = Uint8Array.from([
  137, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 73, 72, 68, 82, 0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0,
  0, 31, 21, 196, 137, 0, 0, 0, 11, 73, 68, 65, 84, 120, 156, 99, 96, 0, 2, 0, 0, 5, 0, 1, 13, 10,
  45, 180, 0, 0, 0, 0, 73, 69, 78, 68, 174, 66, 96, 130
]);

export async function onRequestGet(context) {
  const { request, env, params } = context;
  const dbErr = requireDb(env);
  if (dbErr) return dbErr;

  const auth = await authenticatePremiumSession(request, env);
  if (!auth.ok) {
    return new Response("Unauthorized", { status: auth.status });
  }

  const z = Number(params.z);
  const x = Number(params.x);
  const y = Number(String(params.y || "").replace(/\.png$/i, ""));
  if (!Number.isInteger(z) || !Number.isInteger(x) || !Number.isInteger(y) || z < 0 || z > 22) {
    return new Response("Invalid tile coords", { status: 400 });
  }

  if (!env.TOMTOM_API_KEY) {
    return new Response(TRANSPARENT_PNG, {
      status: 200,
      headers: {
        "Content-Type": "image/png",
        "Cache-Control": "public, max-age=300"
      }
    });
  }

  const upstreamUrl =
    `https://api.tomtom.com/traffic/map/4/tile/flow/relative0/${z}/${x}/${y}.png` +
    `?key=${encodeURIComponent(env.TOMTOM_API_KEY)}&tileSize=256&thickness=8`;

  const upstream = await fetch(upstreamUrl, {
    cf: { cacheTtl: 90, cacheEverything: true }
  });

  if (!upstream.ok) {
    return new Response(TRANSPARENT_PNG, {
      status: 200,
      headers: {
        "Content-Type": "image/png",
        "Cache-Control": "no-store"
      }
    });
  }

  const headers = new Headers();
  headers.set("Content-Type", upstream.headers.get("Content-Type") || "image/png");
  headers.set("Cache-Control", "public, max-age=90");
  return new Response(upstream.body, { status: 200, headers });
}
