import { isAuthorized, jsonResponse, sanitizeFileName } from "./_shared.js";

const MAX_KV_FILE_BYTES = 20 * 1024 * 1024; // 20 MB safety cap (KV max is 25 MiB)

function guessContentType(fileName, headerType) {
  if (headerType && headerType !== "application/octet-stream") return headerType;
  const lower = String(fileName || "").toLowerCase();
  if (lower.endsWith(".png")) return "image/png";
  if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
  if (lower.endsWith(".webp")) return "image/webp";
  if (lower.endsWith(".gif")) return "image/gif";
  if (lower.endsWith(".svg")) return "image/svg+xml";
  return "application/octet-stream";
}

export async function onRequestPut(context) {
  const { request, env } = context;
  if (!isAuthorized(request, env)) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  if (!env.JAECOO_R2 && !env.JAECOO_KV) {
    return jsonResponse({ error: "Neither JAECOO_R2 nor JAECOO_KV binding is configured" }, 500);
  }

  const url = new URL(request.url);
  const rawName = url.searchParams.get("filename") || "upload.bin";
  const folder = (url.searchParams.get("folder") || "installers").replace(/[^a-zA-Z0-9/_-]/g, "");
  const fileName = sanitizeFileName(rawName);
  const key = `${folder}/${Date.now()}-${fileName}`;
  const contentType = guessContentType(fileName, request.headers.get("Content-Type"));

  const body = await request.arrayBuffer();

  if (env.JAECOO_R2) {
    await env.JAECOO_R2.put(key, body, {
      httpMetadata: { contentType }
    });
    return jsonResponse({
      ok: true,
      key,
      fileName,
      sizeBytes: body.byteLength,
      storage: "r2",
      url: key.startsWith("private-premium/") ? null : `/api/files/${key}`
    });
  }

  // Fallback to Cloudflare KV when R2 is not enabled (ideal for How-To / FAQ / QR images)
  if (body.byteLength > MAX_KV_FILE_BYTES) {
    return jsonResponse(
      { error: "ไฟล์ใหญ่เกิน 20MB (KV รองรับสูงสุด 20MB — สำหรับไฟล์ติดตั้งขนาดใหญ่ให้ใช้ลิงก์ GitHub Releases หรือเปิดใช้ R2)" },
      413
    );
  }

  await env.JAECOO_KV.put(`file:${key}`, body, {
    metadata: {
      contentType,
      fileName,
      sizeBytes: body.byteLength
    }
  });

  return jsonResponse({
    ok: true,
    key,
    fileName,
    sizeBytes: body.byteLength,
    storage: "kv",
    url: `/api/files/${key}`
  });
}
