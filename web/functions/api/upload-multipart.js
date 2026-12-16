import { isAuthorized, jsonResponse, sanitizeFileName } from "./_shared.js";

export async function onRequestPost(context) {
  const { request, env } = context;
  if (!isAuthorized(request, env)) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  if (!env.JAECOO_R2) {
    return jsonResponse({ error: "JAECOO_R2 bucket binding is not configured" }, 500);
  }

  const url = new URL(request.url);
  const action = url.searchParams.get("action");

  if (action === "start") {
    const fileName = sanitizeFileName(url.searchParams.get("filename") || "installer.bin");
    const folder = (url.searchParams.get("folder") || "installers").replace(/[^a-zA-Z0-9/_-]/g, "");
    const key = `${folder}/${Date.now()}-${fileName}`;
    const mpu = await env.JAECOO_R2.createMultipartUpload(key);
    return jsonResponse({ ok: true, key, uploadId: mpu.uploadId, fileName });
  }

  if (action === "complete") {
    const key = url.searchParams.get("key") || "";
    const uploadId = url.searchParams.get("uploadId") || "";
    const fileName = url.searchParams.get("filename") || key.split("/").pop();
    const sizeBytes = Number(url.searchParams.get("sizeBytes") || 0);
    const body = await request.json();

    const mpu = env.JAECOO_R2.resumeMultipartUpload(key, uploadId);
    await mpu.complete(body.parts || []);
    return jsonResponse({
      ok: true,
      key,
      fileName,
      sizeBytes,
      url: key.startsWith("private-premium/") ? null : `/api/files/${key}`
    });
  }

  return jsonResponse({ error: "Unknown multipart action" }, 400);
}

export async function onRequestPut(context) {
  const { request, env } = context;
  if (!isAuthorized(request, env)) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  if (!env.JAECOO_R2) {
    return jsonResponse({ error: "JAECOO_R2 bucket binding is not configured" }, 500);
  }

  const url = new URL(request.url);
  const key = url.searchParams.get("key") || "";
  const uploadId = url.searchParams.get("uploadId") || "";
  const partNumber = Number(url.searchParams.get("partNumber") || 1);

  const mpu = env.JAECOO_R2.resumeMultipartUpload(key, uploadId);
  const uploaded = await mpu.uploadPart(partNumber, request.body);
  return jsonResponse({ partNumber: uploaded.partNumber, etag: uploaded.etag });
}
