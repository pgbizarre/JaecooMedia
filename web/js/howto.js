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

  // Build ordered unique chain: [...prependCategories, catId, ...appendCategories]
  const orderedEntries = [];
  const seen = new Set();
  const prepends = Array.isArray(cat.prependCategories) ? cat.prependCategories : [];
  for (const pid of prepends) {
    if (pid && pid !== catId && allCatsMap[pid] && !seen.has(pid)) {
      seen.add(pid);
      orderedEntries.push({ id: pid, position: "prepend" });
    }
  }
  if (!seen.has(catId)) {
    seen.add(catId);
    orderedEntries.push({ id: catId, position: "self" });
  }
  const appends = Array.isArray(cat.appendCategories) ? cat.appendCategories : [];
  for (const aid of appends) {
    if (aid && aid !== catId && allCatsMap[aid] && !seen.has(aid)) {
      seen.add(aid);
      orderedEntries.push({ id: aid, position: "append" });
    }
  }

  const collected = [];
  for (const { id, position } of orderedEntries) {
    for (const s of allSteps) {
      if (s.hidden) continue;
      if (s.category === id) {
        collected.push({
          step: s,
          sourceCatId: id,
          isPrepended: position === "prepend",
          isAppended: position === "append"
        });
      }
    }
  }
  return collected;
}

function getStepImages(step) {
  if (Array.isArray(step?.images)) {
    return step.images.map((u) => String(u || "").trim()).filter(Boolean);
  }
  const single = String(step?.imageUrl || "").trim();
  return single ? [single] : [];
}

function buildStepCarouselHtml(images, title, carouselIdx) {
  if (!images || images.length === 0) return "";
  const isMulti = images.length > 1;
  const slidesHtml = images
    .map(
      (url, i) => `
        <div class="carousel-slide" data-slide-idx="${i}">
          <img
            class="carousel-img"
            src="${escapeHtml(url)}"
            alt="${escapeHtml(title)} — รูปที่ ${i + 1}"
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
        <button type="button" class="carousel-nav prev" aria-label="รูปก่อนหน้า" disabled>‹</button>
        <button type="button" class="carousel-nav next" aria-label="รูปถัดไป">›</button>
      `
    : "";

  const dotsHtml = isMulti
    ? `
        <div class="carousel-dots" role="tablist" aria-label="เลือกดูรูปภาพ">
          ${images
            .map(
              (_, i) =>
                `<button type="button" class="carousel-dot ${i === 0 ? "active" : ""}" data-dot-idx="${i}" aria-label="รูปที่ ${i + 1}" ${i === 0 ? 'aria-current="true"' : ""}></button>`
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
        <div class="carousel-zoom-hint">🔍 แตะเพื่อขยาย</div>
      </div>
      ${dotsHtml}
    </div>
  `;
}

let activeLightbox = null;

function ensureLightbox() {
  let lb = document.getElementById("howtoLightbox");
  if (lb) return lb;
  lb = document.createElement("div");
  lb.id = "howtoLightbox";
  lb.className = "howto-lightbox";
  lb.innerHTML = `
    <div class="howto-lightbox-backdrop"></div>
    <div class="howto-lightbox-dialog" role="dialog" aria-modal="true" aria-label="ดูรูปขนาดเต็ม">
      <div class="howto-lightbox-top">
        <span class="howto-lightbox-title" id="lbTitle"></span>
        <div style="display:flex;align-items:center;gap:8px;">
          <span class="badge cyan" id="lbCounter">1 / 1</span>
          <button type="button" class="howto-lightbox-close" id="lbCloseBtn" aria-label="ปิด">✕</button>
        </div>
      </div>
      <div class="howto-lightbox-stage">
        <button type="button" class="carousel-nav prev" id="lbPrevBtn" aria-label="รูปก่อนหน้า">‹</button>
        <img id="lbImg" src="" alt="" />
        <button type="button" class="carousel-nav next" id="lbNextBtn" aria-label="รูปถัดไป">›</button>
      </div>
      <div class="carousel-dots" id="lbDots"></div>
    </div>
  `;
  document.body.appendChild(lb);

  const close = () => {
    lb.classList.remove("open");
    activeLightbox = null;
    document.body.style.overflow = "";
  };

  lb.querySelector(".howto-lightbox-backdrop").addEventListener("click", close);
  lb.querySelector("#lbCloseBtn").addEventListener("click", close);
  lb.querySelector("#lbPrevBtn").addEventListener("click", () => {
    if (activeLightbox && activeLightbox.index > 0) {
      updateLightboxSlide(activeLightbox.index - 1);
    }
  });
  lb.querySelector("#lbNextBtn").addEventListener("click", () => {
    if (activeLightbox && activeLightbox.index < activeLightbox.images.length - 1) {
      updateLightboxSlide(activeLightbox.index + 1);
    }
  });

  // Swipe support in lightbox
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

  lb.querySelector("#lbTitle").textContent = title || "";
  lb.querySelector("#lbImg").src = images[idx];
  lb.querySelector("#lbImg").alt = `${title || "รูปภาพ"} — รูปที่ ${idx + 1}`;

  const multi = images.length > 1;
  const counter = lb.querySelector("#lbCounter");
  const prevBtn = lb.querySelector("#lbPrevBtn");
  const nextBtn = lb.querySelector("#lbNextBtn");
  const dotsWrap = lb.querySelector("#lbDots");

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

function bindStepCarousels(rootEl, itemsToRender) {
  rootEl.querySelectorAll(".step-carousel").forEach((carousel) => {
    const itemIdx = Number(carousel.dataset.carouselId);
    const step = itemsToRender[itemIdx]?.step;
    const images = getStepImages(step);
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

    // Touch swipe left / right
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

    // Click image to open full-size lightbox
    carousel.querySelectorAll(".carousel-img").forEach((img) => {
      img.addEventListener("click", () => {
        const clickedIdx = Number(img.dataset.imgIdx || current);
        openLightbox(images, clickedIdx, step?.title || "", (syncedIdx) => goTo(syncedIdx));
      });
    });
  });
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
      for (const aid of vc.appendCategories || []) reachableCatIds.add(aid);
    }
    itemsToRender = allSteps
      .filter((s) => !s.hidden && reachableCatIds.has(s.category))
      .filter((s) => `${s.title} ${s.body} ${s.callout}`.toLowerCase().includes(q))
      .map((s) => ({ step: s, sourceCatId: s.category, isPrepended: false, isAppended: false }));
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
    .map(({ step: s, sourceCatId, isPrepended, isAppended }, idx) => {
      const cat = catMap[sourceCatId];
      const badgeTone = isPrepended ? "amber" : isAppended ? "mint" : "cyan";
      const sourceBadge =
        cat && hasMultipleSources
          ? `<span class="badge ${badgeTone}" style="margin-bottom:6px;">${escapeHtml(cat.icon || "")} ${escapeHtml(cat.title)}</span>`
          : "";
      const calloutHtml = s.callout
        ? `<div class="callout ${s.calloutType === "info" ? "info" : ""}">💡 ${escapeHtml(s.callout)}</div>`
        : "";
      const stepImages = getStepImages(s);
      const imgHtml = buildStepCarouselHtml(stepImages, s.title, idx);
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

  bindStepCarousels(listEl, itemsToRender);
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

  const searchInput = document.getElementById("howtoSearch");
  if (searchInput) {
    searchInput.addEventListener("input", (e) => {
      searchQuery = e.target.value;
      renderSteps();
    });
  }

  renderTabs();
  renderSteps();
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดคู่มือไม่สำเร็จ");
});
