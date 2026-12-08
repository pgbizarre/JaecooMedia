import {
  applySharedChrome,
  initThemeToggle,
  loadSiteData,
  showToast
} from "./store.js";

initThemeToggle();

function setupTiers() {
  const cards = document.querySelectorAll(".tier-card");
  const badge = document.getElementById("selectedTierBadge");

  cards.forEach((card) => {
    card.addEventListener("click", () => {
      cards.forEach((c) => c.classList.remove("active"));
      card.classList.add("active");
      const label = card.dataset.label || "";
      const amount = card.dataset.amount || "";
      badge.textContent = `${label} • ${amount}`;
    });
  });
}

async function main() {
  setupTiers();

  const { data } = await loadSiteData();
  applySharedChrome(data.site);

  const sup = data.site?.support || {};
  if (sup.title) document.getElementById("coffeeTitle").textContent = sup.title;
  if (sup.description) document.getElementById("coffeeDesc").textContent = sup.description;
  if (sup.thankYouNote) document.getElementById("coffeeThankYou").textContent = `💛 ${sup.thankYouNote}`;

  const qrUrl = sup.qrImage || "./assets/qr-promptpay.png";
  document.getElementById("coffeeQrImg").src = qrUrl;
  document.getElementById("downloadQrBtn").href = qrUrl;

  const ppNum = sup.promptPayNumber || "085-070-7629";
  const ppName = sup.promptPayName || "ผู้พัฒนา JaecooMedia";
  document.getElementById("promptPayNumber").textContent = ppNum;
  document.getElementById("promptPayName").textContent = ppName;

  const contactBtn = document.getElementById("coffeeContactBtn");
  contactBtn.textContent = `🔗 ${sup.contactText || "GitHub"}`;
  contactBtn.href = sup.contactUrl || "#";

  document.getElementById("copyPromptPayBtn").addEventListener("click", async () => {
    const clean = ppNum.replace(/[^0-9]/g, "") || ppNum;
    try {
      await navigator.clipboard.writeText(clean);
      showToast(`คัดลอกเบอร์ PromptPay (${clean}) แล้ว ขอบคุณครับ!`);
    } catch {
      showToast(clean);
    }
  });
}

main().catch((err) => {
  console.error(err);
  showToast("โหลดข้อมูลไม่สำเร็จ");
});
