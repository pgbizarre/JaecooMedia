import { isAuthorized, jsonResponse, readSiteData, writeSiteData } from "./_shared.js";
import { recordEvent } from "./_analytics.js";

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
  try {
    await recordEvent(context.env, context.request, {
      eventType: "admin_edit",
      target: "site_config",
      label: "Admin บันทึกการตั้งค่าเว็บ / ไฟล์ดาวน์โหลด"
    });
  } catch (_) {}
  return jsonResponse({ ok: true });
}
