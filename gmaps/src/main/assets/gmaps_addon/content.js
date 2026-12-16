(function () {
  if (window.__jaecooGmapsRemoteBound) return;
  window.__jaecooGmapsRemoteBound = true;

  let port = null;

  function connectPort() {
    try {
      port = browser.runtime.connectNative("jaecoogmaps");
      port.onMessage.addListener((msg) => {
        if (!msg || typeof msg !== "object") return;
        if (msg.type === "type_text") {
          handleTypeText(msg.text || "", Boolean(msg.submit), msg.fieldHint || "auto");
        }
      });
      port.onDisconnect.addListener(() => {
        port = null;
        setTimeout(connectPort, 1500);
      });
    } catch (e) {
      setTimeout(connectPort, 2000);
    }
  }

  function isVisible(el) {
    if (!el || el.disabled || el.readOnly) return false;
    const style = window.getComputedStyle(el);
    if (style.display === "none" || style.visibility === "hidden") return false;
    const rect = el.getBoundingClientRect();
    return rect.width > 0 && rect.height > 0;
  }

  function findTargetInput(fieldHint) {
    const active = document.activeElement;
    if (active && (active.tagName === "INPUT" || active.tagName === "TEXTAREA") && isVisible(active)) {
      if (fieldHint === "password" && active.type !== "password") {
        const pw = findPasswordInput();
        if (pw) return pw;
      }
      return active;
    }

    if (fieldHint === "password") {
      const pw = findPasswordInput();
      if (pw) return pw;
    }

    if (fieldHint === "email") {
      const em = document.querySelector('input[type="email"], input#identifierId');
      if (isVisible(em)) return em;
    }

    const candidates = [
      'input[type="password"]',
      'input[name="Passwd"]',
      'input[type="email"]',
      'input#identifierId',
      'input#searchboxinput',
      'input[type="text"]',
      'input[type="tel"]',
      'input:not([type="hidden"]):not([type="checkbox"]):not([type="radio"]):not([type="submit"]):not([type="button"])',
      'textarea'
    ];
    for (const sel of candidates) {
      const list = document.querySelectorAll(sel);
      for (const el of list) {
        if (isVisible(el)) return el;
      }
    }
    return null;
  }

  function findPasswordInput() {
    const list = document.querySelectorAll('input[type="password"], input[name="Passwd"]');
    for (const el of list) {
      if (isVisible(el)) return el;
    }
    return null;
  }

  function setNativeValue(el, value) {
    const proto = el.tagName === "TEXTAREA"
      ? window.HTMLTextAreaElement.prototype
      : window.HTMLInputElement.prototype;
    const descriptor = Object.getOwnPropertyDescriptor(proto, "value");
    if (descriptor && descriptor.set) {
      descriptor.set.call(el, value);
    } else {
      el.value = value;
    }
    el.dispatchEvent(new Event("input", { bubbles: true }));
    el.dispatchEvent(new Event("change", { bubbles: true }));
  }

  function triggerSubmit(el, fieldHint) {
    // Google Sign-In next buttons
    const isPassword = fieldHint === "password" || (el && el.type === "password");
    const nextBtn = isPassword
      ? document.querySelector("#passwordNext button, #passwordNext")
      : document.querySelector("#identifierNext button, #identifierNext");
    if (nextBtn && isVisible(nextBtn)) {
      nextBtn.click();
      return;
    }
    // Generic Enter key + form submit fallback
    if (el) {
      const evOpts = { key: "Enter", code: "Enter", keyCode: 13, which: 13, bubbles: true };
      el.dispatchEvent(new KeyboardEvent("keydown", evOpts));
      el.dispatchEvent(new KeyboardEvent("keypress", evOpts));
      el.dispatchEvent(new KeyboardEvent("keyup", evOpts));
      if (el.form && typeof el.form.requestSubmit === "function") {
        try { el.form.requestSubmit(); } catch (_) {}
      }
    }
  }

  function handleTypeText(text, submit, fieldHint) {
    const target = findTargetInput(fieldHint);
    if (!target) {
      if (port) port.postMessage({ type: "type_result", ok: false, reason: "no_input" });
      return;
    }
    target.focus();
    setNativeValue(target, text);
    if (submit) {
      setTimeout(() => triggerSubmit(target, fieldHint), 120);
    }
    if (port) port.postMessage({ type: "type_result", ok: true });
  }

  connectPort();
})();
