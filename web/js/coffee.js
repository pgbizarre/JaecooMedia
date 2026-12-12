import {
  applySharedChrome,
  escapeHtml,
  getLocalizedSiteData,
  initThemeToggle,
  loadSiteData,
  showToast,
  trackEvent
} from "./store.js";
import { getLocalizedSiteDataSync, initLangToggle, t } from "./i18n.js";

initThemeToggle();

const DEFAULT_BENEFITS = [
  "✨ พัฒนาและอัปเดต JaecooMedia และ JaecooStudio ให้รองรับเฟิร์มแวร์จอรถเวอร์ชันใหม่ๆ",
  "🛠 แก้ไขบั๊ก ปรับปรุงความเสถียรของ M3U / YouTube / Popup ลอย และโหมด Backup ก่อนเข้าศูนย์",
  "🌐 ดูแลคู่มือ How-To และเว็บพอร์ทัลให้เพื่อนๆ ชาว Jaecoo J5 ใช้งานได้ฟรีตลอดไป"
];

const DEFAULT_KOFI_URL = "https://ko-fi.com/jaecoomedia";
let manualPayMode = null;
let currentKofiUrl = DEFAULT_KOFI_URL;

function applyPaymentMode(mode, lang) {
  const hasKofi = Boolean(currentKofiUrl);
  const resolved = mode === "kofi" && hasKofi ? "kofi" : "promptpay";

  const ppBtn = document.getElementById("payModePromptPayBtn");
  const kofiBtn = document.getElementById("payModeKofiBtn");
  const ppPanel = document.getElementById("promptPayPanel");
  const kofiPanel = document.getElementById("kofiPanel");
  const switchEl = document.getElementById("payModeSwitch");

  if (switchEl) switchEl.style.display = hasKofi ? "flex" : "none";
  if (ppBtn) {
    ppBtn.classList.toggle("active", resolved === "promptpay");
    ppBtn.textContent = lang === "en" ? "🇹🇭 PromptPay (TH)" : "🇹🇭 PromptPay QR";
  }
  if (kofiBtn) {
    kofiBtn.classList.toggle("active", resolved === "kofi");
    kofiBtn.textContent = lang === "en" ? "☕ Ko-fi (Card / Global)" : "☕ Ko-fi (บัตร / ต่างชาติ)";
  }
  if (ppPanel) ppPanel.style.display = resolved === "promptpay" ? "block" : "none";
  if (kofiPanel) kofiPanel.style.display = resolved === "kofi" ? "block" : "none";
}

let coffeeRenderSeq = 0;

function getCoffeeInput(rawData) {
  const sup = rawData?.site?.support || {};
  if (Array.isArray(sup.benefits) && sup.benefits.length > 0) return rawData;
  return {
    ...rawData,
    site: {
      ...(rawData?.site || {}),
      support: {
        ...sup,
        benefits: [...DEFAULT_BENEFITS]
      }
    }
  };
}

function applyCoffeeView(data, lang) {
  applySharedChrome(data.site, lang);

  const sup = data.site?.support || {};
  currentKofiUrl = (sup.kofiUrl !== undefined ? sup.kofiUrl : DEFAULT_KOFI_URL).trim();

  const badgeEl = document.getElementById("coffeeBadge");
  if (sup.badgeText) {
    badgeEl.textContent = sup.badgeText;
    badgeEl.style.display = "inline-flex";
  } else if (sup.badgeText === "") {
    badgeEl.style.display = "none";
  }

  const rawTitle = (sup.title || (lang === "en" ? "Support the Developer" : "สนับสนุนผู้พัฒนา"))
    .replace(/\s*&\s*ติดต่อสอบถาม/g, "")
    .trim();
  document.getElementById("coffeeTitle").textContent = rawTitle || (lang === "en" ? "Support the Developer" : "สนับสนุนผู้พัฒนา");

  if (sup.description !== undefined) {
    document.getElementById("coffeeDesc").textContent = sup.description;
  }

  document.getElementById("coffeeBenefitsTitle").textContent =
    sup.benefitsTitle || (lang === "en" ? "How does your support help?" : "กำลังใจของคุณช่วยอะไรได้บ้าง?");

  const benefits =
    Array.isArray(sup.benefits) && sup.benefits.length > 0 ? sup.benefits : DEFAULT_BENEFITS;

  document.getElementById("coffeeBenefitsList").innerHTML = benefits
    .filter((b) => String(b || "").trim().length > 0)
    .map((b) => `<div>${escapeHtml(b)}</div>`)
    .join("");

  const thankEl = document.getElementById("coffeeThankYou");
  if (sup.thankYouNote === "") {
    thankEl.style.display = "none";
  } else {
    thankEl.textContent = `💛 ${sup.thankYouNote || (lang === "en" ? "Thank you for all your support!" : "ขอบคุณทุกกำลังใจครับ!")}`;
    thankEl.style.display = "block";
  }

  document.getElementById("coffeeQrTitle").textContent =
    sup.qrTitle || (lang === "en" ? "Scan PromptPay QR" : "สแกน PromptPay QR");
  document.getElementById("coffeeQrSubtitle").textContent =
    sup.qrSubtitle || (lang === "en" ? "Supports all Thai mobile banking apps" : "รองรับทุกแอปธนาคารในประเทศไทย");

  const qrUrl = sup.qrImage || "./assets/qr-promptpay.png";
  document.getElementById("coffeeQrImg").src = qrUrl;

  const nameWrap = document.getElementById("promptPayNameWrap");
  const nameEl = document.getElementById("promptPayName");
  const ppName = sup.promptPayName !== undefined ? sup.promptPayName : "ผู้พัฒนา JaecooMedia";
  if (ppName.trim()) {
    nameEl.textContent = ppName;
    nameWrap.style.display = "grid";
  } else {
    nameWrap.style.display = "none";
  }

  // Ko-fi details
  if (currentKofiUrl) {
    document.getElementById("coffeeKofiTitle").textContent =
      lang === "en" ? "☕ Support via Ko-fi" : "☕ สนับสนุนผ่าน Ko-fi";
    document.getElementById("coffeeKofiSubtitle").textContent =
      lang === "en"
        ? "Accepts Visa, Mastercard, Apple Pay & Google Pay • Choose any amount"
        : "รองรับบัตร Visa / Mastercard / Apple Pay / Google Pay • เลือกจำนวนเงินเองได้";
    document.getElementById("coffeeKofiQrImg").src =
      `https://api.qrserver.com/v1/create-qr-code/?size=240x240&margin=8&data=${encodeURIComponent(currentKofiUrl)}`;
    document.getElementById("coffeeKofiUrlText").textContent = currentKofiUrl.replace(/^https?:\/\//i, "");
    const kofiLink = document.getElementById("coffeeKofiBtn");
    kofiLink.href = currentKofiUrl;
    kofiLink.textContent =
      lang === "en" ? "☕ Support on Ko-fi (Card / Apple Pay)" : "☕ เปิดหน้า Ko-fi เพื่อสนับสนุน";
  }

  const autoMode = lang === "en" && currentKofiUrl ? "kofi" : "promptpay";
  applyPaymentMode(manualPayMode || autoMode, lang);

  const contactBtn = document.getElementById("coffeeContactBtn");
  if (sup.contactUrl && sup.contactUrl.trim()) {
    contactBtn.textContent = `🔗 ${sup.contactText || "GitHub"}`;
    contactBtn.href = sup.contactUrl;
    contactBtn.style.display = "inline-flex";
  } else {
    contactBtn.style.display = "none";
  }

  const backBtn = document.querySelector('main.container a[href="./index.html"]');
  if (backBtn) backBtn.textContent = t("coffee.backHome", lang);
}

async function renderPage(rawData, lang) {
  const token = ++coffeeRenderSeq;
  const coffeeInput = getCoffeeInput(rawData);
  const opts = { scopes: ["site"] };
  const syncData = getLocalizedSiteDataSync(coffeeInput, lang, opts);
  applyCoffeeView(syncData, lang);

  if (lang !== "en") return;
  const localizedData = await getLocalizedSiteData(coffeeInput, lang, opts);
  if (token !== coffeeRenderSeq) return;
  applyCoffeeView(localizedData, lang);
}

async function main() {
  const { data: rawData, source, localeMeta } = await loadSiteData();
  let activeLang = "th";

  document.getElementById("payModePromptPayBtn")?.addEventListener("click", () => {
    manualPayMode = "promptpay";
    applyPaymentMode("promptpay", activeLang);
  });
  document.getElementById("payModeKofiBtn")?.addEventListener("click", () => {
    manualPayMode = "kofi";
    applyPaymentMode("kofi", activeLang);
  });
  document.getElementById("coffeeKofiBtn")?.addEventListener("click", () => {
    trackEvent("coffee_kofi_click", "/coffee.html", { label: currentKofiUrl });
  });

  activeLang = initLangToggle(localeMeta, async (nextLang) => {
    activeLang = nextLang;
    manualPayMode = null;
    await renderPage(rawData, nextLang);
  });

  await renderPage(rawData, activeLang);
  if (source === "api") {
    trackEvent("coffee_view", "/coffee.html", { label: "เข้าชมหน้า Buy Me a Coffee" });
    trackEvent("page_view", "/coffee.html", { label: "Buy Me a Coffee" });
  }
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดข้อมูลไม่สำเร็จ");
});
