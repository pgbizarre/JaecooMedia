import {
  applySharedChrome,
  escapeHtml,
  initThemeToggle,
  loadSiteData,
  showToast,
  trackEvent
} from "./store.js";

initThemeToggle();

const DEFAULT_BENEFITS = [
  "✨ พัฒนาและอัปเดต JaecooMedia และ JaecooStudio ให้รองรับเฟิร์มแวร์จอรถเวอร์ชันใหม่ๆ",
  "🛠 แก้ไขบั๊ก ปรับปรุงความเสถียรของ M3U / YouTube / Popup ลอย และโหมด Backup ก่อนเข้าศูนย์",
  "🌐 ดูแลคู่มือ How-To และเว็บพอร์ทัลให้เพื่อนๆ ชาว Jaecoo J5 ใช้งานได้ฟรีตลอดไป"
];

async function main() {
  const { data, source } = await loadSiteData();
  applySharedChrome(data.site);
  if (source === "api") {
    trackEvent("coffee_view", "/coffee.html", { label: "เข้าชมหน้า Buy Me a Coffee" });
    trackEvent("page_view", "/coffee.html", { label: "Buy Me a Coffee" });
  }

  const sup = data.site?.support || {};

  const badgeEl = document.getElementById("coffeeBadge");
  if (sup.badgeText) {
    badgeEl.textContent = sup.badgeText;
    badgeEl.style.display = "inline-flex";
  } else if (sup.badgeText === "") {
    badgeEl.style.display = "none";
  }

  const rawTitle = (sup.title || "สนับสนุนผู้พัฒนา").replace(/\s*&\s*ติดต่อสอบถาม/g, "").trim();
  document.getElementById("coffeeTitle").textContent = rawTitle || "สนับสนุนผู้พัฒนา";

  if (sup.description !== undefined) {
    document.getElementById("coffeeDesc").textContent = sup.description;
  }

  document.getElementById("coffeeBenefitsTitle").textContent =
    sup.benefitsTitle || "กำลังใจของคุณช่วยอะไรได้บ้าง?";

  const benefits = Array.isArray(sup.benefits) && sup.benefits.length > 0 ? sup.benefits : DEFAULT_BENEFITS;
  document.getElementById("coffeeBenefitsList").innerHTML = benefits
    .filter((b) => String(b || "").trim().length > 0)
    .map((b) => `<div>${escapeHtml(b)}</div>`)
    .join("");

  const thankEl = document.getElementById("coffeeThankYou");
  if (sup.thankYouNote === "") {
    thankEl.style.display = "none";
  } else {
    thankEl.textContent = `💛 ${sup.thankYouNote || "ขอบคุณทุกกำลังใจครับ!"}`;
    thankEl.style.display = "block";
  }

  document.getElementById("coffeeQrTitle").textContent = sup.qrTitle || "สแกน PromptPay QR";
  document.getElementById("coffeeQrSubtitle").textContent =
    sup.qrSubtitle || "รองรับทุกแอปธนาคารในประเทศไทย";

  const qrUrl = sup.qrImage || "./assets/qr-promptpay.png";
  const qrImg = document.getElementById("coffeeQrImg");
  qrImg.src = qrUrl;

  const nameWrap = document.getElementById("promptPayNameWrap");
  const nameEl = document.getElementById("promptPayName");
  const ppName = sup.promptPayName !== undefined ? sup.promptPayName : "ผู้พัฒนา JaecooMedia";
  if (ppName.trim()) {
    nameEl.textContent = ppName;
    nameWrap.style.display = "grid";
  } else {
    nameWrap.style.display = "none";
  }

  const contactBtn = document.getElementById("coffeeContactBtn");
  if (sup.contactUrl && sup.contactUrl.trim()) {
    contactBtn.textContent = `🔗 ${sup.contactText || "GitHub"}`;
    contactBtn.href = sup.contactUrl;
    contactBtn.style.display = "inline-flex";
  } else {
    contactBtn.style.display = "none";
  }
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดข้อมูลไม่สำเร็จ");
});
