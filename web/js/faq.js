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
let searchQuery = "";
let activeTagId = "all";
let activeLightbox = null;

function getVisibleFaqs() {
  return (siteData?.howto?.faqs || []).filter((f) => !f.hidden);
}

function getAllTags() {
  return Array.isArray(siteData?.howto?.faqTags) ? siteData.howto.faqTags : [];
}

function getTipImages(item) {
  if (Array.isArray(item?.images)) {
    return item.images.map((u) => String(u || "").trim()).filter(Boolean);
  }
  const single = String(item?.imageUrl || "").trim();
  return single ? [single] : [];
}

function buildTipCarouselHtml(images, title, carouselIdx) {
  if (!images || images.length === 0) return "";
  const lang = getActiveLang();
  const isMulti = images.length > 1;
  const slidesHtml = images
    .map(
      (url, i) => `
        <div class="carousel-slide" data-slide-idx="${i}">
          <img
            class="carousel-img"
            src="${escapeHtml(url)}"
            alt="${escapeHtml(title)} — #${i + 1}"
            loading="lazy"
            data-img-idx="${i}"
          />
        </div>
      `
    )
    .join("");

  const controlsHtml = isMulti
    ? `
        <div class="carousel-counter" aria-live="polite">1 / ${images.length}</div>
        <button type="button" class="carousel-nav prev" aria-label="${escapeHtml(t("howto.prevImg", lang))}" disabled>‹</button>
        <button type="button" class="carousel-nav next" aria-label="${escapeHtml(t("howto.nextImg", lang))}">›</button>
      `
    : "";

  const dotsHtml = isMulti
    ? `
        <div class="carousel-dots" role="tablist">
          ${images
            .map(
              (_, i) =>
                `<button type="button" class="carousel-dot ${i === 0 ? "active" : ""}" data-dot-idx="${i}" aria-label="#${i + 1}" ${i === 0 ? 'aria-current="true"' : ""}></button>`
            )
            .join("")}
        </div>
      `
    : "";

  return `
    <div class="step-carousel" data-carousel-id="${carouselIdx}" data-total="${images.length}">
      <div class="carousel-viewport">
        <div class="carousel-track">${slidesHtml}</div>
        ${controlsHtml}
        <div class="carousel-zoom-hint">${escapeHtml(t("feat.zoomHint", lang))}</div>
      </div>
      ${dotsHtml}
    </div>
  `;
}

function ensureLightbox() {
  let lb = document.getElementById("tipsLightbox");
  if (lb) return lb;
  lb = document.createElement("div");
  lb.id = "tipsLightbox";
  lb.className = "howto-lightbox";
  lb.innerHTML = `
    <div class="howto-lightbox-backdrop"></div>
    <div class="howto-lightbox-dialog" role="dialog" aria-modal="true" aria-label="ดูรูปขนาดเต็ม">
      <div class="howto-lightbox-top">
        <span class="howto-lightbox-title" id="tlbTitle"></span>
        <div style="display:flex;align-items:center;gap:8px;">
          <span class="badge cyan" id="tlbCounter">1 / 1</span>
          <button type="button" class="howto-lightbox-close" id="tlbCloseBtn" aria-label="ปิด">✕</button>
        </div>
      </div>
      <div class="howto-lightbox-stage">
        <button type="button" class="carousel-nav prev" id="tlbPrevBtn" aria-label="รูปก่อนหน้า">‹</button>
        <img id="tlbImg" src="" alt="" />
        <button type="button" class="carousel-nav next" id="tlbNextBtn" aria-label="รูปถัดไป">›</button>
      </div>
      <div class="carousel-dots" id="tlbDots"></div>
    </div>
  `;
  document.body.appendChild(lb);

  const close = () => {
    lb.classList.remove("open");
    activeLightbox = null;
    document.body.style.overflow = "";
  };

  lb.querySelector(".howto-lightbox-backdrop").addEventListener("click", close);
  lb.querySelector("#tlbCloseBtn").addEventListener("click", close);
  lb.querySelector("#tlbPrevBtn").addEventListener("click", () => {
    if (activeLightbox && activeLightbox.index > 0) {
      updateLightboxSlide(activeLightbox.index - 1);
    }
  });
  lb.querySelector("#tlbNextBtn").addEventListener("click", () => {
    if (activeLightbox && activeLightbox.index < activeLightbox.images.length - 1) {
      updateLightboxSlide(activeLightbox.index + 1);
    }
  });

  let lbTouchX = 0;
  let lbTouchY = 0;
  const stage = lb.querySelector(".howto-lightbox-stage");
  stage.addEventListener(
    "touchstart",
    (e) => {
      if (e.touches.length !== 1) return;
      lbTouchX = e.touches[0].clientX;
      lbTouchY = e.touches[0].clientY;
    },
    { passive: true }
  );
  stage.addEventListener(
    "touchend",
    (e) => {
      if (!activeLightbox || !e.changedTouches.length) return;
      const dx = e.changedTouches[0].clientX - lbTouchX;
      const dy = e.changedTouches[0].clientY - lbTouchY;
      if (Math.abs(dx) > 40 && Math.abs(dx) > Math.abs(dy)) {
        if (dx < 0 && activeLightbox.index < activeLightbox.images.length - 1) {
          updateLightboxSlide(activeLightbox.index + 1);
        } else if (dx > 0 && activeLightbox.index > 0) {
          updateLightboxSlide(activeLightbox.index - 1);
        }
      }
    },
    { passive: true }
  );

  document.addEventListener("keydown", (e) => {
    if (!activeLightbox) return;
    if (e.key === "Escape") close();
    else if (e.key === "ArrowLeft" && activeLightbox.index > 0) {
      updateLightboxSlide(activeLightbox.index - 1);
    } else if (e.key === "ArrowRight" && activeLightbox.index < activeLightbox.images.length - 1) {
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

  lb.querySelector("#tlbTitle").textContent = title || "";
  lb.querySelector("#tlbImg").src = images[idx];
  lb.querySelector("#tlbImg").alt = `${title || "รูปภาพ"} — รูปที่ ${idx + 1}`;

  const multi = images.length > 1;
  const counter = lb.querySelector("#tlbCounter");
  const prevBtn = lb.querySelector("#tlbPrevBtn");
  const nextBtn = lb.querySelector("#tlbNextBtn");
  const dotsWrap = lb.querySelector("#tlbDots");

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
          `<button type="button" class="carousel-dot ${i === idx ? "active" : ""}" data-lb-dot="${i}" aria-label="รูปที่ ${i + 1}"></button>`
      )
      .join("");
    dotsWrap.querySelectorAll(".carousel-dot").forEach((d) =>
      d.addEventListener("click", () => updateLightboxSlide(Number(d.dataset.lbDot)))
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

function bindTipCarousels(rootEl, faqsList) {
  rootEl.querySelectorAll(".step-carousel").forEach((carousel) => {
    const itemIdx = Number(carousel.dataset.carouselId);
    const tip = faqsList[itemIdx];
    const images = getTipImages(tip);
    const total = images.length;
    if (total === 0) return;

    const track = carousel.querySelector(".carousel-track");
    const prevBtn = carousel.querySelector(".carousel-nav.prev");
    const nextBtn = carousel.querySelector(".carousel-nav.next");
    const counterEl = carousel.querySelector(".carousel-counter");
    const dots = Array.from(carousel.querySelectorAll(".carousel-dot"));
    const viewport = carousel.querySelector(".carousel-viewport");

    let current = 0;

    function goTo(idx) {
      current = Math.max(0, Math.min(total - 1, idx));
      if (track) track.style.transform = `translateX(-${current * 100}%)`;
      if (counterEl) counterEl.textContent = `${current + 1} / ${total}`;
      if (prevBtn) prevBtn.disabled = current === 0;
      if (nextBtn) nextBtn.disabled = current === total - 1;
      dots.forEach((dot, i) => {
        const isActive = i === current;
        dot.classList.toggle("active", isActive);
        if (isActive) dot.setAttribute("aria-current", "true");
        else dot.removeAttribute("aria-current");
      });
    }

    if (prevBtn) prevBtn.addEventListener("click", () => goTo(current - 1));
    if (nextBtn) nextBtn.addEventListener("click", () => goTo(current + 1));
    dots.forEach((dot, i) => dot.addEventListener("click", () => goTo(i)));

    if (viewport && total > 1) {
      let startX = 0;
      let startY = 0;
      viewport.addEventListener(
        "touchstart",
        (e) => {
          if (e.touches.length !== 1) return;
          startX = e.touches[0].clientX;
          startY = e.touches[0].clientY;
        },
        { passive: true }
      );
      viewport.addEventListener(
        "touchend",
        (e) => {
          if (!e.changedTouches.length) return;
          const dx = e.changedTouches[0].clientX - startX;
          const dy = e.changedTouches[0].clientY - startY;
          if (Math.abs(dx) > 40 && Math.abs(dx) > Math.abs(dy)) {
            if (dx < 0) goTo(current + 1);
            else goTo(current - 1);
          }
        },
        { passive: true }
      );
    }

    carousel.querySelectorAll(".carousel-img").forEach((img) => {
      img.addEventListener("click", () => {
        const clickedIdx = Number(img.dataset.imgIdx || current);
        openLightbox(images, clickedIdx, tip?.question || "", (syncedIdx) => goTo(syncedIdx));
      });
    });
  });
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

  const lang = getActiveLang();
  const pills = [
    `<button type="button" class="tab-pill ${activeTagId === "all" ? "active" : ""}" data-tag="all">${escapeHtml(t("tips.all", lang))} <span class="tip-pill-count">${visibleFaqs.length}</span></button>`,
    ...tagsWithCount.map(
      (t) =>
        `<button type="button" class="tab-pill ${activeTagId === t.id ? "active" : ""}" data-tag="${escapeHtml(t.id)}">${escapeHtml(t.icon || "🏷")} ${escapeHtml(t.name)} <span class="tip-pill-count">${t.count}</span></button>`
    )
  ];

  wrap.innerHTML = pills.join("");
  wrap.querySelectorAll(".tab-pill").forEach((btn) => {
    btn.addEventListener("click", () => {
      activeTagId = btn.dataset.tag || "all";
      const chosen = tagsWithCount.find((t) => t.id === activeTagId);
      trackEvent("tips_tab", activeTagId, {
        label: chosen ? `Tips🎯: ${chosen.name}` : "Tips🎯: ทั้งหมด"
      });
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
    const lang = getActiveLang();
    if (activeTagId !== "all" || q) {
      const activeTag = tagMap.get(activeTagId);
      const tagText = activeTag ? `${activeTag.icon || "🏷"} ${activeTag.name}` : "";
      const qText = q ? `"${searchQuery.trim()}"` : "";
      const parts = [tagText, qText].filter(Boolean).join(" • ");
      statusEl.classList.remove("hidden");
      statusEl.innerHTML = `
        <span><strong>${faqs.length}</strong> / ${visibleFaqs.length} Tips${parts ? ` (${escapeHtml(parts)})` : ""}</span>
        <button type="button" id="clearTipFilterBtn" class="btn btn-sm">${escapeHtml(t("tips.showAll", lang))}</button>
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
    faqEl.innerHTML = `<div class="glass-card" style="padding:18px;color:var(--muted);">${escapeHtml(t("tips.empty"))}</div>`;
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

      const tipImages = getTipImages(f);
      const imgHtml = buildTipCarouselHtml(tipImages, f.question || "Tips", idx);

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

  bindTipCarousels(faqEl, faqs);
}

function applyTipsPageStrings(lang) {
  const searchEl = document.getElementById("faqSearch");
  if (searchEl) searchEl.placeholder = t("tips.searchPlaceholder", lang);
  const howtoBtn = document.querySelector('main.container a[href="./how-to.html"]');
  if (howtoBtn) howtoBtn.textContent = t("tips.viewHowto", lang);
  const backBtn = document.querySelector('main.container a[href="./index.html"]');
  if (backBtn) backBtn.textContent = t("tips.backHome", lang);
}

let faqRenderSeq = 0;

function applyFaqView(data, lang) {
  siteData = data;
  applySharedChrome(siteData.site, lang);
  applyTipsPageStrings(lang);

  const faqMeta = siteData.howto?.faqSection || {};
  if (faqMeta.title) document.getElementById("faqPageTitle").textContent = faqMeta.title;
  if (faqMeta.subtitle) document.getElementById("faqPageSubtitle").textContent = faqMeta.subtitle;

  renderTagTabs();
  renderFaqs();
}

async function renderPage(rawData, lang) {
  const token = ++faqRenderSeq;
  const opts = { scopes: ["site", "howtoFaqs"] };
  const syncData = getLocalizedSiteDataSync(rawData, lang, opts);
  applyFaqView(syncData, lang);

  if (lang !== "en") return;
  const localizedData = await getLocalizedSiteData(rawData, lang, opts);
  if (token !== faqRenderSeq) return;
  applyFaqView(localizedData, lang);
}

async function main() {
  const { data: rawData, source, localeMeta } = await loadSiteData();
  const urlTag = new URLSearchParams(window.location.search).get("tag");
  if (urlTag) activeTagId = urlTag;

  const initialLang = initLangToggle(localeMeta, async (nextLang) => {
    await renderPage(rawData, nextLang);
  });

  await renderPage(rawData, initialLang);
  bindCoffeeClickTracking("Tips");

  if (source === "api") {
    trackEvent("page_view", "/faq.html", { label: "Tips🎯" });
  }

  document.getElementById("faqSearch").addEventListener("input", (e) => {
    searchQuery = e.target.value;
    renderFaqs();
  });
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดหน้า Tips ไม่สำเร็จ");
});
