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

function renderFaqs() {
  const faqEl = document.getElementById("faqList");
  const q = searchQuery.trim().toLowerCase();
  const faqs = (siteData?.howto?.faqs || []).filter((f) => {
    if (f.hidden) return false;
    if (!q) return true;
    return `${f.question} ${f.answer}`.toLowerCase().includes(q);
  });

  if (faqs.length === 0) {
    faqEl.innerHTML = `<div class="glass-card" style="padding:18px;color:var(--muted);">ไม่พบคำถามที่ตรงกับคำค้นหา</div>`;
    return;
  }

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
  const { data, source } = await loadSiteData();
  siteData = data;
  applySharedChrome(data.site);
  bindCoffeeClickTracking("FAQ");

  const faqMeta = data.howto?.faqSection || {};
  if (faqMeta.title) document.getElementById("faqPageTitle").textContent = faqMeta.title;
  if (faqMeta.subtitle) document.getElementById("faqPageSubtitle").textContent = faqMeta.subtitle;

  if (source === "api") {
    trackEvent("page_view", "/faq.html", { label: "FAQ❓" });
  }

  document.getElementById("faqSearch").addEventListener("input", (e) => {
    searchQuery = e.target.value;
    renderFaqs();
  });

  renderFaqs();
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดหน้า FAQ ไม่สำเร็จ");
});
