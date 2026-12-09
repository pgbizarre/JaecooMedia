import { jsonResponse } from "./_shared.js";
import { recordEvent } from "./_analytics.js";

const ALLOWED_TYPES = new Set([
  "page_view",
  "download",
  "howto_tab",
  "coffee_view",
  "coffee_click"
]);

export async function onRequestPost(context) {
  const { request, env } = context;
  try {
    const body = await request.json();
    const eventType = String(body?.eventType || "");
    if (!ALLOWED_TYPES.has(eventType)) {
      return jsonResponse({ ok: false, error: "Invalid eventType" }, 400);
    }
    const result = await recordEvent(env, request, {
      eventType,
      target: body?.target || "/",
      label: body?.label || body?.target || "",
      version: body?.version || "",
      meta: body?.meta || null
    });
    return jsonResponse({ ok: true, engine: result.engine });
  } catch (err) {
    return jsonResponse({ ok: false, error: String(err?.message || err) }, 400);
  }
}
