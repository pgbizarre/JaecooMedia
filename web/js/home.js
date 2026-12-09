import {
  PLATFORM_LABELS,
  applySharedChrome,
  bindCoffeeClickTracking,
  detectUserPlatform,
  escapeHtml,
  formatBytes,
  getActiveRelease,
  initThemeToggle,
  loadSiteData,
  showToast,
  trackEvent
} from "./store.js";

initThemeToggle();

const HOWTO_TAB_MAP = {
  macos: "macos",
  windows: "windows",
  android_installer: "android",
  android_media: "prepare"
};

function resolveDownloadHref(platform, rel, source) {
  if (source === "api") {
    return `/api/download/${encodeURIComponent(platform)}`;
  }
  return rel.downloadUrl;
}

function renderDetectedCard(data, source) {
  const platform = detectUserPlatform();
  const meta = PLATFORM_LABELS[platform];
  const rel = getActiveRelease(data, platform);

  const titleEl = document.getElementById("detectedTitle");
  const subEl = document.getElementById("detectedSub");
  const verEl = document.getElementById("detectedVersion");
  const sizeEl = document.getElementById("detectedSize");
  const dlBtn = document.getElementById("detectedDownloadBtn");
  const howtoBtn = document.getElementById("detectedHowtoBtn");

  howtoBtn.href = `./how-to.html?tab=${HOWTO_TAB_MAP[platform] || "prepare"}`;

  if (!rel || rel.available === false) {
    titleEl.textContent = `${meta.icon} ${meta.name} (${meta.ext})`;
    subEl.textContent = "เวอร์ชันสำหรับอุปกรณ์นี้กำลังรออัปโหลดไฟล์";
    verEl.textContent = `เวอร์ชัน: ${rel?.version || "-"}`;
    sizeEl.textContent = "สถานะ: รออัปโหลดไฟล์";
    dlBtn.textContent = "⏳ เร็วๆ นี้ (กำลังอัปเดตไฟล์)";
    dlBtn.href = "#downloads";
    dlBtn.className = "btn";
    return;
  }

  titleEl.textContent = `${meta.icon} ${rel.label}`;
  subEl.textContent = `${rel.fileName} • ${rel.requirements || ""}`;
  verEl.textContent = `เวอร์ชัน: v${rel.version}`;
  sizeEl.textContent = `ขนาด: ${formatBytes(rel.sizeBytes, true)}`;

  dlBtn.href = resolveDownloadHref(platform, rel, source);
  dlBtn.textContent = `⬇️ ดาวน์โหลด ${rel.fileName}`;
}

function renderDownloadGrid(data, source) {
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
            <span class="badge amber">ยังไม่มีไฟล์</span>
          </div>
          <div class="dl-title">${meta.name}</div>
          <div class="dl-sub">ยังไม่ได้เพิ่มไฟล์ในระบบ</div>
        </article>`;
      }

      const isReady = rel.available !== false && Boolean(rel.downloadUrl);
      const statusBadge = isReady
        ? `<span class="badge mint">v${escapeHtml(rel.version)} • พร้อมโหลด</span>`
        : `<span class="badge amber">v${escapeHtml(rel.version)} • รออัปโหลด</span>`;

      const dlHref = resolveDownloadHref(platform, rel, source);
      const actionHtml = isReady
        ? `<a class="btn btn-primary" href="${escapeHtml(dlHref)}">⬇️ ดาวน์โหลด (${escapeHtml(meta.ext)})</a>`
        : `<button class="btn" disabled>⏳ กำลังเตรียมไฟล์</button>`;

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
            <div>ไฟล์: <code>${escapeHtml(rel.fileName)}</code></div>
            <div>ขนาด: <strong>${formatBytes(rel.sizeBytes, isReady)}</strong></div>
          </div>
          <div class="dl-card-actions">
            ${actionHtml}
            <a class="btn btn-sm" href="./how-to.html?tab=${howtoTab}">📖 วิธีติดตั้ง</a>
          </div>
        </article>
      `;
    })
    .join("");
}

function extractLeadingEmoji(title) {
  const str = String(title || "").trim();
  const m = str.match(/^([\p{Emoji_Presentation}\p{Extended_Pictographic}]+)\s*/u);
  return m ? m[1] : "✨";
}

function renderFeatures(site) {
  const grid = document.getElementById("featureGrid");
  const list = site?.features || [];
  if (list.length === 0) {
    grid.innerHTML = "";
    return;
  }

  grid.classList.add("feature-showcase-host");
  const total = list.length;
  const isMulti = total > 1;

  const slidesHtml = list
    .map((f, idx) => {
      const icon = extractLeadingEmoji(f.title);
      const numLabel = String(idx + 1).padStart(2, "0");
      const totalLabel = String(total).padStart(2, "0");
      const mediaHtml = f.imageUrl
        ? `
          <div class="feature-stage has-image">
            <img class="feature-stage-img" src="${escapeHtml(f.imageUrl)}" alt="${escapeHtml(f.title)}" loading="${idx === 0 ? "eager" : "lazy"}" data-feat-img="${idx}" />
            <div class="carousel-zoom-hint">🔍 แตะเพื่อขยาย</div>
          </div>
        `
        : `
          <div class="feature-stage is-placeholder">
            <div class="feature-orb">${escapeHtml(icon)}</div>
            <div class="feature-stage-placeholder-tag">JAECOO J5 • FEATURE ${numLabel}</div>
          </div>
        `;

      return `
        <div class="feature-slide" data-slide-idx="${idx}">
          ${mediaHtml}
          <div class="feature-slide-caption">
            <div class="feature-slide-kicker">
              <span class="badge cyan">FEATURE ${numLabel} / ${totalLabel}</span>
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
      <button type="button" class="carousel-nav prev feature-nav-prev" aria-label="ความสามารถก่อนหน้า">‹</button>
      <button type="button" class="carousel-nav next feature-nav-next" aria-label="ความสามารถถัดไป">›</button>
    `
    : "";

  const footerHtml = isMulti
    ? `
      <div class="feature-showcase-footer">
        <div class="feature-progress-track">
          <div class="feature-progress-bar" id="featureAutoBar"></div>
        </div>
        <div class="feature-showcase-controls">
          <div class="carousel-dots feature-dots" role="tablist" aria-label="เลือกดูความสามารถ">
            ${list
              .map(
                (f, i) =>
                  `<button type="button" class="carousel-dot ${i === 0 ? "active" : ""}" data-feat-dot="${i}" title="${escapeHtml(f.title)}" aria-label="${escapeHtml(f.title)}" ${i === 0 ? 'aria-current="true"' : ""}></button>`
              )
              .join("")}
          </div>
          <div class="feature-controls-right">
            <span class="feature-counter-text" id="featureCounterText">1 / ${total}</span>
            <button type="button" class="btn btn-sm feature-autoplay-btn" id="featureAutoToggle" title="หยุด/เล่นสไลด์อัตโนมัติ">⏸ เลื่อนอัตโนมัติ</button>
          </div>
        </div>
      </div>
    `
    : "";

  grid.innerHTML = `
    <div class="glass-card feature-showcase" id="featureShowcase">
      <div class="feature-viewport" id="featureViewport">
        <div class="feature-track" id="featureTrack">${slidesHtml}</div>
        ${controlsHtml}
      </div>
      ${footerHtml}
    </div>
  `;

  initFeatureShowcase(list);
}

let featureAutoTimer = null;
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

function initFeatureShowcase(list) {
  if (featureAutoTimer) {
    clearInterval(featureAutoTimer);
    featureAutoTimer = null;
  }
  const showcase = document.getElementById("featureShowcase");
  const track = document.getElementById("featureTrack");
  const viewport = document.getElementById("featureViewport");
  if (!showcase || !track) return;

  const total = list.length;
  const dots = Array.from(showcase.querySelectorAll("[data-feat-dot]"));
  const counterText = document.getElementById("featureCounterText");
  const autoBar = document.getElementById("featureAutoBar");
  const autoToggle = document.getElementById("featureAutoToggle");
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
    if (featureAutoTimer) {
      clearInterval(featureAutoTimer);
      featureAutoTimer = null;
    }
    if (total <= 1 || userPaused || hoverPaused || modalPaused) {
      restartProgressAnim();
      return;
    }
    restartProgressAnim();
    featureAutoTimer = setInterval(() => {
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
      autoToggle.textContent = userPaused ? "▶ เล่นสไลด์ต่อ" : "⏸ เลื่อนอัตโนมัติ";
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

  // Touch swipe support on mobile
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

  // Click image to zoom in lightbox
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

function renderHeroAndSections(site) {
  document.getElementById("heroBadge").textContent = site?.hero?.badge || "";
  document.getElementById("heroTitle").textContent = site?.hero?.title || "";
  document.getElementById("heroSubtitle").textContent = site?.hero?.subtitle || "";

  document.getElementById("downloadsSectionTitle").textContent =
    site?.downloadsSection?.title || "เลือกตัวติดตั้งตามอุปกรณ์ของคุณ";
  document.getElementById("downloadsSectionSubtitle").textContent =
    site?.downloadsSection?.subtitle || "ลิงก์ทุกตัวอัปเดตตรงกับเวอร์ชันล่าสุดที่ตั้งค่าไว้ในระบบหลังบ้าน";

  document.getElementById("featuresSectionTitle").textContent =
    site?.featuresSection?.title || "ความสามารถหลักของ JaecooMedia & Studio";
  document.getElementById("featuresSectionSubtitle").textContent =
    site?.featuresSection?.subtitle || "ออกแบบมาเพื่อหน้าจอรถ Jaecoo J5 โดยเฉพาะ ใช้งานง่ายและปลอดภัยก่อนเข้าศูนย์";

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
}

async function main() {
  const { data, source } = await loadSiteData();
  applySharedChrome(data.site);
  renderHeroAndSections(data.site);
  renderDetectedCard(data, source);
  renderDownloadGrid(data, source);
  renderFeatures(data.site);
  bindCoffeeClickTracking("หน้าแรก");
  if (source === "api") {
    trackEvent("page_view", "/index.html", { label: "หน้าแรก (ดาวน์โหลด)" });
  }
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดข้อมูลเว็บไม่สำเร็จ กรุณาลองรีเฟรช");
});
