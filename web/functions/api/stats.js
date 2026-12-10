import { jsonResponse } from "./_shared.js";
import { getPublicDownloadCounts } from "./_analytics.js";

export async function onRequestGet(context) {
  try {
    const stats = await getPublicDownloadCounts(context.env);
    return jsonResponse(stats);
  } catch (err) {
    return jsonResponse({ error: err.message || "Failed to load stats" }, 500);
  }
}
