import { isAuthorized, jsonResponse, readSiteData, writeSiteData } from "./_shared.js";
import { getCountryFromRequest, recordEvent } from "./_analytics.js";

export async function onRequestGet(context) {
  const data = await readSiteData(context);
  const country = getCountryFromRequest(context.request) || "TH";
  const suggestedLang = country.toUpperCase() === "TH" ? "th" : "en";
  return jsonResponse({
    ...data,
    _locale: {
      country,
      suggestedLang
    }
  });
}

export async function onRequestPut(context) {
  if (!isAuthorized(context.request, context.env)) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  const payload = await context.request.json();
  if (!payload || !payload.site || !payload.releases || !payload.howto) {
    return jsonResponse({ error: "Invalid site-data structure" }, 400);
  }
  // Never persist transient _locale metadata back into site_data_v1
  const cleanPayload = { ...payload };
  delete cleanPayload._locale;

  await writeSiteData(context, cleanPayload);
  try {
    await recordEvent(context.env, context.request, {
      eventType: "admin_edit",
      target: "site_config",
      label: "Admin บันทึกการตั้งค่าเว็บ / ไฟล์ดาวน์โหลด"
    });
  } catch (_) {}
  return jsonResponse({ ok: true });
}
