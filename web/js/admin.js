import {
  PLATFORM_LABELS,
  escapeHtml,
  formatBytes,
  formatDateTh,
  initThemeToggle,
  loadSiteData,
  showToast
} from "./store.js";

initThemeToggle();

let siteData = null;
let adminToken = sessionStorage.getItem("jaecoo_admin_token") || "";
let pendingFile = null;
let selectedExternalSize = 0;

function authHeaders(extra = {}) {
  return {
    Authorization: `Bearer ${adminToken}`,
    ...extra
  };
}

async function computeSha256(file) {
  try {
    const buf = await file.arrayBuffer();
    const hashBuf = await crypto.subtle.digest("SHA-256", buf);
    return Array.from(new Uint8Array(hashBuf))
      .map((b) => b.toString(16).padStart(2, "0"))
      .join("")
      .slice(0, 16);
  } catch {
    return "client-upload";
  }
}

async function uploadSingle(file, folder) {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    const wrap = document.getElementById("uploadProgressWrap");
    const fill = document.getElementById("uploadProgressFill");
    wrap.style.display = "block";
    fill.style.width = "0%";

    xhr.open("PUT", `/api/upload?filename=${encodeURIComponent(file.name)}&folder=${encodeURIComponent(folder)}`);
    xhr.setRequestHeader("Authorization", `Bearer ${adminToken}`);
    xhr.setRequestHeader("Content-Type", file.type || "application/octet-stream");

    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable) {
        const pct = Math.round((e.loaded / e.total) * 100);
        fill.style.width = `${pct}%`;
      }
    };

    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        try {
          resolve(JSON.parse(xhr.responseText));
        } catch {
          reject(new Error("Invalid upload response"));
        }
      } else {
        reject(new Error(xhr.responseText || `Upload failed (${xhr.status})`));
      }
    };
    xhr.onerror = () => reject(new Error("Network error during upload"));
    xhr.send(file);
  });
}

async function uploadFileWithProgress(file, folder = "installers") {
  const CHUNK_SIZE = 20 * 1024 * 1024; // 20 MB chunks (safe under 100 MB Cloudflare proxy limit)
  if (file.size <= CHUNK_SIZE) {
    return uploadSingle(file, folder);
  }

  const wrap = document.getElementById("uploadProgressWrap");
  const fill = document.getElementById("uploadProgressFill");
  wrap.style.display = "block";
  fill.style.width = "0%";

  const startRes = await fetch(
    `/api/upload-multipart?action=start&filename=${encodeURIComponent(file.name)}&folder=${encodeURIComponent(folder)}`,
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

    const partRes = await fetch(
      `/api/upload-multipart?action=part&key=${encodeURIComponent(key)}&uploadId=${encodeURIComponent(uploadId)}&partNumber=${partNumber}`,
      {
        method: "PUT",
        headers: authHeaders({ "Content-Type": "application/octet-stream" }),
        body: chunk
      }
    );
    if (!partRes.ok) throw new Error(await partRes.text());
    const partMeta = await partRes.json();
    parts.push(partMeta);
    fill.style.width = `${Math.round(((i + 1) / totalParts) * 100)}%`;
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
  return doneRes.json();
}

async function saveSiteDataToServer() {
  collectContentForm();
  const res = await fetch("/api/site", {
    method: "PUT",
    headers: authHeaders({ "Content-Type": "application/json" }),
    body: JSON.stringify(siteData)
  });
  if (!res.ok) {
    const text = await res.text();
    throw new Error(text || `HTTP ${res.status}`);
  }
  document.getElementById("rawJsonPreview").value = JSON.stringify(siteData, null, 2);
  showToast("✅ บันทึกการเปลี่ยนแปลงลงระบบเรียบร้อยแล้ว");
}

function bindTabs() {
  document.querySelectorAll(".admin-nav-btn[data-panel]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = btn.getAttribute("data-panel");
      document.querySelectorAll(".admin-nav-btn[data-panel]").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      document.querySelectorAll(".admin-tab-panel").forEach((p) => {
        p.style.display = p.id === `panel-${target}` ? "block" : "none";
      });
      if (target === "backup") {
        collectContentForm();
        document.getElementById("rawJsonPreview").value = JSON.stringify(siteData, null, 2);
      }
    });
  });
}

function populateContentForm() {
  const s = siteData.site;
  document.getElementById("cfgBrandName").value = s.brandName || "";
  document.getElementById("cfgBrandTagline").value = s.brandTagline || "";
  document.getElementById("cfgAnnEnabled").checked = Boolean(s.announcement?.enabled);
  document.getElementById("cfgAnnText").value = s.announcement?.text || "";
  document.getElementById("cfgAnnTone").value = s.announcement?.tone || "info";
  document.getElementById("cfgHeroBadge").value = s.hero?.badge || "";
  document.getElementById("cfgHeroTitle").value = s.hero?.title || "";
  document.getElementById("cfgHeroSubtitle").value = s.hero?.subtitle || "";
  document.getElementById("cfgSupportTitle").value = s.support?.title || "";
  document.getElementById("cfgSupportDesc").value = s.support?.description || "";
  document.getElementById("cfgSupportContactText").value = s.support?.contactText || "";
  document.getElementById("cfgSupportContactUrl").value = s.support?.contactUrl || "";
  document.getElementById("cfgSupportQr").value = s.support?.qrImage || "";
  document.getElementById("cfgFooterText").value = s.footerText || "";

  const fWrap = document.getElementById("featuresEditor");
  fWrap.innerHTML = (s.features || [])
    .map(
      (f, idx) => `
      <div class="form-row-2" style="padding-bottom:10px;border-bottom:1px solid var(--border);">
        <div class="field">
          <label>หัวข้อการ์ด #${idx + 1}</label>
          <input class="input feat-title" data-idx="${idx}" value="${escapeHtml(f.title)}" />
        </div>
        <div class="field">
          <label>คำอธิบาย #${idx + 1}</label>
          <input class="input feat-desc" data-idx="${idx}" value="${escapeHtml(f.description)}" />
        </div>
      </div>
    `
    )
    .join("");
}

function collectContentForm() {
  const s = siteData.site;
  s.brandName = document.getElementById("cfgBrandName").value.trim();
  s.brandTagline = document.getElementById("cfgBrandTagline").value.trim();
  s.announcement = {
    enabled: document.getElementById("cfgAnnEnabled").checked,
    text: document.getElementById("cfgAnnText").value.trim(),
    tone: document.getElementById("cfgAnnTone").value
  };
  s.hero = {
    badge: document.getElementById("cfgHeroBadge").value.trim(),
    title: document.getElementById("cfgHeroTitle").value.trim(),
    subtitle: document.getElementById("cfgHeroSubtitle").value.trim()
  };
  s.support = {
    title: document.getElementById("cfgSupportTitle").value.trim(),
    description: document.getElementById("cfgSupportDesc").value.trim(),
    contactText: document.getElementById("cfgSupportContactText").value.trim(),
    contactUrl: document.getElementById("cfgSupportContactUrl").value.trim(),
    qrImage: document.getElementById("cfgSupportQr").value.trim()
  };
  s.footerText = document.getElementById("cfgFooterText").value.trim();

  const titles = document.querySelectorAll(".feat-title");
  const descs = document.querySelectorAll(".feat-desc");
  s.features = Array.from(titles).map((el, i) => ({
    title: el.value.trim(),
    description: descs[i]?.value.trim() || ""
  }));
}

function renderHowtoEditor() {
  const cats = siteData.howto.categories || [];
  const filterSelect = document.getElementById("howtoFilterCat");
  const currentFilter = filterSelect.value || "all";
  filterSelect.innerHTML =
    `<option value="all">ทั้งหมดทุกหมวดหมู่</option>` +
    cats.map((c) => `<option value="${escapeHtml(c.id)}">${escapeHtml(c.icon || "")} ${escapeHtml(c.title)}</option>`).join("");
  filterSelect.value = currentFilter;

  const list = document.getElementById("stepsEditorList");
  const steps = siteData.howto.steps || [];

  list.innerHTML = steps
    .map((st, idx) => {
      if (currentFilter !== "all" && st.category !== currentFilter) return "";
      const catOptions = cats
        .map((c) => `<option value="${escapeHtml(c.id)}" ${st.category === c.id ? "selected" : ""}>${escapeHtml(c.title)}</option>`)
        .join("");
      return `
        <div class="glass-card" style="padding:18px;" data-step-idx="${idx}">
          <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:12px;gap:8px;flex-wrap:wrap;">
            <strong>Step #${idx + 1}</strong>
            <div style="display:flex;gap:6px;">
              <button type="button" class="btn btn-sm step-up" data-idx="${idx}">↑</button>
              <button type="button" class="btn btn-sm step-down" data-idx="${idx}">↓</button>
              <button type="button" class="btn btn-sm btn-danger step-del" data-idx="${idx}">ลบ</button>
            </div>
          </div>
          <div class="form-grid">
            <div class="form-row-2">
              <div class="field">
                <label>หมวดหมู่</label>
                <select class="select step-cat" data-idx="${idx}">${catOptions}</select>
              </div>
              <div class="field">
                <label>หัวข้อขั้นตอน</label>
                <input class="input step-title" data-idx="${idx}" value="${escapeHtml(st.title)}" />
              </div>
            </div>
            <div class="field">
              <label>รายละเอียดคำอธิบาย</label>
              <textarea class="textarea step-body" data-idx="${idx}">${escapeHtml(st.body)}</textarea>
            </div>
            <div class="form-row-2">
              <div class="field">
                <label>ข้อความเตือน / ทิปเสริม (เว้นว่างได้)</label>
                <input class="input step-callout" data-idx="${idx}" value="${escapeHtml(st.callout || "")}" />
              </div>
              <div class="field">
                <label>ประเภทกล่องเตือน</label>
                <select class="select step-ctype" data-idx="${idx}">
                  <option value="warning" ${st.calloutType === "warning" ? "selected" : ""}>Warning (สีเหลืองเตือน)</option>
                  <option value="info" ${st.calloutType === "info" ? "selected" : ""}>Info (สีฟ้าแนะนำ)</option>
                </select>
              </div>
            </div>
            <div class="form-row-2">
              <div class="field">
                <label>ลิงก์รูปภาพประกอบ (หรืออัปโหลดรูป)</label>
                <div style="display:flex;gap:6px;">
                  <input class="input step-img" data-idx="${idx}" value="${escapeHtml(st.imageUrl || "")}" placeholder="/api/files/images/..." />
                  <label class="btn btn-sm" style="white-space:nowrap;">
                    อัปโหลด
                    <input type="file" accept="image/*" class="step-img-upload" data-idx="${idx}" hidden />
                  </label>
                </div>
              </div>
              <div class="field">
                <label>ลิงก์วิดีโอ YouTube (ถ้ามี)</label>
                <input class="input step-video" data-idx="${idx}" value="${escapeHtml(st.videoUrl || "")}" placeholder="https://youtu.be/..." />
              </div>
            </div>
          </div>
        </div>
      `;
    })
    .join("");

  list.querySelectorAll(".step-cat").forEach((el) =>
    el.addEventListener("change", (e) => {
      steps[Number(e.target.dataset.idx)].category = e.target.value;
    })
  );
  list.querySelectorAll(".step-title").forEach((el) =>
    el.addEventListener("input", (e) => {
      steps[Number(e.target.dataset.idx)].title = e.target.value;
    })
  );
  list.querySelectorAll(".step-body").forEach((el) =>
    el.addEventListener("input", (e) => {
      steps[Number(e.target.dataset.idx)].body = e.target.value;
    })
  );
  list.querySelectorAll(".step-callout").forEach((el) =>
    el.addEventListener("input", (e) => {
      steps[Number(e.target.dataset.idx)].callout = e.target.value;
    })
  );
  list.querySelectorAll(".step-ctype").forEach((el) =>
    el.addEventListener("change", (e) => {
      steps[Number(e.target.dataset.idx)].calloutType = e.target.value;
    })
  );
  list.querySelectorAll(".step-img").forEach((el) =>
    el.addEventListener("input", (e) => {
      steps[Number(e.target.dataset.idx)].imageUrl = e.target.value;
    })
  );
  list.querySelectorAll(".step-video").forEach((el) =>
    el.addEventListener("input", (e) => {
      steps[Number(e.target.dataset.idx)].videoUrl = e.target.value;
    })
  );
  list.querySelectorAll(".step-img-upload").forEach((el) =>
    el.addEventListener("change", async (e) => {
      const f = e.target.files?.[0];
      const idx = Number(e.target.dataset.idx);
      if (!f) return;
      try {
        showToast("กำลังอัปโหลดรูปภาพ...");
        const out = await uploadFileWithProgress(f, "images");
        steps[idx].imageUrl = out.url;
        renderHowtoEditor();
        showToast("อัปโหลดรูปประกอบสำเร็จ กดบันทึกเพื่อเผยแพร่");
      } catch (err) {
        showToast(`อัปโหลดไม่สำเร็จ: ${err.message}`);
      }
    })
  );
  list.querySelectorAll(".step-up").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      if (i > 0) {
        [steps[i - 1], steps[i]] = [steps[i], steps[i - 1]];
        renderHowtoEditor();
      }
    })
  );
  list.querySelectorAll(".step-down").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      if (i < steps.length - 1) {
        [steps[i + 1], steps[i]] = [steps[i], steps[i + 1]];
        renderHowtoEditor();
      }
    })
  );
  list.querySelectorAll(".step-del").forEach((el) =>
    el.addEventListener("click", () => {
      steps.splice(Number(el.dataset.idx), 1);
      renderHowtoEditor();
    })
  );

  // FAQs
  const faqWrap = document.getElementById("faqsEditorList");
  const faqs = siteData.howto.faqs || [];
  faqWrap.innerHTML = faqs
    .map(
      (f, idx) => `
      <div class="glass-card" style="padding:16px;">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:8px;">
          <strong>FAQ #${idx + 1}</strong>
          <button type="button" class="btn btn-sm btn-danger faq-del" data-idx="${idx}">ลบ</button>
        </div>
        <div class="form-grid">
          <input class="input faq-q" data-idx="${idx}" value="${escapeHtml(f.question)}" placeholder="คำถาม" />
          <textarea class="textarea faq-a" data-idx="${idx}" placeholder="คำตอบ">${escapeHtml(f.answer)}</textarea>
        </div>
      </div>
    `
    )
    .join("");

  faqWrap.querySelectorAll(".faq-q").forEach((el) =>
    el.addEventListener("input", (e) => {
      faqs[Number(e.target.dataset.idx)].question = e.target.value;
    })
  );
  faqWrap.querySelectorAll(".faq-a").forEach((el) =>
    el.addEventListener("input", (e) => {
      faqs[Number(e.target.dataset.idx)].answer = e.target.value;
    })
  );
  faqWrap.querySelectorAll(".faq-del").forEach((el) =>
    el.addEventListener("click", () => {
      faqs.splice(Number(el.dataset.idx), 1);
      renderHowtoEditor();
    })
  );
}

function renderReleasesTable() {
  const filter = document.getElementById("relFilterPlatform").value;
  const tbody = document.getElementById("releasesTableBody");
  const activeMap = siteData.releases.active || {};
  const items = siteData.releases.items || [];

  tbody.innerHTML = items
    .filter((item) => filter === "all" || item.platform === filter)
    .map((item) => {
      const isActive = activeMap[item.platform] === item.id;
      const meta = PLATFORM_LABELS[item.platform] || { name: item.platform, icon: "📦" };
      const statusBadge = isActive
        ? `<span class="badge mint">ACTIVE หน้าเว็บ</span>`
        : `<span class="badge">สำรอง</span>`;
      const availText = item.available === false ? `<span style="color:#fcd34d;">(รอไฟล์)</span>` : "";

      return `
        <tr>
          <td>${statusBadge}</td>
          <td>${meta.icon} ${escapeHtml(meta.name)}</td>
          <td>
            <div style="font-weight:700;">${escapeHtml(item.fileName)} <span class="badge cyan">v${escapeHtml(item.version)}</span> ${availText}</div>
            <div style="font-size:12px;color:var(--muted);">${escapeHtml(item.changelog || "")}</div>
          </td>
          <td>${formatBytes(item.sizeBytes, item.available !== false)}<div style="font-size:11px;color:var(--muted);">${formatDateTh(item.uploadedAt)}</div></td>
          <td>
            <div style="display:flex;gap:6px;flex-wrap:wrap;">
              ${
                isActive
                  ? ""
                  : `<button type="button" class="btn btn-sm btn-mint set-active-btn" data-id="${escapeHtml(item.id)}" data-platform="${escapeHtml(item.platform)}">ตั้งเป็นตัวหลัก</button>`
              }
              <a class="btn btn-sm" href="${escapeHtml(item.downloadUrl)}" target="_blank">ทดสอบโหลด</a>
              <button type="button" class="btn btn-sm btn-danger del-rel-btn" data-id="${escapeHtml(item.id)}">ลบ</button>
            </div>
          </td>
        </tr>
      `;
    })
    .join("");

  tbody.querySelectorAll(".set-active-btn").forEach((btn) =>
    btn.addEventListener("click", async () => {
      const id = btn.dataset.id;
      const platform = btn.dataset.platform;
      siteData.releases.active[platform] = id;
      const chosen = siteData.releases.items.find((x) => x.id === id);
      if (chosen) {
        chosen.available = true;
      }
      renderReleasesTable();
      try {
        await saveSiteDataToServer();
      } catch (err) {
        showToast(`บันทึกไม่สำเร็จ: ${err.message}`);
      }
    })
  );

  tbody.querySelectorAll(".del-rel-btn").forEach((btn) =>
    btn.addEventListener("click", async () => {
      const id = btn.dataset.id;
      const idx = siteData.releases.items.findIndex((x) => x.id === id);
      if (idx === -1) return;
      const removed = siteData.releases.items[idx];
      if (siteData.releases.active[removed.platform] === id) {
        showToast("ไม่สามารถลบตัวที่ตั้งเป็น ACTIVE อยู่ได้ กรุณาสลับไปใช้เวอร์ชันอื่นก่อน");
        return;
      }
      siteData.releases.items.splice(idx, 1);
      renderReleasesTable();
      try {
        await saveSiteDataToServer();
      } catch (err) {
        showToast(`บันทึกไม่สำเร็จ: ${err.message}`);
      }
    })
  );
}

function bindEvents() {
  document.getElementById("saveAllBtn").addEventListener("click", async () => {
    try {
      await saveSiteDataToServer();
    } catch (err) {
      showToast(`เกิดข้อผิดพลาดในการบันทึก: ${err.message}`);
    }
  });

  document.getElementById("howtoFilterCat").addEventListener("change", renderHowtoEditor);
  document.getElementById("relFilterPlatform").addEventListener("change", renderReleasesTable);

  document.getElementById("addStepBtn").addEventListener("click", () => {
    const selectedCat = document.getElementById("howtoFilterCat").value;
    siteData.howto.steps.push({
      id: `step_${Date.now()}`,
      category: selectedCat !== "all" ? selectedCat : "prepare",
      title: "ขั้นตอนใหม่",
      body: "ใส่คำอธิบายสำหรับผู้ใช้...",
      callout: "",
      calloutType: "info",
      imageUrl: "",
      videoUrl: ""
    });
    renderHowtoEditor();
  });

  document.getElementById("addFaqBtn").addEventListener("click", () => {
    siteData.howto.faqs.push({
      id: `faq_${Date.now()}`,
      question: "คำถามใหม่?",
      answer: "คำตอบ..."
    });
    renderHowtoEditor();
  });

  document.getElementById("qrUploadInput").addEventListener("change", async (e) => {
    const f = e.target.files?.[0];
    if (!f) return;
    try {
      const out = await uploadFileWithProgress(f, "images");
      document.getElementById("cfgSupportQr").value = out.url;
      showToast("อัปโหลด QR ใหม่แล้ว อย่าลืมกดบันทึก");
    } catch (err) {
      showToast(`อัปโหลด QR ไม่สำเร็จ: ${err.message}`);
    }
  });

  // Dropzone
  const dz = document.getElementById("fileDropzone");
  const fileInput = document.getElementById("relFileInput");
  const infoEl = document.getElementById("selectedFileInfo");

  dz.addEventListener("click", () => fileInput.click());
  dz.addEventListener("dragover", (e) => {
    e.preventDefault();
    dz.style.background = "rgba(124, 58, 237, 0.2)";
  });
  dz.addEventListener("dragleave", () => {
    dz.style.background = "rgba(124, 58, 237, 0.08)";
  });
  dz.addEventListener("drop", (e) => {
    e.preventDefault();
    dz.style.background = "rgba(124, 58, 237, 0.08)";
    if (e.dataTransfer.files?.[0]) {
      pendingFile = e.dataTransfer.files[0];
      infoEl.textContent = `เลือกไฟล์แล้ว: ${pendingFile.name} (${formatBytes(pendingFile.size)})`;
    }
  });
  fileInput.addEventListener("change", () => {
    if (fileInput.files?.[0]) {
      pendingFile = fileInput.files[0];
      infoEl.textContent = `เลือกไฟล์แล้ว: ${pendingFile.name} (${formatBytes(pendingFile.size)})`;
    }
  });

  // Fetch from GitHub Releases
  document.getElementById("fetchGithubBtn").addEventListener("click", async () => {
    const box = document.getElementById("githubAssetsBox");
    box.style.display = "block";
    box.textContent = "กำลังดึงรายการไฟล์จาก github.com/pgbizarre/JaecooMedia ...";
    try {
      const res = await fetch("https://api.github.com/repos/pgbizarre/JaecooMedia/releases?per_page=5");
      if (!res.ok) throw new Error(`GitHub API ${res.status}`);
      const releases = await res.json();
      const rows = [];
      for (const rel of releases) {
        for (const asset of rel.assets || []) {
          rows.push({
            tag: rel.tag_name,
            name: asset.name,
            size: asset.size,
            url: asset.browser_download_url
          });
        }
      }
      if (rows.length === 0) {
        box.textContent = "ยังไม่พบไฟล์แนบใน GitHub Releases ของ pgbizarre/JaecooMedia";
        return;
      }
      box.innerHTML = rows
        .map(
          (a) =>
            `<div style="display:flex;justify-content:space-between;align-items:center;padding:6px 0;border-bottom:1px solid var(--border);gap:8px;">
              <span><strong>${escapeHtml(a.name)}</strong> (${escapeHtml(a.tag)} • ${formatBytes(a.size)})</span>
              <button type="button" class="btn btn-sm pick-gh-asset" data-url="${escapeHtml(a.url)}" data-tag="${escapeHtml(a.tag)}" data-size="${a.size || 0}">ใช้ไฟล์นี้</button>
            </div>`
        )
        .join("");

      box.querySelectorAll(".pick-gh-asset").forEach((b) =>
        b.addEventListener("click", () => {
          document.getElementById("relExternalUrl").value = b.dataset.url;
          selectedExternalSize = Number(b.dataset.size || 0);
          if (!document.getElementById("relVersion").value) {
            document.getElementById("relVersion").value = (b.dataset.tag || "").replace(/^v/, "");
          }
          showToast("นำเข้าลิงก์จาก GitHub Releases แล้ว");
        })
      );
    } catch (err) {
      box.textContent = `ดึงรายการไม่สำเร็จ: ${err.message}`;
    }
  });

  // Add release
  document.getElementById("addReleaseBtn").addEventListener("click", async () => {
    const platform = document.getElementById("relPlatform").value;
    const version = document.getElementById("relVersion").value.trim() || "1.0.0";
    const label = document.getElementById("relLabel").value.trim() || PLATFORM_LABELS[platform]?.name || platform;
    const req = document.getElementById("relReq").value.trim();
    const changelog = document.getElementById("relChangelog").value.trim();
    const externalUrl = document.getElementById("relExternalUrl").value.trim();
    const setActiveNow = document.getElementById("relSetActiveNow").checked;

    if (!pendingFile && !externalUrl) {
      showToast("กรุณาเลือกไฟล์ที่จะอัปโหลด หรือวางลิงก์ไฟล์ภายนอก");
      return;
    }

    try {
      let downloadUrl = externalUrl;
      let fileName = externalUrl ? externalUrl.split("/").pop().split("?")[0] : "";
      let sizeBytes = selectedExternalSize || 0;
      let sha256 = "external-link";

      if (pendingFile) {
        showToast("กำลังอัปโหลดไฟล์ติดตั้ง...");
        sha256 = await computeSha256(pendingFile);
        const up = await uploadFileWithProgress(pendingFile, `releases/${platform}`);
        downloadUrl = up.url;
        fileName = up.fileName || pendingFile.name;
        sizeBytes = up.sizeBytes || pendingFile.size;
      }

      const id = `rel_${platform}_${Date.now()}`;
      siteData.releases.items.unshift({
        id,
        platform,
        label,
        fileName,
        version,
        sizeBytes,
        sha256,
        downloadUrl,
        changelog,
        requirements: req,
        available: true,
        uploadedAt: new Date().toISOString()
      });

      if (setActiveNow) {
        siteData.releases.active[platform] = id;
      }

      pendingFile = null;
      selectedExternalSize = 0;
      document.getElementById("selectedFileInfo").textContent = "อัปโหลดเรียบร้อย!";
      document.getElementById("relExternalUrl").value = "";
      renderReleasesTable();
      await saveSiteDataToServer();
    } catch (err) {
      showToast(`เพิ่มไฟล์ไม่สำเร็จ: ${err.message}`);
    }
  });

  // Export / Import
  document.getElementById("exportJsonBtn").addEventListener("click", () => {
    collectContentForm();
    const blob = new Blob([JSON.stringify(siteData, null, 2)], { type: "application/json" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = `jaecoo-site-data-${new Date().toISOString().slice(0, 10)}.json`;
    a.click();
  });

  document.getElementById("importJsonInput").addEventListener("change", async (e) => {
    const f = e.target.files?.[0];
    if (!f) return;
    try {
      const parsed = JSON.parse(await f.text());
      if (!parsed.site || !parsed.releases || !parsed.howto) {
        throw new Error("รูปแบบไฟล์ JSON ไม่ถูกต้อง");
      }
      siteData = parsed;
      populateContentForm();
      renderHowtoEditor();
      renderReleasesTable();
      await saveSiteDataToServer();
    } catch (err) {
      showToast(`นำเข้า JSON ไม่สำเร็จ: ${err.message}`);
    }
  });

  document.getElementById("logoutBtn").addEventListener("click", () => {
    sessionStorage.removeItem("jaecoo_admin_token");
    window.location.reload();
  });
}

async function tryLogin(token) {
  const res = await fetch("/api/admin/auth", {
    method: "POST",
    headers: { Authorization: `Bearer ${token}` }
  });
  if (!res.ok) {
    throw new Error("รหัสผ่าน Admin ไม่ถูกต้อง");
  }
  adminToken = token;
  sessionStorage.setItem("jaecoo_admin_token", token);
  document.getElementById("adminLoginCard").style.display = "none";
  document.getElementById("adminWorkspace").style.display = "grid";
  document.getElementById("saveAllBtn").style.display = "inline-flex";
}

async function main() {
  const { data, source } = await loadSiteData();
  siteData = data;

  const badge = document.getElementById("backendStatusBadge");
  badge.textContent = source === "api" ? "API Connected" : "ไม่มี Backend API";
  badge.className = source === "api" ? "badge mint" : "badge amber";

  populateContentForm();
  renderHowtoEditor();
  renderReleasesTable();
  bindTabs();
  bindEvents();

  document.getElementById("adminLoginBtn").addEventListener("click", async () => {
    const pw = document.getElementById("adminPasswordInput").value.trim();
    try {
      await tryLogin(pw);
      showToast("เข้าสู่ระบบ Admin สำเร็จ");
    } catch (err) {
      showToast(err.message);
    }
  });

  if (adminToken && source === "api") {
    try {
      await tryLogin(adminToken);
    } catch {
      sessionStorage.removeItem("jaecoo_admin_token");
    }
  }
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดระบบ Admin ไม่สำเร็จ");
});
