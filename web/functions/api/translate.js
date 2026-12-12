import { jsonResponse } from "./_shared.js";

function hashText(str) {
  let h = 2166136261;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return (h >>> 0).toString(16);
}

async function googleTranslateSingle(text, sourceLang, targetLang) {
  const url = `https://translate.googleapis.com/translate_a/single?client=gtx&sl=${encodeURIComponent(sourceLang)}&tl=${encodeURIComponent(targetLang)}&dt=t&q=${encodeURIComponent(text)}`;
  const res = await fetch(url, {
    headers: {
      "User-Agent": "Mozilla/5.0"
    }
  });
  if (!res.ok) {
    throw new Error(`Translate HTTP ${res.status}`);
  }
  const json = await res.json();
  if (!Array.isArray(json?.[0])) return text;
  const joined = json[0].map((part) => (Array.isArray(part) ? part[0] || "" : "")).join("");
  return joined || text;
}

export async function onRequestPost(context) {
  try {
    const body = await context.request.json();
    const rawTexts = Array.isArray(body?.texts) ? body.texts : [];
    const target = String(body?.target || "en").slice(0, 8);
    const source = String(body?.source || "th").slice(0, 8);

    const uniqueTexts = [
      ...new Set(
        rawTexts
          .map((t) => String(t ?? "").trim())
          .filter((t) => t.length > 0 && t.length <= 4000)
      )
    ].slice(0, 80);

    const translations = {};
    if (uniqueTexts.length === 0 || target === source) {
      for (const t of uniqueTexts) translations[t] = t;
      return jsonResponse({ ok: true, translations });
    }

    const kv = context.env?.JAECOO_KV;
    const missing = [];

    for (const t of uniqueTexts) {
      // If text contains no Thai characters, skip translating (keep URLs, versions, English strings intact)
      if (!/[\u0E00-\u0E7F]/.test(t)) {
        translations[t] = t;
        continue;
      }
      if (kv) {
        const key = `tr_${source}_${target}_${hashText(t)}`;
        const cached = await kv.get(key);
        if (cached) {
          translations[t] = cached;
          continue;
        }
      }
      missing.push(t);
    }

    // Translate missing strings in safe concurrent batches of 6
    const CONCURRENCY = 6;
    for (let i = 0; i < missing.length; i += CONCURRENCY) {
      const slice = missing.slice(i, i + CONCURRENCY);
      await Promise.all(
        slice.map(async (text) => {
          try {
            const out = await googleTranslateSingle(text, source, target);
            translations[text] = out;
            if (kv && out && out !== text) {
              const key = `tr_${source}_${target}_${hashText(text)}`;
              await kv.put(key, out, { expirationTtl: 60 * 60 * 24 * 90 });
            }
          } catch (_) {
            translations[text] = text;
          }
        })
      );
    }

    return jsonResponse({ ok: true, translations });
  } catch (err) {
    return jsonResponse({ ok: false, error: err.message || "Translate failed", translations: {} }, 200);
  }
}
