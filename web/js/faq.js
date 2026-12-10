import {
  applySharedChrome,
  bindCoffeeClickTracking,
  escapeHtml,
  initThemeToggle,
  loadSiteData,
  showToast,
  trackEvent
} from "./store.js";

initThemeToggle();

let siteData = null;
let searchQuery = "";
let activeTagId = "all";

function getVisibleFaqs() {
  return (siteData?.howto?.faqs || []).filter((f) => !f.hidden);
}

function getAllTags() {
  return Array.isArray(siteData?.howto?.faqTags) ? siteData.howto.faqTags : [];
}

function renderTagTabs() {
  const wrap = document.getElementById("faqTagTabs");
  if (!wrap) return;

  const visibleFaqs = getVisibleFaqs();
  const tags = getAllTags();

  const tagsWithCount = tags
    .map((t) => ({
      ...t,
      count: visibleFaqs.filter((f) => Array.isArray(f.tags) && f.tags.includes(t.id)).length
    }))
    .filter((t) => t.count > 0);

  if (tagsWithCount.length === 0) {
    wrap.innerHTML = "";
    wrap.style.display = "none";
    activeTagId = "all";
    return;
  }

  wrap.style.display = "flex";
  if (activeTagId !== "all" && !tagsWithCount.some((t) => t.id === activeTagId)) {
    activeTagId = "all";
  }

  const pills = [
    `<button type="button" class="tab-pill ${activeTagId === "all" ? "active" : ""}" data-tag="all">🎯 ทั้งหมด <span class="tip-pill-count">${visibleFaqs.length}</span></button>`,
    ...tagsWithCount.map(
      (t) =>
        `<button type="button" class="tab-pill ${activeTagId === t.id ? "active" : ""}" data-tag="${escapeHtml(t.id)}">${escapeHtml(t.icon || "🏷")} ${escapeHtml(t.name)} <span class="tip-pill-count">${t.count}</span></button>`
    )
  ];

  wrap.innerHTML = pills.join("");
  wrap.querySelectorAll(".tab-pill").forEach((btn) => {
    btn.addEventListener("click", () => {
      activeTagId = btn.dataset.tag || "all";
      updateUrlTagParam(activeTagId);
      renderTagTabs();
      renderFaqs();
    });
  });
}

function updateUrlTagParam(tagId) {
  try {
    const url = new URL(window.location.href);
    if (!tagId || tagId === "all") {
      url.searchParams.delete("tag");
    } else {
      url.searchParams.set("tag", tagId);
    }
    window.history.replaceState({}, "", url.toString());
  } catch (_) {}
}

function renderFaqs() {
  const faqEl = document.getElementById("faqList");
  const statusEl = document.getElementById("faqFilterStatus");
  const q = searchQuery.trim().toLowerCase();
  const tags = getAllTags();
  const tagMap = new Map(tags.map((t) => [t.id, t]));
  const visibleFaqs = getVisibleFaqs();

  const faqs = visibleFaqs.filter((f) => {
    const itemTagIds = Array.isArray(f.tags) ? f.tags : [];
    if (activeTagId !== "all" && !itemTagIds.includes(activeTagId)) {
      return false;
    }
    if (!q) return true;
    const tagNames = itemTagIds
      .map((id) => tagMap.get(id)?.name || "")
      .join(" ");
    return `${f.question || ""} ${f.answer || ""} ${tagNames}`.toLowerCase().includes(q);
  });

  if (statusEl) {
    if (activeTagId !== "all" || q) {
      const activeTag = tagMap.get(activeTagId);
      const tagText = activeTag ? `หัวข้อ: ${activeTag.icon || "🏷"} ${activeTag.name}` : "";
      const qText = q ? `คำค้นหา: "${searchQuery.trim()}"` : "";
      const parts = [tagText, qText].filter(Boolean).join(" • ");
      statusEl.classList.remove("hidden");
      statusEl.innerHTML = `
        <span>แสดง <strong>${faqs.length}</strong> จาก ${visibleFaqs.length} Tips${parts ? ` (${escapeHtml(parts)})` : ""}</span>
        <button type="button" id="clearTipFilterBtn" class="btn btn-sm">✕ แสดงทั้งหมด</button>
      `;
      document.getElementById("clearTipFilterBtn")?.addEventListener("click", () => {
        activeTagId = "all";
        searchQuery = "";
        const input = document.getElementById("faqSearch");
        if (input) input.value = "";
        updateUrlTagParam("all");
        renderTagTabs();
        renderFaqs();
      });
    } else {
      statusEl.classList.add("hidden");
      statusEl.innerHTML = "";
    }
  }

  if (faqs.length === 0) {
    faqEl.innerHTML = `<div class="glass-card" style="padding:18px;color:var(--muted);">ไม่พบ Tips ที่ตรงกับหัวข้อหรือคำค้นหา</div>`;
    return;
  }

  faqEl.innerHTML = faqs
    .map((f, idx) => {
      const itemTags = (Array.isArray(f.tags) ? f.tags : [])
        .map((tid) => tagMap.get(tid))
        .filter(Boolean);

      const tagsRowHtml = itemTags.length
        ? `<div class="tip-card-tags">${itemTags
            .map(
              (t) =>
                `<button type="button" class="tip-chip tip-chip-btn ${activeTagId === t.id ? "active" : ""}" data-tag="${escapeHtml(t.id)}">${escapeHtml(t.icon || "🏷")} ${escapeHtml(t.name)}</button>`
            )
            .join("")}</div>`
        : "";

      const imgHtml = f.imageUrl
        ? `<img class="step-media" src="${escapeHtml(f.imageUrl)}" alt="${escapeHtml(f.question)}" loading="lazy" />`
        : "";

      return `
        <details class="glass-card faq-item" ${idx === 0 ? "open" : ""}>
          <summary>
            <div class="faq-summary-main">
              <span class="faq-summary-title">${escapeHtml(f.question)}</span>
              ${tagsRowHtml}
            </div>
            <span class="faq-summary-arrow">▾</span>
          </summary>
          <p>${escapeHtml(f.answer).replaceAll("\n", "<br/>")}</p>
          ${imgHtml}
        </details>
      `;
    })
    .join("");

  faqEl.querySelectorAll(".tip-chip-btn").forEach((chip) => {
    chip.addEventListener("click", (e) => {
      e.preventDefault();
      e.stopPropagation();
      const clickedTag = chip.dataset.tag;
      activeTagId = activeTagId === clickedTag ? "all" : clickedTag;
      updateUrlTagParam(activeTagId);
      renderTagTabs();
      renderFaqs();
    });
  });
}

async function main() {
  const { data, source } = await loadSiteData();
  siteData = data;
  applySharedChrome(data.site);
  bindCoffeeClickTracking("Tips");

  const faqMeta = data.howto?.faqSection || {};
  if (faqMeta.title) document.getElementById("faqPageTitle").textContent = faqMeta.title;
  if (faqMeta.subtitle) document.getElementById("faqPageSubtitle").textContent = faqMeta.subtitle;

  const urlTag = new URLSearchParams(window.location.search).get("tag");
  if (urlTag) activeTagId = urlTag;

  if (source === "api") {
    trackEvent("page_view", "/faq.html", { label: "Tips🎯" });
  }

  document.getElementById("faqSearch").addEventListener("input", (e) => {
    searchQuery = e.target.value;
    renderFaqs();
  });

  renderTagTabs();
  renderFaqs();
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดหน้า Tips ไม่สำเร็จ");
});
