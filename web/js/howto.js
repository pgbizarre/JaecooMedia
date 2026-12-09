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
let activeCategory = "";
let searchQuery = "";

function getVisibleCategories() {
  return (siteData?.howto?.categories || []).filter((c) => !c.hidden);
}

function renderTabs() {
  const tabsEl = document.getElementById("categoryTabs");
  const cats = getVisibleCategories();
  tabsEl.innerHTML = cats
    .map(
      (c) =>
        `<button class="tab-pill ${activeCategory === c.id ? "active" : ""}" data-cat="${escapeHtml(c.id)}">${escapeHtml(c.icon || "")} ${escapeHtml(c.title)}</button>`
    )
    .join("");

  tabsEl.querySelectorAll(".tab-pill").forEach((btn) => {
    btn.addEventListener("click", () => {
      activeCategory = btn.getAttribute("data-cat") || cats[0]?.id || "";
      const chosen = cats.find((c) => c.id === activeCategory);
      trackEvent("howto_tab", activeCategory, { label: chosen ? chosen.title : activeCategory });
      renderTabs();
      renderSteps();
    });
  });
}

function resolveStepsForCategory(catId, allCatsMap, allSteps) {
  const cat = allCatsMap[catId];
  if (!cat) return [];

  // Build ordered unique chain: [...prependCategories, catId]
  const orderedIds = [];
  const seen = new Set();
  const prepends = Array.isArray(cat.prependCategories) ? cat.prependCategories : [];
  for (const pid of prepends) {
    if (pid && pid !== catId && allCatsMap[pid] && !seen.has(pid)) {
      seen.add(pid);
      orderedIds.push(pid);
    }
  }
  if (!seen.has(catId)) {
    seen.add(catId);
    orderedIds.push(catId);
  }

  const collected = [];
  for (const id of orderedIds) {
    for (const s of allSteps) {
      if (s.hidden) continue;
      if (s.category === id) {
        collected.push({ step: s, sourceCatId: id, isPrepended: id !== catId });
      }
    }
  }
  return collected;
}

function renderSteps() {
  const allCats = siteData?.howto?.categories || [];
  const catMap = Object.fromEntries(allCats.map((c) => [c.id, c]));
  const allSteps = siteData?.howto?.steps || [];
  const headerEl = document.getElementById("categoryHeader");
  const listEl = document.getElementById("stepList");
  const q = searchQuery.trim().toLowerCase();

  if (!q && activeCategory && catMap[activeCategory]) {
    const c = catMap[activeCategory];
    headerEl.innerHTML = `<h2 style="font-size:15.5px;">${escapeHtml(c.icon || "")} ${escapeHtml(c.title)}</h2><p style="color:var(--muted);font-size:11.5px;">${escapeHtml(c.description || "")}</p>`;
  } else {
    headerEl.innerHTML = "";
  }

  let itemsToRender = [];
  let hasMultipleSources = false;

  if (q) {
    // Search across all visible (non-hidden) steps belonging to visible or prepended categories
    const visibleCats = getVisibleCategories();
    const reachableCatIds = new Set();
    for (const vc of visibleCats) {
      reachableCatIds.add(vc.id);
      for (const pid of vc.prependCategories || []) reachableCatIds.add(pid);
    }
    itemsToRender = allSteps
      .filter((s) => !s.hidden && reachableCatIds.has(s.category))
      .filter((s) => `${s.title} ${s.body} ${s.callout}`.toLowerCase().includes(q))
      .map((s) => ({ step: s, sourceCatId: s.category, isPrepended: false }));
    hasMultipleSources = true;
  } else if (activeCategory) {
    itemsToRender = resolveStepsForCategory(activeCategory, catMap, allSteps);
    const uniqueSources = new Set(itemsToRender.map((x) => x.sourceCatId));
    hasMultipleSources = uniqueSources.size > 1;
  }

  if (itemsToRender.length === 0) {
    listEl.innerHTML = `<div class="glass-card" style="padding:18px;color:var(--muted);">ไม่พบขั้นตอนที่ตรงกับคำค้นหา หรือยังไม่มีขั้นตอนที่เปิดแสดงผล</div>`;
    return;
  }

  listEl.innerHTML = itemsToRender
    .map(({ step: s, sourceCatId, isPrepended }, idx) => {
      const cat = catMap[sourceCatId];
      const sourceBadge =
        cat && hasMultipleSources
          ? `<span class="badge ${isPrepended ? "amber" : "cyan"}" style="margin-bottom:6px;">${escapeHtml(cat.icon || "")} ${escapeHtml(cat.title)}</span>`
          : "";
      const calloutHtml = s.callout
        ? `<div class="callout ${s.calloutType === "info" ? "info" : ""}">💡 ${escapeHtml(s.callout)}</div>`
        : "";
      const imgHtml = s.imageUrl
        ? `<img class="step-media" src="${escapeHtml(s.imageUrl)}" alt="${escapeHtml(s.title)}" loading="lazy" />`
        : "";
      const videoHtml = s.videoUrl
        ? `<div style="margin-top:8px;"><a class="btn btn-sm btn-cyan" href="${escapeHtml(s.videoUrl)}" target="_blank" rel="noopener">▶️ เปิดดูวิดีโอสอนขั้นตอนนี้</a></div>`
        : "";

      return `
        <article class="glass-card step-card">
          <div class="step-num">${idx + 1}</div>
          <div class="step-body">
            ${sourceBadge}
            <h3>${escapeHtml(s.title)}</h3>
            <p>${escapeHtml(s.body).replaceAll("\n", "<br/>")}</p>
            ${calloutHtml}
            ${imgHtml}
            ${videoHtml}
          </div>
        </article>
      `;
    })
    .join("");
}

async function main() {
  const params = new URLSearchParams(window.location.search);
  const tab = params.get("tab");

  const { data, source } = await loadSiteData();
  siteData = data;
  applySharedChrome(data.site);
  bindCoffeeClickTracking("How-To");

  const visibleCats = getVisibleCategories();
  const validCats = new Set(visibleCats.map((c) => c.id));
  if (tab && validCats.has(tab)) {
    activeCategory = tab;
  } else {
    activeCategory = visibleCats[0]?.id || "";
  }

  if (source === "api") {
    trackEvent("page_view", "/how-to.html", { label: "คู่มือ How-To" });
    const initCat = visibleCats.find((c) => c.id === activeCategory);
    if (activeCategory) {
      trackEvent("howto_tab", activeCategory, { label: initCat ? initCat.title : activeCategory });
    }
  }

  document.getElementById("howtoSearch").addEventListener("input", (e) => {
    searchQuery = e.target.value;
    renderSteps();
  });

  renderTabs();
  renderSteps();
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดคู่มือไม่สำเร็จ");
});
