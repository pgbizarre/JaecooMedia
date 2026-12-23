import { authenticatePremiumSession, requireDb } from "../../../../_premium.js";

// Transparent 1x1 PNG fallback when TOMTOM_API_KEY is missing or upstream fails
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
        "Cache-Control": "public, max-age=300",
        "X-Traffic-Status": "missing-key"
      }
    });
  }

  const key = encodeURIComponent(env.TOMTOM_API_KEY);
  const candidates = [
    `https://api.tomtom.com/traffic/map/4/tile/flow/relative0/${z}/${x}/${y}.png?key=${key}&tileSize=256&thickness=10`,
    `https://api.tomtom.com/maps/orbis/traffic/tile/flow/${z}/${x}/${y}.png?apiVersion=1&key=${key}&style=relative0&tileSize=256`
  ];

  let lastStatus = 0;
  for (const upstreamUrl of candidates) {
    const upstream = await fetch(upstreamUrl, {
      headers: { "User-Agent": "JaecooGMaps/1.5" }
    }).catch(() => null);
    if (upstream && upstream.ok) {
      const headers = new Headers();
      headers.set("Content-Type", upstream.headers.get("Content-Type") || "image/png");
      headers.set("Cache-Control", "public, max-age=90");
      headers.set("X-Traffic-Status", "ok");
      return new Response(upstream.body, { status: 200, headers });
    }
    if (upstream) lastStatus = upstream.status;
  }

  return new Response(TRANSPARENT_PNG, {
    status: 200,
    headers: {
      "Content-Type": "image/png",
      "Cache-Control": "no-store",
      "X-Traffic-Status": `upstream-${lastStatus || "err"}`
    }
  });
}
