const KV_KEY = "site_data_v1";

export function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store"
    }
  });
}

export function isAuthorized(request, env) {
  const expected = env.ADMIN_TOKEN || "jaecoo2026";
  const auth = request.headers.get("Authorization") || "";
  const token = auth.startsWith("Bearer ") ? auth.slice(7).trim() : "";
  return token.length > 0 && token === expected;
}

export async function readSiteData(context) {
  const { env, request } = context;
  if (env.JAECOO_KV) {
    const raw = await env.JAECOO_KV.get(KV_KEY);
    if (raw) {
      return JSON.parse(raw);
    }
  }
  const fallbackUrl = new URL("/data/site-data.json", request.url);
  const res = await env.ASSETS.fetch(fallbackUrl);
  return res.json();
}

export async function writeSiteData(context, data) {
  const { env } = context;
  if (!env.JAECOO_KV) {
    throw new Error("JAECOO_KV binding is not configured in Cloudflare Pages");
  }
  await env.JAECOO_KV.put(KV_KEY, JSON.stringify(data));
}

export function sanitizeFileName(name) {
  return (name || "file.bin").replace(/[^a-zA-Z0-9._-]/g, "_");
}
