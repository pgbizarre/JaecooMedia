import { isAuthorized, jsonResponse, sanitizeFileName } from "./_shared.js";

export async function onRequestPut(context) {
  const { request, env } = context;
  if (!isAuthorized(request, env)) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  if (!env.JAECOO_R2) {
    return jsonResponse({ error: "JAECOO_R2 bucket binding is not configured" }, 500);
  }

  const url = new URL(request.url);
  const rawName = url.searchParams.get("filename") || "upload.bin";
  const folder = (url.searchParams.get("folder") || "installers").replace(/[^a-zA-Z0-9/_-]/g, "");
  const fileName = sanitizeFileName(rawName);
  const key = `${folder}/${Date.now()}-${fileName}`;

  const body = await request.arrayBuffer();
  await env.JAECOO_R2.put(key, body, {
    httpMetadata: {
      contentType: request.headers.get("Content-Type") || "application/octet-stream"
    }
  });

  return jsonResponse({
    ok: true,
    key,
    fileName,
    sizeBytes: body.byteLength,
    url: `/api/files/${key}`
  });
}
