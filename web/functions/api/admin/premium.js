import { isAuthorized, jsonResponse } from "../_shared.js";
import {
  ensurePremiumSchema,
  generateSixDigitCode,
  getPremiumConfig,
  hashPassword,
  isUserExpired,
  isValidEmail,
  normalizeEmail,
  requireDb,
  sha256Hex
} from "../_premium.js";

export async function onRequestGet(context) {
  const { request, env } = context;
  if (!isAuthorized(request, env)) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  const dbErr = requireDb(env);
  if (dbErr) return dbErr;

  const db = env.JAECOO_DB;
  await ensurePremiumSchema(db);

  const { results } = await db
    .prepare(
      `SELECT id, email, display_name, is_active, expires_at, bound_device_id, bound_device_label,
              bound_at, reset_code_hint, reset_expires_at, note, last_login_at, created_at, updated_at
       FROM premium_users
       ORDER BY id DESC`
    )
    .all();

  const users = (results || []).map((u) => {
    const resetValid =
      u.reset_code_hint && u.reset_expires_at && Date.now() < Date.parse(u.reset_expires_at);
    return {
      id: u.id,
      email: u.email,
      displayName: u.display_name || "",
      isActive: Number(u.is_active) === 1,
      isExpired: isUserExpired(u.expires_at),
      expiresAt: u.expires_at || "",
      boundDeviceId: u.bound_device_id || "",
      boundDeviceLabel: u.bound_device_label || "",
      boundAt: u.bound_at || "",
      activeResetCode: resetValid ? u.reset_code_hint : "",
      resetExpiresAt: resetValid ? u.reset_expires_at : "",
      note: u.note || "",
      lastLoginAt: u.last_login_at || "",
      createdAt: u.created_at || ""
    };
  });

  const config = await getPremiumConfig(db);
  return jsonResponse({ ok: true, users, config });
}

export async function onRequestPost(context) {
  const { request, env } = context;
  if (!isAuthorized(request, env)) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  const dbErr = requireDb(env);
  if (dbErr) return dbErr;

  let body = {};
  try {
    body = await request.json();
  } catch {
    return jsonResponse({ ok: false, error: "Invalid JSON" }, 400);
  }

  const db = env.JAECOO_DB;
  await ensurePremiumSchema(db);

  const action = String(body.action || "").trim();
  const now = new Date().toISOString();

  if (action === "create") {
    const email = normalizeEmail(body.email);
    const password = String(body.password || "");
    const displayName = String(body.displayName || "").trim();
    const expiresAt = String(body.expiresAt || "").trim() || null;
    const note = String(body.note || "").trim();

    if (!isValidEmail(email)) {
      return jsonResponse({ ok: false, error: "รูปแบบอีเมลไม่ถูกต้อง" }, 400);
    }
    if (password.length < 6) {
      return jsonResponse({ ok: false, error: "รหัสผ่านต้องยาวอย่างน้อย 6 ตัวอักษร" }, 400);
    }
    const existing = await db.prepare(`SELECT id FROM premium_users WHERE email = ?`).bind(email).first();
    if (existing) {
      return jsonResponse({ ok: false, error: "อีเมลนี้มีอยู่ในระบบแล้ว" }, 409);
    }

    const pwHash = await hashPassword(password);
    await db
      .prepare(
        `INSERT INTO premium_users (email, password_hash, display_name, is_active, expires_at, note, created_at, updated_at)
         VALUES (?, ?, ?, 1, ?, ?, ?, ?)`
      )
      .bind(email, pwHash, displayName, expiresAt, note, now, now)
      .run();

    return jsonResponse({ ok: true, message: `สร้างบัญชี Premium สำหรับ ${email} แล้ว` });
  }

  if (action === "update") {
    const id = Number(body.id);
    if (!Number.isFinite(id)) return jsonResponse({ ok: false, error: "Missing user id" }, 400);

    const user = await db.prepare(`SELECT * FROM premium_users WHERE id = ?`).bind(id).first();
    if (!user) return jsonResponse({ ok: false, error: "ไม่พบบัญชี" }, 404);

    const isActive = body.isActive === undefined ? Number(user.is_active) : (body.isActive ? 1 : 0);
    const displayName = body.displayName !== undefined ? String(body.displayName).trim() : user.display_name;
    const expiresAt = body.expiresAt !== undefined ? (String(body.expiresAt).trim() || null) : user.expires_at;
    const note = body.note !== undefined ? String(body.note).trim() : user.note;

    let pwHash = user.password_hash;
    const newPassword = String(body.newPassword || "");
    if (newPassword) {
      if (newPassword.length < 6) {
        return jsonResponse({ ok: false, error: "รหัสผ่านใหม่ต้องยาวอย่างน้อย 6 ตัวอักษร" }, 400);
      }
      pwHash = await hashPassword(newPassword);
    }

    await db
      .prepare(
        `UPDATE premium_users
         SET is_active = ?, display_name = ?, expires_at = ?, note = ?, password_hash = ?, updated_at = ?
         WHERE id = ?`
      )
      .bind(isActive, displayName, expiresAt, note, pwHash, now, id)
      .run();

    if (isActive !== 1 || newPassword) {
      await db.prepare(`DELETE FROM premium_sessions WHERE user_id = ?`).bind(id).run();
    }

    return jsonResponse({ ok: true, message: "อัปเดตบัญชีแล้ว" });
  }

  if (action === "unbind") {
    const id = Number(body.id);
    if (!Number.isFinite(id)) return jsonResponse({ ok: false, error: "Missing user id" }, 400);

    await db.batch([
      db
        .prepare(
          `UPDATE premium_users
           SET bound_device_id = NULL, bound_device_label = '', bound_at = NULL, updated_at = ?
           WHERE id = ?`
        )
        .bind(now, id),
      db.prepare(`DELETE FROM premium_sessions WHERE user_id = ?`).bind(id)
    ]);

    return jsonResponse({ ok: true, message: "ปลดล็อกเครื่องเดิมแล้ว ลูกค้าสามารถล็อกอินเครื่องใหม่ได้" });
  }

  if (action === "generate_reset_code") {
    const id = Number(body.id);
    if (!Number.isFinite(id)) return jsonResponse({ ok: false, error: "Missing user id" }, 400);

    const user = await db.prepare(`SELECT id, email FROM premium_users WHERE id = ?`).bind(id).first();
    if (!user) return jsonResponse({ ok: false, error: "ไม่พบบัญชี" }, 404);

    const code = generateSixDigitCode();
    const codeHash = await sha256Hex(`${user.email}:${code}`);
    const expiresAt = new Date(Date.now() + 30 * 60 * 1000).toISOString();

    await db
      .prepare(
        `UPDATE premium_users
         SET reset_code_hash = ?, reset_code_hint = ?, reset_expires_at = ?, updated_at = ?
         WHERE id = ?`
      )
      .bind(codeHash, code, expiresAt, now, id)
      .run();

    return jsonResponse({ ok: true, code, expiresAt, message: `สร้างรหัส OTP ${code} แล้ว (ใช้ได้ 30 นาที)` });
  }

  if (action === "delete") {
    const id = Number(body.id);
    if (!Number.isFinite(id)) return jsonResponse({ ok: false, error: "Missing user id" }, 400);

    await db.batch([
      db.prepare(`DELETE FROM premium_sessions WHERE user_id = ?`).bind(id),
      db.prepare(`DELETE FROM premium_users WHERE id = ?`).bind(id)
    ]);
    return jsonResponse({ ok: true, message: "ลบบัญชีแล้ว" });
  }

  if (action === "set_apk") {
    const apkKey = String(body.gmapsApkKey || "").trim();
    const versionName = String(body.gmapsVersionName || "").trim();
    const versionCode = Number(body.gmapsVersionCode || 0);
    const sizeBytes = Number(body.gmapsSizeBytes || 0);

    if (!apkKey.startsWith("private-premium/")) {
      return jsonResponse({ ok: false, error: "APK Key ต้องอยู่ภายใต้โฟลเดอร์ private-premium/" }, 400);
    }

    await db
      .prepare(
        `INSERT INTO premium_config (id, gmaps_apk_key, gmaps_version_name, gmaps_version_code, gmaps_size_bytes, updated_at)
         VALUES (1, ?, ?, ?, ?, ?)
         ON CONFLICT(id) DO UPDATE SET
           gmaps_apk_key = excluded.gmaps_apk_key,
           gmaps_version_name = excluded.gmaps_version_name,
           gmaps_version_code = excluded.gmaps_version_code,
           gmaps_size_bytes = excluded.gmaps_size_bytes,
           updated_at = excluded.updated_at`
      )
      .bind(apkKey, versionName, versionCode, sizeBytes, now)
      .run();

    return jsonResponse({ ok: true, message: "บันทึกไฟล์ JaecooGMaps Premium สำหรับดาวน์โหลดผ่าน Auth แล้ว" });
  }

  return jsonResponse({ ok: false, error: "Unknown action" }, 400);
}
