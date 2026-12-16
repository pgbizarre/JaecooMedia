import { jsonResponse } from "../_shared.js";
import {
  ensurePremiumSchema,
  generateSixDigitCode,
  isValidEmail,
  normalizeEmail,
  requireDb,
  sha256Hex
} from "../_premium.js";

async function sendResetEmailViaResend(env, toEmail, code) {
  if (!env?.RESEND_API_KEY) return false;
  const from = env.MAIL_FROM || "JaecooGMaps <onboarding@resend.dev>";
  const res = await fetch("https://api.resend.com/emails", {
    method: "POST",
    headers: {
      Authorization: `Bearer ${env.RESEND_API_KEY}`,
      "Content-Type": "application/json"
    },
    body: JSON.stringify({
      from,
      to: [toEmail],
      subject: "รหัสยืนยันรีเซ็ตรหัสผ่าน JaecooGMaps Premium",
      html: `
        <div style="font-family:sans-serif;max-width:480px;margin:auto;padding:24px;background:#0f172a;color:#f8fafc;border-radius:12px;">
          <h2 style="color:#22d3ee;margin-top:0;">รีเซ็ตรหัสผ่าน JaecooGMaps Premium</h2>
          <p>คุณได้ร้องขอตั้งรหัสผ่านใหม่สำหรับบัญชี <b>${toEmail}</b></p>
          <p style="font-size:28px;font-weight:bold;letter-spacing:6px;color:#10b981;background:#1e293b;padding:14px 18px;border-radius:8px;text-align:center;">
            ${code}
          </p>
          <p style="color:#94a3b8;font-size:13px;">รหัสนี้มีอายุ 15 นาที หากไม่ได้ทำรายการนี้สามารถเพิกเฉยอีเมลนี้ได้</p>
        </div>
      `
    })
  });
  return res.ok;
}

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
  if (!isValidEmail(email)) {
    return jsonResponse({ ok: false, error: "กรุณากรอกอีเมลให้ถูกต้อง" }, 400);
  }

  const db = env.JAECOO_DB;
  await ensurePremiumSchema(db);

  const user = await db.prepare(`SELECT id, email, is_active FROM premium_users WHERE email = ?`).bind(email).first();
  if (!user) {
    // Do not leak whether an email exists unless explicit UX needs it; still return generic confirmation
    return jsonResponse({
      ok: true,
      emailSent: false,
      message: "หากอีเมลนี้ลงทะเบียนในระบบ รหัส OTP สำหรับตั้งรหัสผ่านใหม่จะถูกส่งให้ทางอีเมล (หรือขอรหัสผ่านจาก Admin Line ID: pgstorepg)"
    });
  }

  const code = generateSixDigitCode();
  const codeHash = await sha256Hex(`${email}:${code}`);
  const expiresAt = new Date(Date.now() + 15 * 60 * 1000).toISOString();
  const now = new Date().toISOString();

  await db
    .prepare(
      `UPDATE premium_users
       SET reset_code_hash = ?, reset_code_hint = ?, reset_expires_at = ?, updated_at = ?
       WHERE id = ?`
    )
    .bind(codeHash, code, expiresAt, now, user.id)
    .run();

  let emailSent = false;
  try {
    emailSent = await sendResetEmailViaResend(env, email, code);
  } catch (_) {
    emailSent = false;
  }

  return jsonResponse({
    ok: true,
    emailSent,
    message: emailSent
      ? "ส่งรหัส OTP 6 หลักไปยังอีเมลของคุณแล้ว (ใช้ได้ภายใน 15 นาที)"
      : "สร้างรหัส OTP 6 หลักแล้ว หากไม่ได้รับอีเมลสามารถทัก Line ID: pgstorepg เพื่อขอรับรหัสยืนยันจาก Admin ได้ทันที"
  });
}
