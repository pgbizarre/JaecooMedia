import {
  PLATFORM_LABELS,
  applySharedChrome,
  detectUserPlatform,
  escapeHtml,
  formatBytes,
  formatDateTh,
  getActiveRelease,
  initThemeToggle,
  loadSiteData,
  showToast
} from "./store.js";

initThemeToggle();

const HOWTO_TAB_MAP = {
  macos: "macos",
  windows: "windows",
  android_installer: "android",
  android_media: "prepare"
};

function renderDetectedCard(data) {
  const platform = detectUserPlatform();
  const meta = PLATFORM_LABELS[platform];
  const rel = getActiveRelease(data, platform);

  const titleEl = document.getElementById("detectedTitle");
  const subEl = document.getElementById("detectedSub");
  const verEl = document.getElementById("detectedVersion");
  const sizeEl = document.getElementById("detectedSize");
  const dlBtn = document.getElementById("detectedDownloadBtn");
  const heroBtn = document.getElementById("primaryHeroBtn");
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
    heroBtn.textContent = `📖 ดูวิธีติดตั้ง (${meta.name})`;
    heroBtn.href = howtoBtn.href;
    return;
  }

  titleEl.textContent = `${meta.icon} ${rel.label}`;
  subEl.textContent = `${rel.fileName} • ${rel.requirements || ""}`;
  verEl.textContent = `เวอร์ชัน: v${rel.version}`;
  sizeEl.textContent = `ขนาด: ${formatBytes(rel.sizeBytes, true)}`;

  dlBtn.href = rel.downloadUrl;
  dlBtn.setAttribute("download", rel.fileName || "");
  dlBtn.textContent = `⬇️ ดาวน์โหลด ${rel.fileName}`;

  heroBtn.href = rel.downloadUrl;
  heroBtn.setAttribute("download", rel.fileName || "");
  heroBtn.textContent = `⬇️ ดาวน์โหลดสำหรับ ${meta.name} (v${rel.version})`;
}

function renderDownloadGrid(data) {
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

      const actionHtml = isReady
        ? `<a class="btn btn-primary" href="${escapeHtml(rel.downloadUrl)}" download="${escapeHtml(rel.fileName)}">⬇️ ดาวน์โหลด (${escapeHtml(meta.ext)})</a>`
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
            <div>ขนาด: <strong>${formatBytes(rel.sizeBytes, isReady)}</strong> • อัปเดต: ${formatDateTh(rel.uploadedAt)}</div>
          </div>
          <div class="dl-card-actions">
            ${actionHtml}
            <div style="display:flex;gap:6px;">
              <a class="btn btn-sm" style="flex:1;" href="./how-to.html?tab=${howtoTab}">📖 วิธีติดตั้ง</a>
              <button class="btn btn-sm copy-link-btn" data-url="${escapeHtml(rel.downloadUrl)}" ${isReady ? "" : "disabled"}>🔗 คัดลอกลิงก์</button>
            </div>
          </div>
        </article>
      `;
    })
    .join("");

  grid.querySelectorAll(".copy-link-btn").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const raw = btn.getAttribute("data-url") || "";
      const fullUrl = raw.startsWith("http") ? raw : new URL(raw, window.location.origin).href;
      try {
        await navigator.clipboard.writeText(fullUrl);
        showToast("คัดลอกลิงก์ดาวน์โหลดแล้ว");
      } catch {
        showToast(fullUrl);
      }
    });
  });
}

function renderFeatures(site) {
  const grid = document.getElementById("featureGrid");
  const list = site?.features || [];
  grid.innerHTML = list
    .map((f) => {
      const imgHtml = f.imageUrl
        ? `<img class="feature-img" src="${escapeHtml(f.imageUrl)}" alt="${escapeHtml(f.title)}" loading="lazy" />`
        : "";
      return `
        <div class="glass-card feature-card">
          ${imgHtml}
          <h3>${escapeHtml(f.title)}</h3>
          <p>${escapeHtml(f.description)}</p>
        </div>
      `;
    })
    .join("");
}

function renderHeroAndSections(site, source) {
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

  const qr = document.getElementById("supportQrImg");
  if (site?.support?.qrImage) {
    qr.src = site.support.qrImage;
    qr.style.display = "block";
  } else {
    qr.style.display = "none";
  }

  const badge = document.getElementById("dataSourceBadge");
  badge.textContent = source === "api" ? "Live Config • เชื่อมต่อหลังบ้านแล้ว" : "Static Preview Mode";
}

async function main() {
  const { data, source } = await loadSiteData();
  applySharedChrome(data.site);
  renderHeroAndSections(data.site, source);
  renderDetectedCard(data);
  renderDownloadGrid(data);
  renderFeatures(data.site);
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดข้อมูลเว็บไม่สำเร็จ กรุณาลองรีเฟรช");
});
