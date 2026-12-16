import { jsonResponse } from "./_shared.js";

let premiumSchemaReady = false;

export function normalizeEmail(email) {
  return String(email || "").trim().toLowerCase();
}

export function normalizeDeviceId(deviceId) {
  return String(deviceId || "").trim().slice(0, 128);
}

export function isValidEmail(email) {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email);
}

export function bytesToHex(bytes) {
  return Array.from(bytes)
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

export function hexToBytes(hex) {
  const clean = String(hex || "").trim();
  if (clean.length % 2 !== 0) return new Uint8Array(0);
  const out = new Uint8Array(clean.length / 2);
  for (let i = 0; i < out.length; i++) {
    out[i] = parseInt(clean.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

export function timingSafeEqualHex(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length || a.length === 0) {
    return false;
  }
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

export async function sha256Hex(input) {
  const data = new TextEncoder().encode(String(input || ""));
  const digest = await crypto.subtle.digest("SHA-256", data);
  return bytesToHex(new Uint8Array(digest));
}

export async function hashPassword(password) {
  const iterations = 100000;
  const salt = new Uint8Array(16);
  crypto.getRandomValues(salt);
  const keyMaterial = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(String(password)),
    { name: "PBKDF2" },
    false,
    ["deriveBits"]
  );
  const derived = await crypto.subtle.deriveBits(
    { name: "PBKDF2", salt, iterations, hash: "SHA-256" },
    keyMaterial,
    256
  );
  return `pbkdf2$${iterations}$${bytesToHex(salt)}$${bytesToHex(new Uint8Array(derived))}`;
}

export async function verifyPassword(password, storedHash) {
  const parts = String(storedHash || "").split("$");
  if (parts.length !== 4 || parts[0] !== "pbkdf2") return false;
  const iterations = Number(parts[1]);
  const salt = hexToBytes(parts[2]);
  const expectedHex = parts[3];
  if (!Number.isFinite(iterations) || iterations < 1000 || salt.length === 0) return false;

  const keyMaterial = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(String(password)),
    { name: "PBKDF2" },
    false,
    ["deriveBits"]
  );
  const derived = await crypto.subtle.deriveBits(
    { name: "PBKDF2", salt, iterations, hash: "SHA-256" },
    keyMaterial,
    256
  );
  return timingSafeEqualHex(bytesToHex(new Uint8Array(derived)), expectedHex);
}

export function generateRandomToken(byteCount = 32) {
  const buf = new Uint8Array(byteCount);
  crypto.getRandomValues(buf);
  return bytesToHex(buf);
}

export function generateSixDigitCode() {
  const buf = new Uint32Array(1);
  crypto.getRandomValues(buf);
  return String((buf[0] % 900000) + 100000);
}

export function requireDb(env) {
  if (!env?.JAECOO_DB) {
    return jsonResponse(
      { ok: false, error: "ยังไม่ได้ตั้งค่า Cloudflare D1 binding (JAECOO_DB)" },
      500
    );
  }
  return null;
}

export async function ensurePremiumSchema(db) {
  if (premiumSchemaReady) return;
  await db.batch([
    db.prepare(`
      CREATE TABLE IF NOT EXISTS premium_users (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        email TEXT UNIQUE NOT NULL,
        password_hash TEXT NOT NULL,
        display_name TEXT NOT NULL DEFAULT '',
        is_active INTEGER NOT NULL DEFAULT 1,
        expires_at TEXT,
        bound_device_id TEXT,
        bound_device_label TEXT NOT NULL DEFAULT '',
        bound_at TEXT,
        reset_code_hash TEXT,
        reset_code_hint TEXT,
        reset_expires_at TEXT,
        note TEXT NOT NULL DEFAULT '',
        last_login_at TEXT,
        created_at TEXT NOT NULL,
        updated_at TEXT NOT NULL
      )
    `),
    db.prepare(`
      CREATE TABLE IF NOT EXISTS premium_sessions (
        token_hash TEXT PRIMARY KEY,
        user_id INTEGER NOT NULL,
        device_id TEXT NOT NULL,
        expires_at TEXT NOT NULL,
        created_at TEXT NOT NULL
      )
    `),
    db.prepare(`
      CREATE TABLE IF NOT EXISTS premium_config (
        id INTEGER PRIMARY KEY CHECK (id = 1),
        gmaps_apk_key TEXT NOT NULL DEFAULT '',
        gmaps_version_name TEXT NOT NULL DEFAULT '',
        gmaps_version_code INTEGER NOT NULL DEFAULT 0,
        gmaps_size_bytes INTEGER NOT NULL DEFAULT 0,
        updated_at TEXT NOT NULL
      )
    `),
    db.prepare(`CREATE INDEX IF NOT EXISTS idx_premium_users_email ON premium_users(email)`),
    db.prepare(`CREATE INDEX IF NOT EXISTS idx_premium_sessions_user ON premium_sessions(user_id)`)
  ]);
  premiumSchemaReady = true;
}

export function isUserExpired(expiresAt) {
  if (!expiresAt) return false;
  const raw = String(expiresAt).trim();
  if (!raw) return false;
  // Support YYYY-MM-DD (valid through end of Bangkok day UTC+7) or full ISO timestamp
  const ts = /^\d{4}-\d{2}-\d{2}$/.test(raw)
    ? Date.parse(`${raw}T23:59:59+07:00`)
    : Date.parse(raw);
  if (!Number.isFinite(ts)) return false;
  return Date.now() > ts;
}

export async function getPremiumConfig(db) {
  const row = await db
    .prepare(
      `SELECT gmaps_apk_key, gmaps_version_name, gmaps_version_code, gmaps_size_bytes, updated_at
       FROM premium_config WHERE id = 1`
    )
    .first();
  if (!row) {
    return {
      gmapsApkKey: "",
      gmapsVersionName: "",
      gmapsVersionCode: 0,
      gmapsSizeBytes: 0,
      updatedAt: null
    };
  }
  return {
    gmapsApkKey: row.gmaps_apk_key || "",
    gmapsVersionName: row.gmaps_version_name || "",
    gmapsVersionCode: Number(row.gmaps_version_code || 0),
    gmapsSizeBytes: Number(row.gmaps_size_bytes || 0),
    updatedAt: row.updated_at || null
  };
}

export async function authenticatePremiumSession(request, env) {
  const auth = request.headers.get("Authorization") || "";
  const url = new URL(request.url);
  const bearer = auth.startsWith("Bearer ") ? auth.slice(7).trim() : (url.searchParams.get("token") || "").trim();
  const deviceId = normalizeDeviceId(
    request.headers.get("X-Device-Id") || url.searchParams.get("deviceId") || ""
  );

  if (!bearer || deviceId.length < 8) {
    return { ok: false, status: 401, code: "UNAUTHORIZED", error: "กรุณาเข้าสู่ระบบบัญชี Premium ก่อนใช้งาน" };
  }

  const db = env.JAECOO_DB;
  await ensurePremiumSchema(db);
  const tokenHash = await sha256Hex(bearer);

  const session = await db
    .prepare(`SELECT token_hash, user_id, device_id, expires_at FROM premium_sessions WHERE token_hash = ?`)
    .bind(tokenHash)
    .first();
  if (!session) {
    return { ok: false, status: 401, code: "SESSION_INVALID", error: "เซสชันหมดอายุหรือถูกยกเลิก กรุณาเข้าสู่ระบบใหม่" };
  }
  if (Date.now() > Date.parse(session.expires_at)) {
    await db.prepare(`DELETE FROM premium_sessions WHERE token_hash = ?`).bind(tokenHash).run();
    return { ok: false, status: 401, code: "SESSION_EXPIRED", error: "เซสชันหมดอายุ กรุณาเข้าสู่ระบบใหม่" };
  }
  if (session.device_id !== deviceId) {
    return { ok: false, status: 403, code: "DEVICE_MISMATCH", error: "รหัสเครื่องไม่ตรงกับบัญชีที่ผูกไว้ (จำกัด 1 บัญชี / 1 เครื่อง)" };
  }

  const user = await db
    .prepare(`SELECT * FROM premium_users WHERE id = ?`)
    .bind(session.user_id)
    .first();
  if (!user) {
    return { ok: false, status: 401, code: "USER_NOT_FOUND", error: "ไม่พบบัญชีผู้ใช้ในระบบ" };
  }
  if (Number(user.is_active) !== 1) {
    return { ok: false, status: 403, code: "ACCOUNT_DISABLED", error: "บัญชีนี้ถูกระงับการใช้งานชั่วคราว กรุณาติดต่อ Line ID: pgstorepg" };
  }
  if (isUserExpired(user.expires_at)) {
    return { ok: false, status: 403, code: "ACCOUNT_EXPIRED", error: "สิทธิ์ Premium หมดอายุแล้ว กรุณาต่ออายุผ่าน Line ID: pgstorepg" };
  }
  if (!user.bound_device_id || user.bound_device_id !== deviceId) {
    return {
      ok: false,
      status: 403,
      code: "DEVICE_MISMATCH",
      error: "บัญชีนี้ถูกปลดล็อกหรือเปลี่ยนเครื่องแล้ว กรุณาเข้าสู่ระบบใหม่อีกครั้ง"
    };
  }

  return { ok: true, user, session, tokenHash };
}
