import { jsonResponse } from "../_shared.js";
import {
  ensurePremiumSchema,
  hashPassword,
  isValidEmail,
  normalizeEmail,
  requireDb,
  sha256Hex,
  timingSafeEqualHex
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
  const code = String(body.code || "").trim();
  const newPassword = String(body.newPassword || "");

  if (!isValidEmail(email) || code.length < 4 || newPassword.length < 6) {
    return jsonResponse(
      { ok: false, error: "กรุณากรอกอีเมล รหัส OTP และรหัสผ่านใหม่ (อย่างน้อย 6 ตัวอักษร)" },
      400
    );
  }

  const db = env.JAECOO_DB;
  await ensurePremiumSchema(db);

  const user = await db.prepare(`SELECT * FROM premium_users WHERE email = ?`).bind(email).first();
  if (!user || !user.reset_code_hash || !user.reset_expires_at) {
    return jsonResponse({ ok: false, error: "รหัส OTP ไม่ถูกต้องหรือยังไม่ได้ขอรหัส" }, 400);
  }

  if (Date.now() > Date.parse(user.reset_expires_at)) {
    return jsonResponse({ ok: false, error: "รหัส OTP หมดอายุแล้ว กรุณาขอรหัสใหม่อีกครั้ง" }, 400);
  }

  const candidateHash = await sha256Hex(`${email}:${code}`);
  if (!timingSafeEqualHex(candidateHash, user.reset_code_hash)) {
    return jsonResponse({ ok: false, error: "รหัส OTP ไม่ถูกต้อง" }, 400);
  }

  const newHash = await hashPassword(newPassword);
  const now = new Date().toISOString();

  await db.batch([
    db
      .prepare(
        `UPDATE premium_users
         SET password_hash = ?, reset_code_hash = NULL, reset_code_hint = NULL, reset_expires_at = NULL, updated_at = ?
         WHERE id = ?`
      )
      .bind(newHash, now, user.id),
    // Revoke existing sessions on password reset so old leaked tokens are logged out
    db.prepare(`DELETE FROM premium_sessions WHERE user_id = ?`).bind(user.id)
  ]);

  return jsonResponse({
    ok: true,
    message: "ตั้งรหัสผ่านใหม่สำเร็จ! กรุณาเข้าสู่ระบบด้วยรหัสผ่านใหม่"
  });
}
