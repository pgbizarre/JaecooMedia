import {
  PLATFORM_LABELS,
  escapeHtml,
  formatBytes,
  formatDateTh,
  initThemeToggle,
  loadSiteData,
  showToast
} from "./store.js";
import { initAnalyticsDashboard, refreshAnalytics } from "./analytics.js";
import { initPremiumAdmin, refreshPremiumAdmin } from "./premium-admin.js";
import { translateTextsBatch } from "./i18n.js";

initThemeToggle();

let siteData = null;
let adminToken = sessionStorage.getItem("jaecoo_admin_token") || "";
let pendingFile = null;
let selectedExternalSize = 0;
let editingReleaseId = null;

function enBoxHtml(cls, idxAttrs, value, placeholder, isTextarea = false) {
  const control = isTextarea
    ? `<textarea class="textarea ${cls}" ${idxAttrs} placeholder="${escapeHtml(placeholder || "English translation (auto-translated if blank)...")}">${escapeHtml(value || "")}</textarea>`
    : `<input class="input ${cls}" ${idxAttrs} value="${escapeHtml(value || "")}" placeholder="${escapeHtml(placeholder || "English translation (auto-translated if blank)...")}" />`;
  return `
    <div class="en-edit-box">
      <div class="en-edit-label">🇬🇧 EN Override (ปล่อยว่าง = เว็บแปลให้อัตโนมัติ)</div>
      ${control}
    </div>
  `;
}

const STATIC_EN_FIELDS = [
  ["cfgBrandTagline", () => siteData.site, "brandTaglineEn", "Wireless installer & media suite for Jaecoo J5", false],
  ["cfgAnnText", () => (siteData.site.announcement ||= {}), "textEn", "Announcement in English...", false],
  ["cfgHeroBadge", () => (siteData.site.hero ||= {}), "badgeEn", "Hero badge in English...", false],
  ["cfgHeroTitle", () => (siteData.site.hero ||= {}), "titleEn", "Hero title in English...", false],
  ["cfgHeroSubtitle", () => (siteData.site.hero ||= {}), "subtitleEn", "Hero subtitle in English...", true],
  ["cfgDownloadsTitle", () => (siteData.site.downloadsSection ||= {}), "titleEn", "Choose installer for your device", false],
  ["cfgDownloadsSubtitle", () => (siteData.site.downloadsSection ||= {}), "subtitleEn", "Links always point to the active release.", false],
  ["cfgAppFeaturesTitle", () => (siteData.site.appFeaturesSection ||= {}), "titleEn", "Jaecoo Media Core Features", false],
  ["cfgAppFeaturesSubtitle", () => (siteData.site.appFeaturesSection ||= {}), "subtitleEn", "Built specifically for the Jaecoo J5 head unit.", false],
  ["cfgInstallerFeaturesTitle", () => (siteData.site.installerFeaturesSection ||= {}), "titleEn", "Jaecoo Studio Core Features", false],
  ["cfgInstallerFeaturesSubtitle", () => (siteData.site.installerFeaturesSection ||= {}), "subtitleEn", "Wireless installation, Device Owner & Service backup.", false],
  ["cfgFooterText", () => siteData.site, "footerTextEn", "Footer text in English...", false],
  ["cfgCoffeeNavLabel", () => (siteData.site.support ||= {}), "navLabelEn", "☕ Buy Me a Coffee", false],
  ["cfgCoffeeBadge", () => (siteData.site.support ||= {}), "badgeTextEn", "Support Independent Developer", false],
  ["cfgSupportTitle", () => (siteData.site.support ||= {}), "titleEn", "Support the Developer", false],
  ["cfgSupportDesc", () => (siteData.site.support ||= {}), "descriptionEn", "Support description in English...", true],
  ["cfgBenefitsTitle", () => (siteData.site.support ||= {}), "benefitsTitleEn", "What does your support help with?", false],
  ["cfgThankYouNote", () => (siteData.site.support ||= {}), "thankYouNoteEn", "Thank you for every bit of support!", false],
  ["cfgQrTitle", () => (siteData.site.support ||= {}), "qrTitleEn", "Scan PromptPay QR", false],
  ["cfgQrSubtitle", () => (siteData.site.support ||= {}), "qrSubtitleEn", "Supports all banking apps in Thailand", false],
  ["cfgPromptPayName", () => (siteData.site.support ||= {}), "promptPayNameEn", "JaecooMedia Developer", false],
  ["cfgSupportContactText", () => (siteData.site.support ||= {}), "contactTextEn", "Contact developer", false],
  ["cfgFaqTitle", () => (siteData.howto.faqSection ||= {}), "titleEn", "Tips🎯 Guides & Troubleshooting", false],
  ["cfgFaqSubtitle", () => (siteData.howto.faqSection ||= {}), "subtitleEn", "Tips and solutions for Wi-Fi ADB & head-unit setup.", false],
  ["cfgGoodiesBadge", () => (ensureGoodiesData().section ||= {}), "badgeEn", "Recommended Apps & Tools", false],
  ["cfgGoodiesTitle", () => (ensureGoodiesData().section ||= {}), "titleEn", "Cool Picks⚡ Apps & Tools for Your Car", false],
  ["cfgGoodiesSubtitle", () => (ensureGoodiesData().section ||= {}), "subtitleEn", "Recommended apps and tools for Jaecoo head units.", false]
];

function ensureStaticEnInputs() {
  STATIC_EN_FIELDS.forEach(([id, , , placeholder, isTextarea]) => {
    const baseEl = document.getElementById(id);
    if (!baseEl || document.getElementById(`${id}En`)) return;
    const wrap = document.createElement("div");
    wrap.className = "en-edit-box";
    wrap.innerHTML = `<div class="en-edit-label">🇬🇧 EN Override</div>`;
    const ctrl = document.createElement(isTextarea ? "textarea" : "input");
    ctrl.id = `${id}En`;
    ctrl.className = isTextarea ? "textarea" : "input";
    ctrl.placeholder = placeholder;
    wrap.appendChild(ctrl);
    baseEl.insertAdjacentElement("afterend", wrap);
  });

  const relPairs = [
    ["relLabel", "Release title (EN)..."],
    ["relReq", "Requirements (EN)..."],
    ["relChangelog", "Changelog (EN)..."]
  ];
  relPairs.forEach(([id, placeholder]) => {
    const baseEl = document.getElementById(id);
    if (!baseEl || document.getElementById(`${id}En`)) return;
    const wrap = document.createElement("div");
    wrap.className = "en-edit-box";
    wrap.innerHTML = `<div class="en-edit-label">🇬🇧 EN Override</div>`;
    const ctrl = document.createElement(id === "relChangelog" ? "textarea" : "input");
    ctrl.id = `${id}En`;
    ctrl.className = id === "relChangelog" ? "textarea" : "input";
    ctrl.placeholder = placeholder;
    wrap.appendChild(ctrl);
    baseEl.insertAdjacentElement("afterend", wrap);
  });
}

function populateStaticEnInputs() {
  ensureStaticEnInputs();
  STATIC_EN_FIELDS.forEach(([id, getObj, enKey]) => {
    const enEl = document.getElementById(`${id}En`);
    const obj = getObj();
    if (enEl && obj) enEl.value = obj[enKey] || "";
  });
}

function collectStaticEnInputs() {
  STATIC_EN_FIELDS.forEach(([id, getObj, enKey]) => {
    const enEl = document.getElementById(`${id}En`);
    const obj = getObj();
    if (enEl && obj) obj[enKey] = enEl.value.trim();
  });
}

const AUTO_TR_PAIRS = [
  ["brandTagline", "brandTaglineEn"],
  ["footerText", "footerTextEn"],
  ["text", "textEn"],
  ["badge", "badgeEn"],
  ["badgeText", "badgeTextEn"],
  ["title", "titleEn"],
  ["subtitle", "subtitleEn"],
  ["description", "descriptionEn"],
  ["benefitsTitle", "benefitsTitleEn"],
  ["thankYouNote", "thankYouNoteEn"],
  ["qrTitle", "qrTitleEn"],
  ["qrSubtitle", "qrSubtitleEn"],
  ["promptPayName", "promptPayNameEn"],
  ["contactText", "contactTextEn"],
  ["navLabel", "navLabelEn"],
  ["requirements", "requirementsEn"],
  ["changelog", "changelogEn"],
  ["body", "bodyEn"],
  ["callout", "calloutEn"],
  ["question", "questionEn"],
  ["answer", "answerEn"],
  ["name", "nameEn"],
  ["tagline", "taglineEn"],
  ["highlights", "highlightsEn"],
  ["label", "labelEn"],
  ["creditName", "creditNameEn"]
];

async function autoTranslateAllEmptyEn() {
  if (!siteData) return;
  collectContentForm();
  if (siteData.site && !Array.isArray(siteData.site.installerFeatures)) {
    siteData.site.installerFeatures = DEFAULT_INSTALLER_FEATURES.map((x) => ({ ...x }));
  }
  const pending = [];

  const sup = siteData.site?.support;
  if (sup) {
    if (!Array.isArray(sup.benefits) || sup.benefits.length === 0) {
      sup.benefits = [...DEFAULT_COFFEE_BENEFITS];
    }
    if (!Array.isArray(sup.benefitsEn)) sup.benefitsEn = [];
    sup.benefits.forEach((b, i) => {
      const th = String(b || "").trim();
      const en = String(sup.benefitsEn[i] || "").trim();
      if (th && !en && /[\u0E00-\u0E7F]/.test(th)) pending.push(th);
    });
  }

  function walkCollect(node) {
    if (!node || typeof node !== "object") return;
    if (Array.isArray(node)) {
      node.forEach(walkCollect);
      return;
    }
    for (const [src, en] of AUTO_TR_PAIRS) {
      const sv = typeof node[src] === "string" ? node[src].trim() : "";
      const ev = typeof node[en] === "string" ? node[en].trim() : "";
      if (sv && !ev && /[\u0E00-\u0E7F]/.test(sv)) pending.push(sv);
    }
    Object.values(node).forEach((v) => {
      if (v && typeof v === "object") walkCollect(v);
    });
  }

  walkCollect(siteData);
  const uniqueCount = new Set(pending).size;
  if (uniqueCount === 0) {
    document.body.classList.add("admin-show-en");
    showToast("ช่อง EN ทั้งหมดถูกแปลครบแล้ว — เปิดช่องให้ตรวจแก้เรียบร้อย");
    return;
  }

  showToast(`✨ กำลังแปลข้อความภาษาไทย ${uniqueCount} รายการเป็น EN...`, 6000);
  const trMap = await translateTextsBatch(pending, "en", "th");
  let filled = 0;

  if (sup && Array.isArray(sup.benefits)) {
    sup.benefits.forEach((b, i) => {
      const th = String(b || "").trim();
      const en = String(sup.benefitsEn[i] || "").trim();
      if (th && !en && trMap[th]) {
        sup.benefitsEn[i] = trMap[th];
        filled++;
      }
    });
  }

  function walkApply(node) {
    if (!node || typeof node !== "object") return;
    if (Array.isArray(node)) {
      node.forEach(walkApply);
      return;
    }
    for (const [src, en] of AUTO_TR_PAIRS) {
      const sv = typeof node[src] === "string" ? node[src].trim() : "";
      const ev = typeof node[en] === "string" ? node[en].trim() : "";
      if (sv && !ev && trMap[sv]) {
        node[en] = trMap[sv];
        filled++;
      }
    }
    Object.values(node).forEach((v) => {
      if (v && typeof v === "object") walkApply(v);
    });
  }

  walkApply(siteData);
  document.body.classList.add("admin-show-en");
  const toggleBtn = document.getElementById("toggleEnModeBtn");
  if (toggleBtn) toggleBtn.classList.add("btn-cyan");
  populateContentForm();
  renderHowtoEditor();
  renderTipTagsEditor();
  renderFaqsEditor();
  renderGoodiesCategoriesEditor();
  renderGoodiesEditor();
  renderReleasesTable();
  if (filled === 0) {
    showToast("⚠️ แปลอัตโนมัติไม่สำเร็จ — เปิดช่อง EN ให้กรอกเองแล้ว", 5000);
    return;
  }
  showToast(`✨ แปลอัตโนมัติสำเร็จ ${filled} ช่อง — ตรวจแก้แล้วกด "💾 บันทึกการเปลี่ยนแปลง" ได้เลย`, 5000);
}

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
    if (wrap && fill) {
      wrap.style.display = "block";
      fill.style.width = "0%";
    }

    xhr.open("PUT", `/api/upload?filename=${encodeURIComponent(file.name)}&folder=${encodeURIComponent(folder)}`);
    xhr.setRequestHeader("Authorization", `Bearer ${adminToken}`);
    xhr.setRequestHeader("Content-Type", file.type || "application/octet-stream");

    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable && fill) {
        fill.style.width = `${Math.round((e.loaded / e.total) * 100)}%`;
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

async function optimizeImageIfLarge(file) {
  // Keep small images, GIFs, and SVGs untouched; resize/compress huge camera photos > 2 MB
  if (!file || !file.type?.startsWith("image/")) return file;
  if (file.type === "image/gif" || file.type === "image/svg+xml" || file.size <= 2 * 1024 * 1024) {
    return file;
  }
  try {
    const imgUrl = URL.createObjectURL(file);
    const img = await new Promise((resolve, reject) => {
      const el = new Image();
      el.onload = () => resolve(el);
      el.onerror = reject;
      el.src = imgUrl;
    });
    URL.revokeObjectURL(imgUrl);

    const maxDim = 1920;
    let { width, height } = img;
    if (width > maxDim || height > maxDim) {
      const scale = maxDim / Math.max(width, height);
      width = Math.round(width * scale);
      height = Math.round(height * scale);
    }

    const canvas = document.createElement("canvas");
    canvas.width = width;
    canvas.height = height;
    const ctx = canvas.getContext("2d");
    ctx.drawImage(img, 0, 0, width, height);

    const blob = await new Promise((resolve) => canvas.toBlob(resolve, "image/jpeg", 0.86));
    if (blob && blob.size < file.size) {
      const baseName = file.name.replace(/\.[^.]+$/, "");
      return new File([blob], `${baseName}.jpg`, { type: "image/jpeg" });
    }
  } catch (_) {}
  return file;
}

async function uploadFileWithProgress(file, folder = "installers") {
  const preparedFile = folder === "images" ? await optimizeImageIfLarge(file) : file;
  const CHUNK_SIZE = 20 * 1024 * 1024;
  if (preparedFile.size <= CHUNK_SIZE) {
    return uploadSingle(preparedFile, folder);
  }
  file = preparedFile;

  const wrap = document.getElementById("uploadProgressWrap");
  const fill = document.getElementById("uploadProgressFill");
  if (wrap && fill) {
    wrap.style.display = "block";
    fill.style.width = "0%";
  }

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
      if (target === "dashboard") {
        refreshAnalytics();
      }
      if (target === "premium") {
        refreshPremiumAdmin();
      }
    });
  });
}

const DEFAULT_INSTALLER_FEATURES = [
  {
    title: "🚀 ติดตั้งครบชุดผ่าน Wi-Fi ไร้สาย",
    description: "สแกนหาจอรถอัตโนมัติในวง Wi-Fi / Hotspot เดียวกัน ติดตั้ง JaecooMedia และตั้งสิทธิ์ Device Owner ครบชุดในคลิกเดียว ไม่ต้องใช้สาย USB",
    imageUrl: ""
  },
  {
    title: "🔧 สำรอง & คืนรถเดิม 100% ก่อนเข้าศูนย์",
    description: "สำรองแอปและตั้งค่าทั้งหมดเป็นไฟล์ .zip เก็บลงคอมพิวเตอร์ ซ่อนหรือลบแอปก่อนเข้าศูนย์ และกดกู้คืนกลับมาได้ครบทุกแอปในคลิกเดียว",
    imageUrl: ""
  },
  {
    title: "📺 จัดการ M3U & เปิดหน้า Wi-Fi รถจากคอมพ์",
    description: "เพิ่ม แก้ไข อัปเดต หรือลบโปรไฟล์ M3U บนจอรถ สั่งเปิดแอป กลับหน้าโฮม หรือเปิดหน้าเลือก Wi-Fi บนจอรถผ่านโปรแกรมได้ทันที",
    imageUrl: ""
  },
  {
    title: "📱 รองรับติดตั้งจากมือถือ Android (JaecooInstaller)",
    description: "มีแอป JaecooInstaller สำหรับมือถือ Android แชร์ Hotspot ให้จอรถแล้วสั่งติดตั้งครบชุดได้ทุกที่โดยไม่ต้องพึ่งคอมพิวเตอร์",
    imageUrl: ""
  }
];

const DEFAULT_TIP_TAGS = [
  { id: "tag_wifi", icon: "📶", name: "เชื่อมต่อ Wi-Fi / ADB" },
  { id: "tag_app", icon: "📱", name: "การใช้งานแอป & Popup" },
  { id: "tag_media", icon: "📺", name: "TV / M3U & YouTube" },
  { id: "tag_service", icon: "🔧", name: "สำรองข้อมูล / เข้าศูนย์" }
];

function ensureTipTags() {
  if (!siteData.howto) siteData.howto = { categories: [], steps: [], faqs: [], faqTags: [] };
  if (!Array.isArray(siteData.howto.faqTags)) {
    siteData.howto.faqTags = DEFAULT_TIP_TAGS.map((t) => ({ ...t }));
  }
  return siteData.howto.faqTags;
}

const DEFAULT_GOODIES_CATEGORIES = [
  { id: "gcat_media", icon: "🎬", name: "ดูหนัง / ฟังเพลง" },
  { id: "gcat_nav", icon: "🗺️", name: "นำทาง & แผนที่" },
  { id: "gcat_util", icon: "🛠️", name: "เครื่องมือเสริม" }
];

function ensureGoodiesData() {
  if (!siteData.goodies || typeof siteData.goodies !== "object") {
    siteData.goodies = {
      section: {
        badge: "Recommended Apps & Tools",
        title: "ของดีบอกต่อ⚡ แอปและเครื่องมือน่าใช้สำหรับจอรถ",
        subtitle: "รวมแอปน่าสนใจและเครื่องมือเสริมที่ลองใช้แล้วถูกใจ อยากบอกต่อให้ชาว Jaecoo ไปลองโหลดมาใช้งานกันครับ"
      },
      categories: DEFAULT_GOODIES_CATEGORIES.map((c) => ({ ...c })),
      items: []
    };
  }
  if (!siteData.goodies.section) siteData.goodies.section = {};
  if (!Array.isArray(siteData.goodies.categories)) {
    siteData.goodies.categories = DEFAULT_GOODIES_CATEGORIES.map((c) => ({ ...c }));
  }
  if (!Array.isArray(siteData.goodies.items)) {
    siteData.goodies.items = [];
  }
  return siteData.goodies;
}

function getGoodieImagesRaw(item) {
  if (Array.isArray(item.images)) return item.images;
  if (item.imageUrl && String(item.imageUrl).trim()) {
    item.images = [String(item.imageUrl).trim()];
  } else {
    item.images = [];
  }
  return item.images;
}

function getGoodieLinksRaw(item) {
  if (Array.isArray(item.links)) return item.links;
  if (item.linkUrl && String(item.linkUrl).trim()) {
    item.links = [{ label: item.linkLabel || "🔗 เปิดเว็บไซต์ / ดาวน์โหลด", url: item.linkUrl, style: "primary" }];
  } else {
    item.links = [];
  }
  return item.links;
}

function renderFeatureListEditor(containerId, list, labelPrefix, addBtnHint) {
  const fWrap = document.getElementById(containerId);
  if (!fWrap) return;

  if (list.length === 0) {
    fWrap.innerHTML = `<div style="font-size:11.5px;color:var(--muted);">ยังไม่มีรายการ กดปุ่ม "${escapeHtml(addBtnHint)}" ด้านบนได้เลย</div>`;
    return;
  }

  fWrap.innerHTML = list
    .map((f, idx) => {
      const previewHtml = f.imageUrl
        ? `<img src="${escapeHtml(f.imageUrl)}" alt="preview" style="height:52px;width:92px;object-fit:cover;border-radius:6px;border:1px solid var(--border);" />`
        : "";
      return `
        <div class="glass-card" style="padding:12px;">
          <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:8px;gap:6px;flex-wrap:wrap;">
            <strong>${escapeHtml(labelPrefix)} #${idx + 1}</strong>
            <div style="display:flex;gap:5px;">
              <button type="button" class="btn btn-sm feat-up" data-idx="${idx}">↑</button>
              <button type="button" class="btn btn-sm feat-down" data-idx="${idx}">↓</button>
              <button type="button" class="btn btn-sm btn-danger feat-del" data-idx="${idx}">ลบ</button>
            </div>
          </div>
          <div class="form-grid">
            <div class="form-row-2">
              <div class="field">
                <label>หัวข้อฟีเจอร์</label>
                <input class="input feat-title" data-idx="${idx}" value="${escapeHtml(f.title || "")}" />
                ${enBoxHtml("feat-title-en", `data-idx="${idx}"`, f.titleEn, "Feature title in English...")}
              </div>
              <div class="field">
                <label>คำอธิบาย</label>
                <input class="input feat-desc" data-idx="${idx}" value="${escapeHtml(f.description || "")}" />
                ${enBoxHtml("feat-desc-en", `data-idx="${idx}"`, f.descriptionEn, "Feature description in English...")}
              </div>
            </div>
            <div class="field">
              <label>รูปภาพประกอบสไลด์ใหญ่ (ใส่ URL, ./assets/... หรืออัปโหลดรูป)</label>
              <div style="display:flex;gap:6px;align-items:center;">
                ${previewHtml}
                <input class="input feat-img" data-idx="${idx}" value="${escapeHtml(f.imageUrl || "")}" placeholder="./assets/feature1.png หรือ https://..." />
                <label class="btn btn-sm btn-cyan" style="white-space:nowrap;cursor:pointer;">
                  📤 อัปโหลด
                  <input type="file" accept="image/*" class="feat-img-upload" data-idx="${idx}" hidden />
                </label>
              </div>
            </div>
          </div>
        </div>
      `;
    })
    .join("");

  fWrap.querySelectorAll(".feat-title").forEach((el) =>
    el.addEventListener("input", (e) => {
      list[Number(e.target.dataset.idx)].title = e.target.value;
    })
  );
  fWrap.querySelectorAll(".feat-title-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      list[Number(e.target.dataset.idx)].titleEn = e.target.value;
    })
  );
  fWrap.querySelectorAll(".feat-desc").forEach((el) =>
    el.addEventListener("input", (e) => {
      list[Number(e.target.dataset.idx)].description = e.target.value;
    })
  );
  fWrap.querySelectorAll(".feat-desc-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      list[Number(e.target.dataset.idx)].descriptionEn = e.target.value;
    })
  );
  fWrap.querySelectorAll(".feat-img").forEach((el) =>
    el.addEventListener("input", (e) => {
      list[Number(e.target.dataset.idx)].imageUrl = e.target.value;
    })
  );
  fWrap.querySelectorAll(".feat-img-upload").forEach((el) =>
    el.addEventListener("change", async (e) => {
      const f = e.target.files?.[0];
      const idx = Number(e.target.dataset.idx);
      if (!f) return;
      try {
        showToast("กำลังอัปโหลดรูปภาพ...");
        const out = await uploadFileWithProgress(f, "images");
        list[idx].imageUrl = out.url;
        renderFeaturesEditor();
        showToast("อัปโหลดรูปสำเร็จ กดบันทึกเพื่อเผยแพร่");
      } catch (err) {
        showToast(`อัปโหลดไม่สำเร็จ: ${err.message}`, 4500);
      }
    })
  );
  fWrap.querySelectorAll(".feat-up").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      if (i > 0) {
        [list[i - 1], list[i]] = [list[i], list[i - 1]];
        renderFeaturesEditor();
      }
    })
  );
  fWrap.querySelectorAll(".feat-down").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      if (i < list.length - 1) {
        [list[i + 1], list[i]] = [list[i], list[i + 1]];
        renderFeaturesEditor();
      }
    })
  );
  fWrap.querySelectorAll(".feat-del").forEach((el) =>
    el.addEventListener("click", () => {
      list.splice(Number(el.dataset.idx), 1);
      renderFeaturesEditor();
    })
  );
}

function renderFeaturesEditor() {
  const s = siteData.site;
  if (!Array.isArray(s.appFeatures)) {
    s.appFeatures = Array.isArray(s.features) ? s.features.map((x) => ({ ...x })) : [];
  }
  if (!Array.isArray(s.installerFeatures)) {
    s.installerFeatures = DEFAULT_INSTALLER_FEATURES.map((x) => ({ ...x }));
  }
  renderFeatureListEditor("appFeaturesEditor", s.appFeatures, "ฟีเจอร์ App", "➕ เพิ่มฟีเจอร์ App");
  renderFeatureListEditor("installerFeaturesEditor", s.installerFeatures, "ฟีเจอร์ Installer", "➕ เพิ่มฟีเจอร์ Installer");
}

const DEFAULT_COFFEE_BENEFITS = [
  "✨ พัฒนาและอัปเดต JaecooMedia และ JaecooStudio ให้รองรับเฟิร์มแวร์จอรถเวอร์ชันใหม่ๆ",
  "🛠 แก้ไขบั๊ก ปรับปรุงความเสถียรของ M3U / YouTube / Popup ลอย และโหมด Backup ก่อนเข้าศูนย์",
  "🌐 ดูแลคู่มือ How-To และเว็บพอร์ทัลให้เพื่อนๆ ชาว Jaecoo J5 ใช้งานได้ฟรีตลอดไป"
];

function renderBenefitsEditor() {
  const wrap = document.getElementById("benefitsEditorList");
  if (!siteData.site.support) siteData.site.support = {};
  if (!Array.isArray(siteData.site.support.benefits)) {
    siteData.site.support.benefits = [...DEFAULT_COFFEE_BENEFITS];
  }
  const list = siteData.site.support.benefits;

  const enList = Array.isArray(siteData.site.support.benefitsEn)
    ? siteData.site.support.benefitsEn
    : (siteData.site.support.benefitsEn = []);

  wrap.innerHTML = list
    .map(
      (text, idx) => `
      <div style="display:flex;flex-direction:column;gap:4px;">
        <div style="display:flex;gap:6px;align-items:center;">
          <input class="input benefit-input" data-idx="${idx}" value="${escapeHtml(text)}" placeholder="เช่น ✨ พัฒนาฟีเจอร์ใหม่ๆ..." />
          <button type="button" class="btn btn-sm benefit-up" data-idx="${idx}">↑</button>
          <button type="button" class="btn btn-sm benefit-down" data-idx="${idx}">↓</button>
          <button type="button" class="btn btn-sm btn-danger benefit-del" data-idx="${idx}">ลบ</button>
        </div>
        ${enBoxHtml("benefit-en-input", `data-idx="${idx}"`, enList[idx] || "", "Benefit item in English...")}
      </div>
    `
    )
    .join("");

  wrap.querySelectorAll(".benefit-input").forEach((el) =>
    el.addEventListener("input", (e) => {
      list[Number(e.target.dataset.idx)] = e.target.value;
    })
  );
  wrap.querySelectorAll(".benefit-en-input").forEach((el) =>
    el.addEventListener("input", (e) => {
      enList[Number(e.target.dataset.idx)] = e.target.value;
    })
  );
  wrap.querySelectorAll(".benefit-up").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      if (i > 0) {
        [list[i - 1], list[i]] = [list[i], list[i - 1]];
        [enList[i - 1], enList[i]] = [enList[i] || "", enList[i - 1] || ""];
        renderBenefitsEditor();
      }
    })
  );
  wrap.querySelectorAll(".benefit-down").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      if (i < list.length - 1) {
        [list[i + 1], list[i]] = [list[i], list[i + 1]];
        [enList[i + 1], enList[i]] = [enList[i] || "", enList[i + 1] || ""];
        renderBenefitsEditor();
      }
    })
  );
  wrap.querySelectorAll(".benefit-del").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      list.splice(i, 1);
      enList.splice(i, 1);
      renderBenefitsEditor();
    })
  );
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

  document.getElementById("cfgDownloadsTitle").value =
    s.downloadsSection?.title || "เลือกตัวติดตั้งตามอุปกรณ์ของคุณ";
  document.getElementById("cfgDownloadsSubtitle").value =
    s.downloadsSection?.subtitle || "ลิงก์ทุกตัวอัปเดตตรงกับเวอร์ชันล่าสุดที่ตั้งค่าไว้ในระบบหลังบ้าน";

  document.getElementById("cfgAppFeaturesTitle").value =
    s.appFeaturesSection?.title || "ความสามารถหลักของ Jaecoo Media (Application บนจอ)";
  document.getElementById("cfgAppFeaturesSubtitle").value =
    s.appFeaturesSection?.subtitle ||
    s.featuresSection?.subtitle ||
    "ออกแบบมาเพื่อหน้าจอรถ Jaecoo J5 โดยเฉพาะ ใช้งานง่าย ลื่นไหล และดูได้ทั้ง TV / M3U / YouTube / Radio";

  document.getElementById("cfgInstallerFeaturesTitle").value =
    s.installerFeaturesSection?.title || "ความสามารถหลักของ Jaecoo Studio (ตัว Installer)";
  document.getElementById("cfgInstallerFeaturesSubtitle").value =
    s.installerFeaturesSection?.subtitle ||
    "ติดตั้งแอป ตั้งสิทธิ์ Device Owner และสำรองข้อมูลเข้าศูนย์ผ่าน Wi-Fi ได้ง่ายๆ โดยไม่ต้องใช้สาย USB";

  const sup = s.support || {};
  document.getElementById("cfgCoffeeNavLabel").value = sup.navLabel || "☕ Buy Me a Coffee";
  document.getElementById("cfgCoffeeBadge").value =
    sup.badgeText !== undefined ? sup.badgeText : "Support Independent Developer";
  document.getElementById("cfgSupportTitle").value =
    (sup.title || "สนับสนุนผู้พัฒนา").replace(/\s*&\s*ติดต่อสอบถาม/g, "").trim() || "สนับสนุนผู้พัฒนา";
  document.getElementById("cfgSupportDesc").value = sup.description || "";
  document.getElementById("cfgBenefitsTitle").value =
    sup.benefitsTitle || "กำลังใจของคุณช่วยอะไรได้บ้าง?";
  document.getElementById("cfgThankYouNote").value =
    sup.thankYouNote !== undefined ? sup.thankYouNote : "ขอบคุณทุกกำลังใจครับ!";
  document.getElementById("cfgQrTitle").value = sup.qrTitle || "สแกน PromptPay QR";
  document.getElementById("cfgQrSubtitle").value =
    sup.qrSubtitle || "รองรับทุกแอปธนาคารในประเทศไทย";
  document.getElementById("cfgPromptPayName").value =
    sup.promptPayName !== undefined ? sup.promptPayName : "ผู้พัฒนา JaecooMedia";
  document.getElementById("cfgSupportContactText").value = sup.contactText || "";
  document.getElementById("cfgSupportContactUrl").value = sup.contactUrl || "";
  const qrVal = sup.qrImage || "./assets/qr-promptpay.png";
  document.getElementById("cfgSupportQr").value = qrVal;
  document.getElementById("qrLivePreview").src = qrVal;
  if (document.getElementById("cfgKofiUrl")) {
    document.getElementById("cfgKofiUrl").value =
      sup.kofiUrl !== undefined ? sup.kofiUrl : "https://ko-fi.com/jaecoomedia";
  }

  document.getElementById("cfgFooterText").value = s.footerText || "";

  const faqMeta = siteData.howto?.faqSection || {};
  document.getElementById("cfgFaqTitle").value =
    faqMeta.title || "Tips🎯 เคล็ดลับ & วิธีแก้ปัญหาการใช้งาน";
  document.getElementById("cfgFaqSubtitle").value =
    faqMeta.subtitle || "รวมเคล็ดลับการใช้งานและวิธีแก้อาการยอดฮิตระหว่างเชื่อมต่อ Wi-Fi ADB และการใช้งานบนจอรถ Jaecoo J5";

  const goodiesSec = ensureGoodiesData().section || {};
  document.getElementById("cfgGoodiesBadge").value =
    goodiesSec.badge || "Recommended Apps & Tools";
  document.getElementById("cfgGoodiesTitle").value =
    goodiesSec.title || "ของดีบอกต่อ⚡ แอปและเครื่องมือน่าใช้สำหรับจอรถ";
  document.getElementById("cfgGoodiesSubtitle").value =
    goodiesSec.subtitle || "รวมแอปน่าสนใจและเครื่องมือเสริมที่ลองใช้แล้วถูกใจ อยากบอกต่อให้ชาว Jaecoo ไปลองโหลดมาใช้งานกันครับ";

  if (!Array.isArray(s.features)) s.features = [];
  populateStaticEnInputs();
  renderFeaturesEditor();
  renderBenefitsEditor();
}

function collectContentForm() {
  const s = siteData.site;
  s.brandName = document.getElementById("cfgBrandName").value.trim();
  s.brandTagline = document.getElementById("cfgBrandTagline").value.trim();
  s.announcement = {
    ...(s.announcement || {}),
    enabled: document.getElementById("cfgAnnEnabled").checked,
    text: document.getElementById("cfgAnnText").value.trim(),
    tone: document.getElementById("cfgAnnTone").value
  };
  s.hero = {
    ...(s.hero || {}),
    badge: document.getElementById("cfgHeroBadge").value.trim(),
    title: document.getElementById("cfgHeroTitle").value.trim(),
    subtitle: document.getElementById("cfgHeroSubtitle").value.trim()
  };
  s.downloadsSection = {
    ...(s.downloadsSection || {}),
    title: document.getElementById("cfgDownloadsTitle").value.trim(),
    subtitle: document.getElementById("cfgDownloadsSubtitle").value.trim()
  };
  s.appFeaturesSection = {
    ...(s.appFeaturesSection || {}),
    title: document.getElementById("cfgAppFeaturesTitle").value.trim(),
    subtitle: document.getElementById("cfgAppFeaturesSubtitle").value.trim()
  };
  s.installerFeaturesSection = {
    ...(s.installerFeaturesSection || {}),
    title: document.getElementById("cfgInstallerFeaturesTitle").value.trim(),
    subtitle: document.getElementById("cfgInstallerFeaturesSubtitle").value.trim()
  };
  s.featuresSection = { ...s.appFeaturesSection };
  if (Array.isArray(s.appFeatures)) {
    s.features = s.appFeatures;
  }
  const rawBenefits = Array.isArray(s.support?.benefits) ? s.support.benefits : [...DEFAULT_COFFEE_BENEFITS];
  const rawBenefitsEn = Array.isArray(s.support?.benefitsEn) ? s.support.benefitsEn : [];
  const existingBenefits = [];
  const existingBenefitsEn = [];
  rawBenefits.forEach((b, idx) => {
    const cleanB = String(b || "").trim();
    if (cleanB) {
      existingBenefits.push(cleanB);
      existingBenefitsEn.push(String(rawBenefitsEn[idx] || "").trim());
    }
  });
  s.support = {
    ...(s.support || {}),
    navLabel: document.getElementById("cfgCoffeeNavLabel").value.trim() || "☕ Buy Me a Coffee",
    badgeText: document.getElementById("cfgCoffeeBadge").value.trim(),
    title: document.getElementById("cfgSupportTitle").value.trim(),
    description: document.getElementById("cfgSupportDesc").value.trim(),
    benefitsTitle: document.getElementById("cfgBenefitsTitle").value.trim(),
    benefits: existingBenefits,
    benefitsEn: existingBenefitsEn,
    thankYouNote: document.getElementById("cfgThankYouNote").value.trim(),
    qrTitle: document.getElementById("cfgQrTitle").value.trim(),
    qrSubtitle: document.getElementById("cfgQrSubtitle").value.trim(),
    promptPayName: document.getElementById("cfgPromptPayName").value.trim(),
    contactText: document.getElementById("cfgSupportContactText").value.trim(),
    contactUrl: document.getElementById("cfgSupportContactUrl").value.trim(),
    kofiUrl: (document.getElementById("cfgKofiUrl")?.value || "").trim(),
    qrImage: document.getElementById("cfgSupportQr").value.trim()
  };
  s.footerText = document.getElementById("cfgFooterText").value.trim();
  if (!siteData.howto) siteData.howto = { categories: [], steps: [], faqs: [], faqTags: [] };
  (siteData.howto.steps || []).forEach((st) => {
    const cleaned = getStepImagesRaw(st)
      .map((u) => String(u || "").trim())
      .filter(Boolean);
    st.images = cleaned;
    st.imageUrl = cleaned[0] || "";
  });
  const tags = ensureTipTags();
  const validTagIds = new Set(tags.map((t) => t.id));
  (siteData.howto.faqs || []).forEach((f) => {
    const cleanedFaqImgs = getStepImagesRaw(f)
      .map((u) => String(u || "").trim())
      .filter(Boolean);
    f.images = cleanedFaqImgs;
    f.imageUrl = cleanedFaqImgs[0] || "";
    if (!Array.isArray(f.tags)) {
      f.tags = [];
    } else {
      f.tags = [...new Set(f.tags.filter((id) => validTagIds.has(id)))];
    }
  });
  siteData.howto.faqSection = {
    ...(siteData.howto.faqSection || {}),
    title: document.getElementById("cfgFaqTitle").value.trim() || "Tips🎯 เคล็ดลับ & วิธีแก้ปัญหาการใช้งาน",
    subtitle: document.getElementById("cfgFaqSubtitle").value.trim()
  };

  const goodies = ensureGoodiesData();
  goodies.section = {
    ...(goodies.section || {}),
    badge: document.getElementById("cfgGoodiesBadge").value.trim() || "Recommended Apps & Tools",
    title: document.getElementById("cfgGoodiesTitle").value.trim() || "ของดีบอกต่อ⚡ แอปและเครื่องมือน่าใช้สำหรับจอรถ",
    subtitle: document.getElementById("cfgGoodiesSubtitle").value.trim()
  };
  goodies.items.forEach((item) => {
    item.logoUrl = String(item.logoUrl || "").trim();
    item.hideLogo = Boolean(item.hideLogo);
    item.creditName = String(item.creditName || "").trim();
    item.creditUrl = String(item.creditUrl || "").trim();
    const cleanedImgs = getGoodieImagesRaw(item)
      .map((u) => String(u || "").trim())
      .filter(Boolean);
    item.images = cleanedImgs;
    item.imageUrl = cleanedImgs[0] || "";
    const cleanedLinks = getGoodieLinksRaw(item)
      .map((l) => ({
        ...(l || {}),
        label: String(l?.label || "").trim(),
        url: String(l?.url || "").trim(),
        style: l?.style === "secondary" ? "secondary" : "primary"
      }))
      .filter((l) => Boolean(l.url || l.label));
    item.links = cleanedLinks;
  });
  collectStaticEnInputs();
}

function getStepImagesRaw(st) {
  if (Array.isArray(st.images)) return st.images;
  if (st.imageUrl && String(st.imageUrl).trim()) {
    st.images = [String(st.imageUrl).trim()];
  } else {
    st.images = [];
  }
  return st.images;
}

function syncStepPrimaryImage(st) {
  const imgs = getStepImagesRaw(st);
  const firstValid = imgs.map((u) => String(u || "").trim()).find(Boolean) || "";
  st.imageUrl = firstValid;
}

function renderCategoriesEditor() {
  const wrap = document.getElementById("categoriesEditorList");
  const cats = siteData.howto.categories || [];

  wrap.innerHTML = cats
    .map((c, idx) => {
      const prepends = Array.isArray(c.prependCategories) ? c.prependCategories : [];
      const appends = Array.isArray(c.appendCategories) ? c.appendCategories : [];
      const otherCats = cats.filter((o) => o.id !== c.id);
      const prependChecks = otherCats.length
        ? otherCats
            .map((o) => {
              const checked = prepends.includes(o.id) ? "checked" : "";
              return `<label style="display:inline-flex;align-items:center;gap:4px;padding:3px 8px;border-radius:7px;border:1px solid var(--border);background:rgba(2,6,23,0.3);font-size:10.5px;cursor:pointer;">
                <input type="checkbox" class="cat-prepend" data-idx="${idx}" value="${escapeHtml(o.id)}" ${checked} />
                ${escapeHtml(o.icon || "")} ${escapeHtml(o.title)}
              </label>`;
            })
            .join("")
        : `<span style="font-size:10.5px;color:var(--muted);">ยังไม่มีหมวดหมู่อื่นให้ดึง</span>`;
      const appendChecks = otherCats.length
        ? otherCats
            .map((o) => {
              const checked = appends.includes(o.id) ? "checked" : "";
              return `<label style="display:inline-flex;align-items:center;gap:4px;padding:3px 8px;border-radius:7px;border:1px solid var(--border);background:rgba(2,6,23,0.3);font-size:10.5px;cursor:pointer;">
                <input type="checkbox" class="cat-append" data-idx="${idx}" value="${escapeHtml(o.id)}" ${checked} />
                ${escapeHtml(o.icon || "")} ${escapeHtml(o.title)}
              </label>`;
            })
            .join("")
        : `<span style="font-size:10.5px;color:var(--muted);">ยังไม่มีหมวดหมู่อื่นให้ดึง</span>`;

      const hiddenBadge = c.hidden ? `<span class="badge amber">🙈 ซ่อนแท็บอยู่</span>` : "";

      return `
        <div class="glass-card" style="padding:11px;${c.hidden ? "opacity:0.78;border-color:rgba(245,158,11,0.35);" : ""}">
          <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:8px;gap:6px;flex-wrap:wrap;">
            <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
              <strong style="font-size:11.5px;">หมวดหมู่ #${idx + 1} <span style="color:var(--muted);font-weight:500;">(ID: ${escapeHtml(c.id)})</span></strong>
              ${hiddenBadge}
            </div>
            <div style="display:flex;gap:6px;align-items:center;flex-wrap:wrap;">
              <label style="display:inline-flex;align-items:center;gap:4px;font-size:11px;cursor:pointer;">
                <input type="checkbox" class="cat-hidden" data-idx="${idx}" ${c.hidden ? "checked" : ""} /> 🙈 ซ่อนแท็บนี้
              </label>
              <button type="button" class="btn btn-sm cat-up" data-idx="${idx}">↑</button>
              <button type="button" class="btn btn-sm cat-down" data-idx="${idx}">↓</button>
              <button type="button" class="btn btn-sm btn-danger cat-del" data-idx="${idx}">ลบ</button>
            </div>
          </div>
          <div class="form-row-3">
            <div class="field">
              <label>ไอคอน</label>
              <input class="input cat-icon" data-idx="${idx}" value="${escapeHtml(c.icon || "")}" placeholder="🚗" />
            </div>
            <div class="field">
              <label>ชื่อหมวดหมู่</label>
              <input class="input cat-title" data-idx="${idx}" value="${escapeHtml(c.title || "")}" placeholder="เช่น 1. เตรียมรถและ Wi-Fi" />
              ${enBoxHtml("cat-title-en", `data-idx="${idx}"`, c.titleEn, "Category title in English...")}
            </div>
            <div class="field">
              <label>คำอธิบายสั้น</label>
              <input class="input cat-desc" data-idx="${idx}" value="${escapeHtml(c.description || "")}" placeholder="อธิบายสั้นๆ..." />
              ${enBoxHtml("cat-desc-en", `data-idx="${idx}"`, c.descriptionEn, "Category description in English...")}
            </div>
          </div>
          <div style="margin-top:8px;padding-top:8px;border-top:1px solid var(--border);">
            <div style="font-size:10.5px;font-weight:700;color:var(--muted);margin-bottom:5px;">
              📌 ดึงขั้นตอนจากหมวดอื่นมาแสดงนำหน้าก่อน (แสดงก่อนข้อมูลเดิมของหมวดนี้):
            </div>
            <div style="display:flex;gap:6px;flex-wrap:wrap;">${prependChecks}</div>
          </div>
          <div style="margin-top:8px;padding-top:8px;border-top:1px solid var(--border);">
            <div style="font-size:10.5px;font-weight:700;color:var(--muted);margin-bottom:5px;">
              📎 ดึงขั้นตอนจากหมวดอื่นมาแสดงต่อท้าย (แสดงหลังข้อมูลเดิมของหมวดนี้):
            </div>
            <div style="display:flex;gap:6px;flex-wrap:wrap;">${appendChecks}</div>
          </div>
        </div>
      `;
    })
    .join("");

  wrap.querySelectorAll(".cat-icon").forEach((el) =>
    el.addEventListener("input", (e) => {
      cats[Number(e.target.dataset.idx)].icon = e.target.value;
      refreshCategoryDropdownsOnly();
    })
  );
  wrap.querySelectorAll(".cat-title").forEach((el) =>
    el.addEventListener("input", (e) => {
      cats[Number(e.target.dataset.idx)].title = e.target.value;
      refreshCategoryDropdownsOnly();
    })
  );
  wrap.querySelectorAll(".cat-title-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      cats[Number(e.target.dataset.idx)].titleEn = e.target.value;
    })
  );
  wrap.querySelectorAll(".cat-desc").forEach((el) =>
    el.addEventListener("input", (e) => {
      cats[Number(e.target.dataset.idx)].description = e.target.value;
    })
  );
  wrap.querySelectorAll(".cat-desc-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      cats[Number(e.target.dataset.idx)].descriptionEn = e.target.value;
    })
  );
  wrap.querySelectorAll(".cat-hidden").forEach((el) =>
    el.addEventListener("change", (e) => {
      cats[Number(e.target.dataset.idx)].hidden = e.target.checked;
      renderCategoriesEditor();
    })
  );
  wrap.querySelectorAll(".cat-prepend").forEach((el) =>
    el.addEventListener("change", (e) => {
      const idx = Number(e.target.dataset.idx);
      const val = e.target.value;
      if (!Array.isArray(cats[idx].prependCategories)) cats[idx].prependCategories = [];
      if (e.target.checked) {
        if (!cats[idx].prependCategories.includes(val)) cats[idx].prependCategories.push(val);
        if (Array.isArray(cats[idx].appendCategories) && cats[idx].appendCategories.includes(val)) {
          cats[idx].appendCategories = cats[idx].appendCategories.filter((id) => id !== val);
          renderCategoriesEditor();
        }
      } else {
        cats[idx].prependCategories = cats[idx].prependCategories.filter((id) => id !== val);
      }
    })
  );
  wrap.querySelectorAll(".cat-append").forEach((el) =>
    el.addEventListener("change", (e) => {
      const idx = Number(e.target.dataset.idx);
      const val = e.target.value;
      if (!Array.isArray(cats[idx].appendCategories)) cats[idx].appendCategories = [];
      if (e.target.checked) {
        if (!cats[idx].appendCategories.includes(val)) cats[idx].appendCategories.push(val);
        if (Array.isArray(cats[idx].prependCategories) && cats[idx].prependCategories.includes(val)) {
          cats[idx].prependCategories = cats[idx].prependCategories.filter((id) => id !== val);
          renderCategoriesEditor();
        }
      } else {
        cats[idx].appendCategories = cats[idx].appendCategories.filter((id) => id !== val);
      }
    })
  );
  wrap.querySelectorAll(".cat-up").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      if (i > 0) {
        [cats[i - 1], cats[i]] = [cats[i], cats[i - 1]];
        renderHowtoEditor();
      }
    })
  );
  wrap.querySelectorAll(".cat-down").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      if (i < cats.length - 1) {
        [cats[i + 1], cats[i]] = [cats[i], cats[i + 1]];
        renderHowtoEditor();
      }
    })
  );
  wrap.querySelectorAll(".cat-del").forEach((el) =>
    el.addEventListener("click", () => {
      if (cats.length <= 1) {
        showToast("ต้องมีอย่างน้อย 1 หมวดหมู่");
        return;
      }
      const idx = Number(el.dataset.idx);
      const removedId = cats[idx].id;
      cats.splice(idx, 1);
      const fallbackId = cats[0].id;
      cats.forEach((other) => {
        if (Array.isArray(other.prependCategories)) {
          other.prependCategories = other.prependCategories.filter((id) => id !== removedId);
        }
        if (Array.isArray(other.appendCategories)) {
          other.appendCategories = other.appendCategories.filter((id) => id !== removedId);
        }
      });
      (siteData.howto.steps || []).forEach((s) => {
        if (s.category === removedId) s.category = fallbackId;
      });
      renderHowtoEditor();
    })
  );
}

function refreshCategoryDropdownsOnly() {
  const cats = siteData.howto.categories || [];
  const filterSelect = document.getElementById("howtoFilterCat");
  const currentFilter = filterSelect.value || "all";
  filterSelect.innerHTML =
    `<option value="all">ทั้งหมดทุกหมวดหมู่</option>` +
    cats.map((c) => `<option value="${escapeHtml(c.id)}">${escapeHtml(c.icon || "")} ${escapeHtml(c.title)}</option>`).join("");
  filterSelect.value = cats.some((c) => c.id === currentFilter) ? currentFilter : "all";

  document.querySelectorAll(".step-cat").forEach((sel) => {
    const val = sel.value;
    sel.innerHTML = cats
      .map((c) => `<option value="${escapeHtml(c.id)}" ${val === c.id ? "selected" : ""}>${escapeHtml(c.icon || "")} ${escapeHtml(c.title)}</option>`)
      .join("");
  });
}

function renderHowtoEditor() {
  renderCategoriesEditor();

  const cats = siteData.howto.categories || [];
  const filterSelect = document.getElementById("howtoFilterCat");
  const currentFilter = filterSelect.value || "all";
  filterSelect.innerHTML =
    `<option value="all">ทั้งหมดทุกหมวดหมู่</option>` +
    cats.map((c) => `<option value="${escapeHtml(c.id)}">${escapeHtml(c.icon || "")} ${escapeHtml(c.title)}</option>`).join("");
  filterSelect.value = currentFilter === "all" || cats.some((c) => c.id === currentFilter) ? currentFilter : "all";

  const activeFilter = filterSelect.value;
  const list = document.getElementById("stepsEditorList");
  const steps = siteData.howto.steps || [];

  list.innerHTML = steps
    .map((st, idx) => {
      if (activeFilter !== "all" && st.category !== activeFilter) return "";
      const catOptions = cats
        .map((c) => `<option value="${escapeHtml(c.id)}" ${st.category === c.id ? "selected" : ""}>${escapeHtml(c.icon || "")} ${escapeHtml(c.title)}</option>`)
        .join("");
      const stepImages = getStepImagesRaw(st);
      const validCount = stepImages.filter((u) => String(u || "").trim()).length;
      const galleryItemsHtml =
        stepImages.length === 0
          ? `<div class="step-gallery-empty">ยังไม่มีรูปภาพประกอบ กด <strong>"📤 อัปโหลดรูป"</strong> (เลือกได้หลายรูปพร้อมกัน) หรือ <strong>"➕ เพิ่มช่องลิงก์รูป"</strong> ด้านบนได้เลย</div>`
          : stepImages
              .map((imgUrl, imgIdx) => {
                const cleanUrl = String(imgUrl || "").trim();
                const thumbHtml = cleanUrl
                  ? `<img class="step-gallery-thumb" src="${escapeHtml(cleanUrl)}" alt="รูปที่ ${imgIdx + 1}" />`
                  : `<div class="step-gallery-thumb step-gallery-thumb-placeholder">🖼</div>`;
                const isFirst = imgIdx === 0;
                const isLast = imgIdx === stepImages.length - 1;
                return `
                  <div class="step-gallery-item" draggable="true" data-step-idx="${idx}" data-img-idx="${imgIdx}">
                    <div class="step-gallery-thumb-wrap" title="ลากเพื่อสลับลำดับรูป">
                      <span class="step-gallery-order ${isFirst ? "is-first" : ""}">#${imgIdx + 1}</span>
                      ${thumbHtml}
                    </div>
                    <div class="step-gallery-item-body">
                      <div class="step-gallery-item-top">
                        <span class="step-gallery-drag-hint">⠿ รูปที่ ${imgIdx + 1}${isFirst ? " (รูปแรก)" : ""}</span>
                        <div class="step-gallery-actions">
                          <button type="button" class="btn btn-sm step-img-prev" data-step-idx="${idx}" data-img-idx="${imgIdx}" ${isFirst ? "disabled" : ""} title="เลื่อนไปก่อนหน้า">←</button>
                          <button type="button" class="btn btn-sm step-img-next" data-step-idx="${idx}" data-img-idx="${imgIdx}" ${isLast ? "disabled" : ""} title="เลื่อนไปถัดไป">→</button>
                          <button type="button" class="btn btn-sm btn-danger step-img-del" data-step-idx="${idx}" data-img-idx="${imgIdx}" title="ลบรูปนี้">✕</button>
                        </div>
                      </div>
                      <input class="input step-img-url" data-step-idx="${idx}" data-img-idx="${imgIdx}" value="${escapeHtml(imgUrl || "")}" placeholder="./assets/step${imgIdx + 1}.png หรือ https://..." />
                    </div>
                  </div>
                `;
              })
              .join("");
      const stepHiddenBadge = st.hidden ? `<span class="badge amber">🙈 ซ่อนอยู่</span>` : "";
      return `
        <div class="glass-card" style="padding:14px;${st.hidden ? "opacity:0.78;border-color:rgba(245,158,11,0.35);" : ""}" data-step-idx="${idx}">
          <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:8px;gap:6px;flex-wrap:wrap;">
            <div style="display:flex;align-items:center;gap:6px;">
              <strong>Step #${idx + 1}</strong>
              ${stepHiddenBadge}
            </div>
            <div style="display:flex;gap:6px;align-items:center;flex-wrap:wrap;">
              <label style="display:inline-flex;align-items:center;gap:4px;font-size:11px;cursor:pointer;">
                <input type="checkbox" class="step-hidden" data-idx="${idx}" ${st.hidden ? "checked" : ""} /> 🙈 ซ่อนขั้นตอนนี้
              </label>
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
                ${enBoxHtml("step-title-en", `data-idx="${idx}"`, st.titleEn, "Step title in English...")}
              </div>
            </div>
            <div class="field">
              <label>รายละเอียดคำอธิบาย</label>
              <textarea class="textarea step-body" data-idx="${idx}">${escapeHtml(st.body)}</textarea>
              ${enBoxHtml("step-body-en", `data-idx="${idx}"`, st.bodyEn, "Step instructions in English...", true)}
            </div>
            <div class="form-row-2">
              <div class="field">
                <label>ข้อความเตือน / ทิปเสริม (เว้นว่างได้)</label>
                <input class="input step-callout" data-idx="${idx}" value="${escapeHtml(st.callout || "")}" />
                ${enBoxHtml("step-callout-en", `data-idx="${idx}"`, st.calloutEn, "Callout / tip in English...")}
              </div>
              <div class="field">
                <label>ประเภทกล่องเตือน</label>
                <select class="select step-ctype" data-idx="${idx}">
                  <option value="warning" ${st.calloutType === "warning" ? "selected" : ""}>Warning (สีเหลืองเตือน)</option>
                  <option value="info" ${st.calloutType === "info" ? "selected" : ""}>Info (สีฟ้าแนะนำ)</option>
                </select>
              </div>
            </div>
            <div class="field step-gallery-box" data-step-idx="${idx}">
              <div class="step-gallery-head">
                <label style="margin:0;">
                  🖼 รูปภาพประกอบขั้นตอน
                  <span class="badge cyan" style="margin-left:5px;">${validCount} รูป</span>
                  <span style="font-weight:500;margin-left:4px;">(แสดงเป็นสไลด์ซ้าย→ขวา ลากการ์ดหรือกด ← → เพื่อสลับลำดับได้)</span>
                </label>
                <div style="display:flex;gap:6px;flex-wrap:wrap;">
                  <button type="button" class="btn btn-sm step-img-add-url" data-idx="${idx}">➕ เพิ่มช่องลิงก์รูป</button>
                  <label class="btn btn-sm btn-cyan" style="white-space:nowrap;cursor:pointer;">
                    📤 อัปโหลดรูป (หลายรูปได้)
                    <input type="file" accept="image/*" multiple class="step-img-upload" data-idx="${idx}" hidden />
                  </label>
                </div>
              </div>
              <div class="step-gallery-list" data-step-idx="${idx}">
                ${galleryItemsHtml}
              </div>
            </div>
            <div class="field">
              <label>ลิงก์วิดีโอ YouTube (ถ้ามี)</label>
              <input class="input step-video" data-idx="${idx}" value="${escapeHtml(st.videoUrl || "")}" placeholder="https://youtu.be/..." />
            </div>
          </div>
        </div>
      `;
    })
    .join("");

  list.querySelectorAll(".step-hidden").forEach((el) =>
    el.addEventListener("change", (e) => {
      steps[Number(e.target.dataset.idx)].hidden = e.target.checked;
      renderHowtoEditor();
    })
  );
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
  list.querySelectorAll(".step-title-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      steps[Number(e.target.dataset.idx)].titleEn = e.target.value;
    })
  );
  list.querySelectorAll(".step-body").forEach((el) =>
    el.addEventListener("input", (e) => {
      steps[Number(e.target.dataset.idx)].body = e.target.value;
    })
  );
  list.querySelectorAll(".step-body-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      steps[Number(e.target.dataset.idx)].bodyEn = e.target.value;
    })
  );
  list.querySelectorAll(".step-callout").forEach((el) =>
    el.addEventListener("input", (e) => {
      steps[Number(e.target.dataset.idx)].callout = e.target.value;
    })
  );
  list.querySelectorAll(".step-callout-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      steps[Number(e.target.dataset.idx)].calloutEn = e.target.value;
    })
  );
  list.querySelectorAll(".step-ctype").forEach((el) =>
    el.addEventListener("change", (e) => {
      steps[Number(e.target.dataset.idx)].calloutType = e.target.value;
    })
  );
  list.querySelectorAll(".step-video").forEach((el) =>
    el.addEventListener("input", (e) => {
      steps[Number(e.target.dataset.idx)].videoUrl = e.target.value;
    })
  );
  list.querySelectorAll(".step-img-add-url").forEach((el) =>
    el.addEventListener("click", () => {
      const idx = Number(el.dataset.idx);
      const imgs = getStepImagesRaw(steps[idx]);
      imgs.push("");
      renderHowtoEditor();
      const targetInput = list.querySelector(
        `.step-img-url[data-step-idx="${idx}"][data-img-idx="${imgs.length - 1}"]`
      );
      if (targetInput) targetInput.focus();
    })
  );
  list.querySelectorAll(".step-img-url").forEach((el) =>
    el.addEventListener("input", (e) => {
      const stepIdx = Number(e.target.dataset.stepIdx);
      const imgIdx = Number(e.target.dataset.imgIdx);
      const imgs = getStepImagesRaw(steps[stepIdx]);
      imgs[imgIdx] = e.target.value;
      syncStepPrimaryImage(steps[stepIdx]);

      const card = e.target.closest(".step-gallery-item");
      const thumbWrap = card?.querySelector(".step-gallery-thumb-wrap");
      if (thumbWrap) {
        const val = e.target.value.trim();
        const existingThumb = thumbWrap.querySelector(".step-gallery-thumb");
        if (val) {
          if (existingThumb && existingThumb.tagName === "IMG") {
            existingThumb.src = val;
          } else if (existingThumb) {
            const img = document.createElement("img");
            img.className = "step-gallery-thumb";
            img.src = val;
            img.alt = `รูปที่ ${imgIdx + 1}`;
            existingThumb.replaceWith(img);
          }
        } else if (existingThumb && existingThumb.tagName === "IMG") {
          const ph = document.createElement("div");
          ph.className = "step-gallery-thumb step-gallery-thumb-placeholder";
          ph.textContent = "🖼";
          existingThumb.replaceWith(ph);
        }
      }
    })
  );
  list.querySelectorAll(".step-img-prev").forEach((el) =>
    el.addEventListener("click", () => {
      const stepIdx = Number(el.dataset.stepIdx);
      const imgIdx = Number(el.dataset.imgIdx);
      const imgs = getStepImagesRaw(steps[stepIdx]);
      if (imgIdx > 0) {
        [imgs[imgIdx - 1], imgs[imgIdx]] = [imgs[imgIdx], imgs[imgIdx - 1]];
        syncStepPrimaryImage(steps[stepIdx]);
        renderHowtoEditor();
      }
    })
  );
  list.querySelectorAll(".step-img-next").forEach((el) =>
    el.addEventListener("click", () => {
      const stepIdx = Number(el.dataset.stepIdx);
      const imgIdx = Number(el.dataset.imgIdx);
      const imgs = getStepImagesRaw(steps[stepIdx]);
      if (imgIdx < imgs.length - 1) {
        [imgs[imgIdx + 1], imgs[imgIdx]] = [imgs[imgIdx], imgs[imgIdx + 1]];
        syncStepPrimaryImage(steps[stepIdx]);
        renderHowtoEditor();
      }
    })
  );
  list.querySelectorAll(".step-img-del").forEach((el) =>
    el.addEventListener("click", () => {
      const stepIdx = Number(el.dataset.stepIdx);
      const imgIdx = Number(el.dataset.imgIdx);
      const imgs = getStepImagesRaw(steps[stepIdx]);
      imgs.splice(imgIdx, 1);
      syncStepPrimaryImage(steps[stepIdx]);
      renderHowtoEditor();
    })
  );

  // Drag & Drop Reorder for Step Images
  let dragState = null;
  list.querySelectorAll(".step-gallery-item").forEach((item) => {
    item.addEventListener("dragstart", (e) => {
      if (e.target && e.target.tagName === "INPUT") {
        e.preventDefault();
        return;
      }
      dragState = {
        stepIdx: Number(item.dataset.stepIdx),
        imgIdx: Number(item.dataset.imgIdx)
      };
      item.classList.add("is-dragging");
      e.dataTransfer.effectAllowed = "move";
      try {
        e.dataTransfer.setData("text/plain", `${dragState.stepIdx}:${dragState.imgIdx}`);
      } catch (_) {}
    });
    item.addEventListener("dragend", () => {
      item.classList.remove("is-dragging");
      list.querySelectorAll(".step-gallery-item.drag-over").forEach((x) => x.classList.remove("drag-over"));
      dragState = null;
    });
    item.addEventListener("dragover", (e) => {
      if (!dragState) return;
      if (Number(item.dataset.stepIdx) !== dragState.stepIdx) return;
      e.preventDefault();
      e.dataTransfer.dropEffect = "move";
      item.classList.add("drag-over");
    });
    item.addEventListener("dragleave", () => {
      item.classList.remove("drag-over");
    });
    item.addEventListener("drop", (e) => {
      item.classList.remove("drag-over");
      if (!dragState) return;
      const targetStepIdx = Number(item.dataset.stepIdx);
      const targetImgIdx = Number(item.dataset.imgIdx);
      if (targetStepIdx !== dragState.stepIdx || targetImgIdx === dragState.imgIdx) return;
      e.preventDefault();
      const imgs = getStepImagesRaw(steps[targetStepIdx]);
      const [moved] = imgs.splice(dragState.imgIdx, 1);
      imgs.splice(targetImgIdx, 0, moved);
      syncStepPrimaryImage(steps[targetStepIdx]);
      dragState = null;
      renderHowtoEditor();
    });
  });

  // Upload one or multiple images (via file picker or dropping files onto gallery box)
  async function uploadStepImageFiles(idx, fileList) {
    const files = Array.from(fileList || []).filter((f) => f && f.type.startsWith("image/"));
    if (files.length === 0) return;
    const imgs = getStepImagesRaw(steps[idx]);
    let uploadedCount = 0;
    for (let i = 0; i < files.length; i++) {
      try {
        showToast(`กำลังอัปโหลดรูปภาพ (${i + 1}/${files.length})...`);
        const out = await uploadFileWithProgress(files[i], "images");
        imgs.push(out.url);
        uploadedCount++;
      } catch (err) {
        showToast(`อัปโหลดรูปที่ ${i + 1} ไม่สำเร็จ: ${err.message}`, 4500);
      }
    }
    if (uploadedCount > 0) {
      syncStepPrimaryImage(steps[idx]);
      renderHowtoEditor();
      showToast(`อัปโหลดรูปประกอบสำเร็จ ${uploadedCount} รูป — กด "💾 บันทึกการเปลี่ยนแปลง" เพื่อเผยแพร่`);
    }
  }

  list.querySelectorAll(".step-img-upload").forEach((el) =>
    el.addEventListener("change", async (e) => {
      const idx = Number(e.target.dataset.idx);
      await uploadStepImageFiles(idx, e.target.files);
      e.target.value = "";
    })
  );

  list.querySelectorAll(".step-gallery-box").forEach((box) => {
    box.addEventListener("dragover", (e) => {
      if (e.dataTransfer?.types?.includes("Files")) {
        e.preventDefault();
        box.classList.add("file-drag-over");
      }
    });
    box.addEventListener("dragleave", () => {
      box.classList.remove("file-drag-over");
    });
    box.addEventListener("drop", async (e) => {
      box.classList.remove("file-drag-over");
      if (e.dataTransfer?.files?.length) {
        e.preventDefault();
        const idx = Number(box.dataset.stepIdx);
        await uploadStepImageFiles(idx, e.dataTransfer.files);
      }
    });
  });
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

  // Tips (dedicated panel-faq with Topic Tags + Hide + Image Support!)
  renderTipTagsEditor();
  renderFaqsEditor();
}

function syncFaqTagFilterOptions() {
  const select = document.getElementById("faqFilterTag");
  if (!select) return;
  const tags = ensureTipTags();
  const faqs = siteData.howto.faqs || [];
  const prevVal = select.value || "all";

  const untaggedCount = faqs.filter((f) => !Array.isArray(f.tags) || f.tags.length === 0).length;
  const options = [
    `<option value="all">🎯 ทุกหัวข้อ / Tag (${faqs.length})</option>`,
    ...tags.map((t) => {
      const cnt = faqs.filter((f) => Array.isArray(f.tags) && f.tags.includes(t.id)).length;
      return `<option value="${escapeHtml(t.id)}">${escapeHtml(t.icon || "🏷")} ${escapeHtml(t.name || t.id)} (${cnt})</option>`;
    }),
    `<option value="__untagged__">📌 ยังไม่ได้ติด Tag (${untaggedCount})</option>`
  ];

  select.innerHTML = options.join("");
  if ([...select.options].some((o) => o.value === prevVal)) {
    select.value = prevVal;
  } else {
    select.value = "all";
  }
}

function renderTipTagsEditor() {
  const wrap = document.getElementById("tipTagsEditorList");
  if (!wrap) return;
  const tags = ensureTipTags();
  const faqs = siteData.howto.faqs || [];

  syncFaqTagFilterOptions();

  if (tags.length === 0) {
    wrap.innerHTML = `<div style="font-size:11.5px;color:var(--muted);">ยังไม่มีหัวข้อ / Tag กดปุ่ม "➕ เพิ่มหัวข้อ / Tag" เพื่อเริ่มจัดกลุ่ม Tips ได้เลย</div>`;
    return;
  }

  wrap.innerHTML = tags
    .map((t, idx) => {
      const usedCount = faqs.filter((f) => Array.isArray(f.tags) && f.tags.includes(t.id)).length;
      return `
        <div class="tip-tag-editor-row" style="flex-wrap:wrap;">
          <input class="input tip-tag-icon" data-idx="${idx}" value="${escapeHtml(t.icon || "🏷")}" placeholder="🏷" title="ไอคอน Emoji" />
          <input class="input tip-tag-name" data-idx="${idx}" value="${escapeHtml(t.name || "")}" placeholder="ชื่อหัวข้อ / Tag เช่น เชื่อมต่อ Wi-Fi" />
          <span class="badge cyan" style="white-space:nowrap;">${usedCount} ข้อ</span>
          <div style="display:flex;gap:4px;flex-shrink:0;">
            <button type="button" class="btn btn-sm tip-tag-up" data-idx="${idx}" ${idx === 0 ? "disabled" : ""}>↑</button>
            <button type="button" class="btn btn-sm tip-tag-down" data-idx="${idx}" ${idx === tags.length - 1 ? "disabled" : ""}>↓</button>
            <button type="button" class="btn btn-sm btn-danger tip-tag-del" data-idx="${idx}">ลบ</button>
          </div>
          <div style="width:100%;">${enBoxHtml("tip-tag-name-en", `data-idx="${idx}"`, t.nameEn, "Tag name in English...")}</div>
        </div>
      `;
    })
    .join("");

  wrap.querySelectorAll(".tip-tag-icon").forEach((el) => {
    el.addEventListener("input", (e) => {
      tags[Number(e.target.dataset.idx)].icon = e.target.value;
    });
    el.addEventListener("change", () => {
      syncFaqTagFilterOptions();
      renderFaqsEditor();
    });
  });

  wrap.querySelectorAll(".tip-tag-name").forEach((el) => {
    el.addEventListener("input", (e) => {
      tags[Number(e.target.dataset.idx)].name = e.target.value;
    });
    el.addEventListener("change", () => {
      syncFaqTagFilterOptions();
      renderFaqsEditor();
    });
  });

  wrap.querySelectorAll(".tip-tag-name-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      tags[Number(e.target.dataset.idx)].nameEn = e.target.value;
    })
  );

  wrap.querySelectorAll(".tip-tag-up").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      if (i > 0) {
        [tags[i - 1], tags[i]] = [tags[i], tags[i - 1]];
        renderTipTagsEditor();
        renderFaqsEditor();
      }
    })
  );

  wrap.querySelectorAll(".tip-tag-down").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      if (i < tags.length - 1) {
        [tags[i + 1], tags[i]] = [tags[i], tags[i + 1]];
        renderTipTagsEditor();
        renderFaqsEditor();
      }
    })
  );

  wrap.querySelectorAll(".tip-tag-del").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      const removed = tags[i];
      if (!removed) return;
      tags.splice(i, 1);
      (siteData.howto.faqs || []).forEach((f) => {
        if (Array.isArray(f.tags)) {
          f.tags = f.tags.filter((id) => id !== removed.id);
        }
      });
      renderTipTagsEditor();
      renderFaqsEditor();
    })
  );
}

function renderFaqsEditor() {
  const faqWrap = document.getElementById("faqsEditorList");
  const filterSelect = document.getElementById("faqFilterTag");
  const countEl = document.getElementById("faqFilterCount");
  const faqs = siteData.howto.faqs || [];
  const tags = ensureTipTags();
  const tagMap = new Map(tags.map((t) => [t.id, t]));

  syncFaqTagFilterOptions();
  const filterVal = filterSelect ? filterSelect.value : "all";

  const filteredEntries = faqs
    .map((f, idx) => ({ item: f, idx }))
    .filter(({ item }) => {
      const itemTags = Array.isArray(item.tags) ? item.tags : [];
      if (filterVal === "all") return true;
      if (filterVal === "__untagged__") return itemTags.length === 0;
      return itemTags.includes(filterVal);
    });

  if (countEl) {
    countEl.textContent = `แสดง ${filteredEntries.length} จากทั้งหมด ${faqs.length} รายการ`;
  }

  if (faqs.length === 0) {
    faqWrap.innerHTML = `<div style="font-size:11.5px;color:var(--muted);">ยังไม่มีรายการ Tips กดปุ่ม "➕ เพิ่ม Tips" ด้านบนได้เลย</div>`;
    return;
  }

  if (filteredEntries.length === 0) {
    faqWrap.innerHTML = `<div style="font-size:11.5px;color:var(--muted);">ยังไม่มี Tips ในหัวข้อ / Tag ที่เลือก กดปุ่ม "➕ เพิ่ม Tips" เพื่อสร้างรายการใหม่ในหัวข้อนี้ได้เลย</div>`;
    return;
  }

  faqWrap.innerHTML = filteredEntries
    .map(({ item: f, idx }, visPos) => {
      const itemTags = Array.isArray(f.tags) ? f.tags : [];
      const faqImages = getStepImagesRaw(f);
      const validImgCount = faqImages.filter((u) => String(u || "").trim()).length;
      const faqGalleryHtml =
        faqImages.length === 0
          ? `<div class="step-gallery-empty">ยังไม่มีรูปภาพประกอบ กด <strong>"📤 อัปโหลดรูป"</strong> (เลือกได้หลายรูปพร้อมกัน) หรือ <strong>"➕ เพิ่มช่องลิงก์รูป"</strong> ด้านบนได้เลย</div>`
          : faqImages
              .map((imgUrl, imgIdx) => {
                const cleanUrl = String(imgUrl || "").trim();
                const thumbHtml = cleanUrl
                  ? `<img class="step-gallery-thumb" src="${escapeHtml(cleanUrl)}" alt="รูปที่ ${imgIdx + 1}" />`
                  : `<div class="step-gallery-thumb step-gallery-thumb-placeholder">🖼</div>`;
                const isFirst = imgIdx === 0;
                const isLast = imgIdx === faqImages.length - 1;
                return `
                  <div class="step-gallery-item faq-gallery-item" draggable="true" data-faq-idx="${idx}" data-img-idx="${imgIdx}">
                    <div class="step-gallery-thumb-wrap" title="ลากเพื่อสลับลำดับรูป">
                      <span class="step-gallery-order ${isFirst ? "is-first" : ""}">#${imgIdx + 1}</span>
                      ${thumbHtml}
                    </div>
                    <div class="step-gallery-item-body">
                      <div class="step-gallery-item-top">
                        <span class="step-gallery-drag-hint">⠿ รูปที่ ${imgIdx + 1}${isFirst ? " (รูปแรก)" : ""}</span>
                        <div class="step-gallery-actions">
                          <button type="button" class="btn btn-sm faq-img-prev" data-faq-idx="${idx}" data-img-idx="${imgIdx}" ${isFirst ? "disabled" : ""} title="เลื่อนไปก่อนหน้า">←</button>
                          <button type="button" class="btn btn-sm faq-img-next" data-faq-idx="${idx}" data-img-idx="${imgIdx}" ${isLast ? "disabled" : ""} title="เลื่อนไปถัดไป">→</button>
                          <button type="button" class="btn btn-sm btn-danger faq-img-del" data-faq-idx="${idx}" data-img-idx="${imgIdx}" title="ลบรูปนี้">✕</button>
                        </div>
                      </div>
                      <input class="input faq-img-url" data-faq-idx="${idx}" data-img-idx="${imgIdx}" value="${escapeHtml(imgUrl || "")}" placeholder="./assets/tips${imgIdx + 1}.png หรือ https://..." />
                    </div>
                  </div>
                `;
              })
              .join("");

      const faqHiddenBadge = f.hidden ? `<span class="badge amber">🙈 ซ่อนอยู่</span>` : "";
      const assignedTagBadges = itemTags
        .map((tid) => tagMap.get(tid))
        .filter(Boolean)
        .map((t) => `<span class="tip-chip tip-chip-sm">${escapeHtml(t.icon || "🏷")} ${escapeHtml(t.name)}</span>`)
        .join("");

      const tagPickerHtml = tags.length
        ? tags
            .map((t) => {
              const checked = itemTags.includes(t.id);
              return `
                <label class="tip-tag-choice ${checked ? "is-checked" : ""}">
                  <input type="checkbox" class="faq-tag-cb" data-idx="${idx}" value="${escapeHtml(t.id)}" ${checked ? "checked" : ""} />
                  <span>${escapeHtml(t.icon || "🏷")} ${escapeHtml(t.name || t.id)}</span>
                </label>
              `;
            })
            .join("")
        : `<span style="font-size:11px;color:var(--muted);">ยังไม่มีหัวข้อ/Tag — กด "➕ เพิ่มหัวข้อ / Tag" ด้านบนก่อน</span>`;

      return `
        <div class="glass-card" style="padding:13px;${f.hidden ? "opacity:0.78;border-color:rgba(245,158,11,0.35);" : ""}">
          <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:8px;gap:6px;flex-wrap:wrap;">
            <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
              <strong>Tips #${idx + 1}</strong>
              ${assignedTagBadges}
              ${faqHiddenBadge}
            </div>
            <div style="display:flex;gap:6px;align-items:center;flex-wrap:wrap;">
              <label style="display:inline-flex;align-items:center;gap:4px;font-size:11px;cursor:pointer;">
                <input type="checkbox" class="faq-hidden" data-idx="${idx}" ${f.hidden ? "checked" : ""} /> 🙈 ซ่อนข้อนี้
              </label>
              <button type="button" class="btn btn-sm faq-up" data-idx="${idx}" data-vis="${visPos}" ${visPos === 0 ? "disabled" : ""}>↑</button>
              <button type="button" class="btn btn-sm faq-down" data-idx="${idx}" data-vis="${visPos}" ${visPos === filteredEntries.length - 1 ? "disabled" : ""}>↓</button>
              <button type="button" class="btn btn-sm btn-danger faq-del" data-idx="${idx}">ลบ</button>
            </div>
          </div>
          <div class="form-grid">
            <div class="field">
              <label>🏷 หัวข้อ / Tag ของ Tips นี้ (เลือกได้มากกว่า 1 ข้อ)</label>
              <div class="tip-tag-picker">${tagPickerHtml}</div>
            </div>
            <input class="input faq-q" data-idx="${idx}" value="${escapeHtml(f.question || "")}" placeholder="หัวข้อ Tips / คำถาม..." />
            ${enBoxHtml("faq-q-en", `data-idx="${idx}"`, f.questionEn, "Tip title / question in English...")}
            <textarea class="textarea faq-a" data-idx="${idx}" placeholder="รายละเอียดเคล็ดลับ หรือวิธีแก้ปัญหา...">${escapeHtml(f.answer || "")}</textarea>
            ${enBoxHtml("faq-a-en", `data-idx="${idx}"`, f.answerEn, "Tip details / solution in English...", true)}
            <div class="field step-gallery-box faq-gallery-box" data-faq-idx="${idx}">
              <div class="step-gallery-head">
                <label style="margin:0;">
                  🖼 รูปภาพประกอบ Tips
                  <span class="badge cyan" style="margin-left:5px;">${validImgCount} รูป</span>
                  <span style="font-weight:500;margin-left:4px;">(แสดงเป็นสไลด์ซ้าย→ขวา ลากการ์ดหรือกด ← → เพื่อสลับลำดับได้)</span>
                </label>
                <div style="display:flex;gap:6px;flex-wrap:wrap;">
                  <button type="button" class="btn btn-sm faq-img-add-url" data-idx="${idx}">➕ เพิ่มช่องลิงก์รูป</button>
                  <label class="btn btn-sm btn-cyan" style="white-space:nowrap;cursor:pointer;">
                    📤 อัปโหลดรูป (หลายรูปได้)
                    <input type="file" accept="image/*" multiple class="faq-img-upload" data-idx="${idx}" hidden />
                  </label>
                </div>
              </div>
              <div class="step-gallery-list" data-faq-idx="${idx}">
                ${faqGalleryHtml}
              </div>
            </div>
          </div>
        </div>
      `;
    })
    .join("");

  faqWrap.querySelectorAll(".faq-tag-cb").forEach((el) =>
    el.addEventListener("change", (e) => {
      const idx = Number(e.target.dataset.idx);
      const tagId = e.target.value;
      const item = faqs[idx];
      if (!Array.isArray(item.tags)) item.tags = [];
      if (e.target.checked) {
        if (!item.tags.includes(tagId)) item.tags.push(tagId);
      } else {
        item.tags = item.tags.filter((id) => id !== tagId);
      }
      renderTipTagsEditor();
      renderFaqsEditor();
    })
  );
  faqWrap.querySelectorAll(".faq-hidden").forEach((el) =>
    el.addEventListener("change", (e) => {
      faqs[Number(e.target.dataset.idx)].hidden = e.target.checked;
      renderFaqsEditor();
    })
  );
  faqWrap.querySelectorAll(".faq-q").forEach((el) =>
    el.addEventListener("input", (e) => {
      faqs[Number(e.target.dataset.idx)].question = e.target.value;
    })
  );
  faqWrap.querySelectorAll(".faq-q-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      faqs[Number(e.target.dataset.idx)].questionEn = e.target.value;
    })
  );
  faqWrap.querySelectorAll(".faq-a").forEach((el) =>
    el.addEventListener("input", (e) => {
      faqs[Number(e.target.dataset.idx)].answer = e.target.value;
    })
  );
  faqWrap.querySelectorAll(".faq-a-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      faqs[Number(e.target.dataset.idx)].answerEn = e.target.value;
    })
  );
  faqWrap.querySelectorAll(".faq-img-add-url").forEach((el) =>
    el.addEventListener("click", () => {
      const idx = Number(el.dataset.idx);
      const imgs = getStepImagesRaw(faqs[idx]);
      imgs.push("");
      renderFaqsEditor();
      const targetInput = faqWrap.querySelector(
        `.faq-img-url[data-faq-idx="${idx}"][data-img-idx="${imgs.length - 1}"]`
      );
      if (targetInput) targetInput.focus();
    })
  );
  faqWrap.querySelectorAll(".faq-img-url").forEach((el) =>
    el.addEventListener("input", (e) => {
      const faqIdx = Number(e.target.dataset.faqIdx);
      const imgIdx = Number(e.target.dataset.imgIdx);
      const imgs = getStepImagesRaw(faqs[faqIdx]);
      imgs[imgIdx] = e.target.value;
      syncStepPrimaryImage(faqs[faqIdx]);

      const card = e.target.closest(".faq-gallery-item");
      const thumbWrap = card?.querySelector(".step-gallery-thumb-wrap");
      if (thumbWrap) {
        const val = e.target.value.trim();
        const existingThumb = thumbWrap.querySelector(".step-gallery-thumb");
        if (val) {
          if (existingThumb && existingThumb.tagName === "IMG") {
            existingThumb.src = val;
          } else if (existingThumb) {
            const img = document.createElement("img");
            img.className = "step-gallery-thumb";
            img.src = val;
            img.alt = `รูปที่ ${imgIdx + 1}`;
            existingThumb.replaceWith(img);
          }
        } else if (existingThumb && existingThumb.tagName === "IMG") {
          const ph = document.createElement("div");
          ph.className = "step-gallery-thumb step-gallery-thumb-placeholder";
          ph.textContent = "🖼";
          existingThumb.replaceWith(ph);
        }
      }
    })
  );
  faqWrap.querySelectorAll(".faq-img-prev").forEach((el) =>
    el.addEventListener("click", () => {
      const faqIdx = Number(el.dataset.faqIdx);
      const imgIdx = Number(el.dataset.imgIdx);
      const imgs = getStepImagesRaw(faqs[faqIdx]);
      if (imgIdx > 0) {
        [imgs[imgIdx - 1], imgs[imgIdx]] = [imgs[imgIdx], imgs[imgIdx - 1]];
        syncStepPrimaryImage(faqs[faqIdx]);
        renderFaqsEditor();
      }
    })
  );
  faqWrap.querySelectorAll(".faq-img-next").forEach((el) =>
    el.addEventListener("click", () => {
      const faqIdx = Number(el.dataset.faqIdx);
      const imgIdx = Number(el.dataset.imgIdx);
      const imgs = getStepImagesRaw(faqs[faqIdx]);
      if (imgIdx < imgs.length - 1) {
        [imgs[imgIdx + 1], imgs[imgIdx]] = [imgs[imgIdx], imgs[imgIdx + 1]];
        syncStepPrimaryImage(faqs[faqIdx]);
        renderFaqsEditor();
      }
    })
  );
  faqWrap.querySelectorAll(".faq-img-del").forEach((el) =>
    el.addEventListener("click", () => {
      const faqIdx = Number(el.dataset.faqIdx);
      const imgIdx = Number(el.dataset.imgIdx);
      const imgs = getStepImagesRaw(faqs[faqIdx]);
      imgs.splice(imgIdx, 1);
      syncStepPrimaryImage(faqs[faqIdx]);
      renderFaqsEditor();
    })
  );

  // Drag & Drop Reorder for Tips Images
  let faqDragState = null;
  faqWrap.querySelectorAll(".faq-gallery-item").forEach((item) => {
    item.addEventListener("dragstart", (e) => {
      if (e.target && e.target.tagName === "INPUT") {
        e.preventDefault();
        return;
      }
      faqDragState = {
        faqIdx: Number(item.dataset.faqIdx),
        imgIdx: Number(item.dataset.imgIdx)
      };
      item.classList.add("is-dragging");
      e.dataTransfer.effectAllowed = "move";
      try {
        e.dataTransfer.setData("text/plain", `${faqDragState.faqIdx}:${faqDragState.imgIdx}`);
      } catch (_) {}
    });
    item.addEventListener("dragend", () => {
      item.classList.remove("is-dragging");
      faqWrap.querySelectorAll(".faq-gallery-item.drag-over").forEach((x) => x.classList.remove("drag-over"));
      faqDragState = null;
    });
    item.addEventListener("dragover", (e) => {
      if (!faqDragState) return;
      if (Number(item.dataset.faqIdx) !== faqDragState.faqIdx) return;
      e.preventDefault();
      e.dataTransfer.dropEffect = "move";
      item.classList.add("drag-over");
    });
    item.addEventListener("dragleave", () => {
      item.classList.remove("drag-over");
    });
    item.addEventListener("drop", (e) => {
      item.classList.remove("drag-over");
      if (!faqDragState) return;
      const targetFaqIdx = Number(item.dataset.faqIdx);
      const targetImgIdx = Number(item.dataset.imgIdx);
      if (targetFaqIdx !== faqDragState.faqIdx || targetImgIdx === faqDragState.imgIdx) return;
      e.preventDefault();
      const imgs = getStepImagesRaw(faqs[targetFaqIdx]);
      const [moved] = imgs.splice(faqDragState.imgIdx, 1);
      imgs.splice(targetImgIdx, 0, moved);
      syncStepPrimaryImage(faqs[targetFaqIdx]);
      faqDragState = null;
      renderFaqsEditor();
    });
  });

  async function uploadFaqImageFiles(idx, fileList) {
    const files = Array.from(fileList || []).filter((f) => f && f.type.startsWith("image/"));
    if (files.length === 0) return;
    const imgs = getStepImagesRaw(faqs[idx]);
    let uploadedCount = 0;
    for (let i = 0; i < files.length; i++) {
      try {
        showToast(`กำลังอัปโหลดรูป Tips (${i + 1}/${files.length})...`);
        const out = await uploadFileWithProgress(files[i], "images");
        imgs.push(out.url);
        uploadedCount++;
      } catch (err) {
        showToast(`อัปโหลดรูปที่ ${i + 1} ไม่สำเร็จ: ${err.message}`, 4500);
      }
    }
    if (uploadedCount > 0) {
      syncStepPrimaryImage(faqs[idx]);
      renderFaqsEditor();
      showToast(`อัปโหลดรูป Tips สำเร็จ ${uploadedCount} รูป — กด "💾 บันทึกการเปลี่ยนแปลง" เพื่อเผยแพร่`);
    }
  }

  faqWrap.querySelectorAll(".faq-img-upload").forEach((el) =>
    el.addEventListener("change", async (e) => {
      const idx = Number(e.target.dataset.idx);
      await uploadFaqImageFiles(idx, e.target.files);
      e.target.value = "";
    })
  );

  faqWrap.querySelectorAll(".faq-gallery-box").forEach((box) => {
    box.addEventListener("dragover", (e) => {
      if (e.dataTransfer?.types?.includes("Files")) {
        e.preventDefault();
        box.classList.add("file-drag-over");
      }
    });
    box.addEventListener("dragleave", () => {
      box.classList.remove("file-drag-over");
    });
    box.addEventListener("drop", async (e) => {
      box.classList.remove("file-drag-over");
      if (e.dataTransfer?.files?.length) {
        e.preventDefault();
        const idx = Number(box.dataset.faqIdx);
        await uploadFaqImageFiles(idx, e.dataTransfer.files);
      }
    });
  });
  faqWrap.querySelectorAll(".faq-up").forEach((el) =>
    el.addEventListener("click", () => {
      const vis = Number(el.dataset.vis);
      if (vis > 0) {
        const i = filteredEntries[vis].idx;
        const prevIdx = filteredEntries[vis - 1].idx;
        [faqs[prevIdx], faqs[i]] = [faqs[i], faqs[prevIdx]];
        renderFaqsEditor();
      }
    })
  );
  faqWrap.querySelectorAll(".faq-down").forEach((el) =>
    el.addEventListener("click", () => {
      const vis = Number(el.dataset.vis);
      if (vis < filteredEntries.length - 1) {
        const i = filteredEntries[vis].idx;
        const nextIdx = filteredEntries[vis + 1].idx;
        [faqs[nextIdx], faqs[i]] = [faqs[i], faqs[nextIdx]];
        renderFaqsEditor();
      }
    })
  );
  faqWrap.querySelectorAll(".faq-del").forEach((el) =>
    el.addEventListener("click", () => {
      faqs.splice(Number(el.dataset.idx), 1);
      renderTipTagsEditor();
      renderFaqsEditor();
    })
  );
}

function syncGoodiesCatFilterOptions() {
  const select = document.getElementById("goodiesFilterCat");
  if (!select) return;
  const goodies = ensureGoodiesData();
  const cats = goodies.categories;
  const items = goodies.items;
  const prevVal = select.value || "all";

  const uncatCount = items.filter((it) => !it.category || !cats.some((c) => c.id === it.category)).length;
  select.innerHTML = [
    `<option value="all">⚡ ทุกหมวดหมู่ (${items.length})</option>`,
    ...cats.map((c) => {
      const cnt = items.filter((it) => it.category === c.id).length;
      return `<option value="${escapeHtml(c.id)}">${escapeHtml(c.icon || "⚡")} ${escapeHtml(c.name || c.id)} (${cnt})</option>`;
    }),
    `<option value="__uncat__">📌 ยังไม่ระบุหมวด (${uncatCount})</option>`
  ].join("");

  if ([...select.options].some((o) => o.value === prevVal)) {
    select.value = prevVal;
  } else {
    select.value = "all";
  }
}

function renderGoodiesCategoriesEditor() {
  const wrap = document.getElementById("goodiesCatsEditorList");
  if (!wrap) return;
  const goodies = ensureGoodiesData();
  const cats = goodies.categories;
  const items = goodies.items;

  syncGoodiesCatFilterOptions();

  if (cats.length === 0) {
    wrap.innerHTML = `<div style="font-size:11.5px;color:var(--muted);">ยังไม่มีหมวดหมู่ กดปุ่ม "➕ เพิ่มหมวดหมู่" ได้เลย</div>`;
    return;
  }

  wrap.innerHTML = cats
    .map((c, idx) => {
      const usedCount = items.filter((it) => it.category === c.id).length;
      return `
        <div class="tip-tag-editor-row" style="flex-wrap:wrap;">
          <input class="input tip-tag-icon goodie-cat-icon" data-idx="${idx}" value="${escapeHtml(c.icon || "⚡")}" placeholder="⚡" title="ไอคอน Emoji" />
          <input class="input tip-tag-name goodie-cat-name" data-idx="${idx}" value="${escapeHtml(c.name || "")}" placeholder="ชื่อหมวดหมู่ เช่น ดูหนัง / ฟังเพลง" />
          <span class="badge cyan" style="white-space:nowrap;">${usedCount} แอป</span>
          <div style="display:flex;gap:4px;flex-shrink:0;">
            <button type="button" class="btn btn-sm goodie-cat-up" data-idx="${idx}" ${idx === 0 ? "disabled" : ""}>↑</button>
            <button type="button" class="btn btn-sm goodie-cat-down" data-idx="${idx}" ${idx === cats.length - 1 ? "disabled" : ""}>↓</button>
            <button type="button" class="btn btn-sm btn-danger goodie-cat-del" data-idx="${idx}">ลบ</button>
          </div>
          <div style="width:100%;">${enBoxHtml("goodie-cat-name-en", `data-idx="${idx}"`, c.nameEn, "Category name in English...")}</div>
        </div>
      `;
    })
    .join("");

  wrap.querySelectorAll(".goodie-cat-icon").forEach((el) => {
    el.addEventListener("input", (e) => {
      cats[Number(e.target.dataset.idx)].icon = e.target.value;
    });
    el.addEventListener("change", () => {
      syncGoodiesCatFilterOptions();
      renderGoodiesEditor();
    });
  });

  wrap.querySelectorAll(".goodie-cat-name").forEach((el) => {
    el.addEventListener("input", (e) => {
      cats[Number(e.target.dataset.idx)].name = e.target.value;
    });
    el.addEventListener("change", () => {
      syncGoodiesCatFilterOptions();
      renderGoodiesEditor();
    });
  });

  wrap.querySelectorAll(".goodie-cat-name-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      cats[Number(e.target.dataset.idx)].nameEn = e.target.value;
    })
  );

  wrap.querySelectorAll(".goodie-cat-up").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      if (i > 0) {
        [cats[i - 1], cats[i]] = [cats[i], cats[i - 1]];
        renderGoodiesCategoriesEditor();
        renderGoodiesEditor();
      }
    })
  );

  wrap.querySelectorAll(".goodie-cat-down").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      if (i < cats.length - 1) {
        [cats[i + 1], cats[i]] = [cats[i], cats[i + 1]];
        renderGoodiesCategoriesEditor();
        renderGoodiesEditor();
      }
    })
  );

  wrap.querySelectorAll(".goodie-cat-del").forEach((el) =>
    el.addEventListener("click", () => {
      const i = Number(el.dataset.idx);
      const removed = cats[i];
      if (!removed) return;
      cats.splice(i, 1);
      items.forEach((it) => {
        if (it.category === removed.id) it.category = "";
      });
      renderGoodiesCategoriesEditor();
      renderGoodiesEditor();
    })
  );
}

function renderGoodiesEditor() {
  const wrap = document.getElementById("goodiesEditorList");
  if (!wrap) return;
  const filterSelect = document.getElementById("goodiesFilterCat");
  const countEl = document.getElementById("goodiesFilterCount");
  const goodies = ensureGoodiesData();
  const cats = goodies.categories;
  const items = goodies.items;

  syncGoodiesCatFilterOptions();
  const filterVal = filterSelect ? filterSelect.value : "all";

  const filteredEntries = items
    .map((item, idx) => ({ item, idx }))
    .filter(({ item }) => {
      if (filterVal === "all") return true;
      if (filterVal === "__uncat__") return !item.category || !cats.some((c) => c.id === item.category);
      return item.category === filterVal;
    });

  if (countEl) {
    countEl.textContent = `แสดง ${filteredEntries.length} จากทั้งหมด ${items.length} รายการ`;
  }

  if (items.length === 0) {
    wrap.innerHTML = `<div style="font-size:11.5px;color:var(--muted);">ยังไม่มีรายการในหน้า ของดีบอกต่อ⚡ กดปุ่ม "➕ เพิ่มแอป / ของดี" ด้านบนได้เลย</div>`;
    return;
  }

  if (filteredEntries.length === 0) {
    wrap.innerHTML = `<div style="font-size:11.5px;color:var(--muted);">ยังไม่มีรายการในหมวดหมู่ที่เลือก กดปุ่ม "➕ เพิ่มแอป / ของดี" เพื่อเพิ่มได้เลย</div>`;
    return;
  }

  wrap.innerHTML = filteredEntries
    .map(({ item, idx }, visPos) => {
      const imgs = getGoodieImagesRaw(item);
      const links = getGoodieLinksRaw(item);
      const catOptions = [
        `<option value="">— ไม่ระบุหมวดหมู่ —</option>`,
        ...cats.map(
          (c) =>
            `<option value="${escapeHtml(c.id)}" ${item.category === c.id ? "selected" : ""}>${escapeHtml(c.icon || "⚡")} ${escapeHtml(c.name || c.id)}</option>`
        )
      ].join("");

      const galleryHtml =
        imgs.length === 0
          ? `<div class="step-gallery-empty">ยังไม่มีรูปภาพประกอบ — กดปุ่ม "📤 อัปโหลดรูป" หรือ "➕ เพิ่มช่องลิงก์รูป" ได้เลย</div>`
          : imgs
              .map((url, imgIdx) => {
                const trimmed = String(url || "").trim();
                const thumbHtml = trimmed
                  ? `<img class="step-gallery-thumb" src="${escapeHtml(trimmed)}" alt="รูปที่ ${imgIdx + 1}" />`
                  : `<div class="step-gallery-thumb-empty">ไม่มีรูป</div>`;
                return `
                  <div class="step-gallery-item">
                    <div class="step-gallery-thumb-wrap">
                      <span class="step-gallery-order ${imgIdx === 0 ? "is-first" : ""}">#${imgIdx + 1}</span>
                      ${thumbHtml}
                    </div>
                    <div class="step-gallery-item-body">
                      <div class="step-gallery-item-top">
                        <span class="step-gallery-drag-hint">${imgIdx === 0 ? "⭐ รูปปก" : `รูปที่ ${imgIdx + 1}`}</span>
                        <div class="step-gallery-actions">
                          <button type="button" class="btn btn-sm goodie-img-left" data-idx="${idx}" data-img-idx="${imgIdx}" ${imgIdx === 0 ? "disabled" : ""}>←</button>
                          <button type="button" class="btn btn-sm goodie-img-right" data-idx="${idx}" data-img-idx="${imgIdx}" ${imgIdx === imgs.length - 1 ? "disabled" : ""}>→</button>
                          <button type="button" class="btn btn-sm btn-danger goodie-img-del" data-idx="${idx}" data-img-idx="${imgIdx}">✕</button>
                        </div>
                      </div>
                      <input class="input goodie-img-url" data-idx="${idx}" data-img-idx="${imgIdx}" value="${escapeHtml(url)}" placeholder="./assets/app.png หรือ https://..." />
                    </div>
                  </div>
                `;
              })
              .join("");

      const linksHtml =
        links.length === 0
          ? `<div style="font-size:11px;color:var(--muted);">ยังไม่มีปุ่มลิงก์ กด "➕ เพิ่มปุ่มลิงก์" เพื่อให้ผู้ใช้กดไปดาวน์โหลดหรือดูเว็บต่อได้</div>`
          : links
              .map(
                (l, lIdx) => `
                  <div class="goodie-link-row">
                    <input class="input goodie-link-label" data-idx="${idx}" data-link-idx="${lIdx}" value="${escapeHtml(l.label || "")}" placeholder="ชื่อปุ่ม เช่น ⬇️ ดาวน์โหลดแอป" />
                    ${enBoxHtml("goodie-link-label-en", `data-idx="${idx}" data-link-idx="${lIdx}"`, l.labelEn, "Button label in English...")}
                    <input class="input goodie-link-url" data-idx="${idx}" data-link-idx="${lIdx}" value="${escapeHtml(l.url || "")}" placeholder="https://..." />
                    <select class="select goodie-link-style" data-idx="${idx}" data-link-idx="${lIdx}" style="width:auto;">
                      <option value="primary" ${l.style !== "secondary" ? "selected" : ""}>ปุ่มเด่น</option>
                      <option value="secondary" ${l.style === "secondary" ? "selected" : ""}>ปุ่มรอง</option>
                    </select>
                    <button type="button" class="btn btn-sm btn-danger goodie-link-del" data-idx="${idx}" data-link-idx="${lIdx}">ลบ</button>
                  </div>
                `
              )
              .join("");

      return `
        <div class="glass-card" style="padding:14px;${item.hidden ? "opacity:0.78;border-color:rgba(245,158,11,0.35);" : item.featured ? "border-color:rgba(245,158,11,0.42);" : ""}">
          <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:10px;gap:6px;flex-wrap:wrap;">
            <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
              <strong>ของดี #${idx + 1}</strong>
              ${item.featured ? `<span class="badge amber">⭐ แนะนำ</span>` : ""}
              ${item.hidden ? `<span class="badge amber">🙈 ซ่อนอยู่</span>` : ""}
            </div>
            <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;">
              <label style="display:inline-flex;align-items:center;gap:4px;font-size:11px;cursor:pointer;">
                <input type="checkbox" class="goodie-featured" data-idx="${idx}" ${item.featured ? "checked" : ""} /> ⭐ ปักหมุดแนะนำ
              </label>
              <label style="display:inline-flex;align-items:center;gap:4px;font-size:11px;cursor:pointer;">
                <input type="checkbox" class="goodie-hidden" data-idx="${idx}" ${item.hidden ? "checked" : ""} /> 🙈 ซ่อนข้อนี้
              </label>
              <button type="button" class="btn btn-sm goodie-up" data-vis="${visPos}" ${visPos === 0 ? "disabled" : ""}>↑</button>
              <button type="button" class="btn btn-sm goodie-down" data-vis="${visPos}" ${visPos === filteredEntries.length - 1 ? "disabled" : ""}>↓</button>
              <button type="button" class="btn btn-sm btn-danger goodie-del" data-idx="${idx}">ลบ</button>
            </div>
          </div>

          <div class="form-grid">
            <div class="form-row-3">
              <div class="field">
                <label>ชื่อแอป / ชื่อรายการ</label>
                <input class="input goodie-name-in" data-idx="${idx}" value="${escapeHtml(item.name || "")}" placeholder="เช่น SmartTube / Google Maps..." />
              </div>
              <div class="field">
                <label>หมวดหมู่</label>
                <select class="select goodie-cat-in" data-idx="${idx}">${catOptions}</select>
              </div>
              <div class="field">
                <label>ป้ายกำกับสั้นๆ (Badge)</label>
                <input class="input goodie-badge-in" data-idx="${idx}" value="${escapeHtml(item.badge || "")}" placeholder="เช่น ฟรี • ไม่มีโฆษณา" />
                ${enBoxHtml("goodie-badge-en", `data-idx="${idx}"`, item.badgeEn, "Badge in English...")}
              </div>
            </div>

            <div class="field">
              <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;margin-bottom:4px;">
                <label style="margin:0;">🎨 โลโก้แอป (App Logo • ใส่ URL หรืออัปโหลดรูป)</label>
                <label style="display:inline-flex;align-items:center;gap:4px;font-size:11px;cursor:pointer;color:var(--muted);">
                  <input type="checkbox" class="goodie-hide-logo" data-idx="${idx}" ${item.hideLogo ? "checked" : ""} /> 🙈 ซ่อนส่วนโลโก้
                </label>
              </div>
              <div style="display:flex;gap:6px;align-items:center;${item.hideLogo ? "opacity:0.55;" : ""}">
                ${item.logoUrl ? `<img src="${escapeHtml(item.logoUrl)}" alt="logo" style="height:40px;width:40px;object-fit:cover;border-radius:10px;border:1px solid var(--border);flex-shrink:0;" />` : ""}
                <input class="input goodie-logo-url" data-idx="${idx}" value="${escapeHtml(item.logoUrl || "")}" placeholder="./assets/app-logo.png หรือ https://..." />
                <label class="btn btn-sm btn-cyan" style="white-space:nowrap;cursor:pointer;">
                  📤 อัปโหลดโลโก้
                  <input type="file" accept="image/*" class="goodie-logo-upload" data-idx="${idx}" hidden />
                </label>
              </div>
            </div>

            <div class="field">
              <label>คำโปรยสั้นๆ (แสดงใต้ชื่อแอป)</label>
              <input class="input goodie-tagline-in" data-idx="${idx}" value="${escapeHtml(item.tagline || "")}" placeholder="เช่น ดูคลิป 4K ลื่นๆ ไม่มีโฆษณาคั่นบนจอรถ" />
              ${enBoxHtml("goodie-tagline-en", `data-idx="${idx}"`, item.taglineEn, "Short tagline in English...")}
            </div>

            <div class="form-row-2">
              <div class="field">
                <label>คำอธิบายรายละเอียด</label>
                <textarea class="textarea goodie-desc-in" data-idx="${idx}" placeholder="เล่าให้เพื่อนๆ ฟังว่าแอปนี้ดีอย่างไร ใช้ทำอะไรได้บ้าง...">${escapeHtml(item.description || "")}</textarea>
                ${enBoxHtml("goodie-desc-en", `data-idx="${idx}"`, item.descriptionEn, "Detailed description in English...", true)}
              </div>
              <div class="field">
                <label>จุดเด่นเป็นข้อๆ (พิมพ์แยกบรรทัดละ 1 ข้อ • ไม่ใส่ก็ได้)</label>
                <textarea class="textarea goodie-hl-in" data-idx="${idx}" placeholder="ใช้งานฟรี 100%\nรองรับหน้าจอแนวตั้ง/แนวนอน\nโหลดตรงจากเว็บหลักปลอดภัย">${escapeHtml(item.highlights || "")}</textarea>
                ${enBoxHtml("goodie-hl-en", `data-idx="${idx}"`, item.highlightsEn, "Highlights (one per line) in English...", true)}
              </div>
            </div>

            <div class="form-row-2">
              <div class="field">
                <label>🙏 Credit / แหล่งที่มา (ชื่อผู้พัฒนา หรือที่มา • ไม่ใส่ก็ได้)</label>
                <input class="input goodie-credit-name" data-idx="${idx}" value="${escapeHtml(item.creditName || "")}" placeholder="เช่น ชื่อผู้พัฒนา / ช่อง YouTube / กลุ่ม Jaecoo..." />
                ${enBoxHtml("goodie-credit-name-en", `data-idx="${idx}"`, item.creditNameEn, "Credit name in English...")}
              </div>
              <div class="field">
                <label>🔗 ลิงก์ Credit / แหล่งที่มา (ไม่ใส่ก็ได้)</label>
                <input class="input goodie-credit-url" data-idx="${idx}" value="${escapeHtml(item.creditUrl || "")}" placeholder="https://github.com/... หรือลิงก์เพจต้นทาง" />
              </div>
            </div>

            <!-- Images Gallery -->
            <div class="step-gallery-box">
              <div class="step-gallery-head">
                <label style="margin:0;">🖼️ รูปภาพประกอบ (${imgs.length} รูป • ใส่หลายรูปจะแสดงแบบสไลด์ได้)</label>
                <div style="display:flex;gap:6px;flex-wrap:wrap;">
                  <label class="btn btn-sm btn-cyan" style="white-space:nowrap;cursor:pointer;">
                    📤 อัปโหลดรูป
                    <input type="file" accept="image/*" multiple class="goodie-img-upload" data-idx="${idx}" hidden />
                  </label>
                  <button type="button" class="btn btn-sm goodie-img-add" data-idx="${idx}">➕ เพิ่มช่องลิงก์รูป</button>
                </div>
              </div>
              <div class="step-gallery-list">${galleryHtml}</div>
            </div>

            <!-- External Links -->
            <div class="step-gallery-box">
              <div class="step-gallery-head">
                <label style="margin:0;">🔗 ปุ่มลิงก์ไปเว็บดาวน์โหลด / เว็บไซต์ภายนอก (${links.length} ปุ่ม)</label>
                <button type="button" class="btn btn-sm btn-primary goodie-link-add" data-idx="${idx}">➕ เพิ่มปุ่มลิงก์</button>
              </div>
              <div class="form-grid">${linksHtml}</div>
            </div>
          </div>
        </div>
      `;
    })
    .join("");

  // Bind inputs & actions
  wrap.querySelectorAll(".goodie-featured").forEach((el) =>
    el.addEventListener("change", (e) => {
      items[Number(e.target.dataset.idx)].featured = e.target.checked;
      renderGoodiesEditor();
    })
  );
  wrap.querySelectorAll(".goodie-hidden").forEach((el) =>
    el.addEventListener("change", (e) => {
      items[Number(e.target.dataset.idx)].hidden = e.target.checked;
      renderGoodiesEditor();
    })
  );
  wrap.querySelectorAll(".goodie-name-in").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].name = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-cat-in").forEach((el) =>
    el.addEventListener("change", (e) => {
      items[Number(e.target.dataset.idx)].category = e.target.value;
      renderGoodiesCategoriesEditor();
      renderGoodiesEditor();
    })
  );
  wrap.querySelectorAll(".goodie-badge-in").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].badge = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-badge-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].badgeEn = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-hide-logo").forEach((el) =>
    el.addEventListener("change", (e) => {
      items[Number(e.target.dataset.idx)].hideLogo = e.target.checked;
      renderGoodiesEditor();
    })
  );
  wrap.querySelectorAll(".goodie-logo-url").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].logoUrl = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-logo-upload").forEach((el) =>
    el.addEventListener("change", async (e) => {
      const f = e.target.files?.[0];
      const idx = Number(e.target.dataset.idx);
      if (!f) return;
      try {
        showToast("กำลังอัปโหลดโลโก้แอป...");
        const out = await uploadFileWithProgress(f, "images");
        items[idx].logoUrl = out.url;
        items[idx].hideLogo = false;
        renderGoodiesEditor();
        showToast("อัปโหลดโลโก้แอปสำเร็จ กดบันทึกเพื่อเผยแพร่");
      } catch (err) {
        showToast(`อัปโหลดโลโก้ไม่สำเร็จ: ${err.message}`, 4500);
      }
    })
  );
  wrap.querySelectorAll(".goodie-tagline-in").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].tagline = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-tagline-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].taglineEn = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-desc-in").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].description = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-desc-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].descriptionEn = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-hl-in").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].highlights = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-hl-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].highlightsEn = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-credit-name").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].creditName = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-credit-name-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].creditNameEn = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-credit-url").forEach((el) =>
    el.addEventListener("input", (e) => {
      items[Number(e.target.dataset.idx)].creditUrl = e.target.value;
    })
  );

  // Images bindings
  wrap.querySelectorAll(".goodie-img-add").forEach((el) =>
    el.addEventListener("click", () => {
      const item = items[Number(el.dataset.idx)];
      getGoodieImagesRaw(item).push("");
      renderGoodiesEditor();
    })
  );
  wrap.querySelectorAll(".goodie-img-url").forEach((el) =>
    el.addEventListener("input", (e) => {
      const item = items[Number(e.target.dataset.idx)];
      const imgIdx = Number(e.target.dataset.imgIdx);
      const imgs = getGoodieImagesRaw(item);
      imgs[imgIdx] = e.target.value;
      item.imageUrl = imgs.map((u) => String(u || "").trim()).find(Boolean) || "";
    })
  );
  wrap.querySelectorAll(".goodie-img-left").forEach((el) =>
    el.addEventListener("click", () => {
      const item = items[Number(el.dataset.idx)];
      const i = Number(el.dataset.imgIdx);
      const imgs = getGoodieImagesRaw(item);
      if (i > 0) {
        [imgs[i - 1], imgs[i]] = [imgs[i], imgs[i - 1]];
        item.imageUrl = imgs.map((u) => String(u || "").trim()).find(Boolean) || "";
        renderGoodiesEditor();
      }
    })
  );
  wrap.querySelectorAll(".goodie-img-right").forEach((el) =>
    el.addEventListener("click", () => {
      const item = items[Number(el.dataset.idx)];
      const i = Number(el.dataset.imgIdx);
      const imgs = getGoodieImagesRaw(item);
      if (i < imgs.length - 1) {
        [imgs[i + 1], imgs[i]] = [imgs[i], imgs[i + 1]];
        item.imageUrl = imgs.map((u) => String(u || "").trim()).find(Boolean) || "";
        renderGoodiesEditor();
      }
    })
  );
  wrap.querySelectorAll(".goodie-img-del").forEach((el) =>
    el.addEventListener("click", () => {
      const item = items[Number(el.dataset.idx)];
      const i = Number(el.dataset.imgIdx);
      const imgs = getGoodieImagesRaw(item);
      imgs.splice(i, 1);
      item.imageUrl = imgs.map((u) => String(u || "").trim()).find(Boolean) || "";
      renderGoodiesEditor();
    })
  );
  wrap.querySelectorAll(".goodie-img-upload").forEach((el) =>
    el.addEventListener("change", async (e) => {
      const files = Array.from(e.target.files || []);
      const idx = Number(e.target.dataset.idx);
      if (!files.length) return;
      const item = items[idx];
      const imgs = getGoodieImagesRaw(item);
      try {
        for (let fi = 0; fi < files.length; fi++) {
          showToast(`กำลังอัปโหลดรูปของดี (${fi + 1}/${files.length})...`);
          const out = await uploadFileWithProgress(files[fi], "images");
          imgs.push(out.url);
        }
        item.imageUrl = imgs.map((u) => String(u || "").trim()).find(Boolean) || "";
        renderGoodiesEditor();
        showToast("อัปโหลดรูปสำเร็จ กดบันทึกเพื่อเผยแพร่");
      } catch (err) {
        showToast(`อัปโหลดไม่สำเร็จ: ${err.message}`, 4500);
      }
    })
  );

  // Links bindings
  wrap.querySelectorAll(".goodie-link-add").forEach((el) =>
    el.addEventListener("click", () => {
      const item = items[Number(el.dataset.idx)];
      getGoodieLinksRaw(item).push({ label: "🔗 เปิดเว็บไซต์ / ดาวน์โหลด", url: "", style: "primary" });
      renderGoodiesEditor();
    })
  );
  wrap.querySelectorAll(".goodie-link-label").forEach((el) =>
    el.addEventListener("input", (e) => {
      const item = items[Number(e.target.dataset.idx)];
      getGoodieLinksRaw(item)[Number(e.target.dataset.linkIdx)].label = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-link-label-en").forEach((el) =>
    el.addEventListener("input", (e) => {
      const item = items[Number(e.target.dataset.idx)];
      getGoodieLinksRaw(item)[Number(e.target.dataset.linkIdx)].labelEn = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-link-url").forEach((el) =>
    el.addEventListener("input", (e) => {
      const item = items[Number(e.target.dataset.idx)];
      getGoodieLinksRaw(item)[Number(e.target.dataset.linkIdx)].url = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-link-style").forEach((el) =>
    el.addEventListener("change", (e) => {
      const item = items[Number(e.target.dataset.idx)];
      getGoodieLinksRaw(item)[Number(e.target.dataset.linkIdx)].style = e.target.value;
    })
  );
  wrap.querySelectorAll(".goodie-link-del").forEach((el) =>
    el.addEventListener("click", () => {
      const item = items[Number(el.dataset.idx)];
      getGoodieLinksRaw(item).splice(Number(el.dataset.linkIdx), 1);
      renderGoodiesEditor();
    })
  );

  // Reorder & delete item
  wrap.querySelectorAll(".goodie-up").forEach((el) =>
    el.addEventListener("click", () => {
      const vis = Number(el.dataset.vis);
      if (vis > 0) {
        const i = filteredEntries[vis].idx;
        const prevIdx = filteredEntries[vis - 1].idx;
        [items[prevIdx], items[i]] = [items[i], items[prevIdx]];
        renderGoodiesEditor();
      }
    })
  );
  wrap.querySelectorAll(".goodie-down").forEach((el) =>
    el.addEventListener("click", () => {
      const vis = Number(el.dataset.vis);
      if (vis < filteredEntries.length - 1) {
        const i = filteredEntries[vis].idx;
        const nextIdx = filteredEntries[vis + 1].idx;
        [items[nextIdx], items[i]] = [items[i], items[nextIdx]];
        renderGoodiesEditor();
      }
    })
  );
  wrap.querySelectorAll(".goodie-del").forEach((el) =>
    el.addEventListener("click", () => {
      items.splice(Number(el.dataset.idx), 1);
      renderGoodiesCategoriesEditor();
      renderGoodiesEditor();
    })
  );
}

function resetReleaseForm() {
  editingReleaseId = null;
  pendingFile = null;
  selectedExternalSize = 0;
  document.getElementById("releaseFormTitle").textContent = "➕ เพิ่มไฟล์เวอร์ชันใหม่";
  document.getElementById("cancelEditReleaseBtn").style.display = "none";
  document.getElementById("addReleaseBtn").textContent = "🚀 บันทึกและเพิ่มเวอร์ชันนี้";
  document.getElementById("relVersion").value = "";
  document.getElementById("relLabel").value = "";
  document.getElementById("relReq").value = "";
  document.getElementById("relChangelog").value = "";
  ["relLabelEn", "relReqEn", "relChangelogEn"].forEach((id) => {
    const el = document.getElementById(id);
    if (el) el.value = "";
  });
  document.getElementById("relExternalUrl").value = "";
  document.getElementById("selectedFileInfo").textContent =
    "ระบบจะอัปโหลดขึ้น Storage (ถ้าใช้ R2/Local) หรือใช้ปุ่มดึงจาก GitHub Releases ด้านล่าง";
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
            <div style="font-weight:700;">${escapeHtml(item.label || item.fileName)} <span class="badge cyan">v${escapeHtml(item.version)}</span> ${availText}</div>
            <div style="font-size:10.5px;color:var(--muted);">${escapeHtml(item.fileName)} • ${escapeHtml(item.requirements || "")}</div>
            <div style="font-size:10.5px;color:var(--muted);">${escapeHtml(item.changelog || "")}</div>
          </td>
          <td>${formatBytes(item.sizeBytes, item.available !== false)}<div style="font-size:10px;color:var(--muted);">${formatDateTh(item.uploadedAt)}</div></td>
          <td>
            <div style="display:flex;gap:5px;flex-wrap:wrap;">
              <button type="button" class="btn btn-sm edit-rel-btn" data-id="${escapeHtml(item.id)}">✏️ แก้ไข</button>
              ${
                isActive
                  ? ""
                  : `<button type="button" class="btn btn-sm btn-mint set-active-btn" data-id="${escapeHtml(item.id)}" data-platform="${escapeHtml(item.platform)}">ตั้งเป็นตัวหลัก</button>`
              }
              <a class="btn btn-sm" href="${escapeHtml(item.downloadUrl)}" target="_blank">โหลด</a>
              <button type="button" class="btn btn-sm btn-danger del-rel-btn" data-id="${escapeHtml(item.id)}">ลบ</button>
            </div>
          </td>
        </tr>
      `;
    })
    .join("");

  tbody.querySelectorAll(".edit-rel-btn").forEach((btn) =>
    btn.addEventListener("click", () => {
      const id = btn.dataset.id;
      const item = siteData.releases.items.find((x) => x.id === id);
      if (!item) return;
      editingReleaseId = id;
      selectedExternalSize = item.sizeBytes || 0;
      document.getElementById("releaseFormTitle").textContent = `✏️ แก้ไขรายการ: ${item.fileName}`;
      document.getElementById("cancelEditReleaseBtn").style.display = "inline-flex";
      document.getElementById("addReleaseBtn").textContent = "💾 บันทึกการแก้ไขรายการนี้";
      document.getElementById("relPlatform").value = item.platform;
      document.getElementById("relVersion").value = item.version || "";
      document.getElementById("relLabel").value = item.label || "";
      document.getElementById("relReq").value = item.requirements || "";
      document.getElementById("relChangelog").value = item.changelog || "";
      ensureStaticEnInputs();
      if (document.getElementById("relLabelEn")) document.getElementById("relLabelEn").value = item.labelEn || "";
      if (document.getElementById("relReqEn")) document.getElementById("relReqEn").value = item.requirementsEn || "";
      if (document.getElementById("relChangelogEn")) document.getElementById("relChangelogEn").value = item.changelogEn || "";
      document.getElementById("relExternalUrl").value = item.downloadUrl || "";
      document.getElementById("relSetActiveNow").checked = siteData.releases.active[item.platform] === item.id;
      document.getElementById("panel-releases").scrollIntoView({ behavior: "smooth" });
    })
  );

  tbody.querySelectorAll(".set-active-btn").forEach((btn) =>
    btn.addEventListener("click", async () => {
      const id = btn.dataset.id;
      const platform = btn.dataset.platform;
      siteData.releases.active[platform] = id;
      const chosen = siteData.releases.items.find((x) => x.id === id);
      if (chosen) chosen.available = true;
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
  const toggleEnBtn = document.getElementById("toggleEnModeBtn");
  if (toggleEnBtn) {
    toggleEnBtn.addEventListener("click", () => {
      const active = document.body.classList.toggle("admin-show-en");
      toggleEnBtn.classList.toggle("btn-cyan", active);
      showToast(active ? "เปิดช่องแก้ข้อความ EN ใต้ช่องไทยแล้ว" : "ซ่อนช่องแก้ข้อความ EN แล้ว");
    });
  }

  const autoTrBtn = document.getElementById("autoTranslateAllBtn");
  if (autoTrBtn) {
    autoTrBtn.addEventListener("click", async () => {
      const origText = autoTrBtn.textContent;
      autoTrBtn.disabled = true;
      autoTrBtn.textContent = "⏳ กำลังแปล...";
      try {
        await autoTranslateAllEmptyEn();
      } catch (err) {
        showToast(`แปลอัตโนมัติไม่สำเร็จ: ${err.message}`);
      } finally {
        autoTrBtn.disabled = false;
        autoTrBtn.textContent = origText;
      }
    });
  }

  document.getElementById("saveAllBtn").addEventListener("click", async () => {
    try {
      await saveSiteDataToServer();
    } catch (err) {
      showToast(`เกิดข้อผิดพลาดในการบันทึก: ${err.message}`);
    }
  });

  document.getElementById("addAppFeatureBtn").addEventListener("click", () => {
    if (!Array.isArray(siteData.site.appFeatures)) {
      siteData.site.appFeatures = Array.isArray(siteData.site.features) ? [...siteData.site.features] : [];
    }
    siteData.site.appFeatures.push({
      title: "📱 ฟีเจอร์ App ใหม่",
      description: "คำอธิบายความสามารถของแอป Jaecoo Media บนจอรถ...",
      imageUrl: ""
    });
    renderFeaturesEditor();
  });

  document.getElementById("addInstallerFeatureBtn").addEventListener("click", () => {
    if (!Array.isArray(siteData.site.installerFeatures)) {
      siteData.site.installerFeatures = DEFAULT_INSTALLER_FEATURES.map((x) => ({ ...x }));
    }
    siteData.site.installerFeatures.push({
      title: "💻 ฟีเจอร์ Installer ใหม่",
      description: "คำอธิบายความสามารถของตัวติดตั้ง Jaecoo Studio / Android Installer...",
      imageUrl: ""
    });
    renderFeaturesEditor();
  });

  document.getElementById("addCategoryBtn").addEventListener("click", () => {
    if (!Array.isArray(siteData.howto.categories)) siteData.howto.categories = [];
    const n = siteData.howto.categories.length + 1;
    siteData.howto.categories.push({
      id: `cat_${Date.now()}`,
      title: `${n}. หมวดหมู่ใหม่`,
      icon: "📌",
      description: "คำอธิบายหมวดหมู่...",
      hidden: false,
      prependCategories: [],
      appendCategories: []
    });
    renderHowtoEditor();
  });

  document.getElementById("howtoFilterCat").addEventListener("change", renderHowtoEditor);
  document.getElementById("relFilterPlatform").addEventListener("change", renderReleasesTable);
  document.getElementById("cancelEditReleaseBtn").addEventListener("click", resetReleaseForm);

  document.getElementById("addStepBtn").addEventListener("click", () => {
    const selectedCat = document.getElementById("howtoFilterCat").value;
    const defaultCat = siteData.howto.categories?.[0]?.id || "prepare";
    siteData.howto.steps.push({
      id: `step_${Date.now()}`,
      category: selectedCat !== "all" ? selectedCat : defaultCat,
      title: "ขั้นตอนใหม่",
      body: "ใส่คำอธิบายสำหรับผู้ใช้...",
      callout: "",
      calloutType: "info",
      images: [],
      imageUrl: "",
      videoUrl: "",
      hidden: false
    });
    renderHowtoEditor();
  });

  document.getElementById("addTipTagBtn").addEventListener("click", () => {
    const tags = ensureTipTags();
    tags.push({
      id: `tag_${Date.now()}`,
      icon: "🎯",
      name: `หัวข้อใหม่ ${tags.length + 1}`
    });
    renderTipTagsEditor();
    renderFaqsEditor();
  });

  document.getElementById("faqFilterTag").addEventListener("change", renderFaqsEditor);

  document.getElementById("addFaqBtn").addEventListener("click", () => {
    const selectedTag = document.getElementById("faqFilterTag")?.value || "all";
    const initialTags =
      selectedTag && selectedTag !== "all" && selectedTag !== "__untagged__" ? [selectedTag] : [];
    siteData.howto.faqs.push({
      id: `faq_${Date.now()}`,
      question: "หัวข้อ Tips ใหม่",
      answer: "รายละเอียดเคล็ดลับ หรือวิธีแก้ปัญหา...",
      images: [],
      imageUrl: "",
      tags: initialTags,
      hidden: false
    });
    renderTipTagsEditor();
    renderFaqsEditor();
  });

  document.getElementById("addGoodieCatBtn").addEventListener("click", () => {
    const goodies = ensureGoodiesData();
    goodies.categories.push({
      id: `gcat_${Date.now()}`,
      icon: "⚡",
      name: `หมวดหมู่ใหม่ ${goodies.categories.length + 1}`
    });
    renderGoodiesCategoriesEditor();
    renderGoodiesEditor();
  });

  document.getElementById("goodiesFilterCat").addEventListener("change", renderGoodiesEditor);

  document.getElementById("addGoodieBtn").addEventListener("click", () => {
    const goodies = ensureGoodiesData();
    const selectedCat = document.getElementById("goodiesFilterCat")?.value || "all";
    const initialCat =
      selectedCat && selectedCat !== "all" && selectedCat !== "__uncat__"
        ? selectedCat
        : goodies.categories[0]?.id || "";
    goodies.items.push({
      id: `goodie_${Date.now()}`,
      name: "แอปน่าใช้ใหม่",
      badge: "ฟรี • แนะนำ",
      category: initialCat,
      logoUrl: "",
      hideLogo: false,
      tagline: "",
      description: "",
      highlights: "",
      creditName: "",
      creditUrl: "",
      images: [],
      imageUrl: "",
      links: [{ label: "⬇️ ดาวน์โหลด / เว็บไซต์หลัก", url: "", style: "primary" }],
      featured: false,
      hidden: false
    });
    renderGoodiesCategoriesEditor();
    renderGoodiesEditor();
  });

  document.getElementById("addBenefitBtn").addEventListener("click", () => {
    if (!siteData.site.support) siteData.site.support = {};
    if (!Array.isArray(siteData.site.support.benefits)) {
      siteData.site.support.benefits = [...DEFAULT_COFFEE_BENEFITS];
    }
    siteData.site.support.benefits.push("✨ หัวข้อใหม่...");
    renderBenefitsEditor();
  });

  document.getElementById("cfgSupportQr").addEventListener("input", (e) => {
    const val = e.target.value.trim();
    if (val) document.getElementById("qrLivePreview").src = val;
  });

  document.getElementById("qrUploadInput").addEventListener("change", async (e) => {
    const f = e.target.files?.[0];
    if (!f) return;
    try {
      const out = await uploadFileWithProgress(f, "images");
      document.getElementById("cfgSupportQr").value = out.url;
      document.getElementById("qrLivePreview").src = out.url;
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
  function extractVersionFromFileName(name) {
    const m = String(name || "").match(/-v?(\d+(?:\.\d+)+)(?:\.[a-z0-9]+)?$/i);
    return m ? m[1] : "";
  }

  dz.addEventListener("drop", (e) => {
    e.preventDefault();
    dz.style.background = "rgba(124, 58, 237, 0.08)";
    if (e.dataTransfer.files?.[0]) {
      pendingFile = e.dataTransfer.files[0];
      infoEl.textContent = `เลือกไฟล์แล้ว: ${pendingFile.name} (${formatBytes(pendingFile.size)})`;
      const detectedVer = extractVersionFromFileName(pendingFile.name);
      if (detectedVer) document.getElementById("relVersion").value = detectedVer;
    }
  });
  fileInput.addEventListener("change", () => {
    if (fileInput.files?.[0]) {
      pendingFile = fileInput.files[0];
      infoEl.textContent = `เลือกไฟล์แล้ว: ${pendingFile.name} (${formatBytes(pendingFile.size)})`;
      const detectedVer = extractVersionFromFileName(pendingFile.name);
      if (detectedVer) document.getElementById("relVersion").value = detectedVer;
    }
  });

  // Fetch from GitHub Releases (Paginated: 10 files per page)
  const GH_PAGE_SIZE = 10;
  let ghAllRows = [];
  let ghPage = 1;
  let ghQuery = "";

  function renderGithubAssetsBox() {
    const box = document.getElementById("githubAssetsBox");
    const q = ghQuery.trim().toLowerCase();
    const filtered = q
      ? ghAllRows.filter((a) => `${a.name} ${a.tag}`.toLowerCase().includes(q))
      : ghAllRows;

    const total = filtered.length;
    const totalPages = Math.max(1, Math.ceil(total / GH_PAGE_SIZE));
    if (ghPage > totalPages) ghPage = totalPages;
    if (ghPage < 1) ghPage = 1;

    const startIdx = (ghPage - 1) * GH_PAGE_SIZE;
    const pageItems = filtered.slice(startIdx, startIdx + GH_PAGE_SIZE);
    const rangeLabel = total > 0 ? `${startIdx + 1}–${startIdx + pageItems.length} จาก ${total} ไฟล์` : "0 ไฟล์";

    const rowsHtml =
      pageItems.length === 0
        ? `<div style="padding:12px 0;text-align:center;color:var(--muted);font-size:11.5px;">ไม่พบไฟล์ที่ตรงกับคำค้นหา</div>`
        : pageItems
            .map(
              (a) =>
                `<div style="display:flex;justify-content:space-between;align-items:center;padding:7px 0;border-bottom:1px solid var(--border);gap:8px;">
                  <div style="min-width:0;">
                    <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                      <strong>${escapeHtml(a.name)}</strong>
                      <span class="badge cyan">${escapeHtml(a.tag)}</span>
                    </div>
                    <div style="font-size:10.5px;color:var(--muted);margin-top:2px;">
                      ${formatBytes(a.size)} • 🕒 อัปโหลด: ${formatDateTh(a.publishedAt)}
                    </div>
                  </div>
                  <button type="button" class="btn btn-sm pick-gh-asset" style="flex-shrink:0;" data-url="${escapeHtml(a.url)}" data-tag="${escapeHtml(a.tag)}" data-name="${escapeHtml(a.name)}" data-size="${a.size || 0}" data-published="${escapeHtml(a.publishedAt)}">ใช้ไฟล์นี้</button>
                </div>`
            )
            .join("");

    let pagerHtml = "";
    if (totalPages > 1) {
      const pageBtns = [];
      for (let p = 1; p <= totalPages; p++) {
        pageBtns.push(
          `<button type="button" class="btn btn-sm gh-page-num ${p === ghPage ? "btn-primary" : ""}" data-page="${p}">${p}</button>`
        );
      }
      pagerHtml = `
        <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;margin-top:10px;padding-top:6px;">
          <span style="font-size:11px;color:var(--muted);">หน้า ${ghPage} / ${totalPages} (${rangeLabel})</span>
          <div style="display:flex;gap:4px;flex-wrap:wrap;align-items:center;">
            <button type="button" class="btn btn-sm" id="ghPrevPageBtn" ${ghPage <= 1 ? "disabled" : ""}>← ก่อนหน้า</button>
            ${pageBtns.join("")}
            <button type="button" class="btn btn-sm" id="ghNextPageBtn" ${ghPage >= totalPages ? "disabled" : ""}>ถัดไป →</button>
          </div>
        </div>
      `;
    }

    box.innerHTML = `
      <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;margin-bottom:8px;padding-bottom:8px;border-bottom:1px solid var(--border);">
        <span style="font-size:11px;color:var(--muted);font-weight:700;">🐙 รายการไฟล์จาก GitHub Releases (${rangeLabel})</span>
        <div style="display:flex;gap:6px;align-items:center;flex-wrap:wrap;">
          <input id="ghSearchInput" class="input" type="search" value="${escapeHtml(ghQuery)}" placeholder="🔍 กรองชื่อไฟล์ / tag..." style="width:185px;padding:4px 8px;font-size:11px;" />
          <button type="button" class="btn btn-sm" id="ghCloseBoxBtn">✕ ซ่อน</button>
        </div>
      </div>
      <div>${rowsHtml}</div>
      ${pagerHtml}
    `;

    const searchEl = document.getElementById("ghSearchInput");
    if (searchEl) {
      searchEl.addEventListener("input", (e) => {
        const pos = e.target.selectionStart;
        ghQuery = e.target.value;
        ghPage = 1;
        renderGithubAssetsBox();
        const nextInput = document.getElementById("ghSearchInput");
        if (nextInput) {
          nextInput.focus();
          if (typeof pos === "number") nextInput.setSelectionRange(pos, pos);
        }
      });
    }

    const closeBtn = document.getElementById("ghCloseBoxBtn");
    if (closeBtn) {
      closeBtn.addEventListener("click", () => {
        box.style.display = "none";
      });
    }

    const prevBtn = document.getElementById("ghPrevPageBtn");
    if (prevBtn) {
      prevBtn.addEventListener("click", () => {
        if (ghPage > 1) {
          ghPage--;
          renderGithubAssetsBox();
        }
      });
    }
    const nextBtn = document.getElementById("ghNextPageBtn");
    if (nextBtn) {
      nextBtn.addEventListener("click", () => {
        if (ghPage < totalPages) {
          ghPage++;
          renderGithubAssetsBox();
        }
      });
    }
    box.querySelectorAll(".gh-page-num").forEach((btn) =>
      btn.addEventListener("click", () => {
        ghPage = Number(btn.dataset.page);
        renderGithubAssetsBox();
      })
    );

    box.querySelectorAll(".pick-gh-asset").forEach((b) =>
      b.addEventListener("click", () => {
        document.getElementById("relExternalUrl").value = b.dataset.url;
        selectedExternalSize = Number(b.dataset.size || 0);
        const tagVer = (b.dataset.tag || "").replace(/^v/i, "").trim();
        const fileVer = extractVersionFromFileName(b.dataset.name);
        const resolvedVer = fileVer || tagVer;
        if (resolvedVer) {
          document.getElementById("relVersion").value = resolvedVer;
        }
        showToast(`นำเข้าลิงก์ ${b.dataset.name} (v${resolvedVer || "-"}) แล้ว`);
      })
    );
  }

  document.getElementById("fetchGithubBtn").addEventListener("click", async () => {
    const box = document.getElementById("githubAssetsBox");
    box.style.display = "block";
    box.textContent = "กำลังดึงรายการไฟล์จาก github.com/pgbizarre/JaecooMedia ...";
    try {
      const res = await fetch("https://api.github.com/repos/pgbizarre/JaecooMedia/releases?per_page=20");
      if (!res.ok) throw new Error(`GitHub API ${res.status}`);
      const releases = await res.json();
      const rows = [];
      for (const rel of releases) {
        for (const asset of rel.assets || []) {
          rows.push({
            tag: rel.tag_name,
            name: asset.name,
            size: asset.size,
            url: asset.browser_download_url,
            publishedAt: asset.updated_at || rel.published_at || ""
          });
        }
      }
      if (rows.length === 0) {
        box.textContent = "ยังไม่พบไฟล์แนบใน GitHub Releases ของ pgbizarre/JaecooMedia";
        return;
      }
      rows.sort((a, b) => new Date(b.publishedAt || 0).getTime() - new Date(a.publishedAt || 0).getTime());
      ghAllRows = rows;
      ghPage = 1;
      ghQuery = "";
      renderGithubAssetsBox();
    } catch (err) {
      box.textContent = `ดึงรายการไม่สำเร็จ: ${err.message}`;
    }
  });

  // Add or Save Edited Release
  document.getElementById("addReleaseBtn").addEventListener("click", async () => {
    const platform = document.getElementById("relPlatform").value;
    const version = document.getElementById("relVersion").value.trim() || "1.0.0";
    const label = document.getElementById("relLabel").value.trim() || PLATFORM_LABELS[platform]?.name || platform;
    const req = document.getElementById("relReq").value.trim();
    const changelog = document.getElementById("relChangelog").value.trim();
    const labelEn = (document.getElementById("relLabelEn")?.value || "").trim();
    const reqEn = (document.getElementById("relReqEn")?.value || "").trim();
    const changelogEn = (document.getElementById("relChangelogEn")?.value || "").trim();
    const externalUrl = document.getElementById("relExternalUrl").value.trim();
    const setActiveNow = document.getElementById("relSetActiveNow").checked;

    if (!editingReleaseId && !pendingFile && !externalUrl) {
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

      if (editingReleaseId) {
        const target = siteData.releases.items.find((x) => x.id === editingReleaseId);
        if (target) {
          const changedFileOrVersion =
            Boolean(pendingFile) ||
            (downloadUrl && downloadUrl !== target.downloadUrl) ||
            version !== target.version;
          target.platform = platform;
          target.version = version;
          target.label = label;
          target.requirements = req;
          target.changelog = changelog;
          target.labelEn = labelEn;
          target.requirementsEn = reqEn;
          target.changelogEn = changelogEn;
          if (downloadUrl) {
            target.downloadUrl = downloadUrl;
            target.fileName = fileName || target.fileName;
            target.available = true;
          }
          if (sizeBytes > 0) target.sizeBytes = sizeBytes;
          if (changedFileOrVersion) target.uploadedAt = new Date().toISOString();
          if (setActiveNow) siteData.releases.active[platform] = target.id;
        }
      } else {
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
          labelEn,
          requirementsEn: reqEn,
          changelogEn,
          available: true,
          uploadedAt: new Date().toISOString()
        });
        if (setActiveNow) {
          siteData.releases.active[platform] = id;
        }
      }

      resetReleaseForm();
      renderReleasesTable();
      await saveSiteDataToServer();
    } catch (err) {
      showToast(`บันทึกเวอร์ชันไม่สำเร็จ: ${err.message}`);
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
      renderGoodiesCategoriesEditor();
      renderGoodiesEditor();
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

let analyticsStarted = false;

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
  if (document.getElementById("toggleEnModeBtn")) document.getElementById("toggleEnModeBtn").style.display = "inline-flex";
  if (document.getElementById("autoTranslateAllBtn")) document.getElementById("autoTranslateAllBtn").style.display = "inline-flex";
  if (!analyticsStarted) {
    analyticsStarted = true;
    initAnalyticsDashboard(() => adminToken);
  }
  initPremiumAdmin(() => adminToken);
}

async function main() {
  const { data, source } = await loadSiteData();
  siteData = data;

  const badge = document.getElementById("backendStatusBadge");
  badge.textContent = source === "api" ? "API Connected" : "ไม่มี Backend API";
  badge.className = source === "api" ? "badge mint" : "badge amber";

  populateContentForm();
  renderHowtoEditor();
  renderGoodiesCategoriesEditor();
  renderGoodiesEditor();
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
