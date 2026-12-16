import { jsonResponse } from "../_shared.js";
import { authenticatePremiumSession, getPremiumConfig, requireDb } from "../_premium.js";

async function handleVerify(context) {
  const { request, env } = context;
  const dbErr = requireDb(env);
  if (dbErr) return dbErr;

  const auth = await authenticatePremiumSession(request, env);
  if (!auth.ok) {
    return jsonResponse({ ok: false, code: auth.code, error: auth.error }, auth.status);
  }

  const cfg = await getPremiumConfig(env.JAECOO_DB);
  return jsonResponse({
    ok: true,
    user: {
      email: auth.user.email,
      displayName: auth.user.display_name || auth.user.email,
      expiresAt: auth.user.expires_at || null,
      boundDeviceId: auth.user.bound_device_id,
      boundDeviceLabel: auth.user.bound_device_label || "",
      boundAt: auth.user.bound_at || null
    },
    gmaps: {
      available: Boolean(cfg.gmapsApkKey),
      versionName: cfg.gmapsVersionName,
      versionCode: cfg.gmapsVersionCode,
      sizeBytes: cfg.gmapsSizeBytes,
      updatedAt: cfg.updatedAt
    }
  });
}

export async function onRequestGet(context) {
  return handleVerify(context);
}

export async function onRequestPost(context) {
  return handleVerify(context);
}
