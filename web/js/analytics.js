import { PLATFORM_LABELS, escapeHtml, formatDateTh, showToast } from "./store.js";

const THAI_MONTHS = [
  "มกราคม", "กุมภาพันธ์", "มีนาคม", "เมษายน", "พฤษภาคม", "มิถุนายน",
  "กรกฎาคม", "สิงหาคม", "กันยายน", "ตุลาคม", "พฤศจิกายน", "ธันวาคม"
];

const PLATFORM_COLORS = {
  macos: "#a78bfa",
  windows: "#38bdf8",
  android_installer: "#34d399",
  android_media: "#fbbf24"
};

let getTokenFn = () => "";
let state = {
  mode: "30d",
  year: new Date().getFullYear(),
  month: new Date().getMonth() + 1,
  calYear: new Date(Date.now() + 7 * 3600 * 1000).getUTCFullYear(),
  calMonth: new Date(Date.now() + 7 * 3600 * 1000).getUTCMonth() + 1,
  selectedCalDay: "",
  start: "",
  end: "",
  granularity: "",
  logType: "all",
  q: "",
  logPage: 1,
  logPageSize: 15
};
let lastPayload = null;

function formatNum(n) {
  return Number(n || 0).toLocaleString("th-TH");
}

function renderGrowthPill(pct) {
  if (pct === null || pct === undefined) {
    return `<span class="trend-pill trend-flat">รวมสะสม</span>`;
  }
  if (pct > 0) return `<span class="trend-pill trend-up">▲ +${pct}%</span>`;
  if (pct < 0) return `<span class="trend-pill trend-down">▼ ${pct}%</span>`;
  return `<span class="trend-pill trend-flat">• 0%</span>`;
}

function populateMonthYearSelectors(availableYears = []) {
  const curYear = new Date().getFullYear();
  const years = new Set(availableYears.map(Number).filter(Boolean));
  // Always include current year, previous year, and next 3 future years for forward planning
  for (let y = curYear - 1; y <= curYear + 3; y++) years.add(y);
  const sortedYears = Array.from(years).sort((a, b) => b - a);

  const monthSel = document.getElementById("dashMonthSelect");
  const yearSel = document.getElementById("dashYearSelect");
  if (!monthSel || !yearSel) return;

  if (!monthSel.options.length) {
    monthSel.innerHTML = THAI_MONTHS.map(
      (name, idx) => `<option value="${idx + 1}" ${idx + 1 === state.month ? "selected" : ""}>${name}</option>`
    ).join("");
  }
  const prevY = Number(yearSel.value) || state.year;
  yearSel.innerHTML = sortedYears
    .map((y) => `<option value="${y}" ${y === prevY ? "selected" : ""}>ปี ${y} (พ.ศ. ${y + 543})</option>`)
    .join("");
}

function updateSubcontrolVisibility() {
  const monthWrap = document.getElementById("dashMonthWrap");
  const yearWrap = document.getElementById("dashYearWrap");
  const customWrap = document.getElementById("dashCustomWrap");
  if (!monthWrap || !yearWrap || !customWrap) return;

  monthWrap.style.display = state.mode === "month" ? "inline-flex" : "none";
  yearWrap.style.display = state.mode === "month" || state.mode === "year" ? "inline-flex" : "none";
  customWrap.style.display = state.mode === "custom" ? "inline-flex" : "none";
}

function formatCurrencyMap(byCurrency = {}) {
  const entries = Object.entries(byCurrency || {}).filter(([, val]) => Number(val) > 0);
  if (entries.length === 0) return "";
  return entries
    .map(([cur, val]) => {
      const sym = cur === "USD" ? "$" : cur === "THB" ? "฿" : cur === "EUR" ? "€" : cur === "GBP" ? "£" : `${cur} `;
      const formatted = Number(val).toLocaleString("th-TH", { minimumFractionDigits: 0, maximumFractionDigits: 2 });
      return `${sym}${formatted}`;
    })
    .join(" + ");
}

function renderKpis(payload) {
  const kpi = payload.summary.kpi;
  const g = payload.growth || {};
  const platforms = payload.summary.platforms || {};

  let topKey = null;
  let topVal = 0;
  for (const [k, v] of Object.entries(platforms)) {
    if (v > topVal) {
      topVal = v;
      topKey = k;
    }
  }
  const topMeta = topKey ? PLATFORM_LABELS[topKey] || { name: topKey, icon: "📦" } : null;
  const topShare = kpi.downloads > 0 ? Math.round((topVal / kpi.downloads) * 100) : 0;

  document.getElementById("kpiDownloads").textContent = formatNum(kpi.downloads);
  document.getElementById("kpiDownloadsGrowth").innerHTML = renderGrowthPill(g.downloads);

  document.getElementById("kpiViews").textContent = formatNum(kpi.pageViews);
  document.getElementById("kpiViewsGrowth").innerHTML = renderGrowthPill(g.pageViews);

  const donSummary = payload.donations || {};
  const kofiMoney = formatCurrencyMap(donSummary.byCurrency);
  document.getElementById("kpiCoffee").textContent = kofiMoney || formatNum(kpi.coffeeViews);
  document.getElementById("kpiCoffeeMeta").innerHTML = kofiMoney
    ? `<span class="trend-pill trend-up">💰 Ko-fi ${formatNum(donSummary.count)} ครั้ง</span> <span>เข้าชม ${formatNum(kpi.coffeeViews)}</span>`
    : `${renderGrowthPill(g.coffeeViews)} <span>กดปุ่ม ${formatNum(kpi.coffeeClicks)} ครั้ง</span>`;

  document.getElementById("kpiConversion").textContent = `${kpi.conversionRate}%`;
  document.getElementById("kpiConversionMeta").textContent = `เข้า Coffee ${kpi.coffeeRate}% ของผู้ชม`;

  document.getElementById("kpiTopPlatform").textContent = topMeta ? `${topMeta.icon} ${topMeta.name}` : "ยังไม่มีข้อมูล";
  document.getElementById("kpiTopPlatformMeta").textContent = topMeta
    ? `${formatNum(topVal)} ครั้ง (${topShare}%)`
    : "รอผู้ใช้ดาวน์โหลด";
}

function renderCalendar(payload) {
  const cal = payload.calendar || {};
  const ym = cal.month || `${state.calYear}-${String(state.calMonth).padStart(2, "0")}`;
  const [yNum, mNum] = ym.split("-").map(Number);
  const daysMap = cal.days || {};
  const totals = cal.totals || { pageViews: 0, downloads: 0, coffee: 0, total: 0 };

  const labelEl = document.getElementById("calMonthLabel");
  if (labelEl) {
    labelEl.textContent = `${THAI_MONTHS[(mNum - 1 + 12) % 12]} ${yNum + 543}`;
  }
  const setTxt = (id, txt) => {
    const el = document.getElementById(id);
    if (el) el.textContent = txt;
  };
  setTxt("calSumViews", `เข้าชม: ${formatNum(totals.pageViews)}`);
  setTxt("calSumDownloads", `โหลด: ${formatNum(totals.downloads)}`);
  setTxt("calSumCoffee", `Coffee: ${formatNum(totals.coffee)}`);
  setTxt("calSumTotal", `รวม: ${formatNum(totals.total)}`);

  const kofiPaidEl = document.getElementById("calSumKofiPaid");
  const kofiMonthMoney = formatCurrencyMap(totals.donationByCurrency);
  if (kofiPaidEl) {
    if (kofiMonthMoney) {
      kofiPaidEl.textContent = `💰 Ko-fi: ${kofiMonthMoney}`;
      kofiPaidEl.style.display = "inline-flex";
    } else {
      kofiPaidEl.style.display = "none";
    }
  }

  const grid = document.getElementById("calGrid");
  if (!grid) return;

  const firstWeekday = new Date(Date.UTC(yNum, mNum - 1, 1)).getUTCDay(); // 0 = Sun
  const daysInMonth = new Date(Date.UTC(yNum, mNum, 0)).getUTCDate();
  const todayBkk = new Date(Date.now() + 7 * 3600 * 1000).toISOString().slice(0, 10);

  const cells = [];
  for (let i = 0; i < firstWeekday; i++) {
    cells.push(`<div class="cal-cell is-empty" aria-hidden="true"></div>`);
  }

  for (let d = 1; d <= daysInMonth; d++) {
    const dayIso = `${yNum}-${String(mNum).padStart(2, "0")}-${String(d).padStart(2, "0")}`;
    const stat = daysMap[dayIso] || { pageViews: 0, downloads: 0, coffee: 0, total: 0, donationCount: 0, donationByCurrency: {} };
    const dayMoney = formatCurrencyMap(stat.donationByCurrency);
    const hasData = stat.total > 0 || Boolean(dayMoney);
    const isToday = dayIso === todayBkk;
    const isSelected = state.selectedCalDay === dayIso;

    let barHtml = "";
    if (stat.total > 0) {
      const pPct = ((stat.pageViews / stat.total) * 100).toFixed(1);
      const dPct = ((stat.downloads / stat.total) * 100).toFixed(1);
      const cPct = ((stat.coffee / stat.total) * 100).toFixed(1);
      barHtml = `
        <div class="cal-cell-bar">
          ${stat.pageViews > 0 ? `<span style="width:${pPct}%;background:#38bdf8;"></span>` : ""}
          ${stat.downloads > 0 ? `<span style="width:${dPct}%;background:#a855f7;"></span>` : ""}
          ${stat.coffee > 0 ? `<span style="width:${cPct}%;background:#f59e0b;"></span>` : ""}
        </div>
      `;
    }

    const tooltip = hasData
      ? `${d} ${THAI_MONTHS[mNum - 1]} ${yNum + 543} | เข้าชม: ${stat.pageViews} | ดาวน์โหลด: ${stat.downloads} | Buy Me a Coffee: ${stat.coffee}${dayMoney ? ` | โอน Ko-fi: ${dayMoney}` : ""}`
      : `${d} ${THAI_MONTHS[mNum - 1]} ${yNum + 543} | ไม่มีข้อมูล`;

    cells.push(`
      <button type="button" class="cal-cell ${hasData ? "has-data" : ""} ${dayMoney ? "has-donation" : ""} ${isToday ? "is-today" : ""} ${isSelected ? "is-selected" : ""}" data-day="${dayIso}" title="${escapeHtml(tooltip)}">
        <div class="cal-cell-top">
          <span class="cal-day-num">${d}</span>
          ${stat.downloads > 0 ? `<span class="cal-day-mini">⬇${formatNum(stat.downloads)}</span>` : ""}
        </div>
        <div class="cal-day-total">${dayMoney ? `<span class="cal-day-money">💰${escapeHtml(dayMoney)}</span>` : (stat.total > 0 ? formatNum(stat.total) : "-")}</div>
        ${barHtml}
      </button>
    `);
  }

  grid.innerHTML = cells.join("");

  const detailEl = document.getElementById("calDayDetail");
  function updateDetailBox(dayIso) {
    if (!detailEl) return;
    if (!dayIso || !dayIso.startsWith(ym)) {
      detailEl.style.display = "none";
      return;
    }
    const stat = daysMap[dayIso] || { pageViews: 0, downloads: 0, coffee: 0, total: 0, donationCount: 0, donationByCurrency: {} };
    const dayMoney = formatCurrencyMap(stat.donationByCurrency);
    const dayNumber = Number(dayIso.slice(8, 10));
    detailEl.style.display = "flex";
    detailEl.innerHTML = `
      <div>
        <strong>📅 ${dayNumber} ${THAI_MONTHS[mNum - 1]} ${yNum + 543}</strong>
        <span class="cal-detail-metrics">
          👀 เข้าชมเว็บ: <strong>${formatNum(stat.pageViews)}</strong> •
          📥 ดาวน์โหลด: <strong>${formatNum(stat.downloads)}</strong> •
          ☕ Buy Me a Coffee: <strong>${formatNum(stat.coffee)}</strong>
          ${dayMoney ? ` • 💰 <strong>ยอดโอน Ko-fi: ${escapeHtml(dayMoney)} (${formatNum(stat.donationCount)} ครั้ง)</strong>` : ""}
        </span>
      </div>
      <button type="button" id="calFilterDayBtn" class="btn btn-sm btn-primary">🔍 กรอง Log เฉพาะวันนี้</button>
    `;
    document.getElementById("calFilterDayBtn")?.addEventListener("click", () => {
      state.mode = "custom";
      state.start = dayIso;
      state.end = dayIso;
      state.logPage = 1;
      const startIn = document.getElementById("dashStartDate");
      const endIn = document.getElementById("dashEndDate");
      if (startIn) startIn.value = dayIso;
      if (endIn) endIn.value = dayIso;
      document.querySelectorAll(".dash-preset-btn[data-mode]").forEach((b) =>
        b.classList.toggle("active", b.dataset.mode === "custom")
      );
      updateSubcontrolVisibility();
      refreshAnalytics();
    });
  }

  updateDetailBox(state.selectedCalDay);

  grid.querySelectorAll(".cal-cell[data-day]").forEach((btn) =>
    btn.addEventListener("click", () => {
      const clickedDay = btn.dataset.day;
      state.selectedCalDay = state.selectedCalDay === clickedDay ? "" : clickedDay;
      grid.querySelectorAll(".cal-cell.is-selected").forEach((c) => c.classList.remove("is-selected"));
      if (state.selectedCalDay) btn.classList.add("is-selected");
      updateDetailBox(state.selectedCalDay);
    })
  );
}

function renderTrendChart(payload) {
  const wrap = document.getElementById("trendChartWrap");
  const timeline = payload.summary.timeline || [];
  const gran = payload.range?.activeGranularity || "day";

  const labelEl = document.getElementById("dashRangeLabel");
  if (labelEl) {
    labelEl.textContent =
      payload.range.mode === "all"
        ? "ช่วงข้อมูล: รวมทั้งหมด (All-Time)"
        : `ช่วงข้อมูล: ${payload.range.startDay} ถึง ${payload.range.endDay}`;
  }

  if (timeline.length === 0) {
    wrap.innerHTML = `<div style="padding:36px 12px;text-align:center;color:var(--muted);font-size:11.5px;">ยังไม่มีข้อมูลสถิติในช่วงเวลานี้ — เมื่อมีคนเข้าหน้าเว็บ กดโหลด หรือเข้าหน้า Buy Me a Coffee กราฟจะแสดงอัตโนมัติ</div>`;
    return;
  }

  const W = Math.max(460, timeline.length * 42);
  const H = 195;
  const padL = 34;
  const padR = 16;
  const padT = 16;
  const padB = 30;
  const plotW = W - padL - padR;
  const plotH = H - padT - padB;

  const maxY = Math.max(
    4,
    ...timeline.map((d) => Math.max(d.pageViews, d.downloads, d.coffee))
  );

  const stepX = timeline.length > 1 ? plotW / (timeline.length - 1) : 0;
  const barW = Math.min(20, Math.max(8, (plotW / Math.max(timeline.length, 4)) * 0.42));

  const yPos = (val) => padT + plotH - (val / maxY) * plotH;
  const xPos = (idx) => (timeline.length === 1 ? padL + plotW / 2 : padL + idx * stepX);

  const gridLines = [0, 0.25, 0.5, 0.75, 1].map((r) => {
    const y = padT + plotH * (1 - r);
    const val = Math.round(maxY * r);
    return `
      <line x1="${padL}" y1="${y}" x2="${W - padR}" y2="${y}" stroke="rgba(148,163,184,0.16)" stroke-dasharray="3 3" />
      <text x="${padL - 6}" y="${y + 3}" text-anchor="end" fill="#94a3b8" font-size="9">${val}</text>
    `;
  }).join("");

  const viewPoints = timeline.map((d, i) => `${xPos(i)},${yPos(d.pageViews)}`).join(" ");
  const barsAndDots = timeline.map((d, i) => {
    const x = xPos(i);
    const dlY = yPos(d.downloads);
    const dlH = Math.max(0, padT + plotH - dlY);
    const cfY = yPos(d.coffee);
    const cfH = Math.max(0, padT + plotH - cfY);
    const lbl = gran === "day" ? d.period.slice(5) : d.period;
    const showLabel = timeline.length <= 14 || i % Math.ceil(timeline.length / 10) === 0 || i === timeline.length - 1;

    return `
      <g>
        <title>${d.period} | เข้าชม: ${d.pageViews} | ดาวน์โหลด: ${d.downloads} | Buy Me a Coffee: ${d.coffee}</title>
        <rect x="${x - barW * 0.7}" y="${dlY}" width="${barW * 0.85}" height="${dlH}" rx="3" fill="url(#dlBarGrad)" />
        <rect x="${x + barW * 0.2}" y="${cfY}" width="${barW * 0.5}" height="${cfH}" rx="2.5" fill="#f59e0b" opacity="0.9" />
        <circle cx="${x}" cy="${yPos(d.pageViews)}" r="3.2" fill="#06b6d4" stroke="#0f172a" stroke-width="1.2" />
        ${showLabel ? `<text x="${x}" y="${H - 9}" text-anchor="middle" fill="#94a3b8" font-size="9">${escapeHtml(lbl)}</text>` : ""}
      </g>
    `;
  }).join("");

  wrap.innerHTML = `
    <svg viewBox="0 0 ${W} ${H}" style="width:100%;min-width:420px;height:195px;display:block;">
      <defs>
        <linearGradient id="dlBarGrad" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stop-color="#8b5cf6" />
          <stop offset="100%" stop-color="#4f46e5" stop-opacity="0.7" />
        </linearGradient>
      </defs>
      ${gridLines}
      ${timeline.length > 1 ? `<polyline fill="none" stroke="#06b6d4" stroke-width="2" points="${viewPoints}" />` : ""}
      ${barsAndDots}
    </svg>
  `;
}

function renderPlatformDonut(payload) {
  const wrap = document.getElementById("platformDonutWrap");
  const platforms = payload.summary.platforms || {};
  const order = ["windows", "macos", "android_installer", "android_media"];
  const total = order.reduce((sum, k) => sum + Number(platforms[k] || 0), 0);

  const radius = 44;
  const circ = 2 * Math.PI * radius;
  let offset = 0;

  const segments = total > 0
    ? order.map((k) => {
        const val = Number(platforms[k] || 0);
        const frac = val / total;
        const dash = frac * circ;
        const seg = `<circle cx="58" cy="58" r="${radius}" fill="none" stroke="${PLATFORM_COLORS[k]}" stroke-width="14" stroke-dasharray="${dash} ${circ - dash}" stroke-dashoffset="${-offset}" transform="rotate(-90 58 58)" />`;
        offset += dash;
        return seg;
      }).join("")
    : `<circle cx="58" cy="58" r="${radius}" fill="none" stroke="rgba(148,163,184,0.22)" stroke-width="14" />`;

  const bars = order.map((k) => {
    const val = Number(platforms[k] || 0);
    const pct = total > 0 ? Math.round((val / total) * 100) : 0;
    const meta = PLATFORM_LABELS[k] || { name: k, icon: "📦" };
    return `
      <div>
        <div class="bar-row-top">
          <span>${meta.icon} ${escapeHtml(meta.name)}</span>
          <strong>${formatNum(val)} <span style="color:var(--muted);font-weight:500;">(${pct}%)</span></strong>
        </div>
        <div class="bar-track"><div class="bar-fill" style="width:${pct}%;background:${PLATFORM_COLORS[k]};"></div></div>
      </div>
    `;
  }).join("");

  wrap.innerHTML = `
    <div class="donut-wrap">
      <svg width="116" height="116" viewBox="0 0 116 116" style="flex-shrink:0;">
        ${segments}
        <text x="58" y="55" text-anchor="middle" fill="currentColor" font-size="16" font-weight="800">${formatNum(total)}</text>
        <text x="58" y="69" text-anchor="middle" fill="#94a3b8" font-size="9">ดาวน์โหลด</text>
      </svg>
      <div class="bar-list">${bars}</div>
    </div>
  `;
}

function renderRankedBars(elId, obj, color = "#06b6d4", emptyText = "ยังไม่มีข้อมูล") {
  const el = document.getElementById(elId);
  const entries = Object.entries(obj || {}).sort((a, b) => b[1] - a[1]).slice(0, 6);
  const total = entries.reduce((s, [, v]) => s + v, 0);
  if (entries.length === 0) {
    el.innerHTML = `<div style="font-size:11px;color:var(--muted);padding:8px 0;">${emptyText}</div>`;
    return;
  }
  el.innerHTML = `<div class="bar-list">${entries
    .map(([k, v]) => {
      const pct = total > 0 ? Math.round((v / total) * 100) : 0;
      return `
        <div>
          <div class="bar-row-top">
            <span style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;max-width:72%;">${escapeHtml(k)}</span>
            <strong>${formatNum(v)} <span style="color:var(--muted);font-weight:500;">(${pct}%)</span></strong>
          </div>
          <div class="bar-track"><div class="bar-fill" style="width:${pct}%;background:${color};"></div></div>
        </div>
      `;
    })
    .join("")}</div>`;
}

function renderCoffeeSection(payload) {
  const kpi = payload.summary.kpi;
  const don = payload.donations || { count: 0, byCurrency: {}, recent: [] };
  document.getElementById("coffeeStatViews").textContent = formatNum(kpi.coffeeViews);
  document.getElementById("coffeeStatClicks").textContent = formatNum(kpi.coffeeClicks);
  document.getElementById("coffeeStatRate").textContent = `${kpi.coffeeRate}%`;

  const totalEl = document.getElementById("coffeeKofiTotalText");
  const badgeEl = document.getElementById("coffeeKofiCountBadge");
  const recentEl = document.getElementById("coffeeRecentDonations");
  if (totalEl) totalEl.textContent = formatCurrencyMap(don.byCurrency) || "ยังไม่มีรายการ";
  if (badgeEl) badgeEl.textContent = `${formatNum(don.count)} รายการ`;

  if (recentEl) {
    const recent = don.recent || [];
    if (recent.length === 0) {
      recentEl.innerHTML = `<div style="font-size:11px;color:var(--muted);">ยังไม่มีรายการโอนผ่าน Ko-fi ในช่วงเวลานี้</div>`;
    } else {
      recentEl.innerHTML = recent
        .slice(0, 5)
        .map((d) => {
          const money = formatCurrencyMap({ [d.currency]: d.amount });
          return `
            <div class="kofi-recent-item">
              <div style="min-width:0;">
                <strong style="font-size:11.5px;">${escapeHtml(d.from_name || "Supporter")}</strong>
                ${d.message ? `<div style="font-size:10.5px;color:var(--muted);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">“${escapeHtml(d.message)}”</div>` : ""}
              </div>
              <span class="badge amber" style="flex-shrink:0;">+${escapeHtml(money)}</span>
            </div>
          `;
        })
        .join("");
    }
  }

  renderRankedBars(
    "coffeeDevicesBars",
    payload.summary.coffeeDevices,
    "#f59e0b",
    "ยังไม่มีสถิติอุปกรณ์ที่เข้าหน้า Coffee"
  );
}

function renderInsights(payload) {
  renderCoffeeSection(payload);

  const pagesAndTabs = {};
  for (const [k, v] of Object.entries(payload.summary.pages || {})) {
    const pretty = k === "/index.html" ? "🏠 หน้าแรก (ดาวน์โหลด)" : k === "/how-to.html" ? "📖 คู่มือ How-To" : k === "/faq.html" ? "🎯 Tips" : k === "/goodies.html" ? "⚡ ของดีบอกต่อ" : k === "/coffee.html" ? "☕ Buy Me a Coffee" : k;
    pagesAndTabs[pretty] = (pagesAndTabs[pretty] || 0) + v;
  }
  for (const [k, v] of Object.entries(payload.summary.howtoTabs || {})) {
    pagesAndTabs[`แท็บ How-To: ${k}`] = (pagesAndTabs[`แท็บ How-To: ${k}`] || 0) + v;
  }
  renderRankedBars("topPagesBars", pagesAndTabs, "#7c3aed", "ยังไม่มีสถิติการเปิดหน้า");
  renderRankedBars("topVersionsBars", payload.summary.versions, "#10b981", "ยังไม่มีสถิติเวอร์ชัน");
  renderRankedBars("topDevicesBars", payload.summary.devices, "#06b6d4", "ยังไม่มีข้อมูลอุปกรณ์");
  renderRankedBars("topCountriesBars", payload.summary.countries, "#38bdf8", "ยังไม่มีข้อมูลพื้นที่");
}

function eventBadgeHtml(type) {
  if (type === "download") return `<span class="log-badge download">📥 ดาวน์โหลด</span>`;
  if (type === "kofi_donation") return `<span class="log-badge donation">💰 Ko-fi โอนเข้า</span>`;
  if (type === "coffee_view") return `<span class="log-badge coffee">☕ เข้าหน้า Coffee</span>`;
  if (type === "coffee_click") return `<span class="log-badge coffee">☕ กดปุ่ม Coffee</span>`;
  if (type === "page_view") return `<span class="log-badge page_view">👀 เข้าชมหน้า</span>`;
  if (type === "howto_tab") return `<span class="log-badge howto_tab">📖 แท็บ How-To</span>`;
  if (type === "tips_tab") return `<span class="log-badge howto_tab">🎯 แท็บ Tips</span>`;
  if (type === "goodie_click") return `<span class="log-badge download">⚡ กดของดีบอกต่อ</span>`;
  if (type === "admin_edit") return `<span class="log-badge admin_edit">⚙️ Admin แก้ไข</span>`;
  return `<span class="log-badge">${escapeHtml(type)}</span>`;
}

function buildPageNumbers(current, total) {
  if (total <= 7) {
    return Array.from({ length: total }, (_, i) => i + 1);
  }
  const pages = [1];
  const left = Math.max(2, current - 1);
  const right = Math.min(total - 1, current + 1);
  if (left > 2) pages.push("...");
  for (let p = left; p <= right; p++) pages.push(p);
  if (right < total - 1) pages.push("...");
  pages.push(total);
  return pages;
}

function renderLogsPagination(payload) {
  const wrap = document.getElementById("analyticsLogsPagination");
  if (!wrap) return;

  const pg = payload.logsPagination || {
    page: state.logPage,
    pageSize: state.logPageSize,
    total: (payload.logs || []).length,
    totalPages: 1
  };
  state.logPage = pg.page;

  if (pg.total === 0) {
    wrap.innerHTML = "";
    return;
  }

  const startRow = (pg.page - 1) * pg.pageSize + 1;
  const endRow = Math.min(pg.total, startRow + (payload.logs || []).length - 1);
  const pageNums = buildPageNumbers(pg.page, pg.totalPages);

  const pageBtnsHtml = pageNums
    .map((p) =>
      p === "..."
        ? `<span class="logs-page-ellipsis">…</span>`
        : `<button type="button" class="btn btn-sm ${p === pg.page ? "btn-primary" : ""} logs-page-num" data-page="${p}">${p}</button>`
    )
    .join("");

  wrap.innerHTML = `
    <div class="logs-pagination-info">
      <span>แสดง <strong>${formatNum(startRow)}–${formatNum(endRow)}</strong> จากทั้งหมด <strong>${formatNum(pg.total)}</strong> รายการ (หน้า ${pg.page}/${pg.totalPages})</span>
      <label class="logs-pagesize-wrap">
        <span>แสดงหน้าละ</span>
        <select id="dashLogPageSize" class="select" style="width:auto;padding:4px 8px;font-size:11px;">
          <option value="15" ${pg.pageSize === 15 ? "selected" : ""}>15</option>
          <option value="30" ${pg.pageSize === 30 ? "selected" : ""}>30</option>
          <option value="50" ${pg.pageSize === 50 ? "selected" : ""}>50</option>
        </select>
        <span>รายการ</span>
      </label>
    </div>
    <div class="logs-pagination-controls">
      <button type="button" class="btn btn-sm" id="dashLogsPrevBtn" ${pg.page <= 1 ? "disabled" : ""}>‹ ก่อนหน้า</button>
      ${pageBtnsHtml}
      <button type="button" class="btn btn-sm" id="dashLogsNextBtn" ${pg.page >= pg.totalPages ? "disabled" : ""}>ถัดไป ›</button>
    </div>
  `;

  document.getElementById("dashLogPageSize")?.addEventListener("change", (e) => {
    state.logPageSize = Number(e.target.value) || 15;
    state.logPage = 1;
    refreshAnalytics();
  });
  document.getElementById("dashLogsPrevBtn")?.addEventListener("click", () => {
    if (state.logPage > 1) {
      state.logPage -= 1;
      refreshAnalytics();
    }
  });
  document.getElementById("dashLogsNextBtn")?.addEventListener("click", () => {
    if (state.logPage < pg.totalPages) {
      state.logPage += 1;
      refreshAnalytics();
    }
  });
  wrap.querySelectorAll(".logs-page-num").forEach((btn) =>
    btn.addEventListener("click", () => {
      const target = Number(btn.dataset.page);
      if (target && target !== state.logPage) {
        state.logPage = target;
        refreshAnalytics();
      }
    })
  );
}

function renderLogsTable(payload) {
  const tbody = document.getElementById("analyticsLogsBody");
  const logs = payload.logs || [];

  if (logs.length === 0) {
    tbody.innerHTML = `<tr><td colspan="5" style="text-align:center;color:var(--muted);padding:18px;">ไม่พบประวัติ Log ในช่วงเวลาที่เลือก</td></tr>`;
    renderLogsPagination(payload);
    return;
  }

  tbody.innerHTML = logs
    .map(
      (l) => `
      <tr>
        <td style="white-space:nowrap;font-size:10.5px;">${formatDateTh(l.created_at)}</td>
        <td>${eventBadgeHtml(l.event_type)}</td>
        <td>
          <strong>${escapeHtml(l.label || l.target)}</strong>
          ${l.version ? `<span class="badge cyan" style="margin-left:4px;">v${escapeHtml(l.version)}</span>` : ""}
        </td>
        <td>${escapeHtml(l.device_os || "-")}</td>
        <td>${escapeHtml(l.country || "-")}</td>
      </tr>
    `
    )
    .join("");

  renderLogsPagination(payload);
}

function exportCsv() {
  if (!lastPayload) return;
  const logs = lastPayload.logs || [];
  const header = ["DateTime", "Day", "EventType", "Target", "Label", "Version", "DeviceOS", "Country"];
  const rows = logs.map((l) =>
    [l.created_at, l.day, l.event_type, l.target, l.label, l.version, l.device_os, l.country]
      .map((v) => `"${String(v ?? "").replaceAll('"', '""')}"`)
      .join(",")
  );
  const csv = "\uFEFF" + [header.join(","), ...rows].join("\n");
  const blob = new Blob([csv], { type: "text/csv;charset=utf-8" });
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = `jaecoo-analytics-${lastPayload.range.startDay}_to_${lastPayload.range.endDay}.csv`;
  a.click();
}

export async function refreshAnalytics() {
  const token = getTokenFn();
  if (!token) return;

  const qs = new URLSearchParams();
  qs.set("mode", state.mode);
  if (state.mode === "month") {
    qs.set("year", String(state.year));
    qs.set("month", String(state.month));
  } else if (state.mode === "year") {
    qs.set("year", String(state.year));
  } else if (state.mode === "custom") {
    if (state.start) qs.set("start", state.start);
    if (state.end) qs.set("end", state.end);
  }
  qs.set("calMonth", `${state.calYear}-${String(state.calMonth).padStart(2, "0")}`);
  if (state.granularity) qs.set("granularity", state.granularity);
  if (state.logType && state.logType !== "all") qs.set("logType", state.logType);
  if (state.q) qs.set("q", state.q);
  qs.set("page", String(state.logPage || 1));
  qs.set("pageSize", String(state.logPageSize || 15));

  try {
    const res = await fetch(`/api/admin/analytics?${qs.toString()}`, {
      headers: { Authorization: `Bearer ${token}` },
      cache: "no-store"
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const payload = await res.json();
    lastPayload = payload;

    const engBadge = document.getElementById("analyticsEngineBadge");
    if (engBadge) {
      engBadge.textContent =
        payload.engine === "d1"
          ? "⚡ Cloudflare D1 (100k/day)"
          : payload.engine === "kv"
          ? "📦 Cloudflare KV Mode"
          : payload.engine === "local"
          ? "💻 Local Dev Log"
          : "⚠️ ไม่มี DB";
    }

    populateMonthYearSelectors(payload.availableYears || []);
    renderKpis(payload);
    renderCalendar(payload);
    renderTrendChart(payload);
    renderPlatformDonut(payload);
    renderInsights(payload);
    renderLogsTable(payload);
  } catch (err) {
    console.error(err);
    showToast(`โหลดสถิติ Dashboard ไม่สำเร็จ: ${err.message}`);
  }
}

export function initAnalyticsDashboard(tokenGetter) {
  getTokenFn = tokenGetter;

  const todayIso = new Date(Date.now() + 7 * 3600 * 1000).toISOString().slice(0, 10);
  const startDefault = new Date(Date.now() + 7 * 3600 * 1000 - 29 * 86400000).toISOString().slice(0, 10);
  state.start = startDefault;
  state.end = todayIso;
  const startIn = document.getElementById("dashStartDate");
  const endIn = document.getElementById("dashEndDate");
  if (startIn) startIn.value = startDefault;
  if (endIn) endIn.value = todayIso;

  populateMonthYearSelectors([]);
  updateSubcontrolVisibility();

  document.querySelectorAll(".dash-preset-btn[data-mode]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.mode = btn.dataset.mode;
      state.granularity = "";
      state.logPage = 1;
      document.querySelectorAll(".dash-preset-btn[data-mode]").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      document.querySelectorAll(".dash-gran-btn").forEach((b) => b.classList.toggle("active", b.dataset.gran === ""));
      updateSubcontrolVisibility();
      refreshAnalytics();
    });
  });

  document.querySelectorAll(".dash-gran-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.granularity = btn.dataset.gran || "";
      document.querySelectorAll(".dash-gran-btn").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      refreshAnalytics();
    });
  });

  document.getElementById("dashMonthSelect")?.addEventListener("change", (e) => {
    state.month = Number(e.target.value);
    state.calMonth = state.month;
    state.calYear = state.year;
    state.logPage = 1;
    refreshAnalytics();
  });
  document.getElementById("dashYearSelect")?.addEventListener("change", (e) => {
    state.year = Number(e.target.value);
    if (state.mode === "month") {
      state.calYear = state.year;
      state.calMonth = state.month;
    }
    state.logPage = 1;
    refreshAnalytics();
  });

  document.getElementById("calPrevBtn")?.addEventListener("click", () => {
    state.calMonth -= 1;
    if (state.calMonth < 1) {
      state.calMonth = 12;
      state.calYear -= 1;
    }
    state.selectedCalDay = "";
    refreshAnalytics();
  });
  document.getElementById("calNextBtn")?.addEventListener("click", () => {
    state.calMonth += 1;
    if (state.calMonth > 12) {
      state.calMonth = 1;
      state.calYear += 1;
    }
    state.selectedCalDay = "";
    refreshAnalytics();
  });
  document.getElementById("calTodayBtn")?.addEventListener("click", () => {
    const bkkNow = new Date(Date.now() + 7 * 3600 * 1000);
    state.calYear = bkkNow.getUTCFullYear();
    state.calMonth = bkkNow.getUTCMonth() + 1;
    state.selectedCalDay = "";
    refreshAnalytics();
  });
  document.getElementById("dashApplyCustomBtn")?.addEventListener("click", () => {
    state.start = document.getElementById("dashStartDate").value;
    state.end = document.getElementById("dashEndDate").value;
    state.logPage = 1;
    refreshAnalytics();
  });

  document.getElementById("dashRefreshBtn")?.addEventListener("click", refreshAnalytics);
  document.getElementById("dashResetBtn")?.addEventListener("click", async () => {
    const token = getTokenFn();
    if (!token) return;
    const ok = window.confirm(
      "ยืนยันล้างข้อมูลสถิติและประวัติการใช้งาน (Dashboard & Activity Log) ทั้งหมดให้เริ่มนับจาก 0 หรือไม่?\n\n* ไม่กระทบข้อความหน้าเว็บ How-To รูปภาพ หรือไฟล์ดาวน์โหลด"
    );
    if (!ok) return;
    try {
      showToast("กำลังล้างข้อมูลสถิติทั้งหมด...");
      const res = await fetch("/api/admin/analytics", {
        method: "DELETE",
        headers: { Authorization: `Bearer ${token}` }
      });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      showToast("✅ ล้างข้อมูลสถิติทั้งหมดเรียบร้อยแล้ว เริ่มนับใหม่จาก 0!");
      await refreshAnalytics();
    } catch (err) {
      showToast(`ล้างสถิติไม่สำเร็จ: ${err.message}`, 4000);
    }
  });
  document.getElementById("dashExportCsvBtn")?.addEventListener("click", exportCsv);

  document.getElementById("dashLogTypeFilter")?.addEventListener("change", (e) => {
    state.logType = e.target.value;
    state.logPage = 1;
    refreshAnalytics();
  });

  let searchTimer = null;
  document.getElementById("dashLogSearch")?.addEventListener("input", (e) => {
    state.q = e.target.value;
    state.logPage = 1;
    clearTimeout(searchTimer);
    searchTimer = setTimeout(refreshAnalytics, 260);
  });

  refreshAnalytics();
}
