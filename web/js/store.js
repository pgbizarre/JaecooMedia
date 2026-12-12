import {
  applyStaticNavTranslations,
  getActiveLang,
  getLocalizedSiteData,
  getLocalizedSiteDataSync
} from "./i18n.js";

export const PLATFORM_LABELS = {
  macos: { name: "macOS", icon: "🍎", ext: ".dmg" },
  windows: { name: "Windows", icon: "🪟", ext: ".exe" },
  android_installer: { name: "Android Installer", icon: "📱", ext: ".apk" },
  android_media: { name: "JaecooMedia APK", icon: "🚗", ext: ".apk" }
};

export function detectUserPlatform() {
  const ua = (navigator.userAgent || "").toLowerCase();
  const platform = (navigator.platform || "").toLowerCase();
  if (ua.includes("android")) return "android_installer";
  if (ua.includes("win") || platform.includes("win")) return "windows";
  if (ua.includes("mac") || platform.includes("mac")) return "macos";
  return "macos";
}

export function formatBytes(bytes, available = true) {
  if (!bytes || bytes <= 0) return available ? "External / GitHub" : "รออัปโหลดไฟล์";
  const mb = bytes / (1024 * 1024);
  if (mb >= 1024) return `${(mb / 1024).toFixed(2)} GB`;
  return `${mb.toFixed(1)} MB`;
}

export function formatDateTh(iso) {
  if (!iso) return "-";
  try {
    return new Intl.DateTimeFormat("th-TH", {
      dateStyle: "medium",
      timeStyle: "short"
    }).format(new Date(iso));
  } catch {
    return iso;
  }
}

export function initThemeToggle(btnId = "themeToggleBtn") {
  const saved = localStorage.getItem("jaecoo_theme") || "dark";
  if (saved === "light") document.body.classList.add("light");
  const btn = document.getElementById(btnId);
  if (btn) {
    btn.addEventListener("click", () => {
      document.body.classList.toggle("light");
      localStorage.setItem(
        "jaecoo_theme",
        document.body.classList.contains("light") ? "light" : "dark"
      );
    });
  }
}

export function showToast(msg, durationMs = 2800) {
  let el = document.getElementById("globalToast");
  if (!el) {
    el = document.createElement("div");
    el.id = "globalToast";
    el.className = "toast";
    document.body.appendChild(el);
  }
  el.textContent = msg;
  el.classList.add("show");
  clearTimeout(window.__toastTimer);
  window.__toastTimer = setTimeout(() => el.classList.remove("show"), durationMs);
}

export async function loadSiteData() {
  // 1) Try live backend API first (/api/site)
  try {
    const res = await fetch("/api/site", { cache: "no-store" });
    if (res.ok) {
      const data = await res.json();
      if (data && data.site && data.releases && data.howto) {
        const localeMeta = data._locale || { country: "TH", suggestedLang: "th" };
        return { data, source: "api", localeMeta };
      }
    }
  } catch (_) {
    // Fallback below when opened statically
  }

  // 2) Fallback to static JSON bundled in web/data/site-data.json
  const fallback = await fetch("./data/site-data.json", { cache: "no-store" });
  const json = await fallback.json();
  return { data: json, source: "static", localeMeta: { country: "TH", suggestedLang: "th" } };
}

export { getLocalizedSiteData, getLocalizedSiteDataSync };

export function getActiveRelease(data, platform) {
  const activeId = data?.releases?.active?.[platform];
  const items = data?.releases?.items || [];
  return (
    items.find((x) => x.id === activeId) ||
    items.find((x) => x.platform === platform) ||
    null
  );
}

export function applySharedChrome(site, lang = getActiveLang()) {
  const bar = document.getElementById("announcementBar");
  if (bar && site?.announcement) {
    if (site.announcement.enabled && site.announcement.text) {
      bar.className = `announcement-bar tone-${site.announcement.tone || "info"}`;
      bar.textContent = site.announcement.text;
    } else {
      bar.className = "announcement-bar hidden";
    }
  }
  const brandName = document.getElementById("brandName");
  const brandTagline = document.getElementById("brandTagline");
  const footerText = document.getElementById("footerText");
  if (brandName && site?.brandName) brandName.textContent = site.brandName;
  if (brandTagline && site?.brandTagline) brandTagline.textContent = site.brandTagline;
  if (footerText && site?.footerText) footerText.textContent = site.footerText;

  applyStaticNavTranslations(lang);

  if (site?.support?.navLabel) {
    document.querySelectorAll(".nav-link-coffee").forEach((el) => {
      if (!el.closest("header") || el.getAttribute("href") === "./coffee.html") {
        el.textContent = site.support.navLabel;
      }
    });
  }
}

export function escapeHtml(str) {
  return String(str ?? "")
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#39;");
}

export function trackEvent(eventType, target, extra = {}) {
  try {
    const payload = JSON.stringify({
      eventType,
      target,
      label: extra.label || target,
      version: extra.version || "",
      meta: extra.meta || null
    });
    if (navigator.sendBeacon) {
      const blob = new Blob([payload], { type: "application/json" });
      navigator.sendBeacon("/api/track", blob);
    } else {
      fetch("/api/track", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: payload,
        keepalive: true
      }).catch(() => {});
    }
  } catch (_) {}
}

export function bindCoffeeClickTracking(fromPage = "site") {
  document.querySelectorAll('a[href*="coffee.html"]').forEach((a) => {
    a.addEventListener("click", () => {
      trackEvent("coffee_click", `from:${fromPage}`, {
        label: `กดปุ่ม Buy Me a Coffee (จาก ${fromPage})`
      });
    });
  });
}
