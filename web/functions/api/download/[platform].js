import { readSiteData } from "../_shared.js";
import { recordEvent } from "../_analytics.js";

export async function onRequestGet(context) {
  const { params, request, env } = context;
  const platform = params.platform;
  const data = await readSiteData(context);

  const activeId = data?.releases?.active?.[platform];
  const item =
    (data?.releases?.items || []).find((x) => x.id === activeId) ||
    (data?.releases?.items || []).find((x) => x.platform === platform);

  if (!item || !item.downloadUrl || item.available === false) {
    return new Response("No active installer available for this platform yet.", { status: 404 });
  }

  if (item.downloadUrl === `/api/download/${platform}`) {
    return new Response(
      "Installer binary has not been uploaded or linked to an external URL yet. Please configure via /admin.",
      { status: 404 }
    );
  }

  // Record download analytics on the server before redirecting (100% accurate even with AdBlockers)
  try {
    await recordEvent(env, request, {
      eventType: "download",
      target: platform,
      label: item.fileName || item.label || platform,
      version: item.version || ""
    });
  } catch (err) {
    console.error("Failed to record download event:", err);
  }

  const target = item.downloadUrl.startsWith("http")
    ? item.downloadUrl
    : new URL(item.downloadUrl, request.url).toString();
  return Response.redirect(target, 302);
}
