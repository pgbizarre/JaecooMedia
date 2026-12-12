import { jsonResponse } from "./_shared.js";

function hashText(str) {
  let h = 2166136261;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return (h >>> 0).toString(16);
}

async function fetchWithTimeout(url, options = {}, timeoutMs = 6500) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    return await fetch(url, { ...options, signal: controller.signal });
  } finally {
    clearTimeout(timer);
  }
}

async function tryGoogleGtx(text, sourceLang, targetLang) {
  const url = `https://translate.googleapis.com/translate_a/single?client=gtx&sl=${encodeURIComponent(sourceLang)}&tl=${encodeURIComponent(targetLang)}&dt=t&q=${encodeURIComponent(text)}`;
  const res = await fetchWithTimeout(url, {
    headers: {
      "User-Agent": "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36",
      Accept: "application/json,text/plain,*/*"
    }
  });
  if (!res.ok) throw new Error(`GTX HTTP ${res.status}`);
  const raw = await res.text();
  const json = JSON.parse(raw);
  if (!Array.isArray(json?.[0])) throw new Error("GTX unexpected payload");
  const joined = json[0].map((part) => (Array.isArray(part) ? part[0] || "" : "")).join("").trim();
  if (!joined) throw new Error("GTX empty result");
  return joined;
}

async function tryGoogleChromeExt(text, sourceLang, targetLang) {
  const url = `https://clients5.google.com/translate_a/t?client=dict-chrome-ex&sl=${encodeURIComponent(sourceLang)}&tl=${encodeURIComponent(targetLang)}&q=${encodeURIComponent(text)}`;
  const res = await fetchWithTimeout(url, {
    headers: {
      "User-Agent": "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36",
      Accept: "application/json,text/plain,*/*"
    }
  });
  if (!res.ok) throw new Error(`ChromeEx HTTP ${res.status}`);
  const json = await res.json();
  let joined = "";
  if (Array.isArray(json)) {
    if (typeof json[0] === "string") {
      joined = json[0].trim();
    } else if (Array.isArray(json[0])) {
      joined = json[0].map((x) => (Array.isArray(x) ? x[0] || "" : String(x || ""))).join("").trim();
    }
  } else if (json?.sentences && Array.isArray(json.sentences)) {
    joined = json.sentences.map((s) => s.trans || "").join("").trim();
  }
  if (!joined) throw new Error("ChromeEx empty result");
  return joined;
}

function splitChunksForMyMemory(text, maxLen = 420) {
  if (text.length <= maxLen) return [text];
  const lines = text.split("\n");
  const chunks = [];
  let buf = "";
  for (const line of lines) {
    if (line.length > maxLen) {
      if (buf) {
        chunks.push(buf);
        buf = "";
      }
      for (let i = 0; i < line.length; i += maxLen) {
        chunks.push(line.slice(i, i + maxLen));
      }
    } else {
      const candidate = buf ? `${buf}\n${line}` : line;
      if (candidate.length > maxLen) {
        chunks.push(buf);
        buf = line;
      } else {
        buf = candidate;
      }
    }
  }
  if (buf) chunks.push(buf);
  return chunks;
}

async function tryMyMemorySingle(text, sourceLang, targetLang) {
  const chunks = splitChunksForMyMemory(text, 420);
  const outParts = [];
  for (const chunk of chunks) {
    if (!/[\u0E00-\u0E7F]/.test(chunk)) {
      outParts.push(chunk);
      continue;
    }
    const url = `https://api.mymemory.translated.net/get?q=${encodeURIComponent(chunk)}&langpair=${encodeURIComponent(`${sourceLang}|${targetLang}`)}`;
    const res = await fetchWithTimeout(url, {
      headers: { Accept: "application/json" }
    });
    if (!res.ok) throw new Error(`MyMemory HTTP ${res.status}`);
    const json = await res.json();
    const translated = String(json?.responseData?.translatedText || "").trim();
    if (
      !translated ||
      json?.quotaFinished ||
      Number(json?.responseStatus) !== 200 ||
      /MYMEMORY WARNING/i.test(translated)
    ) {
      throw new Error(`MyMemory unavailable (${json?.responseStatus})`);
    }
    outParts.push(translated);
  }
  const joined = outParts.join("\n").trim();
  if (!joined) throw new Error("MyMemory empty");
  return joined;
}

async function translateSingleWithFallback(text, sourceLang, targetLang) {
  const providers = [tryGoogleGtx, tryGoogleChromeExt, tryMyMemorySingle];
  for (const fn of providers) {
    try {
      const out = await fn(text, sourceLang, targetLang);
      if (out && out.trim() && out.trim() !== text.trim()) {
        return { text: out.trim(), ok: true };
      }
    } catch (_) {
      // Try next provider
    }
  }
  return { text, ok: false };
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
      return jsonResponse({ ok: true, translations, translatedCount: 0, failedCount: 0 });
    }

    const kv = context.env?.JAECOO_KV;
    const missing = [];
    let translatedCount = 0;

    for (const t of uniqueTexts) {
      if (!/[\u0E00-\u0E7F]/.test(t)) {
        translations[t] = t;
        continue;
      }
      if (kv) {
        const key = `tr_${source}_${target}_${hashText(t)}`;
        const cached = await kv.get(key);
        if (cached && cached !== t) {
          translations[t] = cached;
          translatedCount++;
          continue;
        }
      }
      missing.push(t);
    }

    let failedCount = 0;
    const CONCURRENCY = 5;
    for (let i = 0; i < missing.length; i += CONCURRENCY) {
      const slice = missing.slice(i, i + CONCURRENCY);
      await Promise.all(
        slice.map(async (text) => {
          const res = await translateSingleWithFallback(text, source, target);
          translations[text] = res.text;
          if (res.ok) {
            translatedCount++;
            if (kv) {
              const key = `tr_${source}_${target}_${hashText(text)}`;
              await kv.put(key, res.text, { expirationTtl: 60 * 60 * 24 * 90 });
            }
          } else {
            failedCount++;
          }
        })
      );
    }

    return jsonResponse({ ok: true, translations, translatedCount, failedCount });
  } catch (err) {
    return jsonResponse({ ok: false, error: err.message || "Translate failed", translations: {} }, 200);
  }
}
