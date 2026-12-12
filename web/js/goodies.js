import {
  applySharedChrome,
  bindCoffeeClickTracking,
  escapeHtml,
  getLocalizedSiteData,
  initThemeToggle,
  loadSiteData,
  showToast,
  trackEvent
} from "./store.js";
import { getActiveLang, getLocalizedSiteDataSync, initLangToggle, t } from "./i18n.js";

initThemeToggle();

let siteData = null;
let activeCategory = "all";
let searchQuery = "";
let activeLightbox = null;

function getGoodiesData() {
  return siteData?.goodies || { section: {}, categories: [], items: [] };
}

function getVisibleItems() {
  const items = Array.isArray(getGoodiesData().items) ? getGoodiesData().items : [];
  return items.filter((item) => !item.hidden);
}

function getCategories() {
  const cats = Array.isArray(getGoodiesData().categories) ? getGoodiesData().categories : [];
  return cats;
}

function getItemImages(item) {
  if (Array.isArray(item?.images)) {
    return item.images.map((u) => String(u || "").trim()).filter(Boolean);
  }
  const single = String(item?.imageUrl || "").trim();
  return single ? [single] : [];
}

function getItemLinks(item) {
  if (Array.isArray(item?.links)) {
    return item.links
      .map((l) => ({
        label: String(l?.label || "").trim(),
        url: String(l?.url || "").trim(),
        style: l?.style === "secondary" ? "secondary" : "primary"
      }))
      .filter((l) => Boolean(l.url));
  }
  if (item?.linkUrl && String(item.linkUrl).trim()) {
    return [
      {
        label: String(item.linkLabel || "🔗 เปิดเว็บไซต์ / ดาวน์โหลด").trim(),
        url: String(item.linkUrl).trim(),
        style: "primary"
      }
    ];
  }
  return [];
}

function normalizeUrl(raw) {
  const u = String(raw || "").trim();
  if (!u) return "";
  if (/^(https?:\/\/|\/|\.\/)/i.test(u)) return u;
  return `https://${u}`;
}

function ensureLightbox() {
  let lb = document.getElementById("goodiesLightbox");
  if (lb) return lb;
  lb = document.createElement("div");
  lb.id = "goodiesLightbox";
  lb.className = "howto-lightbox";
  lb.innerHTML = `
    <div class="howto-lightbox-backdrop"></div>
    <div class="howto-lightbox-dialog" role="dialog" aria-modal="true" aria-label="ดูรูปขนาดเต็ม">
      <div class="howto-lightbox-top">
        <span class="howto-lightbox-title" id="glbTitle"></span>
        <div style="display:flex;align-items:center;gap:8px;">
          <span class="badge cyan" id="glbCounter">1 / 1</span>
          <button type="button" class="howto-lightbox-close" id="glbCloseBtn" aria-label="ปิด">✕</button>
        </div>
      </div>
      <div class="howto-lightbox-stage">
        <button type="button" class="carousel-nav prev" id="glbPrevBtn" aria-label="รูปก่อนหน้า">‹</button>
        <img id="glbImg" src="" alt="" />
        <button type="button" class="carousel-nav next" id="glbNextBtn" aria-label="รูปถัดไป">›</button>
      </div>
      <div class="carousel-dots" id="glbDots"></div>
    </div>
  `;
  document.body.appendChild(lb);

  const close = () => {
    lb.classList.remove("open");
    activeLightbox = null;
    document.body.style.overflow = "";
  };

  lb.querySelector(".howto-lightbox-backdrop").addEventListener("click", close);
  lb.querySelector("#glbCloseBtn").addEventListener("click", close);
  lb.querySelector("#glbPrevBtn").addEventListener("click", () => {
    if (activeLightbox && activeLightbox.index > 0) updateLightboxSlide(activeLightbox.index - 1);
  });
  lb.querySelector("#glbNextBtn").addEventListener("click", () => {
    if (activeLightbox && activeLightbox.index < activeLightbox.images.length - 1) {
      updateLightboxSlide(activeLightbox.index + 1);
    }
  });

  document.addEventListener("keydown", (e) => {
    if (!activeLightbox) return;
    if (e.key === "Escape") close();
    else if (e.key === "ArrowLeft" && activeLightbox.index > 0) updateLightboxSlide(activeLightbox.index - 1);
    else if (e.key === "ArrowRight" && activeLightbox.index < activeLightbox.images.length - 1) {
      updateLightboxSlide(activeLightbox.index + 1);
    }
  });
  return lb;
}

function updateLightboxSlide(nextIdx) {
  if (!activeLightbox) return;
  const lb = ensureLightbox();
  const { images, title, onSync } = activeLightbox;
  const idx = Math.max(0, Math.min(images.length - 1, nextIdx));
  activeLightbox.index = idx;

  lb.querySelector("#glbTitle").textContent = title || "";
  lb.querySelector("#glbImg").src = images[idx];
  lb.querySelector("#glbImg").alt = `${title || "รูปภาพ"} — รูปที่ ${idx + 1}`;

  const multi = images.length > 1;
  const counter = lb.querySelector("#glbCounter");
  const prevBtn = lb.querySelector("#glbPrevBtn");
  const nextBtn = lb.querySelector("#glbNextBtn");
  const dotsWrap = lb.querySelector("#glbDots");

  counter.style.display = multi ? "inline-flex" : "none";
  counter.textContent = `${idx + 1} / ${images.length}`;
  prevBtn.style.display = multi ? "flex" : "none";
  nextBtn.style.display = multi ? "flex" : "none";
  prevBtn.disabled = idx === 0;
  nextBtn.disabled = idx === images.length - 1;

  if (multi) {
    dotsWrap.style.display = "flex";
    dotsWrap.innerHTML = images
      .map(
        (_, i) =>
          `<button type="button" class="carousel-dot ${i === idx ? "active" : ""}" data-glb-dot="${i}" aria-label="รูปที่ ${i + 1}"></button>`
      )
      .join("");
    dotsWrap.querySelectorAll(".carousel-dot").forEach((d) =>
      d.addEventListener("click", () => updateLightboxSlide(Number(d.dataset.glbDot)))
    );
  } else {
    dotsWrap.style.display = "none";
    dotsWrap.innerHTML = "";
  }

  if (typeof onSync === "function") onSync(idx);
}

function openLightbox(images, startIdx, title, onSync) {
  const lb = ensureLightbox();
  activeLightbox = { images, index: startIdx, title, onSync };
  updateLightboxSlide(startIdx);
  lb.classList.add("open");
  document.body.style.overflow = "hidden";
}

function updateUrlCatParam(catId) {
  try {
    const url = new URL(window.location.href);
    if (!catId || catId === "all") url.searchParams.delete("cat");
    else url.searchParams.set("cat", catId);
    window.history.replaceState({}, "", url.toString());
  } catch (_) {}
}

function renderCategoryTabs() {
  const wrap = document.getElementById("goodiesCategoryTabs");
  if (!wrap) return;

  const visibleItems = getVisibleItems();
  const cats = getCategories()
    .map((c) => ({
      ...c,
      count: visibleItems.filter((item) => item.category === c.id).length
    }))
    .filter((c) => c.count > 0);

  if (cats.length === 0) {
    wrap.innerHTML = "";
    wrap.style.display = "none";
    activeCategory = "all";
    return;
  }

  wrap.style.display = "flex";
  if (activeCategory !== "all" && !cats.some((c) => c.id === activeCategory)) {
    activeCategory = "all";
  }

  const lang = getActiveLang();
  wrap.innerHTML = [
    `<button type="button" class="tab-pill ${activeCategory === "all" ? "active" : ""}" data-cat="all">${escapeHtml(t("goodies.all", lang))} <span class="tip-pill-count">${visibleItems.length}</span></button>`,
    ...cats.map(
      (c) =>
        `<button type="button" class="tab-pill ${activeCategory === c.id ? "active" : ""}" data-cat="${escapeHtml(c.id)}">${escapeHtml(c.icon || "⚡")} ${escapeHtml(c.name)} <span class="tip-pill-count">${c.count}</span></button>`
    )
  ].join("");

  wrap.querySelectorAll(".tab-pill").forEach((btn) => {
    btn.addEventListener("click", () => {
      activeCategory = btn.dataset.cat || "all";
      updateUrlCatParam(activeCategory);
      renderCategoryTabs();
      renderGoodiesGrid();
    });
  });
}

function buildCardMediaHtml(images, title, catIcon, cardIdx) {
  if (!images.length) {
    return `
      <div class="goodie-media-placeholder">
        <div class="goodie-media-orb">${escapeHtml(catIcon || "⚡")}</div>
      </div>
    `;
  }

  const lang = getActiveLang();
  const isMulti = images.length > 1;
  const slidesHtml = images
    .map(
      (url, i) => `
        <div class="goodie-media-slide">
          <img src="${escapeHtml(url)}" alt="${escapeHtml(title)} — #${i + 1}" loading="lazy" data-goodie-img="${i}" />
        </div>
      `
    )
    .join("");

  const controlsHtml = isMulti
    ? `
      <div class="carousel-counter">1 / ${images.length}</div>
      <button type="button" class="carousel-nav prev goodie-nav-prev" aria-label="${escapeHtml(t("howto.prevImg", lang))}" disabled>‹</button>
      <button type="button" class="carousel-nav next goodie-nav-next" aria-label="${escapeHtml(t("howto.nextImg", lang))}">›</button>
      <div class="goodie-media-dots">
        ${images
          .map(
            (_, i) =>
              `<button type="button" class="carousel-dot ${i === 0 ? "active" : ""}" data-goodie-dot="${i}" aria-label="#${i + 1}"></button>`
          )
          .join("")}
      </div>
    `
    : "";

  return `
    <div class="goodie-media-stage" data-goodie-carousel="${cardIdx}">
      <div class="goodie-media-track">${slidesHtml}</div>
      ${controlsHtml}
      <div class="carousel-zoom-hint">${escapeHtml(t("feat.zoomHint", lang))}</div>
    </div>
  `;
}

function renderGoodiesGrid() {
  const grid = document.getElementById("goodiesGrid");
  const statusEl = document.getElementById("goodiesFilterStatus");
  const visibleItems = getVisibleItems();
  const cats = getCategories();
  const catMap = new Map(cats.map((c) => [c.id, c]));
  const q = searchQuery.trim().toLowerCase();

  // Keep featured items first while preserving admin ordering within each group
  const ordered = [
    ...visibleItems.filter((x) => x.featured),
    ...visibleItems.filter((x) => !x.featured)
  ];

  const filtered = ordered.filter((item) => {
    if (activeCategory !== "all" && item.category !== activeCategory) return false;
    if (!q) return true;
    const catName = catMap.get(item.category)?.name || "";
    const hay = `${item.name || ""} ${item.tagline || ""} ${item.description || ""} ${item.highlights || ""} ${item.badge || ""} ${item.creditName || ""} ${catName}`.toLowerCase();
    return hay.includes(q);
  });

  const lang = getActiveLang();
  if (statusEl) {
    if (activeCategory !== "all" || q) {
      const catObj = catMap.get(activeCategory);
      const parts = [
        catObj ? `${catObj.icon || "⚡"} ${catObj.name}` : "",
        q ? `"${searchQuery.trim()}"` : ""
      ]
        .filter(Boolean)
        .join(" • ");
      statusEl.classList.remove("hidden");
      statusEl.innerHTML = `
        <span><strong>${filtered.length}</strong> / ${visibleItems.length}${parts ? ` (${escapeHtml(parts)})` : ""}</span>
        <button type="button" id="clearGoodiesFilterBtn" class="btn btn-sm">${escapeHtml(t("goodies.showAll", lang))}</button>
      `;
      document.getElementById("clearGoodiesFilterBtn")?.addEventListener("click", () => {
        activeCategory = "all";
        searchQuery = "";
        const input = document.getElementById("goodiesSearch");
        if (input) input.value = "";
        updateUrlCatParam("all");
        renderCategoryTabs();
        renderGoodiesGrid();
      });
    } else {
      statusEl.classList.add("hidden");
      statusEl.innerHTML = "";
    }
  }

  if (visibleItems.length === 0) {
    grid.innerHTML = `
      <div class="glass-card goodie-empty-card">
        <div style="font-size:32px;margin-bottom:8px;">⚡</div>
        <h2 style="font-size:16px;margin-bottom:6px;">${escapeHtml(t("goodies.empty", lang))}</h2>
      </div>
    `;
    return;
  }

  if (filtered.length === 0) {
    grid.innerHTML = `
      <div class="glass-card goodie-empty-card">
        <p style="font-size:12.5px;color:var(--muted);">${escapeHtml(t("goodies.noMatch", lang))}</p>
      </div>
    `;
    return;
  }

  grid.innerHTML = filtered
    .map((item, idx) => {
      const cat = catMap.get(item.category);
      const images = getItemImages(item);
      const links = getItemLinks(item);
      const highlights = String(item.highlights || "")
        .split("\n")
        .map((line) => line.trim())
        .filter(Boolean);

      const badgesHtml = [
        item.featured ? `<span class="badge amber">${escapeHtml(t("goodies.featured", lang))}</span>` : "",
        cat
          ? `<button type="button" class="tip-chip tip-chip-btn goodie-cat-chip" data-cat="${escapeHtml(cat.id)}">${escapeHtml(cat.icon || "⚡")} ${escapeHtml(cat.name)}</button>`
          : "",
        item.badge ? `<span class="badge mint">${escapeHtml(item.badge)}</span>` : ""
      ]
        .filter(Boolean)
        .join("");

      const highlightsHtml = highlights.length
        ? `
          <ul class="goodie-highlights">
            ${highlights.map((h) => `<li>${escapeHtml(h)}</li>`).join("")}
          </ul>
        `
        : "";

      const linksHtml = links.length
        ? `
          <div class="goodie-links">
            ${links
              .map((l, li) => {
                const href = normalizeUrl(l.url);
                const btnClass = l.style === "primary" && li === 0 ? "btn btn-cyan" : l.style === "primary" ? "btn btn-primary" : "btn";
                return `<a class="${btnClass} goodie-ext-link" href="${escapeHtml(href)}" target="_blank" rel="noopener noreferrer" data-goodie-id="${escapeHtml(item.id || String(idx))}" data-goodie-name="${escapeHtml(item.name || "")}" data-link-label="${escapeHtml(l.label || href)}">${escapeHtml(l.label || t("goodies.openLink", lang))} <span aria-hidden="true">↗</span></a>`;
              })
              .join("")}
          </div>
        `
        : "";

      const logoUrl = !item.hideLogo ? String(item.logoUrl || "").trim() : "";
      const logoHtml = logoUrl
        ? `<img class="goodie-app-logo" src="${escapeHtml(logoUrl)}" alt="${escapeHtml(item.name || "App")} Logo" loading="lazy" />`
        : "";

      const creditName = String(item.creditName || "").trim();
      const creditUrl = normalizeUrl(item.creditUrl || "");
      const creditHtml =
        creditName || creditUrl
          ? `<div class="goodie-credit"><span>${escapeHtml(t("goodies.creditPrefix", lang))}</span> ${
              creditUrl
                ? `<a href="${escapeHtml(creditUrl)}" target="_blank" rel="noopener noreferrer">${escapeHtml(creditName || creditUrl)} ↗</a>`
                : `<strong>${escapeHtml(creditName)}</strong>`
            }</div>`
          : "";

      return `
        <article class="glass-card goodie-card ${item.featured ? "is-featured" : ""}">
          ${buildCardMediaHtml(images, item.name || "ของดีบอกต่อ", cat?.icon || "⚡", idx)}
          <div class="goodie-card-body">
            ${badgesHtml ? `<div class="goodie-badges">${badgesHtml}</div>` : ""}
            <div class="goodie-head ${logoHtml ? "has-logo" : ""}">
              ${logoHtml}
              <div class="goodie-head-text">
                <h2 class="goodie-name">${escapeHtml(item.name || "แอปแนะนำ")}</h2>
                ${item.tagline ? `<div class="goodie-tagline">${escapeHtml(item.tagline)}</div>` : ""}
              </div>
            </div>
            ${item.description ? `<p class="goodie-desc">${escapeHtml(item.description).replaceAll("\n", "<br/>")}</p>` : ""}
            ${highlightsHtml}
            ${creditHtml}
            ${linksHtml}
          </div>
        </article>
      `;
    })
    .join("");

  // Bind category chip filter click
  grid.querySelectorAll(".goodie-cat-chip").forEach((chip) => {
    chip.addEventListener("click", () => {
      const targetCat = chip.dataset.cat || "all";
      activeCategory = activeCategory === targetCat ? "all" : targetCat;
      updateUrlCatParam(activeCategory);
      renderCategoryTabs();
      renderGoodiesGrid();
    });
  });

  // Bind analytics tracking on external links
  grid.querySelectorAll(".goodie-ext-link").forEach((a) => {
    a.addEventListener("click", () => {
      trackEvent("goodie_click", a.dataset.goodieId || "goodie", {
        label: `ของดีบอกต่อ: ${a.dataset.goodieName || ""} (${a.dataset.linkLabel || ""})`
      });
    });
  });

  // Bind carousels & lightbox
  grid.querySelectorAll("[data-goodie-carousel]").forEach((stage) => {
    const cardIdx = Number(stage.dataset.goodieCarousel);
    const item = filtered[cardIdx];
    const images = getItemImages(item);
    const total = images.length;
    if (!total) return;

    const track = stage.querySelector(".goodie-media-track");
    const prevBtn = stage.querySelector(".goodie-nav-prev");
    const nextBtn = stage.querySelector(".goodie-nav-next");
    const counter = stage.querySelector(".carousel-counter");
    const dots = Array.from(stage.querySelectorAll("[data-goodie-dot]"));
    let current = 0;

    function goTo(idx) {
      current = Math.max(0, Math.min(total - 1, idx));
      if (track) track.style.transform = `translateX(-${current * 100}%)`;
      if (counter) counter.textContent = `${current + 1} / ${total}`;
      if (prevBtn) prevBtn.disabled = current === 0;
      if (nextBtn) nextBtn.disabled = current === total - 1;
      dots.forEach((d, i) => d.classList.toggle("active", i === current));
    }

    if (prevBtn) prevBtn.addEventListener("click", (e) => { e.stopPropagation(); goTo(current - 1); });
    if (nextBtn) nextBtn.addEventListener("click", (e) => { e.stopPropagation(); goTo(current + 1); });
    dots.forEach((d, i) => d.addEventListener("click", (e) => { e.stopPropagation(); goTo(i); }));

    stage.querySelectorAll("[data-goodie-img]").forEach((img) => {
      img.addEventListener("click", () => {
        const clicked = Number(img.dataset.goodieImg || current);
        openLightbox(images, clicked, item?.name || "ของดีบอกต่อ", (syncedIdx) => goTo(syncedIdx));
      });
    });
  });
}

let goodiesRenderSeq = 0;

function applyGoodiesView(data, lang) {
  siteData = data;
  applySharedChrome(siteData.site, lang);

  const sec = siteData.goodies?.section || {};
  if (sec.badge) document.getElementById("goodiesBadge").textContent = sec.badge;
  if (sec.title) document.getElementById("goodiesTitle").textContent = sec.title;
  if (sec.subtitle) document.getElementById("goodiesSubtitle").textContent = sec.subtitle;
  const searchIn = document.getElementById("goodiesSearch");
  if (searchIn) searchIn.placeholder = t("goodies.searchPlaceholder", lang);

  renderCategoryTabs();
  renderGoodiesGrid();
}

async function renderPage(rawData, lang) {
  const token = ++goodiesRenderSeq;
  const opts = { scopes: ["site", "goodies"] };
  const syncData = getLocalizedSiteDataSync(rawData, lang, opts);
  applyGoodiesView(syncData, lang);

  if (lang !== "en") return;
  const localizedData = await getLocalizedSiteData(rawData, lang, opts);
  if (token !== goodiesRenderSeq) return;
  applyGoodiesView(localizedData, lang);
}

async function main() {
  const { data: rawData, source, localeMeta } = await loadSiteData();
  const urlCat = new URLSearchParams(window.location.search).get("cat");
  if (urlCat) activeCategory = urlCat;

  const initialLang = initLangToggle(localeMeta, async (nextLang) => {
    await renderPage(rawData, nextLang);
  });

  await renderPage(rawData, initialLang);
  bindCoffeeClickTracking("ของดีบอกต่อ");

  if (source === "api") {
    trackEvent("page_view", "/goodies.html", { label: "ของดีบอกต่อ⚡" });
  }

  const searchInput = document.getElementById("goodiesSearch");
  if (searchInput) {
    searchInput.addEventListener("input", (e) => {
      searchQuery = e.target.value;
      renderGoodiesGrid();
    });
  }
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดหน้า ของดีบอกต่อ ไม่สำเร็จ");
});
