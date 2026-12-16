import { jsonResponse } from "../_shared.js";
import {
  ensurePremiumSchema,
  generateRandomToken,
  getPremiumConfig,
  isUserExpired,
  isValidEmail,
  normalizeDeviceId,
  normalizeEmail,
  requireDb,
  sha256Hex,
  verifyPassword
} from "../_premium.js";

export async function onRequestPost(context) {
  const { request, env } = context;
  const dbErr = requireDb(env);
  if (dbErr) return dbErr;

  let body = {};
  try {
    body = await request.json();
  } catch {
    return jsonResponse({ ok: false, error: "ข้อมูล JSON ไม่ถูกต้อง" }, 400);
  }

  const email = normalizeEmail(body.email);
  const password = String(body.password || "");
  const deviceId = normalizeDeviceId(body.deviceId);
  const deviceLabel = String(body.deviceLabel || "").trim().slice(0, 120);

  if (!isValidEmail(email) || !password) {
    return jsonResponse({ ok: false, error: "กรุณากรอกอีเมลและรหัสผ่านให้ครบถ้วน" }, 400);
  }
  if (deviceId.length < 8) {
    return jsonResponse({ ok: false, error: "ไม่พบรหัสอุปกรณ์ (Device ID) สำหรับยืนยันสิทธิ์ 1 เครื่อง" }, 400);
  }

  const db = env.JAECOO_DB;
  await ensurePremiumSchema(db);

  const user = await db.prepare(`SELECT * FROM premium_users WHERE email = ?`).bind(email).first();
  if (!user) {
    return jsonResponse({ ok: false, code: "INVALID_CREDENTIALS", error: "อีเมลหรือรหัสผ่านไม่ถูกต้อง" }, 401);
  }

  const passwordValid = await verifyPassword(password, user.password_hash);
  if (!passwordValid) {
    return jsonResponse({ ok: false, code: "INVALID_CREDENTIALS", error: "อีเมลหรือรหัสผ่านไม่ถูกต้อง" }, 401);
  }

  if (Number(user.is_active) !== 1) {
    return jsonResponse(
      { ok: false, code: "ACCOUNT_DISABLED", error: "บัญชีนี้ถูกปิดการใช้งาน กรุณาติดต่อ Admin Line ID: pgstorepg" },
      403
    );
  }

  if (isUserExpired(user.expires_at)) {
    return jsonResponse(
      { ok: false, code: "ACCOUNT_EXPIRED", error: "สิทธิ์ Premium หมดอายุแล้ว กรุณาต่ออายุที่ Line ID: pgstorepg" },
      403
    );
  }

  const now = new Date().toISOString();
  let boundAt = user.bound_at;
  if (!user.bound_device_id) {
    boundAt = now;
    await db
      .prepare(
        `UPDATE premium_users
         SET bound_device_id = ?, bound_device_label = ?, bound_at = ?, last_login_at = ?, updated_at = ?
         WHERE id = ?`
      )
      .bind(deviceId, deviceLabel, now, now, now, user.id)
      .run();
  } else if (user.bound_device_id !== deviceId) {
    return jsonResponse(
      {
        ok: false,
        code: "DEVICE_MISMATCH",
        error: "บัญชีนี้ถูกผูกกับรถ/อุปกรณ์อีกเครื่องแล้ว (จำกัด 1 รหัส ต่อ 1 เครื่องเท่านั้น) หากต้องการย้ายเครื่องกรุณาติดต่อ Line ID: pgstorepg"
      },
      403
    );
  } else {
    await db
      .prepare(
        `UPDATE premium_users
         SET bound_device_label = CASE WHEN ? != '' THEN ? ELSE bound_device_label END,
             last_login_at = ?, updated_at = ?
         WHERE id = ?`
      )
      .bind(deviceLabel, deviceLabel, now, now, user.id)
      .run();
  }

  const rawToken = generateRandomToken(32);
  const tokenHash = await sha256Hex(rawToken);
  const sessionExpires = new Date(Date.now() + 90 * 24 * 60 * 60 * 1000).toISOString();

  await db
    .prepare(
      `INSERT INTO premium_sessions (token_hash, user_id, device_id, expires_at, created_at)
       VALUES (?, ?, ?, ?, ?)`
    )
    .bind(tokenHash, user.id, deviceId, sessionExpires, now)
    .run();

  const cfg = await getPremiumConfig(db);

  return jsonResponse({
    ok: true,
    token: rawToken,
    user: {
      email: user.email,
      displayName: user.display_name || user.email,
      expiresAt: user.expires_at || null,
      boundDeviceId: deviceId,
      boundDeviceLabel: deviceLabel || user.bound_device_label || "",
      boundAt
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
