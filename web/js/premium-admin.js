import { escapeHtml, formatBytes, showToast } from "./store.js";

let getTokenFn = () => "";
let cachedUsers = [];
let initialized = false;

function authHeaders(extra = {}) {
  return {
    Authorization: `Bearer ${getTokenFn()}`,
    ...extra
  };
}

function randomPass(len = 8) {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";
  const buf = new Uint32Array(len);
  crypto.getRandomValues(buf);
  return Array.from(buf, (n) => chars[n % chars.length]).join("");
}

async function apiPost(payload) {
  const res = await fetch("/api/admin/premium", {
    method: "POST",
    headers: authHeaders({ "Content-Type": "application/json" }),
    body: JSON.stringify(payload)
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok || data.ok === false) {
    throw new Error(data.error || `HTTP ${res.status}`);
  }
  return data;
}

export async function refreshPremiumAdmin() {
  const tbody = document.getElementById("premUsersTbody");
  if (!tbody) return;
  try {
    const res = await fetch("/api/admin/premium", { headers: authHeaders() });
    const data = await res.json();
    if (!res.ok || !data.ok) throw new Error(data.error || `HTTP ${res.status}`);

    cachedUsers = data.users || [];
    const cfg = data.config || {};
    const statusEl = document.getElementById("premiumApkStatus");
    if (statusEl) {
      if (cfg.gmapsApkKey) {
        statusEl.innerHTML = `<span class="badge mint">✓ พร้อมให้โหลด</span> <b>v${escapeHtml(cfg.gmapsVersionName || "-")}</b> (code ${cfg.gmapsVersionCode || 0}) • ${formatBytes(cfg.gmapsSizeBytes || 0)} • Key: <code>${escapeHtml(cfg.gmapsApkKey)}</code>`;
      } else {
        statusEl.innerHTML = `<span class="badge amber">⚠ ยังไม่มีไฟล์ APK</span> กรุณาเลือกไฟล์ JaecooGMaps.apk แล้วกดอัปโหลดด้านล่าง`;
      }
    }
    renderUsersTable();
  } catch (err) {
    tbody.innerHTML = `<tr><td colspan="5" style="color:#fda4af;">โหลดข้อมูล Premium ไม่สำเร็จ: ${escapeHtml(err.message)}</td></tr>`;
  }
}

function renderUsersTable() {
  const tbody = document.getElementById("premUsersTbody");
  const countEl = document.getElementById("premUserCount");
  const q = (document.getElementById("premSearchInput")?.value || "").trim().toLowerCase();
  if (!tbody) return;

  const filtered = cachedUsers.filter((u) => {
    if (!q) return true;
    return [u.email, u.displayName, u.note, u.boundDeviceLabel, u.boundDeviceId]
      .join(" ")
      .toLowerCase()
      .includes(q);
  });

  if (countEl) countEl.textContent = String(filtered.length);
  if (filtered.length === 0) {
    tbody.innerHTML = `<tr><td colspan="5" style="color:var(--muted);text-align:center;">ไม่พบรายการสมาชิก Premium</td></tr>`;
    return;
  }

  tbody.innerHTML = filtered
    .map((u) => {
      const statusBadge = !u.isActive
        ? `<span class="badge rose">ระงับชั่วคราว</span>`
        : u.isExpired
          ? `<span class="badge amber">หมดอายุแล้ว</span>`
          : `<span class="badge mint">ใช้งานได้</span>`;
      const expiryText = u.expiresAt ? `หมดอายุ: ${escapeHtml(u.expiresAt)}` : "ตลอดชีพ";
      const deviceInfo = u.boundDeviceId
        ? `<span class="badge cyan">ผูกแล้ว</span><div style="font-size:11px;color:var(--muted);margin-top:3px;">${escapeHtml(u.boundDeviceLabel || "-")}<br><code>${escapeHtml(u.boundDeviceId.slice(0, 14))}...</code></div>`
        : `<span class="badge">ยังไม่ผูกเครื่อง</span>`;
      const otpLine = u.activeResetCode
        ? `<div style="margin-top:4px;color:#34d399;font-size:11.5px;">OTP Reset: <b>${escapeHtml(u.activeResetCode)}</b></div>`
        : "";

      return `
        <tr>
          <td>
            <div style="font-weight:700;">${escapeHtml(u.email)}</div>
            <div style="font-size:11.5px;color:var(--muted);">${escapeHtml(u.displayName || "-")}</div>
          </td>
          <td>
            ${statusBadge}
            <div style="font-size:11px;color:var(--muted);margin-top:4px;">${expiryText}</div>
          </td>
          <td>${deviceInfo}</td>
          <td>
            <div style="font-size:11.5px;">${escapeHtml(u.note || "-")}</div>
            ${otpLine}
          </td>
          <td>
            <div style="display:flex;gap:5px;flex-wrap:wrap;">
              <button class="btn" data-prem-action="toggle" data-id="${u.id}" data-active="${u.isActive ? "1" : "0"}">
                ${u.isActive ? "⏸ ระงับ" : "▶ เปิดใช้"}
              </button>
              ${u.boundDeviceId ? `<button class="btn" data-prem-action="unbind" data-id="${u.id}">🔓 ปลดล็อกเครื่อง</button>` : ""}
              <button class="btn" data-prem-action="otp" data-id="${u.id}">🔑 OTP</button>
              <button class="btn" data-prem-action="setpw" data-id="${u.id}" data-email="${escapeHtml(u.email)}">✏️ รหัส</button>
              <button class="btn" style="color:#fda4af;" data-prem-action="delete" data-id="${u.id}" data-email="${escapeHtml(u.email)}">🗑</button>
            </div>
          </td>
        </tr>
      `;
    })
    .join("");
}

async function uploadPrivateApk() {
  const file = document.getElementById("premiumApkFileInput")?.files?.[0];
  const versionName = (document.getElementById("premiumApkVerName")?.value || "").trim();
  const versionCode = Number(document.getElementById("premiumApkVerCode")?.value || 0);
  if (!file) {
    showToast("กรุณาเลือกไฟล์ .apk ก่อน");
    return;
  }
  const wrap = document.getElementById("premiumUploadProgressWrap");
  const fill = document.getElementById("premiumUploadProgressFill");
  const txt = document.getElementById("premiumUploadProgressText");
  if (wrap) wrap.style.display = "block";
  if (fill) fill.style.width = "0%";
  if (txt) txt.textContent = "กำลังเริ่มอัปโหลดแบบ Private Multipart ขึ้น Cloudflare R2...";

  try {
    const CHUNK_SIZE = 20 * 1024 * 1024;
    let uploadedKey = "";

    if (file.size <= CHUNK_SIZE) {
      const upRes = await fetch(
        `/api/upload?filename=${encodeURIComponent(file.name)}&folder=private-premium`,
        {
          method: "PUT",
          headers: authHeaders({ "Content-Type": file.type || "application/vnd.android.package-archive" }),
          body: file
        }
      );
      const upJson = await upRes.json();
      if (!upRes.ok || !upJson.ok) throw new Error(upJson.error || `HTTP ${upRes.status}`);
      uploadedKey = upJson.key;
      if (fill) fill.style.width = "100%";
    } else {
      const startRes = await fetch(
        `/api/upload-multipart?action=start&filename=${encodeURIComponent(file.name)}&folder=private-premium`,
        { method: "POST", headers: authHeaders() }
      );
      if (!startRes.ok) throw new Error(await startRes.text());
      const { uploadId, key } = await startRes.json();
      const totalParts = Math.ceil(file.size / CHUNK_SIZE);
      const parts = [];

      for (let i = 0; i < totalParts; i++) {
        const start = i * CHUNK_SIZE;
        const end = Math.min(start + CHUNK_SIZE, file.size);
        const chunk = file.slice(start, end);
        const partNumber = i + 1;
        if (txt) txt.textContent = `กำลังอัปโหลดส่วนที่ ${partNumber}/${totalParts}...`;

        const partRes = await fetch(
          `/api/upload-multipart?action=part&key=${encodeURIComponent(key)}&uploadId=${encodeURIComponent(uploadId)}&partNumber=${partNumber}`,
          {
            method: "PUT",
            headers: authHeaders({ "Content-Type": "application/octet-stream" }),
            body: chunk
          }
        );
        if (!partRes.ok) throw new Error(await partRes.text());
        parts.push(await partRes.json());
        if (fill) fill.style.width = `${Math.round(((i + 1) / totalParts) * 100)}%`;
      }

      const doneRes = await fetch(
        `/api/upload-multipart?action=complete&key=${encodeURIComponent(key)}&uploadId=${encodeURIComponent(uploadId)}&filename=${encodeURIComponent(file.name)}&sizeBytes=${file.size}`,
        {
          method: "POST",
          headers: authHeaders({ "Content-Type": "application/json" }),
          body: JSON.stringify({ parts })
        }
      );
      if (!doneRes.ok) throw new Error(await doneRes.text());
      uploadedKey = key;
    }

    await apiPost({
      action: "set_apk",
      gmapsApkKey: uploadedKey,
      gmapsVersionName: versionName || "1.3.0",
      gmapsVersionCode: versionCode || 1,
      gmapsSizeBytes: file.size
    });
    if (txt) txt.textContent = "✓ อัปโหลดและบันทึกไฟล์ Private R2 สำเร็จ!";
    showToast("✅ อัปโหลด JaecooGMaps APK ขึ้น Private R2 สำเร็จแล้ว");
    await refreshPremiumAdmin();
  } catch (err) {
    if (txt) txt.textContent = `❌ ไม่สำเร็จ: ${err.message}`;
    showToast(`อัปโหลดไม่สำเร็จ: ${err.message}`);
  }
}

export function initPremiumAdmin(tokenProvider) {
  getTokenFn = tokenProvider;
  if (!initialized) {
    initialized = true;

    document.getElementById("premiumRefreshBtn")?.addEventListener("click", refreshPremiumAdmin);
    document.getElementById("premiumUploadApkBtn")?.addEventListener("click", uploadPrivateApk);
    document.getElementById("premSearchInput")?.addEventListener("input", renderUsersTable);

    document.getElementById("premGenPwBtn")?.addEventListener("click", () => {
      const el = document.getElementById("premNewPassword");
      if (el) el.value = randomPass(8);
    });

    document.getElementById("premCreateUserBtn")?.addEventListener("click", async () => {
      const email = document.getElementById("premNewEmail")?.value || "";
      const password = document.getElementById("premNewPassword")?.value || "";
      const displayName = document.getElementById("premNewName")?.value || "";
      const expiresAt = document.getElementById("premNewExpires")?.value || "";
      const note = document.getElementById("premNewNote")?.value || "";
      try {
        const res = await apiPost({ action: "create", email, password, displayName, expiresAt, note });
        showToast(res.message);
        document.getElementById("premNewEmail").value = "";
        document.getElementById("premNewPassword").value = "";
        document.getElementById("premNewName").value = "";
        document.getElementById("premNewExpires").value = "";
        document.getElementById("premNewNote").value = "";
        await refreshPremiumAdmin();
      } catch (err) {
        showToast(err.message);
      }
    });

    document.getElementById("premUsersTbody")?.addEventListener("click", async (e) => {
      const btn = e.target.closest("button[data-prem-action]");
      if (!btn) return;
      const action = btn.dataset.premAction;
      const id = Number(btn.dataset.id);
      const email = btn.dataset.email || "";

      try {
        if (action === "toggle") {
          const nextActive = btn.dataset.active !== "1";
          const res = await apiPost({ action: "update", id, isActive: nextActive });
          showToast(res.message);
        } else if (action === "unbind") {
          if (!confirm("ปลดล็อกเครื่องที่ผูกอยู่กับบัญชีนี้?")) return;
          const res = await apiPost({ action: "unbind", id });
          showToast(res.message);
        } else if (action === "otp") {
          const res = await apiPost({ action: "generate_reset_code", id });
          showToast(res.message);
        } else if (action === "setpw") {
          const pw = prompt(`ตั้งรหัสผ่านใหม่ให้ ${email} (อย่างน้อย 6 ตัวอักษร):`);
          if (!pw) return;
          const res = await apiPost({ action: "update", id, newPassword: pw });
          showToast(res.message);
        } else if (action === "delete") {
          if (!confirm(`ยืนยันลบบัญชี ${email} ถาวร?`)) return;
          const res = await apiPost({ action: "delete", id });
          showToast(res.message);
        }
        await refreshPremiumAdmin();
      } catch (err) {
        showToast(err.message);
      }
    });
  }
  refreshPremiumAdmin();
}
