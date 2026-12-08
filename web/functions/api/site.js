import { isAuthorized, jsonResponse, readSiteData, writeSiteData } from "./_shared.js";

export async function onRequestGet(context) {
  const data = await readSiteData(context);
  return jsonResponse(data);
}

export async function onRequestPut(context) {
  if (!isAuthorized(context.request, context.env)) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  const payload = await context.request.json();
  if (!payload || !payload.site || !payload.releases || !payload.howto) {
    return jsonResponse({ error: "Invalid site-data structure" }, 400);
  }
  await writeSiteData(context, payload);
  return jsonResponse({ ok: true });
}
