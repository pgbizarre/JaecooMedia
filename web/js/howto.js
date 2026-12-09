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

function renderTabs() {
  const tabsEl = document.getElementById("categoryTabs");
  const cats = siteData?.howto?.categories || [];
  const catBtns = cats
    .map(
      (c) =>
        `<button class="tab-pill ${activeCategory === c.id ? "active" : ""}" data-cat="${escapeHtml(c.id)}">${escapeHtml(c.icon || "")} ${escapeHtml(c.title)}</button>`
    )
    .join("");
  tabsEl.innerHTML = catBtns;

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

function renderSteps() {
  const cats = siteData?.howto?.categories || [];
  const catMap = Object.fromEntries(cats.map((c) => [c.id, c]));
  const headerEl = document.getElementById("categoryHeader");
  const listEl = document.getElementById("stepList");
  const q = searchQuery.trim().toLowerCase();

  if (!q && activeCategory && catMap[activeCategory]) {
    const c = catMap[activeCategory];
    headerEl.innerHTML = `<h2 style="font-size:15.5px;">${escapeHtml(c.icon || "")} ${escapeHtml(c.title)}</h2><p style="color:var(--muted);font-size:11.5px;">${escapeHtml(c.description || "")}</p>`;
  } else {
    headerEl.innerHTML = "";
  }

  const steps = (siteData?.howto?.steps || []).filter((s) => {
    if (q) {
      return `${s.title} ${s.body} ${s.callout}`.toLowerCase().includes(q);
    }
    return !activeCategory || s.category === activeCategory;
  });

  if (steps.length === 0) {
    listEl.innerHTML = `<div class="glass-card" style="padding:18px;color:var(--muted);">ไม่พบขั้นตอนที่ตรงกับคำค้นหา</div>`;
    return;
  }

  listEl.innerHTML = steps
    .map((s, idx) => {
      const cat = catMap[s.category];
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
            ${cat && q ? `<span class="badge" style="margin-bottom:6px;">${escapeHtml(cat.icon || "")} ${escapeHtml(cat.title)}</span>` : ""}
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

function renderFaqs() {
  const faqEl = document.getElementById("faqList");
  const q = searchQuery.trim().toLowerCase();
  const faqs = (siteData?.howto?.faqs || []).filter((f) => {
    if (!q) return true;
    return `${f.question} ${f.answer}`.toLowerCase().includes(q);
  });

  faqEl.innerHTML = faqs
    .map((f, idx) => {
      const imgHtml = f.imageUrl
        ? `<img class="step-media" src="${escapeHtml(f.imageUrl)}" alt="${escapeHtml(f.question)}" loading="lazy" />`
        : "";
      return `
        <details class="glass-card faq-item" ${idx === 0 ? "open" : ""}>
          <summary>${escapeHtml(f.question)} <span>▾</span></summary>
          <p>${escapeHtml(f.answer).replaceAll("\n", "<br/>")}</p>
          ${imgHtml}
        </details>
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

  const cats = data.howto?.categories || [];
  const validCats = new Set(cats.map((c) => c.id));
  if (tab && validCats.has(tab)) {
    activeCategory = tab;
  } else {
    activeCategory = cats[0]?.id || "";
  }

  if (source === "api") {
    trackEvent("page_view", "/how-to.html", { label: "คู่มือ How-To" });
    const initCat = cats.find((c) => c.id === activeCategory);
    if (activeCategory) {
      trackEvent("howto_tab", activeCategory, { label: initCat ? initCat.title : activeCategory });
    }
  }

  document.getElementById("howtoSearch").addEventListener("input", (e) => {
    searchQuery = e.target.value;
    renderSteps();
    renderFaqs();
  });

  renderTabs();
  renderSteps();
  renderFaqs();
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดคู่มือไม่สำเร็จ");
});
