const LANG_STORAGE_KEY = "jaecoo_lang";
const CLIENT_TR_CACHE_KEY = "jaecoo_tr_en_v1";

export const UI_DICT = {
  th: {
    "nav.download": "ดาวน์โหลด",
    "nav.howto": "คู่มือ How-To",
    "nav.tips": "Tips🎯",
    "nav.goodies": "ของดีบอกต่อ⚡",
    "nav.coffee": "☕ Buy Me a Coffee",
    "theme.title": "สลับโหมดสว่าง / มืด",
    "hero.detected": "ตรวจพบอุปกรณ์ของคุณ",
    "hero.checking": "กำลังตรวจสอบระบบปฏิบัติการ...",
    "hero.dlThis": "⬇️ ดาวน์โหลดสำหรับเครื่องนี้",
    "hero.howtoThis": "ดูขั้นตอนติดตั้งสำหรับเครื่องนี้",
    "hero.versionLabel": "เวอร์ชัน:",
    "hero.sizeLabel": "ขนาด:",
    "hero.dlCountLabel": "ดาวน์โหลดแล้ว:",
    "hero.comingSoon": "⏳ เร็วๆ นี้ (กำลังอัปเดตไฟล์)",
    "hero.waitingUpload": "เวอร์ชันสำหรับอุปกรณ์นี้กำลังรออัปโหลดไฟล์",
    "hero.statusWaiting": "สถานะ: รออัปโหลดไฟล์",
    "timesUnit": "ครั้ง",
    "dl.readySuffix": "พร้อมโหลด",
    "dl.waitingSuffix": "รออัปโหลด",
    "dl.noFile": "ยังไม่มีไฟล์",
    "dl.noFileDesc": "ยังไม่ได้เพิ่มไฟล์ในระบบ",
    "dl.fileLabel": "ไฟล์:",
    "dl.sizeLabel": "ขนาด:",
    "dl.countLabel": "📥 ดาวน์โหลดแล้ว",
    "dl.btnDownload": "⬇️ ดาวน์โหลด",
    "dl.btnPreparing": "⏳ กำลังเตรียมไฟล์",
    "dl.btnHowto": "📖 วิธีติดตั้ง",
    "feat.zoomHint": "🔍 แตะเพื่อขยาย",
    "feat.prevAria": "ความสามารถก่อนหน้า",
    "feat.nextAria": "ความสามารถถัดไป",
    "feat.autoPause": "⏸ เลื่อนอัตโนมัติ",
    "feat.autoPlay": "▶ เล่นสไลด์ต่อ",
    "support.githubFallback": "🔗 GitHub Repository",
    "support.tipsBtn": "🎯 Tips เคล็ดลับ & วิธีแก้ปัญหา",
    "howto.badge": "Step-by-Step Guide",
    "howto.title": "คู่มือติดตั้งและใช้งานทีละขั้นตอน",
    "howto.subtitle": "เลือกหมวดหมู่ตามอุปกรณ์ที่คุณใช้ (Mac, Windows หรือมือถือ Android) พร้อมขั้นตอนละเอียดทีละขั้น",
    "howto.empty": "ไม่พบขั้นตอนที่ตรงกับคำค้นหา หรือยังไม่มีขั้นตอนที่เปิดแสดงผล",
    "howto.watchVideo": "▶️ เปิดดูวิดีโอสอนขั้นตอนนี้",
    "howto.prevImg": "รูปก่อนหน้า",
    "howto.nextImg": "รูปถัดไป",
    "tips.badge": "Tips & Troubleshooting",
    "tips.searchPlaceholder": "🔍 ค้นหา Tips เคล็ดลับ หรือปัญหาที่พบ...",
    "tips.viewHowto": "📖 ดูคู่มือติดตั้ง How-To",
    "tips.backHome": "⬅️ กลับหน้าดาวน์โหลด",
    "tips.all": "🎯 ทั้งหมด",
    "tips.showAll": "✕ แสดงทั้งหมด",
    "tips.empty": "ไม่พบ Tips ที่ตรงกับหัวข้อหรือคำค้นหา",
    "goodies.badge": "Recommended Apps & Tools",
    "goodies.searchPlaceholder": "🔍 ค้นหาชื่อแอป หรือคำอธิบาย...",
    "goodies.all": "⚡ ทั้งหมด",
    "goodies.showAll": "✕ แสดงทั้งหมด",
    "goodies.empty": "กำลังคัดสรรของดีมาบอกต่อเร็วๆ นี้",
    "goodies.noMatch": "ไม่พบแอปหรือของดีที่ตรงกับหมวดหมู่หรือคำค้นหา",
    "goodies.featured": "⭐ แนะนำ",
    "goodies.creditPrefix": "🙏 Credit / แหล่งที่มา:",
    "goodies.openLink": "🔗 เปิดลิงก์",
    "coffee.backHome": "⬅️ กลับหน้าดาวน์โหลด",
    "common.backHome": "⬅️ กลับหน้าดาวน์โหลด"
  },
  en: {
    "nav.download": "Download",
    "nav.howto": "How-To Guide",
    "nav.tips": "Tips🎯",
    "nav.goodies": "Goodies⚡",
    "nav.coffee": "☕ Buy Me a Coffee",
    "theme.title": "Toggle Light / Dark Theme",
    "hero.detected": "Detected Your Device",
    "hero.checking": "Detecting operating system...",
    "hero.dlThis": "⬇️ Download for this device",
    "hero.howtoThis": "View install steps for this device",
    "hero.versionLabel": "Version:",
    "hero.sizeLabel": "Size:",
    "hero.dlCountLabel": "Downloads:",
    "hero.comingSoon": "⏳ Coming Soon (Preparing file)",
    "hero.waitingUpload": "Installer for this device is pending upload",
    "hero.statusWaiting": "Status: Pending upload",
    "timesUnit": "downloads",
    "dl.readySuffix": "Ready",
    "dl.waitingSuffix": "Pending",
    "dl.noFile": "No file",
    "dl.noFileDesc": "No installer added yet",
    "dl.fileLabel": "File:",
    "dl.sizeLabel": "Size:",
    "dl.countLabel": "📥 Downloads",
    "dl.btnDownload": "⬇️ Download",
    "dl.btnPreparing": "⏳ Preparing",
    "dl.btnHowto": "📖 Install Guide",
    "feat.zoomHint": "🔍 Tap to enlarge",
    "feat.prevAria": "Previous feature",
    "feat.nextAria": "Next feature",
    "feat.autoPause": "⏸ Auto-slide",
    "feat.autoPlay": "▶ Resume slide",
    "support.githubFallback": "🔗 GitHub Repository",
    "support.tipsBtn": "🎯 Tips & Troubleshooting",
    "howto.badge": "Step-by-Step Guide",
    "howto.title": "Step-by-Step Installation & Usage Guide",
    "howto.subtitle": "Choose a category for your device (Mac, Windows, or Android phone) with detailed walkthrough steps.",
    "howto.empty": "No matching steps found or no visible steps yet.",
    "howto.watchVideo": "▶️ Watch Video Guide",
    "howto.prevImg": "Previous image",
    "howto.nextImg": "Next image",
    "tips.badge": "Tips & Troubleshooting",
    "tips.searchPlaceholder": "🔍 Search Tips, tricks, or issues...",
    "tips.viewHowto": "📖 View How-To Guide",
    "tips.backHome": "⬅️ Back to Downloads",
    "tips.all": "🎯 All",
    "tips.showAll": "✕ Show All",
    "tips.empty": "No Tips matching this topic or search query.",
    "goodies.badge": "Recommended Apps & Tools",
    "goodies.searchPlaceholder": "🔍 Search app name or description...",
    "goodies.all": "⚡ All",
    "goodies.showAll": "✕ Show All",
    "goodies.empty": "Curated recommended apps coming soon.",
    "goodies.noMatch": "No apps found matching this category or search.",
    "goodies.featured": "⭐ Featured",
    "goodies.creditPrefix": "🙏 Credit / Source:",
    "goodies.openLink": "🔗 Open Link",
    "coffee.backHome": "⬅️ Back to Downloads",
    "common.backHome": "⬅️ Back to Downloads"
  }
};

export function resolveSiteLang(localeMeta = null) {
  try {
    const urlLang = new URLSearchParams(window.location.search).get("lang");
    if (urlLang === "th" || urlLang === "en") {
      localStorage.setItem(LANG_STORAGE_KEY, urlLang);
      return urlLang;
    }
    const saved = localStorage.getItem(LANG_STORAGE_KEY);
    if (saved === "th" || saved === "en") {
      return saved;
    }
  } catch (_) {}

  const suggested = localeMeta?.suggestedLang;
  if (suggested === "th" || suggested === "en") return suggested;
  const country = String(localeMeta?.country || "TH").toUpperCase();
  return country === "TH" ? "th" : "en";
}

export function getActiveLang() {
  try {
    const saved = localStorage.getItem(LANG_STORAGE_KEY);
    if (saved === "th" || saved === "en") return saved;
  } catch (_) {}
  return document.documentElement.lang === "en" ? "en" : "th";
}

export function setSiteLang(lang) {
  const next = lang === "en" ? "en" : "th";
  try {
    localStorage.setItem(LANG_STORAGE_KEY, next);
  } catch (_) {}
  document.documentElement.lang = next;
  return next;
}

export function t(key, lang = getActiveLang()) {
  const dict = UI_DICT[lang] || UI_DICT.th;
  return dict[key] ?? UI_DICT.th[key] ?? key;
}

export function initLangToggle(localeMeta, onChange) {
  const current = resolveSiteLang(localeMeta);
  document.documentElement.lang = current;

  const actionsEl = document.querySelector(".nav-actions");
  if (!actionsEl) return current;

  let btn = document.getElementById("langToggleBtn");
  if (!btn) {
    btn = document.createElement("button");
    btn.id = "langToggleBtn";
    btn.type = "button";
    btn.className = "btn btn-sm lang-toggle-btn";
    actionsEl.prepend(btn);
  }

  function refreshLabel(activeLang, busy = false) {
    const suffix = busy ? ` <span style="opacity:0.75;font-size:10px;">⏳</span>` : "";
    btn.innerHTML =
      activeLang === "en"
        ? `🌐 <span style="opacity:0.65;">TH</span> / <strong>EN</strong>${suffix}`
        : `🌐 <strong>TH</strong> / <span style="opacity:0.65;">EN</span>${suffix}`;
    btn.title = activeLang === "en" ? "Switch to Thai (ภาษาไทย)" : "Switch to English (ภาษาอังกฤษ)";
  }

  refreshLabel(current, false);
  btn.onclick = async () => {
    const next = setSiteLang(getActiveLang() === "en" ? "th" : "en");
    refreshLabel(next, next === "en");
    try {
      if (typeof onChange === "function") {
        await onChange(next);
      }
    } finally {
      if (getActiveLang() === next) {
        refreshLabel(next, false);
      }
    }
  };

  return current;
}

export function applyStaticNavTranslations(lang = getActiveLang()) {
  const mapHrefToKey = {
    "./index.html": "nav.download",
    "./how-to.html": "nav.howto",
    "./faq.html": "nav.tips",
    "./goodies.html": "nav.goodies",
    "./coffee.html": "nav.coffee"
  };
  document.querySelectorAll(".nav-links .nav-link").forEach((a) => {
    const href = a.getAttribute("href");
    const key = mapHrefToKey[href];
    if (key) {
      a.textContent = t(key, lang);
    }
  });
  const themeBtn = document.getElementById("themeToggleBtn");
  if (themeBtn) themeBtn.title = t("theme.title", lang);
}

// --- Live & Pre-edited EN Dynamic Content Translation ---

function loadClientTrCache() {
  try {
    const raw = localStorage.getItem(CLIENT_TR_CACHE_KEY);
    return raw ? JSON.parse(raw) : {};
  } catch {
    return {};
  }
}

function saveClientTrCache(cache) {
  try {
    const entries = Object.entries(cache);
    const trimmed = entries.length > 400 ? Object.fromEntries(entries.slice(-400)) : cache;
    localStorage.setItem(CLIENT_TR_CACHE_KEY, JSON.stringify(trimmed));
  } catch (_) {}
}

async function fetchBrowserJsonWithTimeout(url, timeoutMs = 5500) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, { signal: controller.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.json();
  } finally {
    clearTimeout(timer);
  }
}

async function browserGoogleTranslate(text, source, target) {
  const url = `https://translate.googleapis.com/translate_a/single?client=gtx&sl=${encodeURIComponent(source)}&tl=${encodeURIComponent(target)}&dt=t&q=${encodeURIComponent(text)}`;
  const json = await fetchBrowserJsonWithTimeout(url);
  if (!Array.isArray(json?.[0])) return "";
  const joined = json[0].map((part) => (Array.isArray(part) ? part[0] || "" : "")).join("").trim();
  return joined && joined !== text ? joined : "";
}

async function browserMyMemoryTranslate(text, source, target) {
  if (text.length > 420) return "";
  const url = `https://api.mymemory.translated.net/get?q=${encodeURIComponent(text)}&langpair=${encodeURIComponent(`${source}|${target}`)}`;
  const json = await fetchBrowserJsonWithTimeout(url);
  const out = String(json?.responseData?.translatedText || "").trim();
  if (!out || json?.quotaFinished || Number(json?.responseStatus) !== 200 || /MYMEMORY WARNING/i.test(out)) {
    return "";
  }
  return out !== text ? out : "";
}

async function browserFallbackTranslateSingle(text, source, target) {
  try {
    const g = await browserGoogleTranslate(text, source, target);
    if (g) return g;
  } catch (_) {}
  try {
    const m = await browserMyMemoryTranslate(text, source, target);
    if (m) return m;
  } catch (_) {}
  return "";
}

export async function translateTextsBatch(texts, target = "en", source = "th") {
  const clean = [
    ...new Set(
      (texts || [])
        .map((s) => String(s ?? "").trim())
        .filter((s) => s.length > 0 && /[\u0E00-\u0E7F]/.test(s))
    )
  ];
  const result = {};
  if (clean.length === 0 || target === source) return result;

  const cache = target === "en" ? loadClientTrCache() : {};
  const toFetch = [];
  for (const s of clean) {
    if (cache[s] && cache[s] !== s) {
      result[s] = cache[s];
    } else {
      toFetch.push(s);
    }
  }

  for (let i = 0; i < toFetch.length; i += 60) {
    const batch = toFetch.slice(i, i + 60);
    try {
      const res = await fetch("/api/translate", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ texts: batch, target, source })
      });
      if (res.ok) {
        const json = await res.json();
        const trMap = json?.translations || {};
        for (const orig of batch) {
          const translated = trMap[orig];
          if (translated && translated !== orig) {
            result[orig] = translated;
            if (target === "en") cache[orig] = translated;
          }
        }
      }
    } catch (_) {}
  }

  // Direct browser fallback for any strings still untranslated (e.g. if server IP was throttled)
  const stillMissing = toFetch.filter((orig) => !result[orig]);
  if (stillMissing.length > 0) {
    const CONCURRENCY = 5;
    for (let i = 0; i < stillMissing.length; i += CONCURRENCY) {
      const slice = stillMissing.slice(i, i + CONCURRENCY);
      await Promise.all(
        slice.map(async (orig) => {
          const out = await browserFallbackTranslateSingle(orig, source, target);
          if (out && out !== orig) {
            result[orig] = out;
            if (target === "en") cache[orig] = out;
          }
        })
      );
    }
  }

  if (target === "en") saveClientTrCache(cache);
  return result;
}

const STRING_PAIRS = [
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

function deepClone(obj) {
  return JSON.parse(JSON.stringify(obj));
}

function getScopedRoots(cloned, scopes) {
  if (!Array.isArray(scopes) || scopes.length === 0) return [cloned];
  const roots = [];
  const want = new Set(scopes);
  if (want.has("site") && cloned.site) roots.push(cloned.site);
  if (want.has("activeReleases") && cloned.releases) {
    const activeIds = new Set(Object.values(cloned.releases.active || {}).filter(Boolean));
    const items = Array.isArray(cloned.releases.items) ? cloned.releases.items : [];
    const activeItems = items.filter((it) => activeIds.has(it.id));
    if (activeItems.length > 0) roots.push(activeItems);
    else if (items.length > 0) roots.push(items.slice(0, 6));
  }
  if (want.has("howtoCategories") && cloned.howto?.categories) roots.push(cloned.howto.categories);
  if (want.has("howtoSteps") && cloned.howto?.steps) roots.push(cloned.howto.steps);
  if (want.has("howtoFaqs") && cloned.howto) {
    if (cloned.howto.faqSection) roots.push(cloned.howto.faqSection);
    if (cloned.howto.faqTags) roots.push(cloned.howto.faqTags);
    if (cloned.howto.faqs) roots.push(cloned.howto.faqs);
  }
  if (want.has("goodies") && cloned.goodies) roots.push(cloned.goodies);
  return roots.length > 0 ? roots : [cloned];
}

function applyTranslationMapToNode(node, trMap) {
  if (!node || typeof node !== "object") return;
  if (Array.isArray(node)) {
    node.forEach((child) => applyTranslationMapToNode(child, trMap));
    return;
  }
  if (Array.isArray(node.benefitsEn) && node.benefitsEn.some((x) => String(x || "").trim())) {
    node.benefits = node.benefitsEn;
  } else if (Array.isArray(node.benefits)) {
    node.benefits = node.benefits.map((b) => {
      const key = String(b || "").trim();
      return (key && trMap[key]) || b;
    });
  }
  for (const [srcKey, enKey] of STRING_PAIRS) {
    const manual = typeof node[enKey] === "string" ? node[enKey].trim() : "";
    if (manual) {
      node[srcKey] = manual;
    } else if (typeof node[srcKey] === "string") {
      const key = node[srcKey].trim();
      if (key && trMap[key]) {
        node[srcKey] = trMap[key];
      }
    }
  }
  for (const v of Object.values(node)) {
    if (v && typeof v === "object") applyTranslationMapToNode(v, trMap);
  }
}

export function getLocalizedSiteDataSync(rawData, lang, options = {}) {
  if (!rawData || lang !== "en") return rawData;
  const cloned = deepClone(rawData);
  const cache = loadClientTrCache();
  const roots = getScopedRoots(cloned, options?.scopes || null);
  roots.forEach((root) => applyTranslationMapToNode(root, cache));
  return cloned;
}

export async function getLocalizedSiteData(rawData, lang, options = {}) {
  if (!rawData || lang !== "en") return rawData;

  const cloned = deepClone(rawData);
  const roots = getScopedRoots(cloned, options?.scopes || null);
  const pendingTexts = [];

  function walkCollect(node) {
    if (!node || typeof node !== "object") return;
    if (Array.isArray(node)) {
      node.forEach(walkCollect);
      return;
    }
    if (Array.isArray(node.benefitsEn) && node.benefitsEn.some((x) => String(x || "").trim())) {
      // Explicit EN benefits list exists
    } else if (Array.isArray(node.benefits)) {
      node.benefits.forEach((b) => {
        if (typeof b === "string" && /[\u0E00-\u0E7F]/.test(b)) pendingTexts.push(b.trim());
      });
    }
    for (const [srcKey, enKey] of STRING_PAIRS) {
      if (typeof node[srcKey] === "string" && node[srcKey].trim()) {
        const hasManualEn = typeof node[enKey] === "string" && node[enKey].trim().length > 0;
        if (!hasManualEn && /[\u0E00-\u0E7F]/.test(node[srcKey])) {
          pendingTexts.push(node[srcKey].trim());
        }
      }
    }
    for (const v of Object.values(node)) {
      if (v && typeof v === "object") walkCollect(v);
    }
  }

  roots.forEach(walkCollect);
  const trMap = await translateTextsBatch(pendingTexts, "en", "th");
  roots.forEach((root) => applyTranslationMapToNode(root, trMap));
  return cloned;
}
