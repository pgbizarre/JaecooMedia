import {
  PLATFORM_LABELS,
  applySharedChrome,
  bindCoffeeClickTracking,
  detectUserPlatform,
  escapeHtml,
  formatBytes,
  getActiveRelease,
  getLocalizedSiteData,
  initThemeToggle,
  loadSiteData,
  showToast,
  trackEvent
} from "./store.js";
import { getActiveLang, getLocalizedSiteDataSync, initLangToggle, t } from "./i18n.js";

initThemeToggle();

const HOWTO_TAB_MAP = {
  macos: "macos",
  windows: "windows",
  android_installer: "android",
  android_media: "prepare"
};

let downloadCounts = {
  macos: 0,
  windows: 0,
  android_installer: 0,
  android_media: 0
};

function formatCount(n) {
  return Number(n || 0).toLocaleString("th-TH");
}

async function loadDownloadStats() {
  try {
    const res = await fetch("/api/stats", { cache: "no-store" });
    if (res.ok) {
      const stats = await res.json();
      if (stats?.platforms) {
        return {
          macos: Number(stats.platforms.macos || 0),
          windows: Number(stats.platforms.windows || 0),
          android_installer: Number(stats.platforms.android_installer || 0),
          android_media: Number(stats.platforms.android_media || 0)
        };
      }
    }
  } catch (_) {}
  return { macos: 0, windows: 0, android_installer: 0, android_media: 0 };
}

function updateLiveCountDisplays(platform) {
  const lang = getActiveLang();
  const unit = t("timesUnit", lang);
  const count = Number(downloadCounts[platform] || 0);
  const formatted = formatCount(count);
  document.querySelectorAll(`[data-dl-count="${platform}"]`).forEach((el) => {
    el.textContent = `${formatted} ${unit}`;
  });
  const detectedDl = document.getElementById("detectedDownloads");
  if (detectedDl && detectedDl.dataset.platform === platform) {
    detectedDl.textContent = `${t("hero.dlCountLabel", lang)} ${formatted} ${unit}`;
  }
}

function bindOptimisticDownloadCounters() {
  document.querySelectorAll("[data-dl-platform]").forEach((el) => {
    el.addEventListener("click", () => {
      const p = el.dataset.dlPlatform;
      if (!p) return;
      downloadCounts[p] = Number(downloadCounts[p] || 0) + 1;
      updateLiveCountDisplays(p);
    });
  });
}

function resolveDownloadHref(platform, rel, source) {
  if (source === "api") {
    return `/api/download/${encodeURIComponent(platform)}`;
  }
  return rel.downloadUrl;
}

function renderDetectedCard(data, source) {
  const lang = getActiveLang();
  const unit = t("timesUnit", lang);
  const platform = detectUserPlatform();
  const meta = PLATFORM_LABELS[platform];
  const rel = getActiveRelease(data, platform);

  const labelEl = document.querySelector("#detectedOsCard .os-detect-label");
  if (labelEl) labelEl.textContent = t("hero.detected", lang);

  const titleEl = document.getElementById("detectedTitle");
  const subEl = document.getElementById("detectedSub");
  const verEl = document.getElementById("detectedVersion");
  const sizeEl = document.getElementById("detectedSize");
  const dlCountEl = document.getElementById("detectedDownloads");
  const dlBtn = document.getElementById("detectedDownloadBtn");
  const howtoBtn = document.getElementById("detectedHowtoBtn");

  howtoBtn.href = `./how-to.html?tab=${HOWTO_TAB_MAP[platform] || "prepare"}`;
  howtoBtn.textContent = t("hero.howtoThis", lang);
  if (dlCountEl) {
    dlCountEl.dataset.platform = platform;
    dlCountEl.textContent = `${t("hero.dlCountLabel", lang)} ${formatCount(downloadCounts[platform])} ${unit}`;
  }

  if (!rel || rel.available === false) {
    titleEl.textContent = `${meta.icon} ${meta.name} (${meta.ext})`;
    subEl.textContent = t("hero.waitingUpload", lang);
    verEl.textContent = `${t("hero.versionLabel", lang)} ${rel?.version || "-"}`;
    sizeEl.textContent = t("hero.statusWaiting", lang);
    dlBtn.textContent = t("hero.comingSoon", lang);
    dlBtn.href = "#downloads";
    dlBtn.className = "btn";
    return;
  }

  titleEl.textContent = `${meta.icon} ${rel.label}`;
  subEl.textContent = `${rel.fileName} • ${rel.requirements || ""}`;
  verEl.textContent = `${t("hero.versionLabel", lang)} v${rel.version}`;
  sizeEl.textContent = `${t("hero.sizeLabel", lang)} ${formatBytes(rel.sizeBytes, true)}`;

  dlBtn.href = resolveDownloadHref(platform, rel, source);
  dlBtn.dataset.dlPlatform = platform;
  dlBtn.className = "btn btn-cyan";
  dlBtn.textContent = `${t("dl.btnDownload", lang)} ${rel.fileName}`;
}

function renderDownloadGrid(data, source) {
  const lang = getActiveLang();
  const unit = t("timesUnit", lang);
  const grid = document.getElementById("downloadGrid");
  const order = ["macos", "windows", "android_installer", "android_media"];

  grid.innerHTML = order
    .map((platform) => {
      const meta = PLATFORM_LABELS[platform];
      const rel = getActiveRelease(data, platform);
      const howtoTab = HOWTO_TAB_MAP[platform] || "prepare";

      if (!rel) {
        return `<article class="glass-card dl-card">
          <div class="dl-card-top">
            <div class="dl-icon">${meta.icon}</div>
            <span class="badge amber">${escapeHtml(t("dl.noFile", lang))}</span>
          </div>
          <div class="dl-title">${meta.name}</div>
          <div class="dl-sub">${escapeHtml(t("dl.noFileDesc", lang))}</div>
        </article>`;
      }

      const isReady = rel.available !== false && Boolean(rel.downloadUrl);
      const statusBadge = isReady
        ? `<span class="badge mint">v${escapeHtml(rel.version)} • ${escapeHtml(t("dl.readySuffix", lang))}</span>`
        : `<span class="badge amber">v${escapeHtml(rel.version)} • ${escapeHtml(t("dl.waitingSuffix", lang))}</span>`;

      const dlHref = resolveDownloadHref(platform, rel, source);
      const countFormatted = formatCount(downloadCounts[platform]);
      const actionHtml = isReady
        ? `<a class="btn btn-primary" href="${escapeHtml(dlHref)}" data-dl-platform="${escapeHtml(platform)}">${escapeHtml(t("dl.btnDownload", lang))} (${escapeHtml(meta.ext)})</a>`
        : `<button class="btn" disabled>${escapeHtml(t("dl.btnPreparing", lang))}</button>`;

      return `
        <article class="glass-card dl-card">
          <div class="dl-card-top">
            <div class="dl-icon">${meta.icon}</div>
            ${statusBadge}
          </div>
          <div>
            <div class="dl-title">${escapeHtml(rel.label || meta.name)}</div>
            <div class="dl-sub">${escapeHtml(rel.requirements || "")}</div>
          </div>
          <p style="font-size:11px;color:var(--muted);">${escapeHtml(rel.changelog || "")}</p>
          <div class="dl-specs">
            <div>${escapeHtml(t("dl.fileLabel", lang))} <code>${escapeHtml(rel.fileName)}</code></div>
            <div>${escapeHtml(t("dl.sizeLabel", lang))} <strong>${formatBytes(rel.sizeBytes, isReady)}</strong></div>
            <div class="dl-stat-row">
              <span class="dl-stat-label">${escapeHtml(t("dl.countLabel", lang))}</span>
              <strong class="dl-stat-num" data-dl-count="${escapeHtml(platform)}">${countFormatted} ${escapeHtml(unit)}</strong>
            </div>
          </div>
          <div class="dl-card-actions">
            ${actionHtml}
            <a class="btn btn-sm" href="./how-to.html?tab=${howtoTab}">${escapeHtml(t("dl.btnHowto", lang))}</a>
          </div>
        </article>
      `;
    })
    .join("");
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

function extractLeadingEmoji(title) {
  const str = String(title || "").trim();
  const m = str.match(/^([\p{Emoji_Presentation}\p{Extended_Pictographic}]+)\s*/u);
  return m ? m[1] : "✨";
}

const featureAutoTimers = {};
let featureLightboxState = null;

function ensureFeatureLightbox() {
  let lb = document.getElementById("featureLightbox");
  if (lb) return lb;
  lb = document.createElement("div");
  lb.id = "featureLightbox";
  lb.className = "howto-lightbox";
  lb.innerHTML = `
    <div class="howto-lightbox-backdrop"></div>
    <div class="howto-lightbox-dialog" role="dialog" aria-modal="true" aria-label="ดูรูปความสามารถขนาดเต็ม">
      <div class="howto-lightbox-top">
        <span class="howto-lightbox-title" id="flbTitle"></span>
        <button type="button" class="howto-lightbox-close" id="flbCloseBtn" aria-label="ปิด">✕</button>
      </div>
      <div class="howto-lightbox-stage">
        <img id="flbImg" src="" alt="" />
      </div>
    </div>
  `;
  document.body.appendChild(lb);

  const close = () => {
    lb.classList.remove("open");
    document.body.style.overflow = "";
    if (featureLightboxState?.onClose) featureLightboxState.onClose();
    featureLightboxState = null;
  };
  lb.querySelector(".howto-lightbox-backdrop").addEventListener("click", close);
  lb.querySelector("#flbCloseBtn").addEventListener("click", close);
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && featureLightboxState) close();
  });
  return lb;
}

function renderFeatureShowcase(sectionId, containerId, list, showcaseKey, badgePrefix) {
  const section = document.getElementById(sectionId);
  const grid = document.getElementById(containerId);
  if (!grid) return;

  if (!Array.isArray(list) || list.length === 0) {
    if (section) section.style.display = "none";
    grid.innerHTML = "";
    return;
  }
  if (section) section.style.display = "";

  grid.classList.add("feature-showcase-host");
  const total = list.length;
  const isMulti = total > 1;

  const lang = getActiveLang();
  const slidesHtml = list
    .map((f, idx) => {
      const icon = extractLeadingEmoji(f.title);
      const numLabel = String(idx + 1).padStart(2, "0");
      const totalLabel = String(total).padStart(2, "0");
      const mediaHtml = f.imageUrl
        ? `
          <div class="feature-stage has-image">
            <img class="feature-stage-img" src="${escapeHtml(f.imageUrl)}" alt="${escapeHtml(f.title)}" loading="${idx === 0 ? "eager" : "lazy"}" data-feat-img="${idx}" />
            <div class="carousel-zoom-hint">${escapeHtml(t("feat.zoomHint", lang))}</div>
          </div>
        `
        : `
          <div class="feature-stage is-placeholder">
            <div class="feature-orb">${escapeHtml(icon)}</div>
            <div class="feature-stage-placeholder-tag">${escapeHtml(badgePrefix)} • ${numLabel}</div>
          </div>
        `;

      return `
        <div class="feature-slide" data-slide-idx="${idx}">
          ${mediaHtml}
          <div class="feature-slide-caption">
            <div class="feature-slide-kicker">
              <span class="badge cyan">${escapeHtml(badgePrefix)} ${numLabel} / ${totalLabel}</span>
            </div>
            <h3>${escapeHtml(f.title)}</h3>
            <p>${escapeHtml(f.description)}</p>
          </div>
        </div>
      `;
    })
    .join("");

  const controlsHtml = isMulti
    ? `
      <button type="button" class="carousel-nav prev feature-nav-prev" aria-label="${escapeHtml(t("feat.prevAria", lang))}">‹</button>
      <button type="button" class="carousel-nav next feature-nav-next" aria-label="${escapeHtml(t("feat.nextAria", lang))}">›</button>
    `
    : "";

  const footerHtml = isMulti
    ? `
      <div class="feature-showcase-footer">
        <div class="feature-progress-track">
          <div class="feature-progress-bar"></div>
        </div>
        <div class="feature-showcase-controls">
          <div class="carousel-dots feature-dots" role="tablist">
            ${list
              .map(
                (f, i) =>
                  `<button type="button" class="carousel-dot ${i === 0 ? "active" : ""}" data-feat-dot="${i}" title="${escapeHtml(f.title)}" aria-label="${escapeHtml(f.title)}" ${i === 0 ? 'aria-current="true"' : ""}></button>`
              )
              .join("")}
          </div>
          <div class="feature-controls-right">
            <span class="feature-counter-text">1 / ${total}</span>
            <button type="button" class="btn btn-sm feature-autoplay-btn">${escapeHtml(t("feat.autoPause", lang))}</button>
          </div>
        </div>
      </div>
    `
    : "";

  grid.innerHTML = `
    <div class="glass-card feature-showcase" data-showcase="${escapeHtml(showcaseKey)}">
      <div class="feature-viewport">
        <div class="feature-track">${slidesHtml}</div>
        ${controlsHtml}
      </div>
      ${footerHtml}
    </div>
  `;

  initFeatureShowcase(grid.querySelector(".feature-showcase"), list, showcaseKey);
}

function initFeatureShowcase(showcase, list, showcaseKey) {
  if (featureAutoTimers[showcaseKey]) {
    clearInterval(featureAutoTimers[showcaseKey]);
    featureAutoTimers[showcaseKey] = null;
  }
  if (!showcase) return;
  const track = showcase.querySelector(".feature-track");
  const viewport = showcase.querySelector(".feature-viewport");
  if (!track) return;

  const total = list.length;
  const dots = Array.from(showcase.querySelectorAll("[data-feat-dot]"));
  const counterText = showcase.querySelector(".feature-counter-text");
  const autoBar = showcase.querySelector(".feature-progress-bar");
  const autoToggle = showcase.querySelector(".feature-autoplay-btn");
  const prevBtn = showcase.querySelector(".feature-nav-prev");
  const nextBtn = showcase.querySelector(".feature-nav-next");

  const INTERVAL_MS = 5000;
  let current = 0;
  let userPaused = false;
  let hoverPaused = false;
  let modalPaused = false;

  function restartProgressAnim() {
    if (!autoBar) return;
    autoBar.style.transition = "none";
    autoBar.style.width = "0%";
    if (userPaused || hoverPaused || modalPaused || total <= 1) return;
    void autoBar.offsetWidth;
    autoBar.style.transition = `width ${INTERVAL_MS}ms linear`;
    autoBar.style.width = "100%";
  }

  function scheduleTimer() {
    if (featureAutoTimers[showcaseKey]) {
      clearInterval(featureAutoTimers[showcaseKey]);
      featureAutoTimers[showcaseKey] = null;
    }
    if (total <= 1 || userPaused || hoverPaused || modalPaused) {
      restartProgressAnim();
      return;
    }
    restartProgressAnim();
    featureAutoTimers[showcaseKey] = setInterval(() => {
      goTo((current + 1) % total);
    }, INTERVAL_MS);
  }

  function goTo(idx) {
    current = ((idx % total) + total) % total;
    track.style.transform = `translateX(-${current * 100}%)`;
    if (counterText) counterText.textContent = `${current + 1} / ${total}`;
    dots.forEach((d, i) => {
      const active = i === current;
      d.classList.toggle("active", active);
      if (active) d.setAttribute("aria-current", "true");
      else d.removeAttribute("aria-current");
    });
    scheduleTimer();
  }

  if (prevBtn) prevBtn.addEventListener("click", () => goTo(current - 1));
  if (nextBtn) nextBtn.addEventListener("click", () => goTo(current + 1));
  dots.forEach((d, i) => d.addEventListener("click", () => goTo(i)));

  if (autoToggle) {
    autoToggle.addEventListener("click", () => {
      userPaused = !userPaused;
      autoToggle.textContent = userPaused ? t("feat.autoPlay") : t("feat.autoPause");
      scheduleTimer();
    });
  }

  showcase.addEventListener("mouseenter", () => {
    hoverPaused = true;
    scheduleTimer();
  });
  showcase.addEventListener("mouseleave", () => {
    hoverPaused = false;
    scheduleTimer();
  });

  if (viewport && total > 1) {
    let startX = 0;
    let startY = 0;
    viewport.addEventListener(
      "touchstart",
      (e) => {
        if (e.touches.length !== 1) return;
        startX = e.touches[0].clientX;
        startY = e.touches[0].clientY;
        hoverPaused = true;
        scheduleTimer();
      },
      { passive: true }
    );
    viewport.addEventListener(
      "touchend",
      (e) => {
        hoverPaused = false;
        if (e.changedTouches.length) {
          const dx = e.changedTouches[0].clientX - startX;
          const dy = e.changedTouches[0].clientY - startY;
          if (Math.abs(dx) > 40 && Math.abs(dx) > Math.abs(dy)) {
            if (dx < 0) goTo(current + 1);
            else goTo(current - 1);
            return;
          }
        }
        scheduleTimer();
      },
      { passive: true }
    );
  }

  showcase.querySelectorAll("[data-feat-img]").forEach((imgEl) => {
    imgEl.addEventListener("click", () => {
      const idx = Number(imgEl.dataset.featImg || current);
      const f = list[idx];
      if (!f?.imageUrl) return;
      const lb = ensureFeatureLightbox();
      modalPaused = true;
      scheduleTimer();
      lb.querySelector("#flbTitle").textContent = f.title || "";
      lb.querySelector("#flbImg").src = f.imageUrl;
      lb.querySelector("#flbImg").alt = f.title || "";
      featureLightboxState = {
        onClose: () => {
          modalPaused = false;
          scheduleTimer();
        }
      };
      lb.classList.add("open");
      document.body.style.overflow = "hidden";
    });
  });

  if (total > 1) {
    scheduleTimer();
  }
}

function renderFeatures(site) {
  const appList = Array.isArray(site?.appFeatures)
    ? site.appFeatures
    : Array.isArray(site?.features)
      ? site.features
      : [];
  const installerList = Array.isArray(site?.installerFeatures)
    ? site.installerFeatures
    : DEFAULT_INSTALLER_FEATURES;

  renderFeatureShowcase("appFeaturesSection", "appFeatureGrid", appList, "app", "JAECOO MEDIA APP");
  renderFeatureShowcase("installerFeaturesSection", "installerFeatureGrid", installerList, "installer", "JAECOO STUDIO INSTALLER");
}

function renderHeroAndSections(site) {
  document.getElementById("heroBadge").textContent = site?.hero?.badge || "";
  document.getElementById("heroTitle").textContent = site?.hero?.title || "";
  document.getElementById("heroSubtitle").textContent = site?.hero?.subtitle || "";

  document.getElementById("downloadsSectionTitle").textContent =
    site?.downloadsSection?.title || "เลือกตัวติดตั้งตามอุปกรณ์ของคุณ";
  document.getElementById("downloadsSectionSubtitle").textContent =
    site?.downloadsSection?.subtitle || "ลิงก์ทุกตัวอัปเดตตรงกับเวอร์ชันล่าสุดที่ตั้งค่าไว้ในระบบหลังบ้าน";

  document.getElementById("appFeaturesSectionTitle").textContent =
    site?.appFeaturesSection?.title || "ความสามารถหลักของ Jaecoo Media (Application บนจอ)";
  document.getElementById("appFeaturesSectionSubtitle").textContent =
    site?.appFeaturesSection?.subtitle ||
    site?.featuresSection?.subtitle ||
    "ออกแบบมาเพื่อหน้าจอรถ Jaecoo J5 โดยเฉพาะ ใช้งานง่าย ลื่นไหล และดูได้ทั้ง TV / M3U / YouTube / Radio";

  document.getElementById("installerFeaturesSectionTitle").textContent =
    site?.installerFeaturesSection?.title || "ความสามารถหลักของ Jaecoo Studio (ตัว Installer)";
  document.getElementById("installerFeaturesSectionSubtitle").textContent =
    site?.installerFeaturesSection?.subtitle ||
    "ติดตั้งแอป ตั้งสิทธิ์ Device Owner และสำรองข้อมูลเข้าศูนย์ผ่าน Wi-Fi ได้ง่ายๆ โดยไม่ต้องใช้สาย USB";

  const cleanSupportTitle = (site?.support?.title || "สนับสนุนผู้พัฒนา").replace(/\s*&\s*ติดต่อสอบถาม/g, "").trim();
  document.getElementById("supportTitle").textContent = cleanSupportTitle || "สนับสนุนผู้พัฒนา";
  document.getElementById("supportDesc").textContent = site?.support?.description || "";
  const link = document.getElementById("supportLink");
  if (site?.support?.contactUrl) {
    link.textContent = `🔗 ${site?.support?.contactText || "GitHub"}`;
    link.href = site.support.contactUrl;
    link.style.display = "inline-flex";
  } else {
    link.style.display = "none";
  }
  const tipsBtn = document.querySelector('#supportBox a[href="./faq.html"]');
  if (tipsBtn) tipsBtn.textContent = t("support.tipsBtn", getActiveLang());
}

let renderSeq = 0;

function applyHomeView(data, source, lang) {
  applySharedChrome(data.site, lang);
  renderHeroAndSections(data.site);
  renderDetectedCard(data, source);
  renderDownloadGrid(data, source);
  bindOptimisticDownloadCounters();
  renderFeatures(data.site);
}

async function renderPage(rawData, source, lang) {
  const token = ++renderSeq;
  const homeInput =
    rawData?.site && !Array.isArray(rawData.site.installerFeatures)
      ? {
          ...rawData,
          site: {
            ...rawData.site,
            installerFeatures: DEFAULT_INSTALLER_FEATURES.map((f) => ({ ...f }))
          }
        }
      : rawData;

  const opts = { scopes: ["site", "activeReleases"] };
  // 1) Instant synchronous render (0ms static UI + manual EN + cached translations)
  const syncData = getLocalizedSiteDataSync(homeInput, lang, opts);
  applyHomeView(syncData, source, lang);

  if (lang !== "en") return;

  // 2) Background/async translation for any remaining uncached Thai strings on homepage
  const localizedData = await getLocalizedSiteData(homeInput, lang, opts);
  if (token !== renderSeq) return;
  applyHomeView(localizedData, source, lang);
}

async function main() {
  const [{ data: rawData, source, localeMeta }, stats] = await Promise.all([loadSiteData(), loadDownloadStats()]);
  downloadCounts = stats;

  const initialLang = initLangToggle(localeMeta, async (nextLang) => {
    await renderPage(rawData, source, nextLang);
  });

  await renderPage(rawData, source, initialLang);
  bindCoffeeClickTracking("หน้าแรก");
  if (source === "api") {
    trackEvent("page_view", "/index.html", { label: "หน้าแรก (ดาวน์โหลด)" });
  }
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดข้อมูลเว็บไม่สำเร็จ กรุณาลองรีเฟรช");
});
