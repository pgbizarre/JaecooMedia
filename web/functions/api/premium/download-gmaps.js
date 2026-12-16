import { jsonResponse } from "../_shared.js";
import { authenticatePremiumSession, getPremiumConfig, requireDb } from "../_premium.js";

export async function onRequestGet(context) {
  const { request, env } = context;
  const dbErr = requireDb(env);
  if (dbErr) return dbErr;

  if (!env.JAECOO_R2) {
    return jsonResponse({ ok: false, error: "ยังไม่ได้ตั้งค่า Cloudflare R2 bucket (JAECOO_R2)" }, 500);
  }

  const auth = await authenticatePremiumSession(request, env);
  if (!auth.ok) {
    return jsonResponse({ ok: false, code: auth.code, error: auth.error }, auth.status);
  }

  const cfg = await getPremiumConfig(env.JAECOO_DB);
  if (!cfg.gmapsApkKey) {
    return jsonResponse({ ok: false, error: "ยังไม่มีไฟล์ JaecooGMaps APK บนระบบหลังบ้าน กรุณาติดต่อ Admin" }, 404);
  }

  const obj = await env.JAECOO_R2.get(cfg.gmapsApkKey);
  if (!obj) {
    return jsonResponse({ ok: false, error: "ไม่พบไฟล์ APK ใน R2 Storage" }, 404);
  }

  const headers = new Headers();
  obj.writeHttpMetadata(headers);
  headers.set("Content-Type", "application/vnd.android.package-archive");
  headers.set("Content-Length", String(obj.size));
  const versionSuffix = cfg.gmapsVersionName ? `-v${cfg.gmapsVersionName}` : "";
  headers.set("Content-Disposition", `attachment; filename="JaecooGMaps${versionSuffix}.apk"`);
  headers.set("Cache-Control", "no-store, private");

  return new Response(obj.body, { headers });
}
