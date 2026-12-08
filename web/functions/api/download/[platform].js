import { readSiteData } from "../_shared.js";

export async function onRequestGet(context) {
  const { params, request } = context;
  const platform = params.platform;
  const data = await readSiteData(context);

  const activeId = data?.releases?.active?.[platform];
  const item =
    (data?.releases?.items || []).find((x) => x.id === activeId) ||
    (data?.releases?.items || []).find((x) => x.platform === platform);

  if (!item || !item.downloadUrl || item.available === false) {
    return new Response("No active installer available for this platform yet.", { status: 404 });
  }

  // Avoid self-redirect loop if downloadUrl still points to /api/download/<platform>
  if (item.downloadUrl === `/api/download/${platform}`) {
    return new Response(
      "Installer binary has not been uploaded to R2 or linked to an external URL yet. Please upload via /admin.",
      { status: 404 }
    );
  }

  const target = item.downloadUrl.startsWith("http")
    ? item.downloadUrl
    : new URL(item.downloadUrl, request.url).toString();
  return Response.redirect(target, 302);
}
